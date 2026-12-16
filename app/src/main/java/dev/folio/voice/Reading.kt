package dev.folio.voice

import java.text.BreakIterator
import java.util.Locale
import java.util.regex.Pattern
import java.io.File

fun sentences(text:String, lang:String):List<String> = buildList {
    val iterator=BreakIterator.getSentenceInstance(Locale.forLanguageTag(lang))
    for (line in text.lineSequence()) {
        if(line.isBlank()) continue
        iterator.setText(line)
        var start=iterator.first()
        var end=iterator.next()
        while(end!=BreakIterator.DONE){
            val sentence=line.substring(start,end).trim()
            if(sentence.isNotEmpty()) addAll(splitAtWords(sentence,8000))
            start=end
            end=iterator.next()
        }
    }
}
fun splitAtWords(input:String, limit:Int):List<String> = buildList {
    var start=0
    while(start<input.length) {
        var end=minOf(start+limit,input.length)
        if(end<input.length) {
            val space=input.lastIndexOf(' ',end)
            if(space>start+limit/2) end=space
            if(input[end].isLowSurrogate()) end--
        }
        val part=input.substring(start,end).trim()
        if(part.isNotEmpty()) add(part)
        start=end
    }
}
fun Rule.compile():Regex {
    val core=if(regex) pattern else Pattern.quote(pattern)
    val wrapped=if(whole) "(?<![\\p{L}\\p{M}\\p{N}_])(?:$core)(?![\\p{L}\\p{M}\\p{N}_])" else core
    return if(sensitive) Regex(wrapped) else Regex(wrapped,RegexOption.IGNORE_CASE)
}
fun pronounce(source:String,rules:List<Rule>):String {
    var result=source
    for(rule in rules) {
        if(!rule.enabled || rule.pattern.isBlank()) continue
        val matcher=rule.compile().toPattern().matcher(MatchInput(result))
        val out=StringBuilder()
        var cursor=0
        while(matcher.find()){
            if(rule.silence) return ""
            out.append(result,cursor,matcher.start()).append(rule.replacement)
            require(out.length<=64000) { "Pronunciation output is too long" }
            cursor=matcher.end()
        }
        result=out.append(result,cursor,result.length).toString()
    }
    return result.trim()
}
// Bound regex backtracking work even when a rule is syntactically valid.
private class MatchInput(private val text:String):CharSequence {
    private var reads=0
    override val length get()=text.length
    override fun get(index:Int):Char {
        check(++reads<=500000) { "Pronunciation pattern is too complex. Simplify or disable the rule." }
        return text[index]
    }
    override fun subSequence(startIndex:Int,endIndex:Int):CharSequence=text.subSequence(startIndex,endIndex)
    override fun toString()=text
}
data class Chunk(val text:String,val pause:Int)
fun chunks(spoken:String, limit:Int, pause:Int):List<Chunk> = buildList {
    val pieces=if(pause>0) spoken.split(Regex("(?<=[,;:，、；：—])")) else listOf(spoken)
    for((i,piece) in pieces.withIndex()){
        val parts=splitAtWords(piece,limit)
        parts.forEachIndexed { j,s -> add(Chunk(s,if(j==parts.lastIndex && i<pieces.lastIndex) pause else 0)) }
    }
}
// Room returns chapters ordered by their starting sentence.
fun List<Chapter>.at(pos: Int): Chapter? {
    val index = binarySearchBy(pos) { it.start }
    return getOrNull(if (index >= 0) index else -index - 2)
}
fun List<Chapter>.playable(pos:Int,direction:Int=1):Int? {
    if(pos<0) return null
    val c=at(pos) ?: return null
    if(pos>=c.start+c.size) return null
    if(!c.excluded) return pos
    return if(direction>0) firstOrNull { it.start>pos && !it.excluded }?.start
    else lastOrNull { it.start<c.start && !it.excluded }?.let { it.start+it.size-1 }
}
fun File.linesAt(chapter:Chapter) = resolve(chapter.start.toString()+".txt").readLines()
fun Folio.directory(id:String) = File(filesDir,"books/$id")
fun estimate(seconds:Int):String = when {
    seconds<60 -> "$seconds sec"
    seconds<3600 -> "${seconds/60} min"
    else -> "${seconds/3600} h ${seconds/60%60} min"
}
