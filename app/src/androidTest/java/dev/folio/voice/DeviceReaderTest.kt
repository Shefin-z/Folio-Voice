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
        runBlocking {app.set("language","usa").join();app.set("speed.en-US",180).join()}
        val play=device.wait(Until.findObject(By.desc("Play")),10000)
        assertNotNull(play)
        assertFalse(device.hasObject(By.desc("Previous sentence")))
        play.click()
        waitFor("Real speech did not advance: ${app.player.state.value.error}",45){app.player.state.value.pos>0 || app.player.state.value.done}
        assertNull(app.player.state.value.error)
        val pause=device.findObject(By.desc("Pause"))
        if(pause!=null) pause.click()
        else instrument.runOnMainSync {app.player.pause()}
        waitFor("Floating pause did not stop playback"){!app.player.state.value.playing}
        val pausedAt = app.player.state.value.pos
        assertFalse(app.player.state.value.playing)
        SystemClock.sleep(1200)
        assertEquals(pausedAt, app.player.state.value.pos)
        instrument.uiAutomation.takeScreenshot()?.let {image ->
            File(app.cacheDir,"device-reader.png").outputStream().use {image.compress(Bitmap.CompressFormat.PNG,100,it)}
            image.recycle()
        }
        assertTrue(app.player.state.value.totalRead>0)
        val contents=device.wait(Until.findObject(By.text("Contents")),10000)
        assertNotNull(contents);contents.click()
        val progressText=device.wait(Until.findObject(By.textContains("% read")),10000)
        assertNotNull(progressText)
        assertFalse(progressText.text.startsWith("0%"))
        val cover=device.wait(Until.findObject(By.text("Cover")),10000)
        assertNotNull(cover);cover.click()
        assertTrue(device.wait(Until.hasObject(By.text("Continue reading")),10000))
        device.findObject(By.text("Continue reading")).click()
        val resume=device.wait(Until.findObject(By.desc("Play")),10000)
        assertNotNull(resume);resume.click()
        waitFor("Speech did not resume after pausing the queue",45) {
            app.player.state.value.pos > pausedAt || app.player.state.value.done
        }
        // Exercise the seek path repeatedly while the service is active.
        val seekDuration=java.util.concurrent.atomic.AtomicLong()
        instrument.runOnMainSync {
            val start=SystemClock.elapsedRealtimeNanos()
            app.player.seek(0,true)
            app.player.seek(1,true)
            seekDuration.set((SystemClock.elapsedRealtimeNanos()-start)/1_000_000)
        }
        assertTrue("Rapid seeks blocked the Android main dispatcher for ${seekDuration.get()} ms",seekDuration.get()<1000)
        waitFor("Speech did not continue after rapid seeks",45){
            app.player.state.value.pos>=1 && (app.player.state.value.playing || app.player.state.value.done)
        }
        instrument.runOnMainSync {app.player.pause()}
    }
}
