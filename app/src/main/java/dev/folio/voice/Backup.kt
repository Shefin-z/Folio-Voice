package dev.folio.voice

import android.net.Uri
import androidx.datastore.preferences.core.*
import androidx.room.withTransaction
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import org.json.*

private fun objects(rows:List<JSONObject>)=JSONArray().apply {rows.forEach {put(it)}}
private fun JSONArray.rows()=List(length()){ getJSONObject(it) }
private fun obj(vararg values:Pair<String,Any>)=JSONObject().apply {values.forEach {put(it.first,it.second)}}
suspend fun Folio.exportData(uri:Uri)=withContext(Dispatchers.IO){
    progressWriter.flush()
    importer.lock.withLock {
        val prefs=settings.data.first().asMap().mapKeys {it.key.name}
        val data=db.withTransaction {
            obj("folio" to 1, "options" to JSONObject(prefs),
                "library" to objects(dao.books().first().map { b ->
                    obj("id" to b.id,"title" to b.title,"author" to b.author,"lang" to b.lang,"format" to b.format,
                        "added" to b.added,"opened" to b.opened,"count" to b.count,"pos" to b.pos,"done" to b.finished,"readCount" to b.readCount)
                }),
                "excluded" to objects(dao.chaptersAll().filter {it.excluded}.map {obj("id" to it.book,"start" to it.start)}),
                "chapterProgress" to objects(dao.chaptersAll().filter {it.readCount>0}.map {obj("id" to it.book,"start" to it.start,"readCount" to it.readCount)}),
                "marks" to objects(dao.marks().first().map {obj("book" to it.book,"pos" to it.pos,"note" to it.note)}),
                "rules" to objects(dao.rules().first().map {r ->
                    obj("pattern" to r.pattern,"replacement" to r.replacement,"whole" to r.whole,
                        "sensitive" to r.sensitive,"regex" to r.regex,"silence" to r.silence,"enabled" to r.enabled)
                }))
        }
        val bytes=data.toString().toByteArray()
        require(bytes.size<=16*1024*1024) { "Metadata exceeds 16 MiB" }
        requireNotNull(contentResolver.openOutputStream(uri,"wt")).use {it.write(bytes)}
    }
}
suspend fun Folio.restoreData(uri:Uri)=withContext(Dispatchers.IO){
    progressWriter.flush()
    importer.lock.withLock {
        val raw=requireNotNull(contentResolver.openInputStream(uri)).bufferedReader().use { reader ->
            buildString {
                val chars=CharArray(8192)
                while(true){
                    val n=reader.read(chars)
                    if(n<0) break
                    append(chars,0,n)
                    require(length<=16*1024*1024)
                }
            }
        }
        val json=JSONObject(raw)
        require(json.getInt("folio")==1) {"Unsupported backup"}
        val prefs=json.getJSONObject("options")
        val restored=prefs.keys().asSequence().associateWith {key ->
            val value=prefs.getString(key)
            val range=when(key.substringBefore('.')){
                "font"->14..38;"line"->110..230;"gap"->0..36;"speed"->40..350;"pitch"->50..200
                "comma","end"->0..5000;"wait","repeatGap"->0..60;"reps"->1..12;"duration"->1..1440
                else->null
            }
            require(value.length<2048 && (range==null || value.toInt() in range))
            value
        }
        val books=json.getJSONArray("library").rows().map {o ->
            Book(o.getString("id"),o.getString("title"),o.getString("author"),o.getString("lang"),o.getString("format"),
                o.getLong("added"),o.getInt("count"),o.getLong("opened"),o.getInt("pos"),o.getBoolean("done"),o.optInt("readCount",-1)).also {
                require(it.id.matches(Regex("[0-9a-f]{64}")) && it.pos in 0 until it.count && it.readCount in -1..it.count)
            }
        }.associateBy {it.id}
        val exclusions=json.getJSONArray("excluded").rows().map {it.getString("id") to it.getInt("start")}.toSet()
        val readProgress=json.optJSONArray("chapterProgress")?.rows().orEmpty().associate {o ->
            val id=o.getString("id");val start=o.getInt("start");val count=o.getInt("readCount")
            require(id in books && start in 0 until books.getValue(id).count && count in 0..(books.getValue(id).count-start))
            (id to start) to count
        }
        val incoming=json.getJSONArray("rules").rows().map {o ->
            Rule(0,o.getString("pattern"),o.getString("replacement"),o.getBoolean("whole"),o.getBoolean("sensitive"),
                o.getBoolean("regex"),o.getBoolean("silence"),o.getBoolean("enabled")).also {it.compile()}
        }
        db.withTransaction {
            val chapters=dao.chaptersAll().groupBy {it.book}
            books.values.forEach {b ->
                val existing=dao.book(b.id)
                val local=chapters[b.id].orEmpty()
                val connected=local.any {it.size>0}
                val rows=if(connected) local.map {c ->
                    val excluded=(c.book to c.start) in exclusions
                    val restored=if(b.readCount<0) legacyChapterRead(b,c.start,c.size,excluded)
                        else (readProgress[c.book to c.start] ?: 0).coerceAtMost(c.size)
                    c.copy(excluded=excluded,readCount=maxOf(c.readCount,restored))
                } else {
                    val starts=(local.map {it.start}+exclusions.filter {it.first==b.id}.map {it.second}
                        +readProgress.keys.filter {it.first==b.id}.map {it.second}).distinct()
                    val oldCounts=local.associate {it.start to it.readCount}
                    starts.map {start -> Chapter(b.id,start,"",0,-1,(b.id to start) in exclusions,
                        maxOf(oldCounts[start] ?: 0,readProgress[b.id to start] ?: 0))}
                }
                val base=if(existing==null) b else existing.copy(pos=b.pos.coerceAtMost(existing.count-1),finished=b.finished,opened=b.opened)
                val count=if(connected || b.readCount>=0 || (existing?.readCount ?: -1)>=0) rows.sumOf {it.readCount} else -1
                dao.save(base.copy(readCount=count.coerceAtMost(base.count)))
                dao.clearChapters(b.id)
                dao.save(rows)
            }
            val marks=dao.marks().first().map {it.copy(id=0)}.toMutableSet()
            json.getJSONArray("marks").rows().forEach {o ->
                val m=Mark(book=o.getString("book"),pos=o.getInt("pos"),note=o.getString("note"))
                require(m.book in books && m.pos in 0 until books.getValue(m.book).count)
                if(marks.add(m)) dao.save(m)
            }
            val rules=dao.rules().first().map {it.copy(id=0)}.toMutableSet()
            incoming.forEach {if(rules.add(it)) dao.save(it)}
        }
        settings.edit {out -> restored.forEach { (k,v)->out[stringPreferencesKey(k)]=v } }
    }
}