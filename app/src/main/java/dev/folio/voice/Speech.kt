package dev.folio.voice

import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.Locale

data class Catalog(val engines:Map<String,String> = emptyMap(), val engine:String="",
                   val languages:List<String> = emptyList(), val voices:List<Voice> = emptyList(),
                   val loading:Boolean=true, val error:String?=null,val warning:String?=null,val defaultVoice:String="")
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
    val local = catalog.voices.filter {it.local()}
    val tags = local.map {speechTag(it.locale.toLanguageTag())}.distinct()
    if (!p["language"].isNullOrBlank()) return languageFor(doc,p,catalog.languages.map(::speechTag))
    val requested = languageFor(doc,p,tags)
    if (requested in tags || tags.isEmpty()) return requested
    val preferred = local.find {it.name == catalog.defaultVoice}
    return preferred?.let {speechTag(it.locale.toLanguageTag())}
        ?: languageFor("",emptyMap(),tags).takeIf {it in tags} ?: tags.first()
}
class Speech(private val app:Folio){
    val catalog=MutableStateFlow(Catalog())
    private val sessionId=runCatching { app.getSystemService(android.media.AudioManager::class.java).generateAudioSessionId() }.getOrDefault(0)
    val effect=runCatching {
        require(sessionId>0)
        android.media.audiofx.Equalizer(0,sessionId).also { check(it.hasControl() && it.numberOfBands>0) }
    }.getOrNull()
    private var engine:TextToSpeech?=null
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
                    found=t.engines.associate { it.name to it.label.toString() }
                    check(status==TextToSpeech.SUCCESS && (pkg.isBlank() || pkg in found)) { "Engine unavailable. Choose another engine." }
                    t.setAudioAttributes(speechAudio)
                    t.setOnUtteranceProgressListener(object:UtteranceProgressListener(){
                        override fun onStart(id:String?) {}
                        override fun onDone(id:String?)=result(id,true)
                        @Deprecated("Android callback")
                        override fun onError(id:String?)=result(id,false)
                        override fun onStop(id:String?,interrupted:Boolean)=result(id,false)
                    })
                    val (voices, preferred) = withContext(Dispatchers.IO) {
                        val current = t.voice ?: t.defaultVoice
                        val listed = t.voices.orEmpty() + listOfNotNull(current)
                        listed.distinctBy {it.name}.sortedBy {it.name} to current
                    }
                    if(token!=generation) return@launch
                    catalog.value=Catalog(found,pkg.ifBlank { t.defaultEngine.orEmpty() },
                        voices.map { speechTag(it.locale.toLanguageTag()) }.distinct().sorted(),voices,false,defaultVoice=preferred?.name.orEmpty())
                } catch(e:Exception){
                    if(generation==token) catalog.value=Catalog(engines=found,loading=false,error=e.message)
                }
                initialization?.cancel()
            }
        },pkg.ifBlank { null })
    }
    suspend fun configure(tag:String,p:Options) {
        val data=withTimeoutOrNull(18000){catalog.first { !it.loading }} ?: error("Engine timed out. Try reloading voices.")
        data.error?.let { error(it) }
        val t=engine ?: error("Reload voices")
        val lang=speechLanguage(tag,p,data)
        val name=p["voice.${data.engine}.$lang"].orEmpty()
        val candidates=data.voices.filter { speechTag(it.locale.toLanguageTag())==lang && it.local() }
        val chosen=candidates.firstOrNull {it.name==name} ?: candidates.firstOrNull {it.name==data.defaultVoice} ?: candidates.firstOrNull()
        if (chosen != null) {
            // A vendor voice can work by name even when the engine rejects a locale probe.
            check(t.voice?.name == chosen.name || t.setVoice(chosen) == TextToSpeech.SUCCESS) {
                "Unable to load ${chosen.name}. Choose another offline voice in Narration."
            }
        } else {
            check(data.voices.isEmpty()) { "No installed offline voice for $lang. Choose a language or another engine in Narration." }
            val locale = Locale.forLanguageTag(lang)
            @Suppress("DEPRECATION")
            val features = t.getFeatures(locale).orEmpty()
            check(TextToSpeech.Engine.KEY_FEATURE_EMBEDDED_SYNTHESIS in features && t.setLanguage(locale) >= TextToSpeech.LANG_AVAILABLE) {
                "The engine reports no installed offline voice for $lang. Choose another speech engine in Narration or install its voice data."
            }
        }
        catalog.value=data.copy(warning=if(name.isNotBlank() && chosen!=null && chosen.name!=name) "Saved voice is unavailable. Using ${chosen.name}." else null)
        check(t.setSpeechRate(p.num("speed.$lang",100)/100f)==0 && t.setPitch(p.num("pitch.$lang",100)/100f)==0) { "Engine rejected speed or pitch" }
    }
    val maxInputLength get() = TextToSpeech.getMaxSpeechInputLength().coerceAtMost(3500)

    class Utterance(private val completion: Deferred<Unit>, private val length: Int) {
        suspend fun await() {
            check(withTimeoutOrNull(45000L + length * 550L) { completion.await() } != null) {
                "Speech engine stopped responding"
            }
        }
    }

    fun enqueue(text: String): Utterance {
        val id = (++serial).toString()
        val reply = CompletableDeferred<Unit>()
        pending[id] = reply
        val params = Bundle().apply { if(sessionId > 0) putInt(TextToSpeech.Engine.KEY_PARAM_SESSION_ID, sessionId) }
        check(engine?.speak(text, TextToSpeech.QUEUE_ADD, params, id) == TextToSpeech.SUCCESS) { "Speech request failed" }
        return Utterance(reply, text.length)
    }

    suspend fun speak(text:String,pause:Int) {
        for (chunk in chunks(text, maxInputLength, pause)) {
            currentCoroutineContext().ensureActive()
            enqueue(chunk.text).await()
            if(chunk.pause > 0) delay(chunk.pause.toLong())
        }
    }

    fun stop() {
        if (pending.isEmpty()) return
        pending.values.forEach { it.cancel() }
        pending.clear()
        engine?.stop()
    }
    fun release(){ shutdown(); runCatching { effect?.release() } }
    fun shutdown(){ generation++; initialization?.cancel(); stop(); engine?.shutdown(); engine=null }
}
