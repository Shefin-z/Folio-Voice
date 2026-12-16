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

@Implements(TextToSpeech::class)
class EngineDouble:ShadowTextToSpeech(){
    var rate=0f
    var tone=0f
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
        assertTrue(engine.isShutdown)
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
