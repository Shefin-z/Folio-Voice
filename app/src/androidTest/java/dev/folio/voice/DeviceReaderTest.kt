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
    @Test fun sentenceActionsSaveBookmarkAndPronunciation(){
        val id=importBook(fixture("A"))
        startLibrary()
        scenario!!.onActivity {it.open(id)}
        fun tap(text:String){
            val node=device.wait(Until.findObject(By.text(text)),12000)
            assertNotNull("Missing $text",node)
            node.click()
        }
        tap("Generated chapter")
        tap("Bookmark")
        tap("Save")
        waitFor("Bookmark was not saved"){runBlocking(Dispatchers.IO){app.dao.marks().first().any {it.book==id && it.pos==0}}}
        tap("Generated chapter")
        tap("Pronunciation")
        device.wait(Until.hasObject(By.text("Save rule")),10000)
        val fields=device.findObjects(By.clazz("android.widget.EditText"))
        assertEquals(2,fields.size)
        assertTrue(fields[0].text.isNotBlank())
        fields[0].text="Generated"
        fields[1].text="Spoken"
        tap("Save rule")
        waitFor("Rule was not saved"){app.player.rules.value.any {it.pattern=="Generated" && it.replacement=="Spoken"}}
        runBlocking(Dispatchers.IO){
            app.dao.delete(app.player.rules.value.first {it.pattern=="Generated" && it.replacement=="Spoken"})
        }
    }
    @Test fun mutedVideoWithoutFocusKeepsNarratingAndMediaFocusPauses(){
        val id=importBook(fixture("Long"))
        startLibrary()
        val player=app.player
        instrument.runOnMainSync {player.changeEngine("com.reecedunn.espeak")}
        waitFor("Speech engine did not initialize"){!player.speech.catalog.value.loading}
        scenario!!.onActivity {it.open(id,play=true)}
        waitFor("Narration did not advance",45){player.state.value.pos>0 && player.state.value.playing}
        val audio=app.getSystemService(android.media.AudioManager::class.java)
        val movie=android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA)
            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MOVIE).build()
        val samples=ShortArray(32000)
        val track=android.media.AudioTrack.Builder().setAudioAttributes(movie)
            .setAudioFormat(android.media.AudioFormat.Builder().setSampleRate(16000)
                .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(samples.size*2).setTransferMode(android.media.AudioTrack.MODE_STATIC).build()
        try {
            assertEquals(samples.size,track.write(samples,0,samples.size))
            track.play()
            val start=player.state.value.pos
            waitFor("Narration stopped during muted video",15){player.state.value.pos>start && player.state.value.playing}
        } finally {track.release()}
        assertTrue(player.state.value.playing)
        val request=android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(movie).setOnAudioFocusChangeListener { }.build()
        try {
            assertEquals(android.media.AudioManager.AUDIOFOCUS_REQUEST_GRANTED,audio.requestAudioFocus(request))
            waitFor("Video focus did not pause narration"){!player.state.value.playing}
        } finally {audio.abandonAudioFocusRequest(request)}
        SystemClock.sleep(1200)
        assertFalse(player.state.value.playing)
    }
    @Test fun temporaryFocusLossResumesUnlessManuallyPaused(){
        val id=importBook(fixture("Long"))
        startLibrary()
        val player=app.player
        instrument.runOnMainSync {player.changeEngine("com.reecedunn.espeak")}
        waitFor("Speech engine did not initialize"){!player.speech.catalog.value.loading}
        scenario!!.onActivity {it.open(id,play=true)}
        waitFor("Narration did not advance",45){player.state.value.pos>0 && player.state.value.playing}
        val audio=app.getSystemService(android.media.AudioManager::class.java)
        val interrupt=android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setOnAudioFocusChangeListener { }.build()
        fun takeFocus(){
            assertEquals(android.media.AudioManager.AUDIOFOCUS_REQUEST_GRANTED,audio.requestAudioFocus(interrupt))
            waitFor("Did not yield to temporary focus loss"){!player.state.value.playing}
            instrument.waitForIdleSync()
            assertTrue(player.service?.isForegroundPlayback()==true)
            assertTrue(player.service?.holdsPlaybackLock()==false)
        }
        try {
            takeFocus()
            val at=player.state.value.pos
            audio.abandonAudioFocusRequest(interrupt)
            waitFor("Did not recover after interruption"){player.state.value.playing && player.state.value.pos>at}
            takeFocus()
            instrument.runOnMainSync {player.pause()}
            audio.abandonAudioFocusRequest(interrupt)
            SystemClock.sleep(1500)
            assertFalse(player.state.value.playing)
            assertFalse(player.service!!.isForegroundPlayback())
        } finally { audio.abandonAudioFocusRequest(interrupt) }
    }
    @Test fun mixedPdfKeepsSelectableAndScannedPagesInOrder(){
        val started=SystemClock.elapsedRealtime()
        val cpu=android.os.Process.getElapsedCpuTime()
        val before=Debug.getPss()
        val id=importBook(fixture("Mixed"))
        val pages=runBlocking(Dispatchers.IO){app.dao.chapters(id).first()}
        assertEquals(122,pages.size)
        fun text(i:Int)=app.directory(id).linesAt(pages[i-1]).joinToString(" ")
        for(i in listOf(1,60,63,122)) assertTrue(text(i),text(i).contains("Printed river page $i"))
        for(i in 61..62) assertTrue(text(i),text(i).contains("mountain",ignoreCase=true))
        println("PDF elapsedMs=${SystemClock.elapsedRealtime()-started} cpuMs=${android.os.Process.getElapsedCpuTime()-cpu} beforeKiB=$before afterKiB=${Debug.getPss()}")
        instrument.runOnMainSync {app.player.open(id)}
        waitFor("PDF open failed"){app.player.state.value.book?.id==id}
        for(i in listOf(61,122,1)){
            instrument.runOnMainSync {app.player.seek(pages[i-1].start)}
            waitFor("Wrong PDF page"){app.player.state.value.chapter?.page==i-1}
        }
    }
    @Test fun previewDoesNotInterruptLiveNarration(){
        val text="Chapter 1\n"+"The quiet river passes the trees on the way to the sea.\n".repeat(100)+
            "Chapter 2\n"+"A different story begins here.\n".repeat(30)
        val id=runBlocking(Dispatchers.IO){app.importer.add(shared=text,name="Preview.txt")}
        created.add(id)
        startLibrary()
        val player=app.player
        instrument.runOnMainSync {player.changeEngine("com.reecedunn.espeak")}
        waitFor("Engine did not initialize"){!player.speech.catalog.value.loading}
        runBlocking {app.set("language","en-US").join();app.set("speed.en-US",140).join()}
        scenario!!.onActivity {it.open(id,play=true)}
        waitFor("Narration did not start"){player.state.value.pos>0 && player.state.value.playing}
        val service=player.service
        val second=player.state.value.chapters[1]
        device.wait(Until.findObject(By.text("Contents")),10000).click()
        device.wait(Until.findObject(By.text("Chapter 2")),10000).click()
        assertTrue(device.wait(Until.hasObject(By.text("2. Chapter 2")),10000))
        val before=player.state.value.pos
        waitFor("Narration stalled while previewing"){player.state.value.pos>before}
        assertTrue(player.state.value.playing)
        assertTrue(player.state.value.pos<second.start)
        assertSame(service,player.service)
        runBlocking {app.progressWriter.flush();assertTrue(app.dao.book(id)!!.pos<second.start)}
        device.wait(Until.findObject(By.desc("Play")),10000).click()
        waitFor("Play did not start the previewed chapter"){player.state.value.pos>second.start && player.state.value.playing}
        assertSame(service,player.service)
    }
    @Test fun narrationWhileBackgroundedAndScreenOff(){
        val id=importBook(fixture("Long"))
        startLibrary()
        val player=app.player
        instrument.runOnMainSync {player.changeEngine("com.reecedunn.espeak")}
        waitFor("Engine did not initialize"){!player.speech.catalog.value.loading}
        runBlocking {app.set("language","en-US").join();app.set("speed.en-US",140).join()}
        scenario!!.onActivity {it.open(id,play=true)}
        waitFor("Speech never started",45){player.state.value.pos>0 && player.state.value.playing}
        val notice=app.getSystemService(android.app.NotificationManager::class.java)
        fun notification()=notice.activeNotifications.firstOrNull {it.id==7}?.notification
        waitFor("Missing media controls"){notification()?.actions?.size==4}
        val token=notification()!!.extras.getParcelable<android.media.session.MediaSession.Token>(android.app.Notification.EXTRA_MEDIA_SESSION)
        val controls=android.media.session.MediaController(app,requireNotNull(token)).transportControls
        fun advance(){
            val before=player.state.value.pos
            waitFor("Speech stalled at $before",30){player.state.value.pos>before && player.state.value.playing}
            assertNull(player.state.value.error)
        }
        scenario!!.onActivity {it.nav(Page.Library)}
        advance()
        device.pressHome()
        device.executeShellCommand("am start -W -a android.settings.SETTINGS")
        assertTrue(device.wait(Until.hasObject(By.pkg("com.android.settings")),10000))
        advance()
        val power=app.getSystemService(PowerManager::class.java)
        val seconds=InstrumentationRegistry.getArguments().getString("screenOffSeconds")?.toInt() ?: 24
        try {
            device.sleep()
            waitFor("Display remained on"){!power.isInteractive}
            val keyguard=app.getSystemService(android.app.KeyguardManager::class.java)
            if(InstrumentationRegistry.getArguments().getString("requireKeyguard")=="true")
                waitFor("Keyguard did not lock",12){keyguard.isKeyguardLocked}
            val start=SystemClock.elapsedRealtime()
            var last=player.state.value.pos
            var sample=0
            do {
                SystemClock.sleep(12000)
                val current=player.state.value
                assertFalse("Display woke during narration",power.isInteractive)
                assertTrue("Background narration stalled at $last: "+current.error,current.playing && current.pos>last)
                assertTrue(player.service?.isForegroundPlayback()==true)
                assertTrue(player.service?.holdsPlaybackLock()==true)
                if(sample++%5==0) {
                    val locked=app.getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked
                    println("Display off elapsedMs=${SystemClock.elapsedRealtime()-start} pos=${current.pos} locked=$locked pssKiB=${Debug.getPss()} cpuMs=${android.os.Process.getElapsedCpuTime()}")
                }
                last=current.pos
            } while(SystemClock.elapsedRealtime()-start<seconds*1000L)
            controls.pause()
            waitFor("Media pause failed"){!player.state.value.playing && player.service?.holdsPlaybackLock()==false}
            val paused=player.state.value.pos
            SystemClock.sleep(1500)
            assertEquals(paused,player.state.value.pos)
            controls.play()
            advance()
            notification()!!.actions.last().actionIntent.send()
            waitFor("Stop left active playback"){!player.state.value.playing && player.service==null && notification()==null}
            runBlocking {app.progressWriter.flush();assertEquals(player.state.value.pos,app.dao.book(id)!!.pos)}
        } finally {
            device.wakeUp()
            device.executeShellCommand("wm dismiss-keyguard")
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
