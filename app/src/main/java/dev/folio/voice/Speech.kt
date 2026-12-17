package dev.folio.voice

import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.Locale

data class Catalog(val engines:Map<String,String> = emptyMap(), val engine:String="",
                   val languages:List<String> = emptyList(), val voices:List<Voice> = emptyList(),
                   val loading:Boolean=true, val error:String?=null,val warning:String?=null,val defaultVoice:String=""){
    val localLanguages=voices.asSequence().filter {it.local()}.map {speechTag(it.locale.toLanguageTag())}.distinct().toList()
    val canonicalLanguages=languages.map(::speechTag).distinct()
    val preferredLanguage=voices.firstOrNull {it.local() && it.name==defaultVoice}?.let {speechTag(it.locale.toLanguageTag())}
}
val speechAudio:AudioAttributes by lazy { AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build() }
fun Voice.local() = !isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in features.orEmpty()
// Some engines and older preferences identify English (US) as "usa" or "eng-USA".
fun speechTag(raw: String): String {
    val parts = raw.trim().replace('_', '-').split('-')
    val language = when (parts.first().lowercase(Locale.ROOT)) {
        "usa" -> return "en-US"
        "eng" -> "en"
        "zho", "chi" -> "zh"
        else -> parts.first()
    }
    val subtags = parts.drop(1).map { when (it.uppercase(Locale.ROOT)) {
        "USA" -> "US"
        "CHN" -> "CN"
        "GBR" -> "GB"
        else -> it
    } }
    return Locale.forLanguageTag((listOf(language) + subtags).joinToString("-")).toLanguageTag()
}

fun languageFor(doc:String,options:Options,available:List<String>):String {
    val system = Locale.getDefault().toLanguageTag()
    val tag = speechTag(options["language"]?.takeIf { it.isNotBlank() } ?: doc.ifBlank {system})
    val language = Locale.forLanguageTag(tag).language
    return available.firstOrNull { it.equals(tag,true) }
        ?: available.firstOrNull { language == Locale.getDefault().language && it.equals(system,true) }
        ?: available.firstOrNull { Locale.forLanguageTag(it).language == language }
        ?: tag
}

fun speechLanguage(doc:String,p:Options,catalog:Catalog):String {
    val tags=catalog.localLanguages
    if (!p["language"].isNullOrBlank()) return languageFor(doc,p,catalog.canonicalLanguages)
    val requested = languageFor(doc,p,tags)
    if (requested in tags || tags.isEmpty()) return requested
    return catalog.preferredLanguage
        ?: languageFor("",emptyMap(),tags).takeIf {it in tags} ?: tags.first()
}
class Speech(private val app:Folio){
    val catalog=MutableStateFlow(Catalog())
    private val sessionId=runCatching { app.getSystemService(android.media.AudioManager::class.java).generateAudioSessionId() }.getOrDefault(0)
    private val equalizer=lazy {
        runCatching {
            require(sessionId>0)
            val effect=android.media.audiofx.Equalizer(0,sessionId)
            try {
                check(effect.hasControl() && effect.numberOfBands>0)
                effect
            } catch(e:Exception) {effect.release(); throw e}
        }.getOrNull()
    }
    val effect get()=equalizer.value
    // All potentially blocking engine commands share one serial background lane.
    // State and pending utterance IDs are still owned by the main dispatcher.
    private val commands=Dispatchers.IO.limitedParallelism(1)
    private var engine:TextToSpeech?=null
    private data class Configuration(val generation:Int,val language:String,val voice:String?,val rate:Int,val pitch:Int)
    private var configured:Configuration?=null
    private var generation=0
    private var serial=0L
    private val pending = mutableMapOf<String, CompletableDeferred<Unit>>()
    private var initialization:Job?=null
    private fun result(id:String?,success:Boolean){
        app.scope.launch(Dispatchers.Main) {
            val reply = pending.remove(id) ?: return@launch
            if (success) reply.complete(Unit)
            else reply.completeExceptionally(IllegalStateException("Voice failed. Check downloaded voice data."))
        }
    }
    fun init(pkg:String){
        shutdown()
        val token=generation
        catalog.value=Catalog(engines=catalog.value.engines)
        initialization=app.scope.launch {
            delay(18000)
            if(generation==token && catalog.value.loading){
                catalog.value=catalog.value.copy(loading=false,error="Speech engine did not respond. Reload voices or choose another installed engine.")
            }
        }
        engine=TextToSpeech(app,{ status ->
            app.scope.launch(Dispatchers.Main) {
                if(generation!=token) return@launch
                val t=engine ?: return@launch
                var found=catalog.value.engines
                try {
                    val loaded=withContext(commands){
                        found=t.engines.associate {it.name to it.label.toString()}
                        check(status==TextToSpeech.SUCCESS && (pkg.isBlank() || pkg in found)) {"Engine unavailable. Choose another engine."}
                        t.setAudioAttributes(speechAudio)
                        t.setOnUtteranceProgressListener(object:UtteranceProgressListener(){
                            override fun onStart(id:String?) {}
                            override fun onDone(id:String?)=result(id,true)
                            @Deprecated("Android callback")
                            override fun onError(id:String?)=result(id,false)
                            override fun onStop(id:String?,interrupted:Boolean)=result(id,false)
                        })
                        val current=t.voice ?: t.defaultVoice
                        val voices=(t.voices.orEmpty()+listOfNotNull(current)).distinctBy {it.name}.sortedBy {it.name}
                        Catalog(found,pkg.ifBlank {t.defaultEngine.orEmpty()},
                            voices.map {speechTag(it.locale.toLanguageTag())}.distinct().sorted(),voices,false,defaultVoice=current?.name.orEmpty())
                    }
                    if(token!=generation) return@launch
                    catalog.value=loaded
                } catch(e:CancellationException){throw e}
                catch(e:Exception){
                    if(generation==token) catalog.value=Catalog(engines=found,loading=false,error=e.message)
                }
                if(generation==token) initialization?.cancel()
            }
        },pkg.ifBlank { null })
    }
    suspend fun configure(tag:String,p:Options) {
        if(engine==null) init(p["engine"].orEmpty())
        val data=withTimeoutOrNull(18000){catalog.first { !it.loading }} ?: error("Engine timed out. Try reloading voices.")
        data.error?.let { error(it) }
        val t=engine ?: error("Reload voices")
        val lang=speechLanguage(tag,p,data)
        val name=p["voice.${data.engine}.$lang"].orEmpty()
        val candidates=data.voices.filter {speechTag(it.locale.toLanguageTag())==lang && it.local()}
        val chosen=candidates.firstOrNull {it.name==name} ?: candidates.firstOrNull {it.name==data.defaultVoice} ?: candidates.firstOrNull()
        val settings=Configuration(generation,lang,chosen?.name,p.num("speed.$lang",100),p.num("pitch.$lang",100))
        if(configured!=settings){
            // Invalidate before sending commands: a cancelled partial configuration is retried.
            configured=null
            withContext(commands){
                if(chosen!=null){
                    check(t.voice?.name==chosen.name || t.setVoice(chosen)==TextToSpeech.SUCCESS) {
                        "Unable to load ${chosen.name}. Choose another offline voice in Narration."
                    }
                } else {
                    check(data.voices.isEmpty()) {"No installed offline voice for $lang. Choose a language or another engine in Narration."}
                    val locale=Locale.forLanguageTag(lang)
                    @Suppress("DEPRECATION")
                    val features=t.getFeatures(locale).orEmpty()
                    check(TextToSpeech.Engine.KEY_FEATURE_EMBEDDED_SYNTHESIS in features && t.setLanguage(locale)>=TextToSpeech.LANG_AVAILABLE){
                        "The engine reports no installed offline voice for $lang. Choose another speech engine in Narration or install its voice data."
                    }
                }
                check(t.setSpeechRate(settings.rate/100f)==0 && t.setPitch(settings.pitch/100f)==0) {"Engine rejected speed or pitch"}
            }
            currentCoroutineContext().ensureActive()
            check(settings.generation==generation) {"Speech engine changed. Please try again."}
            configured=settings
        }
        val warning=if(name.isNotBlank() && chosen!=null && chosen.name!=name) "Saved voice is unavailable. Using ${chosen.name}." else null
        if(catalog.value.warning!=warning) catalog.value=catalog.value.copy(warning=warning)
    }

    val maxInputLength get() = TextToSpeech.getMaxSpeechInputLength().coerceAtMost(3500)

    class Utterance(private val completion: Deferred<Unit>, private val length: Int) {
        suspend fun await() {
            check(withTimeoutOrNull(45000L + length * 550L) { completion.await() } != null) {
                "Speech engine stopped responding"
            }
        }
    }

    suspend fun enqueue(text:String):Utterance {
        val t=engine ?: error("Reload voices")
        val id=(++serial).toString()
        val reply=CompletableDeferred<Unit>()
        pending[id]=reply
        val params=Bundle().apply {if(sessionId>0) putInt(TextToSpeech.Engine.KEY_PARAM_SESSION_ID,sessionId)}
        // Keep the pending ID until stop drains it if cancellation happens during the
        // engine call. The serial stop command then follows any in-flight speak.
        val accepted=withContext(commands){
            if(!reply.isActive) throw CancellationException("Speech was stopped")
            t.speak(text,TextToSpeech.QUEUE_ADD,params,id)
        }
        check(accepted==TextToSpeech.SUCCESS) {"Speech request failed"}
        currentCoroutineContext().ensureActive()
        return Utterance(reply,text.length)
    }

    suspend fun speak(text:String,pause:Int) {
        for (chunk in chunks(text, maxInputLength, pause)) {
            currentCoroutineContext().ensureActive()
            enqueue(chunk.text).await()
            if(chunk.pause > 0) delay(chunk.pause.toLong())
        }
    }

    fun stop() {
        if(pending.isEmpty()) return
        pending.values.forEach {it.cancel()}
        pending.clear()
        val t=engine ?: return
        app.scope.launch(commands){runCatching {t.stop()}}
    }
    fun release(){
        shutdown()
        if(equalizer.isInitialized()) app.scope.launch(commands){runCatching {effect?.release()}}
    }
    fun shutdown(){
        generation++
        initialization?.cancel()
        configured=null
        pending.values.forEach {it.cancel()}
        pending.clear()
        val old=engine
        engine=null
        if(old!=null) app.scope.launch(commands){runCatching {old.stop()};runCatching {old.shutdown()}}
    }
}
