package dev.folio.voice

import android.os.Looper
import android.speech.tts.*
import androidx.datastore.preferences.core.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import org.robolectric.shadows.ShadowTextToSpeech
import java.time.Duration
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@Implements(TextToSpeech::class)
class EngineDouble:ShadowTextToSpeech(){
    var rate=0f
    var tone=0f
    @Volatile var speakGate:CountDownLatch?=null
    @Volatile var stopGate:CountDownLatch?=null
    val speakEntered=CountDownLatch(1)
    val stopEntered=CountDownLatch(1)
    @Volatile var speakOnMain=false
    @Volatile var stopOnMain=false

    @Implementation override fun speak(text:CharSequence,queueMode:Int,params:android.os.Bundle?,utteranceId:String?):Int {
        speakOnMain=Thread.currentThread()==Looper.getMainLooper().thread
        speakEntered.countDown()
        speakGate?.await(5,TimeUnit.SECONDS)
        return super.speak(text,queueMode,params,utteranceId)
    }
    @Implementation override fun stop():Int {
        stopOnMain=Thread.currentThread()==Looper.getMainLooper().thread
        stopEntered.countDown()
        stopGate?.await(5,TimeUnit.SECONDS)
        return super.stop()
    }
    @Implementation fun setSpeechRate(value:Float):Int {rate=value;return 0}
    @Implementation fun setPitch(value:Float):Int {tone=value;return 0}
    @Implementation fun getEngines():List<TextToSpeech.EngineInfo> = emptyList()
    @Implementation fun getDefaultEngine():String = "local"
    @Implementation fun setAudioAttributes(attr:android.media.AudioAttributes):Int = 0
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Folio::class,shadows=[EngineDouble::class])
class PlaybackTest {
    private val main get()=Shadows.shadowOf(Looper.getMainLooper())
    private fun until(done:()->Boolean){
        for(i in 1..300){
            main.idleFor(Duration.ofMillis(10))
            if(done()) return
            Thread.sleep(10)
        }
        fail("Timed out")
    }
    @Test fun aCallAndFocusLossMustBothClearBeforeResuming(){
        for(callFirst in listOf(true,false)){
            val gate=InterruptionGate()
            gate.mode(true)
            gate.focus(false)
            gate.interrupted()
            if(callFirst)gate.mode(false) else gate.focus(true)
            assertFalse(gate.takeResume())
            if(callFirst)gate.focus(true) else gate.mode(false)
            assertTrue(gate.takeResume())
            assertFalse(gate.takeResume())
            gate.mode(true)
            gate.interrupted()
            gate.reset()
            gate.mode(false)
            assertFalse(gate.takeResume())
        }
        assertTrue(callMode(android.media.AudioManager.MODE_RINGTONE))
        assertTrue(callMode(android.media.AudioManager.MODE_IN_CALL))
        assertTrue(callMode(android.media.AudioManager.MODE_IN_COMMUNICATION))
        assertFalse(callMode(android.media.AudioManager.MODE_NORMAL))
    }
    @Test fun speechAndPageSoundsAreNotVideos(){
        fun media(type:Int)=android.media.AudioAttributes.Builder()
            .setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(type).build()
        val movie=media(android.media.AudioAttributes.CONTENT_TYPE_MOVIE)
        val music=media(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
        val effect=android.media.AudioAttributes.Builder()
            .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        assertTrue(competingMedia(listOf(movie)))
        assertTrue(competingMedia(listOf(speechAudio,music)))
        assertFalse(competingMedia(listOf(speechAudio,effect)))
        assertFalse(competingMedia(listOf(speechAudio)))
        assertFalse(competingMedia(listOf(music)))
    }
    @Test fun speechAndLearnMode(){
        val app=RuntimeEnvironment.getApplication() as Folio
        val id=runBlocking(Dispatchers.IO){
            app.settings.edit {p ->
                mapOf("language" to "en-US","learn" to "true","wait" to "30","repeatGap" to "0","reps" to "2",
                    "speed.en-US" to "130","pitch.en-US" to "90","voice.local.en-US" to "B").forEach { (key,v)->p[stringPreferencesKey(key)]=v }
            }
            app.dao.save(Rule(pattern="Mina",replacement="Meena"))
            app.importer.add(shared="Hello Mina. Welcome home.",name="Speech.txt")
        }
        ShadowTextToSpeech.addLanguageAvailability(Locale.US)
        listOf("A","B","C").forEach {
            ShadowTextToSpeech.addVoice(Voice(it,Locale.US,Voice.QUALITY_NORMAL,Voice.LATENCY_NORMAL,it=="C",emptySet()))
        }
        val n=app.player
        n.open(id)
        until {ShadowTextToSpeech.getLastTextToSpeechInstance()!=null && n.state.value.book!=null && n.rules.value.isNotEmpty()}
        val t=ShadowTextToSpeech.getLastTextToSpeechInstance()
        val engine=Shadows.shadowOf(t) as EngineDouble
        engine.onInitListener.onInit(0)
        until {!n.speech.catalog.value.loading}
        assertEquals("local",n.speech.catalog.value.engine)
        assertEquals(2,n.speech.catalog.value.voices.count {it.local()})
        n.play();n.begin()
        until {n.state.value.waiting || n.state.value.error!=null}
        assertNull(n.state.value.error)
        assertEquals("B",engine.currentVoice.name)
        assertEquals(1.3f,engine.rate,0.01f)
        assertEquals(0.9f,engine.tone,0.01f)
        assertEquals(listOf("Hello Meena.","Hello Meena."),engine.spokenTextList)
        assertEquals("Hello Mina.",n.state.value.lines.first())
        n.proceed()
        until {n.state.value.pos==1 && n.state.value.waiting}
        assertEquals("Welcome home.",engine.lastSpokenText)
        n.pause()
        n.sleep(1)
        main.idleFor(Duration.ofSeconds(21))
        assertTrue(n.timer.value in 38L..40L)
        n.play()
        main.idleFor(Duration.ofSeconds(42))
        assertEquals(0L,n.timer.value)
        assertFalse(n.state.value.playing)
        n.speech.catalog.value=n.speech.catalog.value.copy(voices=n.speech.catalog.value.voices.filter {it.name!="B"})
        runBlocking {n.speech.configure("en-US",mapOf("voice.local.en-US" to "B"))}
        assertEquals("A",engine.currentVoice.name)
        assertTrue(n.speech.catalog.value.warning.orEmpty().contains("unavailable"))
        n.speech.release()
        until {engine.isShutdown}
    }
    @Test fun aSlowSpeechEngineDoesNotBlockPauseOrNavigation(){
        val app=RuntimeEnvironment.getApplication() as Folio
        val id=runBlocking(Dispatchers.IO){
            app.settings.edit {it[stringPreferencesKey("language")]="en-US"}
            app.importer.add(shared="First sentence. Second sentence. Third sentence.",name="Slow speech.txt")
        }
        ShadowTextToSpeech.addVoice(Voice("Local",Locale.US,Voice.QUALITY_NORMAL,Voice.LATENCY_NORMAL,false,emptySet()))
        val n=app.player
        n.open(id)
        until {n.state.value.book?.id==id && ShadowTextToSpeech.getLastTextToSpeechInstance()!=null}
        val engine=Shadows.shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()) as EngineDouble
        engine.onInitListener.onInit(0)
        until {!n.speech.catalog.value.loading}
        val slowSpeak=CountDownLatch(1)
        val slowStop=CountDownLatch(1)
        engine.speakGate=slowSpeak
        engine.stopGate=slowStop
        try {
            n.play();n.begin()
            until {engine.speakEntered.count==0L}
            assertFalse("Speech request blocked Android's UI dispatcher",engine.speakOnMain)
            assertEquals(1L,slowSpeak.count)
            val started=System.nanoTime()
            n.pause()
            val elapsed=(System.nanoTime()-started)/1_000_000
            assertFalse(n.state.value.playing)
            assertTrue("Pause took ${elapsed}ms while synthesis was blocked",elapsed<500)
            println("Pause request returned in ${elapsed} ms with speech engine deliberately blocked")
            n.seek(2)
            until {n.state.value.pos==2}
            slowSpeak.countDown()
            until {engine.stopEntered.count==0L}
            assertFalse("Stop ran on Android's UI dispatcher",engine.stopOnMain)
            assertEquals(1L,slowStop.count)
            n.seek(1)
            until {n.state.value.pos==1}
            assertFalse(n.state.value.playing)
        } finally {
            slowSpeak.countDown();slowStop.countDown()
            n.speech.release()
            until {engine.isShutdown}
        }
    }
    @Test fun reopeningTheActiveBookKeepsPlayingAndIdleShutdownIsReversible(){
        val app=RuntimeEnvironment.getApplication() as Folio
        val id=runBlocking(Dispatchers.IO){
            app.settings.edit {it[stringPreferencesKey("language")]="en-US"}
            app.importer.add(shared="The first line. The second line.",name="Background.txt")
        }
        ShadowTextToSpeech.addVoice(Voice("Local",Locale.US,Voice.QUALITY_NORMAL,Voice.LATENCY_NORMAL,false,emptySet()))
        val n=app.player
        n.open(id)
        until {n.state.value.book?.id==id && ShadowTextToSpeech.getLastTextToSpeechInstance()!=null}
        val first=ShadowTextToSpeech.getLastTextToSpeechInstance()
        val original=Shadows.shadowOf(first) as EngineDouble
        original.onInitListener.onInit(0)
        until {!n.speech.catalog.value.loading}
        n.play()
        n.open(id)
        n.releaseIdleResources()
        assertTrue(n.state.value.playing)
        assertFalse(original.isShutdown)
        n.pause()
        n.releaseIdleResources()
        until {original.isShutdown}
        n.play();n.begin()
        until {ShadowTextToSpeech.getLastTextToSpeechInstance()!==first}
        val restarted=Shadows.shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()) as EngineDouble
        restarted.onInitListener.onInit(0)
        until {n.state.value.done || n.state.value.error!=null}
        assertNull(n.state.value.error)
        assertFalse(n.state.value.playing)
        assertEquals(2,n.state.value.totalRead)
        n.speech.release()
        until {restarted.isShutdown}
    }
    @Test fun automaticLanguageChoosesDownloadedDialect(){
        val online=Voice("online-au",Locale.forLanguageTag("en-AU"),Voice.QUALITY_NORMAL,Voice.LATENCY_NORMAL,true,emptySet())
        val local=Voice("offline-us",Locale.US,Voice.QUALITY_NORMAL,Voice.LATENCY_NORMAL,false,emptySet())
        val c=Catalog(languages=listOf("en-AU","en-US"),voices=listOf(online,local),loading=false)
        assertEquals("en-US",speechLanguage("en",emptyMap(),c))
        assertEquals("en-AU",speechLanguage("en",mapOf("language" to "en-AU"),c))
    }
    @Test fun vendorVoiceAndSavedUsaLanguageWorkWithoutLocaleProbe(){
        val app=RuntimeEnvironment.getApplication() as Folio
        val n=app.player
        val vendor=Voice("English female",Locale.forLanguageTag("usa"),Voice.QUALITY_NORMAL,Voice.LATENCY_NORMAL,false,emptySet())
        ShadowTextToSpeech.addVoice(vendor)
        until {ShadowTextToSpeech.getLastTextToSpeechInstance()!=null}
        val t=ShadowTextToSpeech.getLastTextToSpeechInstance()
        val engine=Shadows.shadowOf(t) as EngineDouble
        engine.onInitListener.onInit(0)
        until {!n.speech.catalog.value.loading}
        assertEquals("en-US",speechLanguage("en",emptyMap(),n.speech.catalog.value))
        assertEquals("en-US",speechTag("eng_USA"))
        runBlocking {n.speech.configure("en",mapOf("language" to "usa"))}
        assertEquals(vendor.name, engine.currentVoice.name)
    }
    @Test fun unresponsiveEngineReportsAnActionableError(){
        val app=RuntimeEnvironment.getApplication() as Folio
        val n=app.player
        until {ShadowTextToSpeech.getLastTextToSpeechInstance()!=null}
        main.idleFor(Duration.ofSeconds(20))
        assertFalse(n.speech.catalog.value.loading)
        assertTrue(n.speech.catalog.value.error.orEmpty().contains("Reload"))
        n.speech.release()
    }
}
