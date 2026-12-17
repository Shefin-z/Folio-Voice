package dev.folio.voice

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.Locale

import kotlin.math.roundToInt

@Composable fun Panel(bottomPadding:Dp=24.dp,body:@Composable ColumnScope.()->Unit) {
    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.TopCenter){
        Column(Modifier.widthIn(max=680.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=16.dp,vertical=10.dp),
            verticalArrangement=Arrangement.spacedBy(6.dp)) {body();Spacer(Modifier.height(bottomPadding))}
    }
}
@Composable fun Link(icon:ImageVector,title:String,sub:String="",click:()->Unit){
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick=click).padding(vertical=14.dp,horizontal=4.dp),verticalAlignment=Alignment.CenterVertically){
        Icon(icon,null,tint=colors.primary)
        Column(Modifier.weight(1f).padding(horizontal=16.dp)){Text(title,fontWeight=FontWeight.Medium);if(sub.isNotBlank()) Hint(sub)}
        Icon(icons.ChevronRight,null,tint=colors.onSurfaceVariant)
    }
}
@Composable fun Toggle(label:String,checked:Boolean,change:(Boolean)->Unit){
    Row(Modifier.fillMaxWidth().clickable { change(!checked) }.padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
        Text(label,Modifier.weight(1f)); Switch(checked,change)
    }
}
@Composable fun Preference(label:String,key:String,default:Boolean=false) {
    val app=activity.app
    Toggle(label,options.on(key,default)){app.set(key,it)}
}
@Composable fun InputDialog(title:String,initial:String,action:String,close:()->Unit,submit:(String)->Unit) {
    var value by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(close,title={Text(title)},text={OutlinedTextField(value,{value=it},maxLines=9)},
        confirmButton={TextButton({submit(value.trim())},enabled=value.isNotBlank()){Text(action)}},
        dismissButton={TextButton(close){Text("Cancel")}})
}
@Composable fun Range(label:String,value:Int,range:IntRange,unit:String="",step:Int=1,save:(Int)->Unit){
    var now by remember(value){mutableIntStateOf(value.coerceIn(range))}
    Row(Modifier.fillMaxWidth()){Text(label,Modifier.weight(1f));Text("$now$unit",color=colors.primary,fontWeight=FontWeight.Bold)}
    Slider(now.toFloat(),{now=(it/step).roundToInt().times(step).coerceIn(range)},valueRange=range.first.toFloat()..range.last.toFloat(),onValueChangeFinished={save(now)})
}
@Composable fun OptionRange(label:String,key:String,default:Int,range:IntRange,unit:String="",step:Int=1,refresh:Boolean=false) {
    val app=activity.app
    Range(label,options.num(key,default),range,unit,step){v -> app.scope.launch { app.set(key,v).join(); if(refresh){ app.options.first { it[key]==v.toString() }; app.player.refresh() } } }
}
@Composable fun Choose(label:String,value:String,items:Map<String,String>,select:(String)->Unit){
    var show by remember {mutableStateOf(false)}
    Surface(onClick={show=true},shape=RoundedCornerShape(7.dp),color=colors.surface){
        Row(Modifier.fillMaxWidth().padding(vertical=12.dp,horizontal=4.dp),verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)){Text(label,fontSize=13.sp,fontWeight=FontWeight.Medium);Text(items[value] ?: "Unavailable · $value",fontSize=12.sp,color=colors.onSurfaceVariant)}
            Icon(icons.ExpandMore,null)
        }
    }
    HorizontalDivider(color=colors.surfaceVariant)
    if(show){
        var query by remember {mutableStateOf("")}
        AlertDialog({show=false},title={Text(label)},text={
            Column {
                if(items.size>8) OutlinedTextField(query,{query=it},placeholder={Text("Search")},singleLine=true)
                LazyColumn(Modifier.heightIn(max=380.dp)){
                    items(items.entries.filter { it.key.contains(query,true) || it.value.contains(query,true) }){item ->
                        Row(Modifier.fillMaxWidth().clickable {select(item.key); show=false}.padding(vertical=14.dp)){
                            Text(item.value,Modifier.weight(1f))
                            if(item.key==value) Icon(icons.Check,null,tint=colors.primary)
                        }
                    }
                }
            }
        },confirmButton={TextButton({show=false}){Text("Close")}})
    }
}
@Composable fun MainActivity.Voices(){
    val n=player
    val p=options
    val info by n.speech.catalog.collectAsStateWithLifecycle()
    val bookLanguageFlow=remember(n){n.state.map {it.book?.lang.orEmpty()}.distinctUntilChanged()}
    val bookLanguage by bookLanguageFlow.collectAsStateWithLifecycle(n.state.value.book?.lang.orEmpty())
    val tag=remember(bookLanguage,p["language"],info){speechLanguage(bookLanguage,p,info)}
    val key="voice.${info.engine}.$tag"
    val voices=info.voices.filter { speechTag(it.locale.toLanguageTag())==tag && it.local() }
    fun change(name:String,value:String){ task { app.set(name,value).join();app.options.first {it[name]==value};n.refresh() } }
    var example by rememberSaveable { mutableStateOf(n.state.value.let { it.lines.getOrNull(it.index) }?.take(240) ?: "A quiet evening is a good time for a story.") }
    Panel {
        Label("Voice")
        Choose("Speech engine",p["engine"].orEmpty(),mapOf("" to "System default")+info.engines,n::changeEngine)
        if(info.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        info.error?.let {Text(it,color=colors.error)}
        info.warning?.let {Hint(it)}
        Choose("Language",p["language"]?.takeIf {it.isNotBlank()}?.let(::speechTag).orEmpty(),mapOf("" to "Automatic · $tag")+info.languages.associateWith {Locale.forLanguageTag(it).displayName+" ($it)"}){change("language",it)}
        Choose("Offline voice",p[key].orEmpty(),mapOf("" to (voices.find {it.name==info.defaultVoice}?.let {"Automatic · ${it.name}"} ?: voices.firstOrNull()?.let {"Automatic · ${it.name}"} ?: "No offline voice"))+voices.associate {it.name to it.name}){change(key,it)}
        if(!info.loading && (voices.isEmpty() || (!p[key].isNullOrEmpty() && voices.none {it.name==p[key]}))) Hint("Install a voice for $tag and reload. Only voices reported as local by the engine are used.")
        Label("Delivery · $tag")
        OptionRange("Speech speed","speed.$tag",100,40..350,"%",5,true)
        OptionRange("Pitch","pitch.$tag",100,50..200,"%",5,true)
        OptionRange("Punctuation pause","comma.$tag",0,0..2000," ms",50)
        OptionRange("Sentence pause","end.$tag",0,0..5000," ms",50)
        OutlinedTextField(example,{example=it},label={Text("Preview text")},modifier=Modifier.fillMaxWidth(),maxLines=4)
        Row {
            Button({n.preview(example)},enabled=example.isNotBlank() && !info.loading){Text("Preview voice")}
            TextButton({n.pause()}){Text("Stop")}
        }
        Link(icons.Refresh,"Reload voices"){n.changeEngine(p["engine"].orEmpty())}
        Link(icons.Download,"Install voice data"){system(Intent(android.speech.tts.TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).setPackage(info.engine.ifBlank {null}))}
        Link(icons.Settings,"Android speech settings"){system(Intent("com.android.settings.TTS_SETTINGS"))}
        Link(icons.Spellcheck,"Pronunciation"){nav(Page.Rules)}
        Link(icons.School,"Learn mode"){nav(Page.Learn)}
        Link(icons.Equalizer,"Equalizer"){nav(Page.Audio)}
        Link(icons.TextFields,"Reading style","Scrolling, highlights and page sound"){nav(Page.Appearance)}
    }
}
fun MainActivity.system(intent:Intent){
    runCatching {startActivity(intent)}.onFailure {message("This shortcut is unavailable. Open Android settings to manage speech.")}
}
@Composable fun MainActivity.Appearance(){
    Panel {
        val p=options
        val size=p.num("font",17)
        Text("A light shone across the river.",Modifier.fillMaxWidth().background(if(p.on("sepia")) Color(0xfff7e8ca) else colors.surfaceContainer,RoundedCornerShape(18.dp)).padding(18.dp),
            color=if(p.on("sepia")) Color(0xff3c3024) else colors.onSurface,
            fontSize=size.sp,lineHeight=(size*p.num("line",145)/100f).sp,fontFamily=if(p.on("sans",true)) FontFamily.SansSerif else FontFamily.Serif)
        OptionRange("Text size","font",17,14..38," sp")
        OptionRange("Line spacing","line",145,110..230,"%",5)
        OptionRange("Paragraph spacing","gap",14,0..36," dp",2)
        Preference("Sans serif","sans",true)
        Preference("Warm paper background","sepia")
        Preference("Follow narration","scroll",true)
        Preference("Highlight sentence","highlight",true)
        Preference("Page turn sound","flip")
    }
}
@Composable fun MainActivity.Learn(){
    Panel(bottomPadding=90.dp) {
        Label("Practice")
        Preference("Learn mode","learn")
        Hint("Repeat each sentence, then leave time to say it aloud. Tap Continue in the reader to finish the wait early.")
        OptionRange("Repetitions","reps",2,1..12)
        OptionRange("Between repetitions","repeatGap",1,0..20," sec")
        OptionRange("Your turn after repetitions","wait",0,0..60," sec")
        Hint("Changes take effect from the next sentence.")
    }
}
fun clock(seconds:Long)="%02d:%02d".format(seconds/60,seconds%60)
@Composable fun MainActivity.Sleep(){
    val n=player
    val remaining by n.timer.collectAsStateWithLifecycle()
    var custom by rememberSaveable {mutableStateOf(n.p.num("duration",15).toString())}
    Panel(bottomPadding=90.dp) {
        Column(Modifier.fillMaxWidth().padding(top=20.dp),horizontalAlignment=Alignment.CenterHorizontally,
            verticalArrangement=Arrangement.spacedBy(12.dp)){
            Text("Sleep timer",fontWeight=FontWeight.SemiBold,fontSize=24.sp)
            Hint("Stop narration after")
            Row(Modifier.padding(vertical=16.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)){
                OutlinedIconButton({custom=((custom.toIntOrNull() ?: 15)-5).coerceAtLeast(1).toString()}){
                    Icon(icons.Remove,"Five fewer minutes")
                }
                Column(Modifier.width(104.dp),horizontalAlignment=Alignment.CenterHorizontally){
                    OutlinedTextField(custom,{custom=it.filter(Char::isDigit).take(4)},singleLine=true,
                        textStyle=androidx.compose.ui.text.TextStyle(fontSize=36.sp,textAlign=TextAlign.Center,color=colors.onSurface),
                        keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=androidx.compose.ui.text.input.KeyboardType.Number),
                        modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(8.dp))
                    Hint("minutes")
                }
                OutlinedIconButton({custom=((custom.toIntOrNull() ?: 15)+5).coerceAtMost(1440).toString()}){
                    Icon(icons.Add,"Five more minutes")
                }
            }
            listOf(listOf(15,30,45),listOf(60,90,0)).forEach {values ->
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    values.forEach {minutes ->
                        OutlinedButton(onClick={if(minutes>0) custom=minutes.toString();n.sleep(minutes)},modifier=Modifier.weight(1f),
                            shape=RoundedCornerShape(8.dp),contentPadding=PaddingValues(horizontal=2.dp,vertical=9.dp)){
                            Text(if(minutes==0) "Off" else "$minutes min",fontSize=12.sp)
                        }
                    }
                }
            }
            Button({n.sleep(custom.toInt())},enabled=custom.toIntOrNull() in 1..1440,
                modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(9.dp)){Text("Start timer")}
            Surface(shape=RoundedCornerShape(10.dp),border=BorderStroke(1.dp,colors.outline),color=colors.surface,
                modifier=Modifier.fillMaxWidth().padding(top=13.dp)){
                Column(Modifier.padding(16.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(9.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically){Icon(icons.Bedtime,null,Modifier.size(17.dp));Spacer(Modifier.width(6.dp));Hint("Time remaining")}
                    Text(if(remaining>0) clock(remaining) else "Off",fontSize=26.sp,fontWeight=FontWeight.Medium)
                    TextButton({n.sleep(0)},enabled=remaining>0){Text("Turn off")}
                }
            }
            Hint("The timer continues during pauses.")
        }
    }
}
@Composable fun MainActivity.EqualizerView(){
    val eq=player.speech.effect
    var supported by remember {mutableStateOf(runCatching {eq!=null && eq.hasControl()}.getOrDefault(false))}
    Panel {
        Hint("Android attaches effects to the requested speech session. Some engines and Bluetooth routes ignore this session.")
        if(eq==null || !supported) Text("Equalizer unavailable for this audio session.",color=colors.error)
        else {
            var enabled by remember {mutableStateOf(eq.enabled)}
            Toggle("Enable equalizer",enabled){
                runCatching {eq.enabled=it;enabled=eq.enabled;check(enabled==it)}.onFailure {supported=false}
            }
            if(enabled){
                val range=eq.bandLevelRange
                repeat(eq.numberOfBands.toInt()){i ->
                    val band=i.toShort()
                    var db by remember {mutableIntStateOf(eq.getBandLevel(band)/100)}
                    Range("${eq.getCenterFreq(band)/1000} Hz",db,range[0]/100..range[1]/100," dB"){
                        runCatching {eq.setBandLevel(band,(it*100).toShort());db=eq.getBandLevel(band)/100}.onFailure {supported=false}
                    }
                }
            }
        }
    }
}
