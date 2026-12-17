package dev.folio.voice

import android.app.*
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothProfile
import android.content.*
import android.media.*
import android.media.browse.MediaBrowser.MediaItem
import android.media.session.*
import android.os.*
import android.service.media.MediaBrowserService
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import com.google.android.gms.wearable.*

class Playback:MediaBrowserService(),MessageClient.OnMessageReceivedListener {
    private val app get()=application as Folio
    private val player get()=app.player
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main)
    private val session by lazy { MediaSession(this,"Folio") }
    private val launch by lazy { PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java).putExtra("reader",true),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
    private val wake by lazy { getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"folio:narration").apply { setReferenceCounted(false) } }
    private val interruptions=InterruptionGate()
    private var transient=false
    private var foreground=false
    private var hasNotice=false
    private var dismissal:Job?=null
    private var awake:Job?=null
    private var routing:Job?=null
    private var callRecovery:Job?=null
    private val monitor by lazy {
        InterruptionMonitor(audio,mainExecutor,
            onCall={active -> interruptions.mode(active);syncInterruption()},
            onMedia={player.pause()})
    }
    private fun syncInterruption(){
        if(interruptions.blocked && player.state.value.playing){
            interruptions.interrupted()
            transient=true
            try {player.pause()} finally {transient=false}
        } else if(interruptions.takeResume()) player.play()
    }
    private fun regainedFocus(){
        callRecovery?.cancel()
        interruptions.focus(true)
        interruptions.mode(callMode(audio.mode))
        if(Build.VERSION.SDK_INT<31 && interruptions.blocked){
            // Older Android has no mode listener. Telecom can return focus a few
            // milliseconds before it clears MODE_RINGTONE. Only retry during
            // that handoff, never continuously during a call or while reading.
            callRecovery=scope.launch {
                repeat(12){
                    delay(250)
                    if(!callMode(audio.mode)){
                        interruptions.mode(false)
                        syncInterruption()
                        return@launch
                    }
                }
                // A call is still active. Leave the user in control.
                player.pause()
            }
        }
        syncInterruption()
    }
    private val focus by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(speechAudio).setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener { change ->
                if(foreground) when(change){
                    AudioManager.AUDIOFOCUS_GAIN -> regainedFocus()
                    AudioManager.AUDIOFOCUS_LOSS -> player.pause()
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                        callRecovery?.cancel()
                        interruptions.focus(false)
                        syncInterruption()
                    }
                }
            }.build()
    }
    private val noisy=object:BroadcastReceiver(){
        override fun onReceive(context:Context,intent:Intent){ player.pause() }
    }
    override fun onCreate() {
        super.onCreate()
        player.service=this
        notifications.createNotificationChannel(NotificationChannel("speech","Narration",NotificationManager.IMPORTANCE_LOW))
        session.setSessionActivity(launch)
        session.setCallback(object:MediaSession.Callback(){
            override fun onPlay()=player.play()
            override fun onPause()=player.pause()
            override fun onSkipToNext()=player.step(1)
            override fun onSkipToPrevious()=player.step(-1)
            override fun onFastForward()=player.skip(1)
            override fun onRewind()=player.skip(-1)
            override fun onStop()=player.stop()
            override fun onPlayFromSearch(query:String?,extras:Bundle?){
                scope.launch {
                    val term=query.orEmpty().trim()
                    val book=app.dao.books().first().firstOrNull {
                        app.directory(it.id).isDirectory && (term.isBlank() || it.title.contains(term,true) || it.author.contains(term,true))
                    }
                    if(book!=null) player.open(book.id,true)
                    else player.fail("No book matches the search.")
                }
            }
            override fun onPlayFromMediaId(mediaId:String?,extras:Bundle?){
                if(mediaId?.matches(Regex("[a-f0-9]{64}"))==true) player.open(mediaId,true)
            }
        })
        sessionToken=session.sessionToken
        if(Build.VERSION.SDK_INT>=33) registerReceiver(noisy,IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(noisy,IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        Wearable.getMessageClient(this).addListener(this)
        scope.launch {
            var lastNotice: Triple<String,Int?,Boolean>? = null
            var lastWatch: Triple<String,Int,Boolean>? = null
            player.state.collect { r ->
                if(r.book!=null) {
                    update(r)
                    val noticeState = Triple(r.book.id, r.chapter?.start, r.playing)
                    if (hasNotice && noticeState != lastNotice) {
                        notifications.notify(7,notice(r))
                        lastNotice = noticeState
                    }
                    val watchState = Triple(r.book.id, (r.progress * 100).toInt(), r.playing)
                    if (watchState != lastWatch) {
                        publish(r)
                        lastWatch = watchState
                    }
                }
            }
        }
    }
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        when(intent?.action){
            "android.media.action.MEDIA_PLAY_FROM_SEARCH" -> session.controller.transportControls.playFromSearch(intent.getStringExtra("query"),intent.extras)
            "start" -> {
                val r=player.state.value
                startForeground(7,notice(r),android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
                foreground=true; hasNotice=true
                dismissal?.cancel()
                session.isActive=true
                if(!r.playing) paused()
                else if(callMode(audio.mode)) player.pause()
                else if(audio.requestAudioFocus(focus)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                    callRecovery?.cancel()
                    interruptions.reset()
                    monitor.start()
                    awake?.cancel()
                    awake=scope.launch {
                        while(isActive){
                            // Renew a non-reference-counted lock without a gap during long books.
                            wake.acquire(3600000L)
                            delay(3300000L)
                        }
                    }
                    routeMediaButtons()
                    player.begin()
                } else { player.pause(); player.fail("Audio focus unavailable") }
            }
            "play" -> player.play()
            "pause" -> player.pause()
            "prev" -> player.step(-1)
            "next" -> player.step(1)
            "stop" -> player.stop()
        }
        return START_NOT_STICKY
    }
    // Android selects the target for headset keys using the app that played
    // audio. Android TTS normally renders in a different process. Prime our
    // own speech route once at playback start, never between sentences.
    private fun routeMediaButtons(){
        routing?.cancel()
        routing=scope.launch(Dispatchers.IO) {
            val samples=ShortArray(800) // 50 ms, silent, finite
            val track=try {
                AudioTrack.Builder().setAudioAttributes(speechAudio)
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(16000)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(samples.size*2).setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
            } catch(_:RuntimeException){return@launch}
            try {
                if(track.write(samples,0,samples.size)==samples.size && isActive){
                    track.play()
                    delay(150)
                }
            } catch(_:IllegalStateException){
                // A device without this PCM format can still use notification controls.
            } finally {track.release()}
        }
    }
    fun isForegroundPlayback()=foreground
    internal fun holdsPlaybackLock()=wake.isHeld

    private var lastPlaybackState:Triple<String,Long,Boolean>?=null
    private var metadataBook: Book? = null
    private var metadataChapter: Chapter? = null
    private var metadataSpeed = 0
    private var sentenceMillis = 500L

    private fun update(r:Reading) {
        val b=r.book ?: return
        val speed=player.p.num("speed.${player.lang}",100)
        val chapter = r.chapter
        if (metadataBook != b || metadataChapter != chapter || metadataSpeed != speed) {
            metadataBook = b
            metadataChapter = chapter
            metadataSpeed = speed
            sentenceMillis = (r.lines.sumOf {it.length.toLong()} * 6250 / speed.coerceAtLeast(1) / r.lines.size.coerceAtLeast(1)).coerceAtLeast(500)
            session.setMetadata(MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE,b.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST,b.author)
                .putString(MediaMetadata.METADATA_KEY_ALBUM,chapter?.title)
                .putLong(MediaMetadata.METADATA_KEY_DURATION,b.count * sentenceMillis).build())
        }
        val positionState=Triple(b.id,r.pos*sentenceMillis,r.playing)
        if(positionState!=lastPlaybackState){
            lastPlaybackState=positionState
            session.setPlaybackState(PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_PLAY or
                PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                PlaybackState.ACTION_REWIND or PlaybackState.ACTION_FAST_FORWARD or PlaybackState.ACTION_STOP or PlaybackState.ACTION_PLAY_FROM_MEDIA_ID)
                .setState(if(r.playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,r.pos*sentenceMillis,if(r.playing) 1f else 0f).build())
        }
    }
    private fun notice(r:Reading):Notification {
        fun action(icon:Int,name:String,cmd:String)=Notification.Action.Builder(
            android.graphics.drawable.Icon.createWithResource(this,icon),name,PendingIntent.getService(this,0,
                Intent(this,Playback::class.java).setAction(cmd),PendingIntent.FLAG_IMMUTABLE)).build()
        return Notification.Builder(this,"speech").setSmallIcon(R.drawable.audio).setContentIntent(launch)
            .setContentTitle(r.book?.title ?: "Folio Voice").setContentText(r.chapter?.title).setSubText(r.book?.author)
            .setOnlyAlertOnce(true).setOngoing(r.playing).setCategory(Notification.CATEGORY_TRANSPORT)
            .addAction(action(android.R.drawable.ic_media_previous,"Previous","prev"))
            .addAction(if(r.playing) action(android.R.drawable.ic_media_pause,"Pause","pause") else action(android.R.drawable.ic_media_play,"Play","play"))
            .addAction(action(android.R.drawable.ic_media_next,"Next","next"))
            .addAction(action(android.R.drawable.ic_menu_close_clear_cancel,"Stop","stop"))
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0,1,2)).build()
    }
    fun paused(){
        callRecovery?.cancel()
        routing?.cancel()
        awake?.cancel()
        if(wake.isHeld) wake.release()
        // Keep the existing foreground session through a call. A new service
        // launch from the background may be denied after the interruption.
        if(transient) return
        interruptions.reset()
        monitor.stop()
        audio.abandonAudioFocusRequest(focus)
        if(foreground){ stopForeground(STOP_FOREGROUND_DETACH); foreground=false }
        if(hasNotice){
            dismissal?.cancel()
            dismissal=scope.launch { delay(600000); if(!player.state.value.playing) finishPlayback() }
        }
    }
    fun finishPlayback(releaseEngine:Boolean=true){
        dismissal?.cancel()
        interruptions.reset()
        monitor.stop()
        if(releaseEngine && !player.state.value.playing) player.releaseIdleResources()
        hasNotice=false
        notifications.cancel(7)
        session.isActive=false
        stopSelf()
    }
    override fun onGetRoot(pkg:String,uid:Int,hints:Bundle?):BrowserRoot? {
        if(uid!=applicationInfo.uid && pkg !in setOf("com.google.android.projection.gearhead","com.google.android.apps.automotive.templates.host","com.android.car.media")) return null
        return BrowserRoot("library",null)
    }
    override fun onLoadChildren(parentId:String,result:Result<MutableList<MediaItem>>){
        result.detach()
        scope.launch {
            result.sendResult(app.dao.books().first().filter { app.directory(it.id).isDirectory }.map { b ->
                MediaItem(MediaDescription.Builder().setMediaId(b.id).setTitle(b.title).setSubtitle(b.author).build(),MediaItem.FLAG_PLAYABLE)
            }.toMutableList())
        }
    }
    private fun publish(r:Reading){
        val bytes=listOf(r.playing.toString(),(r.progress*100).toInt().toString(),r.book?.title.orEmpty()).joinToString("\n").toByteArray()
        Wearable.getNodeClient(this).connectedNodes.addOnSuccessListener { nodes ->
            nodes.filter { it.isNearby }.forEach { Wearable.getMessageClient(this).sendMessage(it.id,"/state",bytes) }
        }
    }
    override fun onMessageReceived(event:MessageEvent){
        Wearable.getNodeClient(this).connectedNodes.addOnSuccessListener { nodes ->
            if(nodes.any { it.id==event.sourceNodeId && it.isNearby }) when(event.path){
                "/toggle" -> player.toggle()
                "/next" -> player.step(1)
                "/prev" -> player.step(-1)
                "/query" -> publish(player.state.value)
            }
        }
    }
    override fun onDestroy(){
        if(player.service===this){
            player.service=null
            if(player.state.value.playing) player.pause()
        }
        monitor.stop()
        scope.cancel()
        if(wake.isHeld) wake.release()
        audio.abandonAudioFocusRequest(focus)
        unregisterReceiver(noisy)
        Wearable.getMessageClient(this).removeListener(this)
        session.release()
        super.onDestroy()
    }
}
class Headphones:BroadcastReceiver(){
    override fun onReceive(context:Context,intent:Intent) {
        if(intent.action!=BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED) return
        val app=context.applicationContext as Folio
        val token=goAsync()
        app.scope.launch {
            try {
                val p=app.settings.data.first().asMap().mapKeys { it.key.name }.mapValues { it.value.toString() }
                when(intent.getIntExtra(BluetoothProfile.EXTRA_STATE,-1)){
                    BluetoothProfile.STATE_CONNECTED -> if(p.on("autoPlay")){
                        val player=app.player
                        if(player.state.value.book!=null) player.play()
                        else app.dao.books().first().firstOrNull { it.opened>0 }?.let { player.open(it.id,true) }
                    }
                    BluetoothProfile.STATE_DISCONNECTED -> if(p.on("autoStop",true)) app.player.stop()
                }
            } finally {token.finish()}
        }
    }
}
