package dev.folio.voice

import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executor

// A call can change audio mode and take focus in either order. Wait for both
// signals to clear, and forget the pending resume on any explicit pause.
internal class InterruptionGate {
    private var call=false
    private var lost=false
    private var requested=false
    val blocked get()=call || lost
    fun mode(active:Boolean){call=active}
    fun focus(available:Boolean){lost=!available}
    fun interrupted(){requested=true}
    fun takeResume():Boolean {
        if(blocked || !requested) return false
        requested=false
        return true
    }
    fun reset(){call=false;lost=false;requested=false}
}

internal fun callMode(mode:Int):Boolean {
    if(Build.VERSION.SDK_INT>=33 && (mode==AudioManager.MODE_CALL_REDIRECT ||
        mode==AudioManager.MODE_COMMUNICATION_REDIRECT)) return true
    if(Build.VERSION.SDK_INT>=30 && mode==AudioManager.MODE_CALL_SCREENING) return true
    return mode==AudioManager.MODE_RINGTONE || mode==AudioManager.MODE_IN_CALL ||
        mode==AudioManager.MODE_IN_COMMUNICATION
}

// Android provides anonymized attributes here. No app list or call data is needed.
internal fun competingMedia(tracks:List<AudioAttributes>):Boolean {
    val speech=tracks.any { it.usage==AudioAttributes.USAGE_MEDIA && it.contentType==AudioAttributes.CONTENT_TYPE_SPEECH }
    return tracks.any {
        it.usage==AudioAttributes.USAGE_MEDIA && when(it.contentType){
            AudioAttributes.CONTENT_TYPE_MOVIE -> true
            // Some TTS engines omit the speech tag. A lone unlabelled track
            // could be our book, so only act on these when both are playing.
            AudioAttributes.CONTENT_TYPE_MUSIC, AudioAttributes.CONTENT_TYPE_UNKNOWN -> speech
            else -> false
        }
    }
}

internal class InterruptionMonitor(
    private val audio:AudioManager,
    private val executor:Executor,
    private val onCall:(Boolean)->Unit,
    private val onMedia:()->Unit
){
    private var unlisten:(()->Unit)?=null
    private var playback:AudioManager.AudioPlaybackCallback?=null
    fun start(){
        if(playback!=null)return
        val callback=object:AudioManager.AudioPlaybackCallback(){
            override fun onPlaybackConfigChanged(configs:List<AudioPlaybackConfiguration>){
                if(playback!==this)return
                if(competingMedia(configs.map {it.audioAttributes})) onMedia()
            }
        }
        playback=callback
        runCatching {audio.registerAudioPlaybackCallback(callback,Handler(Looper.getMainLooper()))}
        if(Build.VERSION.SDK_INT>=31){
            val listener=AudioManager.OnModeChangedListener {mode->
                if(playback===callback)onCall(callMode(mode))
            }
            runCatching {
                audio.addOnModeChangedListener(executor,listener)
                unlisten={audio.removeOnModeChangedListener(listener)}
            }
        }
    }
    fun stop(){
        val callback=playback ?: return
        playback=null
        runCatching {audio.unregisterAudioPlaybackCallback(callback)}
        runCatching {unlisten?.invoke()}
        unlisten=null
    }
}
