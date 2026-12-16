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
fun languageFor(doc:String,options:Options,available:List<String>):String {
    val tag=options["language"]?.takeIf { it.isNotBlank() } ?: doc.ifBlank { Locale.getDefault().toLanguageTag() }
    val system=Locale.getDefault()
    return available.find { it.equals(tag,true) } ?: available.find {
        Locale.forLanguageTag(tag).language==system.language && it.equals(system.toLanguageTag(),true)
    } ?: available.find {
        Locale.forLanguageTag(it).language==Locale.forLanguageTag(tag).language
    } ?: tag
}
fun speechLanguage(doc:String,p:Options,catalog:Catalog):String {
    val available=if(p["language"].isNullOrBlank()) catalog.voices.filter {it.local()}.map {it.locale.toLanguageTag()}.distinct().ifEmpty {catalog.languages} else catalog.languages
    return languageFor(doc,p,available)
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
    private var pending:CompletableDeferred<Unit>?=null
    private var initialization:Job?=null
    private fun result(id:String?,success:Boolean){
        app.scope.launch(Dispatchers.Main) {
            if(id==serial.toString()) {
                if(success) pending?.complete(Unit)
                else pending?.completeExceptionally(IllegalStateException("Voice failed. Check downloaded voice data."))
            }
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
                    val voices=withContext(Dispatchers.IO){ t.voices.orEmpty().sortedBy { it.name } }
                    if(token!=generation) return@launch
                    catalog.value=Catalog(found,pkg.ifBlank { t.defaultEngine.orEmpty() },
                        voices.map { it.locale.toLanguageTag() }.distinct().sorted(),voices,false,defaultVoice=t.voice?.name.orEmpty())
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
        check(t.isLanguageAvailable(Locale.forLanguageTag(lang))>=TextToSpeech.LANG_AVAILABLE) { "Install speech data for $lang or select another language." }
        val name=p["voice.${data.engine}.$lang"].orEmpty()
        val candidates=data.voices.filter { it.locale.toLanguageTag()==lang && it.local() }
        val voice=candidates.firstOrNull {it.name==name} ?: candidates.firstOrNull {it.name==data.defaultVoice} ?: candidates.firstOrNull()
            ?: error("No downloaded offline voice for $lang. Install voice data in Android speech settings, then reload voices.")
        catalog.value=data.copy(warning=if(name.isNotBlank() && voice.name!=name) "Saved voice is unavailable. Using ${voice.name}." else null)
        check(t.setVoice(voice)==TextToSpeech.SUCCESS) { "Unable to load ${voice.name}" }
        check(t.setSpeechRate(p.num("speed.$lang",100)/100f)==0 && t.setPitch(p.num("pitch.$lang",100)/100f)==0) { "Engine rejected speed or pitch" }
    }
    suspend fun speak(text:String,pause:Int) {
        for(chunk in chunks(text,TextToSpeech.getMaxSpeechInputLength().coerceAtMost(3500),pause)){
            currentCoroutineContext().ensureActive()
            val reply=CompletableDeferred<Unit>()
            pending=reply
            val id=(++serial).toString()
            check(engine?.speak(chunk.text,TextToSpeech.QUEUE_FLUSH,Bundle().apply { if(sessionId>0) putInt(TextToSpeech.Engine.KEY_PARAM_SESSION_ID,sessionId) },id)==0) { "Speech request failed" }
            check(withTimeoutOrNull(45000L+chunk.text.length*550L){reply.await()}!=null) { "Speech engine stopped responding" }
            if(chunk.pause>0) delay(chunk.pause.toLong())
        }
    }
    fun stop(){ serial++; pending?.cancel(); pending=null; engine?.stop() }
    fun release(){ shutdown(); runCatching { effect?.release() } }
    fun shutdown(){ generation++; initialization?.cancel(); stop(); engine?.shutdown(); engine=null }
}
