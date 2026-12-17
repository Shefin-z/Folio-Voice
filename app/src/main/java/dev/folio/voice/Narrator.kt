package dev.folio.voice

import android.content.Intent
import android.os.SystemClock
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class Reading(val book:Book?=null,val chapters:List<Chapter> = emptyList(),val lines:List<String> = emptyList(),
                   val pos:Int=0,val playing:Boolean=false,val waiting:Boolean=false,val done:Boolean=false,
                   val error:String?=null,val turn:Int=0,val loading:Boolean=false,
                   val activeRead:Int=0,val totalRead:Int=0){
    val chapter get()=chapters.at(pos)
    val index get()=pos-(chapter?.start ?: 0)
    fun readCount(c:Chapter):Int = if(c.start==chapter?.start) maxOf(c.readCount,activeRead) else c.readCount
    val progress get()=(totalRead.toFloat()/(book?.count ?: 1)).coerceIn(0f,1f)
    fun seconds(speed:Int,all:Boolean):Int {
        val active = chapter ?: return 0
        val left = if (all) chapters.sumOf {
            if (it.excluded) 0 else (it.start + it.size - maxOf(it.start, pos)).coerceAtLeast(0)
        } else if (active.excluded) 0 else active.start + active.size - pos
        val chars=lines.sumOf { it.length }.toFloat()/lines.size.coerceAtLeast(1)
        return if(done) 0 else (left*chars*100/16/speed.coerceAtLeast(1)).toInt()
    }
}
internal data class ReaderChrome(
    val book:Book?,val chapter:Chapter?,val playing:Boolean,val error:String?
)
internal data class TextFrame(
    val book:Book?,val chapters:List<Chapter>,val lines:List<String>,
    val pos:Int,val waiting:Boolean,val loading:Boolean
){
    val chapter get()=chapters.at(pos)
    val index get()=pos-(chapter?.start ?: 0)
}
private fun Reading.chrome()=ReaderChrome(book,chapter,playing,error)
private fun Reading.textFrame()=TextFrame(book,chapters,lines,pos,waiting,loading)

class Narrator(val app:Folio) {
    val speech=Speech(app)
    val state=MutableStateFlow(Reading())
    internal val chromeState by lazy {
        state.map {it.chrome()}.stateIn(app.scope,SharingStarted.Eagerly,state.value.chrome())
    }
    internal val textState by lazy {
        state.map {it.textFrame()}.stateIn(app.scope,SharingStarted.Eagerly,state.value.textFrame())
    }
    val playingState by lazy {
        state.map {it.playing}.stateIn(app.scope,SharingStarted.Eagerly,state.value.playing)
    }
    private var r:Reading
        get()=state.value
        set(value){state.value=value}
    val timer=MutableStateFlow(0L)
    val rules=app.dao.rules().stateIn(app.scope,SharingStarted.Eagerly,emptyList())
    private var job:Job?=null
    private var opening:Job?=null
    private var countdown:Job?=null
    var service:Playback?=null
    private var gate:CompletableDeferred<Unit>?=null
    private data class ChapterKey(val book:String,val start:Int)
    private data class PreparedChapter(val key:ChapterKey,val task:Deferred<List<String>?>)
    private val chapterCache=LinkedHashMap<ChapterKey,List<String>>(4,.75f,true)
    private var prepared:PreparedChapter?=null

    private fun keepChapter(key:ChapterKey,lines:List<String>){
        if(lines.size>5000 || lines.sumOf {it.length.toLong()}>1_000_000L)return
        chapterCache[key]=lines
        while(chapterCache.size>3) chapterCache.remove(chapterCache.keys.first())
    }
    private suspend fun chapterLines(id:String,c:Chapter):List<String>{
        val key=ChapterKey(id,c.start)
        chapterCache[key]?.let {return it}
        val next=prepared?.takeIf {it.key==key}
        if(next!=null)prepared=null
        val lines=next?.task?.await() ?: withContext(Dispatchers.IO){app.directory(id).linesAt(c)}
        currentCoroutineContext().ensureActive()
        keepChapter(key,lines)
        return lines
    }
    private fun prepareNext(){
        val book=r.book ?: return
        val current=r.chapter ?: return
        val index=r.chapters.binarySearchBy(current.start){it.start}
        val next=r.chapters.subList(index+1,r.chapters.size).firstOrNull {!it.excluded} ?: return
        val key=ChapterKey(book.id,next.start)
        if(chapterCache.containsKey(key) || prepared?.key==key)return
        prepared?.task?.cancel()
        prepared=PreparedChapter(key,app.scope.async(Dispatchers.IO){
            // Bound extra memory for unusually large imported chapters.
            if(next.size>5000 || app.directory(book.id).resolve("${next.start}.txt").length()>2_000_000L) null
            else runCatching {app.directory(book.id).linesAt(next)}.getOrNull()
        })
    }
    val p get()=app.options.value
    val lang get()=speechLanguage(r.book?.lang.orEmpty(),p,speech.catalog.value)
    init {
        app.scope.launch {
            val initial=app.settings.data.first()
            speech.init(initial[androidx.datastore.preferences.core.stringPreferencesKey("engine")].orEmpty())
            val recent=app.dao.books().first().firstOrNull { it.opened>0 }
            if(recent!=null && r.book==null && opening==null && app.directory(recent.id).exists()) open(recent.id)
        }
    }
    fun changeEngine(pkg:String){
        val resume=r.playing
        pause()
        app.set("engine",pkg)
        speech.init(pkg)
        if(resume) play()
    }
    fun refresh(){
        if(r.playing) seek(r.pos)
    }
    fun open(id:String,play:Boolean=false,at:Int?=null) {
        if(r.book?.id==id && at==null && !r.loading){
            if(play) play()
            return
        }
        opening?.cancel()
        prepared?.task?.cancel();prepared=null
        pause()
        service?.finishPlayback(releaseEngine=false)
        r=Reading(loading=true)
        opening=app.scope.launch {
            try {
                app.progressWriter.flush()
                val book=app.dao.book(id) ?: error("Document is missing")
                val chapters=app.dao.chapters(id).first()
                val pos=(at ?: book.pos).coerceIn(0,book.count-1)
                val c=chapters.at(pos) ?: error("Import the original document again")
                val lines=chapterLines(id,c)
                currentCoroutineContext().ensureActive()
                r=Reading(book,chapters,lines,pos,done=at==null && book.finished,
                    activeRead=c.readCount,totalRead=chapters.sumOf {it.readCount})
                if(at!=null){recordRead(pos-c.start);save()}
                prepareNext()
                val now=System.currentTimeMillis()
                app.dao.opened(id,now)
                app.dao.visit(Visit(book=id,at=now,pos=pos))
                if(play) this@Narrator.play()
            } catch(e:Exception){ if(e !is CancellationException) r=Reading(error="Unable to open this book. Reimport it if the file is missing. ${e.message}") }
        }
    }
    fun close(){
        opening?.cancel();opening=null
        prepared?.task?.cancel();prepared=null;chapterCache.clear()
        stop();r=Reading()
    }
    fun fail(message:String?){r=r.copy(error=message)}
    private fun cancel(){
        job?.cancel(); job=null; gate=null; speech.stop()
    }
    private fun launchTask(block:suspend ()->Unit){
        val task=app.scope.launch(start=CoroutineStart.LAZY) {
            try {block()}
            catch(e:Exception){if(e !is CancellationException){pause();fail(e.message ?: "Playback failed")}}
        }
        job=task
        task.start()
    }
    fun pause(){
        cancel()
        r=r.copy(playing=false,waiting=false)
        service?.paused()
    }
    fun stop(){
        pause(); service?.finishPlayback()
    }
    fun releaseIdleResources(){
        if(r.playing || job?.isActive==true) return
        prepared?.task?.cancel()
        prepared=null
        chapterCache.clear()
        speech.shutdown()
    }
    fun toggle(){ if(r.playing) pause() else play() }
    fun play(){
        if(r.book==null || r.playing) return
        cancel()
        r=r.copy(playing=true,error=null)
        try {
            app.startForegroundService(Intent(app,Playback::class.java).setAction("start"))
        } catch(e:Exception){ pause(); fail("Open the reader to start playback. ${e.message}") }
    }
    fun begin(){
        if(!r.playing || job?.isActive==true) return
        launchTask {
            val saved=app.settings.data.first().asMap().mapKeys { it.key.name }.mapValues { it.value.toString() }
            app.options.first { it==saved }
            speech.configure(r.book!!.lang,p)
            val language = lang
            var queued: Speech.Utterance? = null
            var pos=if(r.done) 0 else r.pos
            while(currentCoroutineContext().isActive){
                val target=r.chapters.playable(pos)
                if(target==null){
                    val any=r.chapters.any { !it.excluded }
                    if(any) save(true)
                    stop()
                    if(!any) fail("Include a chapter in Contents first.")
                    break
                }
                move(target)
                val source=r.lines[r.index]
                val activeRules = rules.value
                val sentencePause = p.num("end.$language",0)
                val punctuationPause = p.num("comma.$language",0)
                val continuous = !p.on("learn") && activeRules.isEmpty() && sentencePause == 0 && punctuationPause == 0
                if (continuous && source.isNotBlank() && source.length <= speech.maxInputLength) {
                    val current = queued ?: speech.enqueue(source)
                    val next = r.lines.getOrNull(r.index + 1)
                    queued = if(next!=null && next.isNotBlank() && next.length<=speech.maxInputLength) speech.enqueue(next) else null
                    current.await()
                    recordRead(r.index+1)
                    pos = target + 1
                    continue
                }
                if (queued != null) {
                    speech.stop()
                    queued = null
                }
                val spoken = if (activeRules.isEmpty()) source else withContext(Dispatchers.Default){ pronounce(source,activeRules) }
                if(spoken.isNotBlank()){
                    val learn=p.on("learn")
                    val count=if(learn) p.num("reps",2).coerceIn(1,12) else 1
                    repeat(count){ n ->
                        r=r.copy(turn=n+1)
                        speech.speak(spoken,punctuationPause)
                        if(n<count-1) delay(p.num("repeatGap",1)*1000L)
                    }
                    if(learn && p.num("wait",0)>0){
                        val signal=CompletableDeferred<Unit>()
                        gate=signal
                        r=r.copy(waiting=true)
                        withTimeoutOrNull(p.num("wait",0)*1000L){signal.await()}
                        gate=null
                        r=r.copy(waiting=false)
                    }
                    recordRead(r.index+1)
                    delay(sentencePause.toLong())
                } else recordRead(r.index+1)
                pos=target+1
            }
        }
    }
    fun proceed(){ gate?.complete(Unit) }
    private fun recordRead(count:Int){
        val c=r.chapter ?: return
        val previous=r.readCount(c)
        val reached=count.coerceIn(0,c.size)
        if(reached<=previous) return
        r=r.copy(activeRead=reached,totalRead=r.totalRead+reached-previous)
        app.progressWriter.save(r)
    }
    private fun save(done:Boolean=false) {
        if(r.book==null)return
        r=r.copy(done=done)
        app.progressWriter.save(r)
    }
    private suspend fun move(pos:Int) {
        val c=r.chapters.at(pos) ?: return
        val old=r.chapter
        val same=c.start==old?.start
        val lines=if(same) r.lines else chapterLines(r.book!!.id,c)
        currentCoroutineContext().ensureActive()
        val chapters=if(!same && old!=null && r.activeRead>old.readCount){
            val index=r.chapters.binarySearchBy(old.start){it.start}
            r.chapters.toMutableList().apply {this[index]=old.copy(readCount=r.activeRead)}
        } else r.chapters
        r=r.copy(pos=pos,lines=lines,chapters=chapters,activeRead=if(same) r.activeRead else c.readCount,
            done=false,turn=1,error=null)
        recordRead(pos-c.start)
        save()
        if(!same) prepareNext()
        currentCoroutineContext().ensureActive()
    }
    fun seek(pos:Int,start:Boolean=r.playing){
        val b=r.book ?: return
        val continuePlayback=start && r.playing && service?.isForegroundPlayback()==true
        cancel()
        r=r.copy(waiting=false,playing=continuePlayback)
        launchTask {
            move(pos.coerceIn(0,b.count-1))
            currentCoroutineContext().ensureActive()
            if(continuePlayback){
                job=null
                begin()
            } else if(start){
                job=null
                play()
            } else service?.paused()
        }
    }
    fun step(delta:Int) {
        val dest=r.chapters.playable(r.pos+delta,delta) ?: return
        seek(dest)
    }
    fun skip(dir:Int){
        val mean=r.lines.sumOf { it.length }/r.lines.size.coerceAtLeast(1)
        val delta=(480*p.num("speed.$lang",100)/100/mean.coerceAtLeast(1)).coerceAtLeast(1)
        val end=(r.book?.count ?: 1)-1
        val pos=(r.pos+dir*delta).coerceIn(0,end)
        seek(r.chapters.playable(pos,dir) ?: r.chapters.playable(pos,-dir) ?: r.pos)
    }
    fun chapter(dir:Int){
        val start = r.chapter?.start ?: return
        val dest=if(dir>0) r.chapters.firstOrNull { it.start>r.pos && !it.excluded }
        else r.chapters.lastOrNull { it.start<start && !it.excluded }
        dest?.let { seek(it.start) }
    }
    fun include(c:Chapter,enabled:Boolean){
        r=r.copy(chapters=r.chapters.map {if(it.start==c.start) it.copy(excluded=!enabled) else it})
        app.scope.launch {app.dao.excludeChapter(c.book,c.start,!enabled)}
        prepareNext()
        if(r.playing && r.chapter?.start==c.start && !enabled) refresh()
    }
    fun preview(input:String,custom:List<Rule> = rules.value) {
        pause()
        fail(null)
        launchTask {
            val saved=app.settings.data.first().asMap().mapKeys { it.key.name }.mapValues { it.value.toString() }
            app.options.first { it==saved }
            speech.configure(r.book?.lang.orEmpty(),p)
            val text=withContext(Dispatchers.Default){ pronounce(input,custom) }
            if(text.isBlank()) fail("This rule silences the example.") else speech.speak(text,p.num("comma.$lang",0))
        }
    }
    fun sleep(minutes:Int){
        countdown?.cancel()
        timer.value=minutes*60L
        if(minutes<=0) return
        app.set("duration",minutes)
        val end=SystemClock.elapsedRealtime()+minutes*60000L
        countdown=app.scope.launch {
            while(timer.value>0){
                delay(1000)
                timer.value=((end-SystemClock.elapsedRealtime()+999)/1000).coerceAtLeast(0)
            }
            stop()
        }
    }
}
