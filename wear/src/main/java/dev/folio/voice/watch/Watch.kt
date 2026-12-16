package dev.folio.voice.watch

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.google.android.gms.wearable.*

class Watch:ComponentActivity(),MessageClient.OnMessageReceivedListener {
    private var title by mutableStateOf("Start Folio Voice on your phone")
    private var percentRead by mutableIntStateOf(0)
    private var playing by mutableStateOf(false)
    private val messages by lazy {Wearable.getMessageClient(this)}
    private fun send(path:String){
        Wearable.getNodeClient(this).connectedNodes.addOnSuccessListener { nodes ->
            val phone=nodes.firstOrNull { it.isNearby }
            if(phone!=null) messages.sendMessage(phone.id,path,byteArrayOf()).addOnFailureListener { title="Check phone connection" }
            else title="Phone out of range"
        }.addOnFailureListener { title="Phone unavailable" }
    }
    override fun onMessageReceived(event:MessageEvent){
        if(event.path!="/state") return
        val data=event.data.decodeToString().split("\n",limit=3)
        if(data.size!=3) return
        playing=data[0].toBoolean()
        percentRead=data[1].toIntOrNull() ?: 0
        title=data[2]
    }
    override fun onResume(){
        super.onResume()
        messages.addListener(this).addOnSuccessListener {send("/query")}
    }
    override fun onPause(){messages.removeListener(this);super.onPause()}
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme=darkColorScheme(primary=Color(0xffa8efd1),surface=Color.Black)){
                Surface(Modifier.fillMaxSize()){
                    Column(Modifier.fillMaxSize(),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                        Text("FOLIO  ·  $percentRead%",fontSize=11.sp,color=MaterialTheme.colorScheme.primary)
                        Text(title,Modifier.fillMaxWidth(.72f),maxLines=2,textAlign=TextAlign.Center,overflow=TextOverflow.Ellipsis,fontSize=14.sp,lineHeight=16.sp)
                        Row(verticalAlignment=Alignment.CenterVertically){
                            IconButton({send("/prev")}){Icon(Icons.Default.SkipPrevious,"Previous")}
                            FilledIconButton({send("/toggle")}){Icon(if(playing) Icons.Default.Pause else Icons.Default.PlayArrow,"Play or pause")}
                            IconButton({send("/next")}){Icon(Icons.Default.SkipNext,"Next")}
                        }
                        LinearProgressIndicator(progress={percentRead/100f},modifier=Modifier.fillMaxWidth(.55f))
                    }
                }
            }
        }
    }
}