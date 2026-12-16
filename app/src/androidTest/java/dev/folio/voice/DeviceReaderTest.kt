package dev.folio.voice

import android.content.*
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.*
import android.provider.OpenableColumns
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.*
import java.util.UUID
import java.util.zip.*

/** Only exports generated test books. This provider is absent from the release APK. */
class EpubFixtureProvider:ContentProvider(){
    override fun onCreate()=true
    override fun getType(uri:Uri)="application/epub+zip"
    override fun query(uri:Uri,p:Array<out String>?,s:String?,a:Array<out String>?,sort:String?):Cursor =
        MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply {addRow(arrayOf("fixture.epub"))}
    override fun insert(uri:Uri,v:ContentValues?):Uri?=null
    override fun delete(uri:Uri,s:String?,a:Array<out String>?)=0
    override fun update(uri:Uri,v:ContentValues?,s:String?,a:Array<out String>?)=0
    override fun openFile(uri:Uri,mode:String):ParcelFileDescriptor {
        val key=uri.lastPathSegment.orEmpty().replace(Regex("[^A-Za-z0-9-]"),"")
        val title="Fixture $key"
        val file=File(context!!.cacheDir,"$key.epub")
        ZipOutputStream(file.outputStream()).use {z ->
            fun bytesEntry(name:String,data:ByteArray){z.putNextEntry(ZipEntry(name));z.write(data);z.closeEntry()}
            fun textEntry(name:String,text:String)=bytesEntry(name,text.toByteArray())
            textEntry("mimetype","application/epub+zip")
            textEntry("META-INF/container.xml","""<container xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""")
            textEntry("book.opf","""<package xmlns="http://www.idpf.org/2007/opf" version="3.0"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>$title</dc:title><dc:creator>Folio test</dc:creator><dc:language>en-US</dc:language></metadata><manifest><item id="cover" href="cover.jpg" media-type="image/jpeg" properties="cover-image"/><item id="one" href="one.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="one"/></spine></package>""")
            textEntry("one.xhtml","<html><body><h1>Generated chapter</h1><p>This is the first test sentence. This is another sentence. The last sentence ends the test.</p></body></html>")
            val cover=Bitmap.createBitmap(1600,2400,Bitmap.Config.ARGB_8888)
            val data=ByteArrayOutputStream();cover.compress(Bitmap.CompressFormat.JPEG,80,data);cover.recycle()
            bytesEntry("cover.jpg",data.toByteArray())
        }
        return ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY)
    }
}

@RunWith(AndroidJUnit4::class)
class DeviceReaderTest {
    private val instrument=InstrumentationRegistry.getInstrumentation()
    private val app get()=instrument.targetContext.applicationContext as Folio
    private val device=UiDevice.getInstance(instrument)
    private var scenario:ActivityScenario<MainActivity>?=null
    private val created=mutableListOf<String>()
    private fun waitFor(message:String,seconds:Int=30,condition:()->Boolean){
        val end=SystemClock.elapsedRealtime()+seconds*1000
        while(SystemClock.elapsedRealtime()<end){if(condition())return;SystemClock.sleep(150)}
        fail(message)
    }
    private fun fixture(letter:String)=Uri.parse("content://dev.folio.voice.test.fixtures/$letter-${UUID.randomUUID()}")
    private fun importBook(uri:Uri):String=runBlocking(Dispatchers.IO){app.importer.add(uri)}.also {created.add(it)}
    private fun startLibrary(){
        scenario=ActivityScenario.launch(Intent(instrument.targetContext,MainActivity::class.java))
        device.wait(Until.hasObject(By.text("Library")),10000)
    }
    @After fun cleanup(){
        instrument.runOnMainSync {app.player.close()}
        scenario?.close()
        runBlocking(Dispatchers.IO){created.forEach {app.dao.remove(it);app.directory(it).deleteRecursively()}}
    }
    @Test fun providerEpubWithLargeCoverOpensAndBookButtonsSelectIndividually(){
        val first=importBook(fixture("A"));val second=importBook(fixture("B"))
        val a=runBlocking(Dispatchers.IO){app.dao.book(first)!!}
        val b=runBlocking(Dispatchers.IO){app.dao.book(second)!!}
        startLibrary()
        for(book in listOf(a,b,a)){
            UiScrollable(UiSelector().scrollable(true)).scrollDescriptionIntoView("Read ${book.title}")
            val button=device.wait(Until.findObject(By.desc("Read ${book.title}")),10000)
            assertNotNull(button);button.click()
            waitFor("Wrong book selected: ${app.player.state.value.error}"){app.player.state.value.book?.id==book.id}
            assertFalse(app.player.state.value.playing)
            val back=device.wait(Until.findObject(By.desc("Library")),10000)
            assertNotNull(back);back.click()
        }
    }
    @Test fun actionViewImportAndRealOfflineTtsAdvanceSentences(){
        val uri=fixture("Speech")
        scenario=ActivityScenario.launch(Intent(instrument.targetContext,MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW).setDataAndType(uri,"application/epub+zip").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        waitFor("EPUB did not open: ${app.player.state.value.error}"){app.player.state.value.book!=null}
        created.add(app.player.state.value.book!!.id)
        instrument.runOnMainSync {app.player.changeEngine("com.reecedunn.espeak")}
        waitFor("Engine did not initialize"){!app.player.speech.catalog.value.loading}
        assertNull(app.player.speech.catalog.value.error)
        assertTrue(app.player.speech.catalog.value.voices.any {it.local()})
        runBlocking {app.set("language","en-US").join();app.set("speed.en-US",180).join();app.set("end.en-US",0).join()}
        instrument.runOnMainSync {app.player.play()}
        waitFor("Real speech did not advance: ${app.player.state.value.error}",45){app.player.state.value.pos>0 || app.player.state.value.done}
        assertNull(app.player.state.value.error)
        instrument.uiAutomation.takeScreenshot()?.let {image ->
            File(app.cacheDir,"device-reader.png").outputStream().use {image.compress(Bitmap.CompressFormat.PNG,100,it)}
            image.recycle()
        }
        instrument.runOnMainSync {app.player.pause()}
        assertFalse(app.player.state.value.playing)
    }
}
