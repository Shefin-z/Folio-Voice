package dev.folio.voice

import java.io.*
import java.nio.ByteBuffer
import java.util.zip.*
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder

class ReaderTest {
    @Test fun excessiveBacktrackingIsRejected(){
        val result=runCatching { pronounce("a".repeat(2000)+"!",listOf(Rule(pattern="(a+)+$",regex=true,whole=false))) }
        assertTrue(result.isFailure)
    }
    @get:org.junit.Rule val tmp=TemporaryFolder()
    private fun read(ext:String,data:String)=parse(tmp.newFile().apply {writeText(data)},ext)
    private fun zip(ext:String,vararg files:Pair<String,String>):Manuscript {
        val file=tmp.newFile()
        ZipOutputStream(file.outputStream()).use {z ->
            files.forEach { (path,data)->z.putNextEntry(ZipEntry(path));z.write(data.toByteArray());z.closeEntry() }
        }
        return parse(file,ext)
    }
    @Test fun epub(){
        val m=zip("epub",
            "META-INF/container.xml" to """<container><rootfile full-path="OPS/book.opf"/></container>""",
            "OPS/book.opf" to """<package><metadata><dc:title>Sea</dc:title><dc:creator>Mina</dc:creator><dc:language>en</dc:language></metadata>
            <manifest><item id="one" href="a%20b.xhtml"/><item id="two" href="b.xhtml"/><item id="nav" href="toc.xhtml" properties="nav"/></manifest>
            <spine><itemref idref="two"/><itemref idref="one"/></spine></package>""",
            "OPS/a b.xhtml" to "<p>The end.</p>","OPS/b.xhtml" to "<h1>Opening</h1><p>First.</p>",
            "OPS/toc.xhtml" to """<nav><a href="a%20b.xhtml">Closing</a></nav>""")
        assertEquals("Sea",m.title); assertEquals("Mina",m.author);assertEquals("en",m.lang)
        assertEquals(listOf("Opening","Closing"),m.parts.map {it.title})
        assertTrue(m.parts.last().text.contains("end."))
    }
    @Test fun docx(){
        val m=zip("docx","word/document.xml" to """<w:document><w:body><w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr>
        <w:r><w:t>Intro</w:t></w:r></w:p><w:p><w:r><w:t>Hel</w:t><w:t>lo!</w:t></w:r></w:p></w:body></w:document>""")
        assertEquals("Intro",m.parts.single().title)
        assertTrue(m.parts.single().text.contains("Hello!"))
    }
    @Test fun fictionBook(){
        val data="<FictionBook><title-info><book-title>Travel</book-title></title-info><body><section><title><p>Home</p></title><p>Paris</p></section></body></FictionBook>"
        for(m in listOf(read("fb2",data),zip("fb2zip","file.fb2" to data))){
            assertEquals("Travel",m.title);assertEquals("Home",m.parts.single().title);assertTrue(m.parts.single().text.contains("Paris"))
        }
    }
    @Test fun html(){
        val m=read("html","<title>Story</title><script>alert(0)</script><h1>Walk</h1><p>Go &amp; see.</p>")
        assertEquals("Story",m.title);assertEquals("Walk",m.parts.single().title)
        assertEquals("Walk\nGo & see.",m.parts.single().text.trim())
    }
    @Test fun rtf(){
        val m=read("rtf","""{\rtf1\ansi{\fonttbl Hidden}Caf\'e9\par Hello \u945?}""")
        assertEquals("Café\nHello α",m.parts.single().text.trim())
    }
    private fun kindle(encrypted:Boolean,compressed:Boolean):File {
        val body="<h1>Day</h1><p>Sunny.</p>".toByteArray()
        val start=96
        val h=ByteBuffer.allocate(start+260+body.size)
        h.position(60);h.put("BOOKMOBI".toByteArray());h.putShort(76,2);h.putInt(78,start);h.putInt(86,start+260)
        h.putShort(start,if(compressed) 2 else 1);h.putInt(start+4,body.size);h.putShort(start+8,1)
        if(encrypted) h.putShort(start+12,2)
        h.position(start+16);h.put("MOBI".toByteArray());h.putInt(232);h.putInt(start+28,65001)
        h.position(start+260);h.put(body)
        return tmp.newFile().apply {writeBytes(h.array())}
    }
    @Test fun kindleFormats(){
        for(ext in listOf("mobi","azw","azw3")) for(compressed in listOf(false,true)) {
            val m=parse(kindle(false,compressed),ext)
            assertTrue(m.parts.single().text.contains("Sunny."))
        }
        assertEquals("abcabc",palm(byteArrayOf(97,98,99,-128,24)).decodeToString())
    }
    @Test(expected=IllegalArgumentException::class) fun rejectEncrypted(){parse(kindle(true,true),"azw3")}
    @Test fun longText(){
        val m=read("txt","Chapter 1\n"+"First sentence. ".repeat(12000)+"\nChapter 2\nশেষ।")
        assertEquals(2,m.parts.size)
        assertEquals(12001,sentences(m.parts.first().text,"en-US").size)
        assertTrue(m.parts.last().text.contains("শেষ"))
    }
    @Test fun rules(){
        val rules=listOf(Rule(pattern="cat",replacement="kitten"),Rule(pattern="\\d+",replacement="number",regex=true),
            Rule(pattern="A",replacement="X",sensitive=true),Rule(pattern="dog",enabled=false))
        assertEquals("kitten cats number X a dog",pronounce("CAT cats 12 A a dog",rules))
        assertEquals("",pronounce("Remove this.",listOf(Rule(pattern="this",silence=true))))
        assertEquals("বইটি",pronounce("বইটি",listOf(Rule(pattern="বই"))))
        assertTrue(runCatching {Rule(pattern="[",regex=true).compile()}.isFailure)
    }
    @Test fun utterances(){
        val s="Lorem, hello; "+"👋".repeat(6000)
        val c=chunks(s,301,180)
        assertTrue(c.all {it.text.length<=301 && !it.text.last().isHighSurrogate()})
        assertEquals(2,c.count {it.pause==180})
        assertEquals(s.replace(" ",""),c.joinToString(""){it.text})
    }
    @Test fun chapterEstimateScalesToLargeBooks(){
        val entries=List(6000){Chapter("book",it*10,"Chapter $it",10,-1,it==1)}
        var lookups=0
        val counted=object:AbstractList<Chapter>(){
            override val size get()=entries.size
            override fun get(index:Int):Chapter {lookups++;return entries[index]}
        }
        val reading=Reading(chapters=counted,lines=listOf("x".repeat(32)),pos=2)
        assertEquals(16,reading.seconds(100,false))
        assertTrue("Single-chapter estimate read $lookups rows",lookups<32)
        assertEquals((60000-10-2)*2,reading.seconds(100,true))
    }
    @Test fun skipExcluded(){
        val cs=List(4){Chapter("x",it*10,"section",10,-1,it==1 || it==2)}
        assertEquals(30,cs.playable(10));assertEquals(9,cs.playable(29,-1))
        assertNull(cs.playable(40));assertNull(cs.playable(-1))
    }
    @Test fun languageFallback(){
        val langs=listOf("en-US","fr-FR","bn-BD")
        assertEquals("bn-BD",languageFor("bn",emptyMap(),langs))
        assertEquals("fr-FR",languageFor("bn",mapOf("language" to "fr"),langs))
    }
}
