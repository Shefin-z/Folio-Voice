package dev.folio.voice

import org.jsoup.Jsoup
import org.jsoup.nodes.*
import org.jsoup.parser.Parser
import java.io.*
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.util.Base64
import java.util.zip.ZipFile

data class Part(val title:String,val text:String,val page:Int=-1)
data class Manuscript(var title:String="",var author:String="",var lang:String="",var cover:ByteArray?=null,
                      val parts:MutableList<Part> = mutableListOf(),val sink:((Manuscript,Part)->Unit)?=null) {
    fun addPart(part:Part){ if(sink==null) parts.add(part) else sink.invoke(this,part) }
}
val types=setOf("epub","txt","html","htm","xhtml","fb2","fb2zip","docx","mobi","azw","azw3","rtf","pdf","jpg","jpeg","png","webp","bmp")
private const val MAX=24*1024*1024
private fun xml(bytes:ByteArray)=Jsoup.parse(bytes.inputStream(),null,"",Parser.xmlParser())
private fun Element.local(name:String)=getElementsByTag(name).firstOrNull() ?: selectFirst("*|$name")
private fun Element.value(name:String)=local(name)?.text().orEmpty()
private fun decode(data:ByteArray):String=when {
    data.take(2)==listOf((-1).toByte(),(-2).toByte()) || data.take(2)==listOf((-2).toByte(),(-1).toByte()) -> data.toString(Charsets.UTF_16)
    else -> data.toString(Charsets.UTF_8).removePrefix("\uFEFF")
}
class Archive(val zip:ZipFile){
    private var budget=MAX*8
    fun bytes(path:String):ByteArray {
        val item=zip.getEntry(path) ?: error("Missing file in archive: $path")
        require(item.size in 0..minOf(MAX,budget).toLong()) { "Archive is too large" }
        budget-=item.size.toInt()
        return zip.getInputStream(item).use { input ->
            ByteArray(item.size.toInt()).also { DataInputStream(input).readFully(it) }
        }
    }
    fun doc(path:String)=xml(bytes(path))
}
private fun path(base:String,href:String):String {
    val rel=URLDecoder.decode(href.substringBefore('#').replace("+","%2B"),"UTF-8")
    return java.nio.file.Paths.get(base).resolveSibling(rel).normalize().toString().replace('\\','/')
}
private fun Manuscript.blocks(input:List<Pair<Boolean,String>>,fallback:String){
    var heading=fallback
    val buffer=StringBuilder()
    fun flush(){
        if(buffer.isNotBlank()) addPart(Part(heading,buffer.toString()))
        buffer.clear()
    }
    for((head,text) in input){
        if(text.isBlank()) continue
        if(head){flush(); heading=text.take(180)}
        buffer.appendLine(text)
    }
    flush()
}
private fun Manuscript.html(doc:Document,fallback:String){
    doc.select("script,style,nav,aside,svg,head,noscript").remove()
    val blocks=doc.select("h1,h2,h3,h4,p,li,blockquote,pre,td,div,section,article")
        .filter { it.select("h1,h2,h3,h4,p,li,blockquote,pre,td,div,section,article").size==1 }
        .map { it.tagName().matches(Regex("h[1-4]")) to it.text() }
    if(blocks.none { it.second.isNotBlank() }) addPart(Part(fallback,doc.body().wholeText()))
    else blocks(blocks,fallback)
}
private fun epub(a:Archive,sink:((Manuscript,Part)->Unit)?=null):Manuscript {
    val root=a.doc("META-INF/container.xml").local("rootfile")!!.attr("full-path")
    val opf=a.doc(root)
    val m=Manuscript(opf.value("title"),opf.value("creator"),opf.value("language"),sink=sink)
    val items=opf.select("item").associateBy { it.id() }
    val cover=opf.selectFirst("meta[name=cover]")?.attr("content")
    val image=items[cover] ?: items.values.find { it.attr("properties").contains("cover-image") }
    if(image!=null) m.cover=runCatching { a.bytes(path(root,image.attr("href"))) }.getOrNull()
    val titles=mutableMapOf<String,String>()
    items.values.filter { it.attr("properties").contains("nav") || it.attr("media-type").contains("ncx") }.forEach { item ->
        val nav=path(root,item.attr("href"))
        runCatching { a.doc(nav) }.getOrNull()?.select("a[href],navPoint")?.forEach {
            val link=it.attr("href").ifBlank { it.local("content")?.attr("src").orEmpty() }
            titles.putIfAbsent(path(nav,link),it.value("navLabel").ifBlank { it.text() })
        }
    }
    val encrypted=if(a.zip.getEntry("META-INF/encryption.xml")!=null) a.doc("META-INF/encryption.xml").select("*|CipherReference,CipherReference").map { it.attr("URI") } else emptyList()
    opf.select("spine itemref").forEachIndexed { i,ref ->
        val item=items[ref.attr("idref")] ?: return@forEachIndexed
        val file=path(root,item.attr("href"))
        require(file !in encrypted) { "Encrypted EPUB text is unsupported" }
        val doc=Jsoup.parse(a.bytes(file).inputStream(),null,"")
        m.html(doc,titles[file] ?: doc.title().ifBlank { "Section "+(i+1) })
    }
    return m
}
private fun fb2(d:Document):Manuscript {
    val info=d.local("title-info") ?: d
    val author=info.local("author")
    val m=Manuscript(info.value("book-title"),listOfNotNull(author?.value("first-name"),author?.value("last-name")).joinToString(" ").trim(),info.value("lang"))
    val id=info.selectFirst("coverpage image")?.attributes()?.firstOrNull { it.key.endsWith("href") }?.value?.removePrefix("#")
    if(!id.isNullOrBlank()) m.cover=d.getElementById(id)?.let { Base64.getMimeDecoder().decode(it.text()) }
    m.blocks(d.select("body p,body v,body subtitle").map { (it.parent()?.tagName()=="title" || it.tagName()=="subtitle") to it.text() },m.title)
    return m
}
private fun docx(a:Archive):Manuscript{
    val meta=runCatching { a.doc("docProps/core.xml") }.getOrNull()
    val doc=a.doc("word/document.xml")
    val m=Manuscript(meta?.value("title").orEmpty(),meta?.value("creator").orEmpty(),doc.selectFirst("w|lang")?.attr("w:val").orEmpty())
    m.blocks(doc.select("w|p").map { p ->
        val style=p.selectFirst("w|pStyle")?.attr("w:val").orEmpty()
        style.startsWith("Heading",true) to p.select("w|t,w|tab,w|br").joinToString("") { if(it.tagName()=="w:t") it.wholeText() else " " }
    },m.title)
    return m
}
fun parse(file:File,ext:String,sink:((Manuscript,Part)->Unit)?=null):Manuscript {
    if(ext in setOf("epub","docx","fb2zip") || (ext=="fb2" && file.inputStream().use { it.read()==80 })){
        return ZipFile(file).use { z ->
            val a=Archive(z)
            when(ext){
                "epub" -> epub(a,sink)
                "docx" -> docx(a)
                else -> fb2(a.doc(z.entries().asSequence().first { it.name.endsWith(".fb2",true) }.name))
            }
        }
    }
    require(file.length()<=MAX || ext in setOf("mobi","azw","azw3")) { "Text file is larger than 24 MiB" }
    if(ext in setOf("mobi","azw","azw3")) return mobi(file)
    val data=file.readBytes()
    return when(ext){
        "fb2" -> fb2(xml(data))
        "html","htm","xhtml" -> {
            val d=Jsoup.parse(data.inputStream(),null,"")
            Manuscript(d.title(),d.selectFirst("meta[name=author]")?.attr("content").orEmpty(),d.selectFirst("html")?.attr("lang").orEmpty()).apply { html(d,title) }
        }
        "rtf","txt" -> {
            val text=if(ext=="rtf") rtf(data.toString(Charsets.ISO_8859_1)) else decode(data)
            val header=Regex("(?i)^(chapter|part|book|section)\\s+[\\divxlc]+\\b.{0,90}$|^#{1,3} .+")
            Manuscript().apply { blocks(text.lineSequence().map { header.matches(it.trim()) to it }.toList(),"") }
        }
        else -> error("Unknown file type")
    }
}
private fun rtf(src:String):String=buildString {
    val stack=ArrayDeque<Pair<Boolean,Int>>()
    var ignore=false
    var fallback=1
    var skip=0
    val code=Regex("""\\([a-zA-Z]+)(-?\d+)? ?|\\'([0-9a-fA-F]{2})|\\(.)|[{}]|[^\\{}]""")
    val cp=charset("windows-1252")
    for(m in code.findAll(src)){
        val (_,word,num,hex,symbol)=m.groupValues
        when {
            m.value=="{" -> stack.addLast(ignore to fallback)
            m.value=="}" -> stack.removeLastOrNull()?.let { ignore=it.first; fallback=it.second }
            ignore -> Unit
            symbol=="*" || word in listOf("fonttbl","colortbl","stylesheet","info","pict","object","header","footer","fldinst") -> ignore=true
            word=="uc" -> fallback=num.toIntOrNull() ?: 1
            word=="u" -> { append(num.toInt().toChar()); skip=fallback }
            word=="par" || word=="line" -> appendLine()
            word=="tab" -> append(" ")
            word.isNotEmpty() || m.value=="\n" || m.value=="\r" -> Unit
            skip>0 -> skip--
            hex.isNotEmpty() -> append(byteArrayOf(hex.toInt(16).toByte()).toString(cp))
            symbol.isNotEmpty() -> append(symbol)
            else -> append(m.value)
        }
    }
}
internal fun palm(data:ByteArray):ByteArray {
    val out=ByteArray(65536)
    var n=0
    var i=0
    while(i<data.size){
        val c=data[i++].toInt() and 255
        when(c){
            in 1..8 -> repeat(c){out[n++]=data[i++]}
            in 128..191 -> {
                val bits=((c and 63) shl 8) or (data[i++].toInt() and 255)
                val back=bits shr 3
                require(back in 1..n)
                repeat((bits and 7)+3){out[n]=out[n-back]; n++}
            }
            in 192..255 -> { out[n++]=32; out[n++]=(c xor 128).toByte() }
            else -> out[n++]=c.toByte()
        }
    }
    return out.copyOf(n)
}
private fun mobi(file:File):Manuscript=RandomAccessFile(file,"r").use { f ->
    f.seek(60)
    val magic=ByteArray(8).also { f.readFully(it) }.decodeToString()
    require(magic=="BOOKMOBI" || magic=="TEXtREAd") { "Unsupported Kindle container" }
    f.seek(76)
    val offsets=List(f.readUnsignedShort()){ f.readInt().also { f.skipBytes(4) } }+file.length().toInt()
    fun record(i:Int):ByteArray {
        val length=offsets[i+1]-offsets[i]
        require(length in 0..MAX)
        f.seek(offsets[i].toLong())
        return ByteArray(length).also { f.readFully(it) }
    }
    val h=ByteBuffer.wrap(record(0))
    fun short(i:Int)=h.getShort(i).toInt() and 65535
    require(short(12)==0) { "Encrypted Kindle books are unsupported" }
    val compression=short(0)
    require(compression in 1..2) { "HUFF/CDIC compression is unsupported" }
    val mobi=magic=="BOOKMOBI"
    val encoding=if(mobi && h.getInt(28)==1252) charset("windows-1252") else Charsets.UTF_8
    val flags=if(mobi && h.getInt(20)>=228) short(242) else 0
    val m=Manuscript()
    if(mobi){
        val start=h.getInt(84)
        val size=h.getInt(88)
        if(start>=0 && size in 1..(h.capacity()-start)) m.title=String(h.array(),start,size,encoding)
        var i=16+h.getInt(20)
        if(i in 0..h.capacity()-12 && h.getInt(i)==0x45585448){
            val entries=h.getInt(i+8)
            i+=12
            repeat(entries.coerceIn(0,10000)){
                val tag=h.getInt(i)
                val length=h.getInt(i+4)
                require(length in 8..h.capacity()-i)
                fun value()=String(h.array(),i+8,length-8,encoding)
                when(tag){
                    100 -> m.author=value()
                    503 -> m.title=value()
                    524 -> m.lang=value()
                    201 -> m.cover=runCatching { record(h.getInt(108)+h.getInt(i+8)) }.getOrNull()
                }
                i+=length
            }
        }
    }
    val stream=ByteArrayOutputStream()
    for(i in 1..short(8)){
        val data=record(i)
        var end=data.size
        repeat(Integer.bitCount(flags shr 1)){
            var size=0
            for(j in maxOf(0,end-4) until end){
                val b=data[j].toInt()
                if(b<0) size=0
                size=(size shl 7) or (b and 127)
            }
            end-=size
        }
        if(flags and 1!=0) end-=(data[end-1].toInt() and 3)+1
        val raw=data.copyOf(end)
        stream.write(if(compression==2) palm(raw) else raw)
        require(stream.size()<=MAX)
    }
    val content=String(stream.toByteArray(),0,minOf(stream.size(),h.getInt(4)),encoding)
    m.html(Jsoup.parse(content),m.title)
    m
}
