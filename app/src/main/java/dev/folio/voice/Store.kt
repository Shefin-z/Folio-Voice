package dev.folio.voice

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.*
import androidx.work.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.concurrent.TimeUnit

@Entity
data class Book(@PrimaryKey val id:String, val title:String, val author:String, val lang:String,
                val format:String, val added:Long, val count:Int, val opened:Long=0,
                val pos:Int=0, val finished:Boolean=false)
@Entity(primaryKeys=["book","start"])
data class Chapter(val book:String, val start:Int, val title:String, val size:Int, val page:Int,
                   val excluded:Boolean=false)
@Entity
data class Mark(@PrimaryKey(autoGenerate=true) val id:Long=0, val book:String, val pos:Int, val note:String)
@Entity
data class Rule(@PrimaryKey(autoGenerate=true) val id:Long=0, val pattern:String, val replacement:String="",
                val whole:Boolean=true, val sensitive:Boolean=false, val regex:Boolean=false,
                val silence:Boolean=false, val enabled:Boolean=true)
@Entity
data class Visit(@PrimaryKey(autoGenerate=true) val id:Long=0, val book:String, val at:Long, val pos:Int)

@Dao
interface Shelf {
    @Query("SELECT * FROM Book ORDER BY opened DESC, added DESC") fun books():Flow<List<Book>>
    @Query("SELECT * FROM Book WHERE id=:id") suspend fun book(id:String):Book?
    @Query("SELECT * FROM Chapter WHERE book=:id ORDER BY start") fun chapters(id:String):Flow<List<Chapter>>
    @Query("SELECT * FROM Chapter ORDER BY start") suspend fun chaptersAll():List<Chapter>
    @Query("SELECT * FROM Mark ORDER BY pos") fun marks():Flow<List<Mark>>
    @Query("SELECT * FROM Rule ORDER BY id") fun rules():Flow<List<Rule>>
    @Query("SELECT * FROM Visit ORDER BY at DESC LIMIT 500") suspend fun visits():List<Visit>
    @Upsert suspend fun save(b:Book)
    @Upsert suspend fun save(c:List<Chapter>)
    @Upsert suspend fun save(r:Rule)
    @Upsert suspend fun save(m:Mark)
    @Insert suspend fun visit(v:Visit)
    @Delete suspend fun delete(m:Mark)
    @Delete suspend fun delete(r:Rule)
    @Query("UPDATE Book SET pos=:pos, finished=:done WHERE id=:id") suspend fun position(id:String,pos:Int,done:Boolean)
    @Query("UPDATE Book SET opened=:time WHERE id=:id") suspend fun opened(id:String,time:Long)
    @Query("DELETE FROM Visit WHERE id NOT IN (SELECT id FROM Visit ORDER BY at DESC LIMIT 500)") suspend fun tidy()
    @Query("DELETE FROM Chapter WHERE book=:id") suspend fun clearChapters(id:String)
    @Query("DELETE FROM Book WHERE id=:id") suspend fun removeBook(id:String)
    @Query("DELETE FROM Mark WHERE book=:id") suspend fun removeMarks(id:String)
    @Query("DELETE FROM Visit WHERE book=:id") suspend fun removeHistory(id:String)
    @Transaction suspend fun remove(id:String) {
        clearChapters(id); removeBook(id); removeMarks(id); removeHistory(id)
    }
}
@Database(entities=[Book::class,Chapter::class,Mark::class,Rule::class,Visit::class],version=1)
abstract class Library:RoomDatabase(){ abstract fun shelf():Shelf }

val Context.settings by preferencesDataStore("preferences")
typealias Options = Map<String,String>
fun Options.on(key:String, default:Boolean=false) = this[key]?.toBooleanStrictOrNull() ?: default
fun Options.num(key:String,default:Int) = this[key]?.toIntOrNull() ?: default
class Folio:Application(),Configuration.Provider {
    override val workManagerConfiguration get()=Configuration.Builder().build()
    val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    val db by lazy { Room.databaseBuilder(this,Library::class.java,"library.db").build() }
    val dao by lazy { db.shelf() }
    val options by lazy { settings.data.map { prefs -> prefs.asMap().mapKeys { it.key.name }.mapValues { it.value.toString() } }
        .stateIn(scope,SharingStarted.Eagerly,emptyMap()) }
    fun set(key:String,value:Any) = scope.launch { settings.edit { it[stringPreferencesKey(key)]=value.toString() } }
    val player by lazy { Narrator(this) }
    val importer by lazy { Importer(this) }
    override fun onCreate(){
        super.onCreate()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("maintenance",ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<Maintenance>(1,TimeUnit.DAYS).build())
    }
}
class Maintenance(ctx:Context,p:WorkerParameters):CoroutineWorker(ctx,p){
    override suspend fun doWork():Result {
        val app=applicationContext as Folio
        app.dao.tidy()
        app.cacheDir.listFiles()?.filter { it.name.startsWith("incoming-") && System.currentTimeMillis()-it.lastModified()>86400000 }?.forEach { it.delete() }
        return Result.success()
    }
}