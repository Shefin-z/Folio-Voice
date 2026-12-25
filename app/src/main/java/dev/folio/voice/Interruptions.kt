package dev.folio.voice

import android.media.AudioManager
import android.os.Build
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

internal class InterruptionMonitor(
    private val audio:AudioManager,
    private val executor:Executor,
    private val onCall:(Boolean)->Unit
){
    private var unlisten:(()->Unit)?=null
    private var active=false
    fun start(){
        if(active)return
        active=true
        if(Build.VERSION.SDK_INT>=31){
            val listener=AudioManager.OnModeChangedListener {mode->
                if(active)onCall(callMode(mode))
            }
            runCatching {
                audio.addOnModeChangedListener(executor,listener)
                unlisten={audio.removeOnModeChangedListener(listener)}
            }
        }
    }
    fun stop(){
        if(!active)return
        active=false
        runCatching {unlisten?.invoke()}
        unlisten=null
    }
}
