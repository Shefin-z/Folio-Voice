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

import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import android.os.Bundle
import android.widget.Toast

enum class Page(val label:String) {
    Library("Library"),Reader("Reader"),Contents("Contents"),Voice("Narration"),Rules("Pronunciation"),
    Marks("Bookmarks"),Sleep("Sleep timer"),Settings("Settings"),Learn("Learn mode"),Appearance("Reading style"),Audio("Equalizer")
}
class MainActivity:ComponentActivity(){
    val app get()=application as Folio
    var screen by mutableStateOf(Page.Library)
    val stack=mutableListOf<Page>()
    fun nav(to:Page){
        if(screen==to) return
        if(to==Page.Library) stack.clear()
        else if(to==Page.Reader){stack.clear(); stack.add(Page.Library)}
        else stack.add(screen)
        screen=to
    }
    fun back(){ screen=stack.removeLastOrNull() ?: Page.Library }
    fun message(s:String){Toast.makeText(this,s,Toast.LENGTH_LONG).show()}
    fun task(body:suspend ()->Unit) {
        app.scope.launch {
            try { body() } catch(e:Exception){message(e.message ?: "Unable to open file")}
        }
    }
    fun open(id:String,at:Int?=null,play:Boolean=false) {
        if(!app.directory(id).resolve("0.txt").exists()){message("Add the original file again to reconnect this book."); return}
        app.player.open(id,play,at)
        nav(Page.Reader)
    }
    fun files(uris:List<Uri>){
        task {
            var count=0
            var failure=""
            uris.forEach { u ->
                try {
                    val id=app.importer.add(u)
                    count++
                    if(uris.size==1) open(id)
                } catch(e:Exception){ failure=e.message ?: "Unreadable document" }
            }
            if(count!=1 || uris.size>1) message("$count of ${uris.size} added. $failure")
        }
    }
    fun text(value:String,name:String="Shared text.txt"){
        task { open(app.importer.add(shared=value,name=name)) }
    }
    override fun onNewIntent(intent:Intent) { super.onNewIntent(intent); handle(intent) }
    private fun handle(i:Intent){
        if(i.getBooleanExtra("reader",false)) nav(Page.Reader)
        when(i.action){
            Intent.ACTION_VIEW -> i.data?.let { files(listOf(it)) }
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION") val uri=i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                if(uri!=null) files(listOf(uri)) else i.getCharSequenceExtra(Intent.EXTRA_TEXT)?.let { text(it.toString()) }
            }
        }
    }
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if(savedInstanceState==null) handle(intent) else {
            screen=Page.valueOf(savedInstanceState.getString("screen","Library"))
            savedInstanceState.getStringArrayList("stack")?.forEach { stack.add(Page.valueOf(it)) }
        }
        setContent { Home() }
    }
    override fun onSaveInstanceState(outState:Bundle){
        outState.putString("screen",screen.name)
        outState.putStringArrayList("stack",ArrayList(stack.map { it.name }))
        super.onSaveInstanceState(outState)
    }
}
val Light=lightColorScheme(primary=Color(0xff165d50),onPrimary=Color.White,primaryContainer=Color(0xffc5eddd),
    onPrimaryContainer=Color(0xff103f35),background=Color(0xfffaf9f4),surface=Color(0xfffaf9f4),
    onSurface=Color(0xff202f2a),surfaceVariant=Color(0xffeaece4),onSurfaceVariant=Color(0xff52635c),
    surfaceContainer=Color(0xfff0f1ea),secondaryContainer=Color(0xfff9dfbb),onSecondaryContainer=Color(0xff58381a))
val Dark=darkColorScheme(primary=Color(0xff95dcc1),onPrimary=Color(0xff003829),primaryContainer=Color(0xff1f5146),
    onPrimaryContainer=Color(0xffc6f6e0),background=Color(0xff101916),surface=Color(0xff101916),
    surfaceContainer=Color(0xff1e2c27),surfaceVariant=Color(0xff293932),onSurfaceVariant=Color(0xffbccbc3),
    secondaryContainer=Color(0xff634526),onSecondaryContainer=Color(0xffffdfb9))
val activity @Composable get()=LocalActivity.current as MainActivity
val colors @Composable get()=MaterialTheme.colorScheme
val icons get()=Icons.Default
val options @Composable get()=activity.app.options.collectAsStateWithLifecycle().value
val player @Composable get()=activity.app.player
val reading @Composable get()=player.state.collectAsStateWithLifecycle().value
@Composable fun Action(icon:ImageVector,label:String,enabled:Boolean=true,click:()->Unit) {
    IconButton(onClick=click,enabled=enabled){Icon(icon,label)}
}
@Composable fun Label(text:String){
    Text(text.uppercase(),fontSize=11.sp,letterSpacing=1.6.sp,fontWeight=FontWeight.Bold,color=colors.primary,modifier=Modifier.padding(vertical=8.dp))
}
@Composable fun Hint(text:String,modifier:Modifier=Modifier){Text(text,modifier,color=colors.onSurfaceVariant,fontSize=14.sp,lineHeight=20.sp)}
@Composable fun MainActivity.Home(){
    val p=options
    val dark=when(p["theme"]){"Dark"->true;"Light"->false;else->isSystemInDarkTheme()}
    MaterialTheme(colorScheme=if(dark) Dark else Light){
        val r=reading
        val progress by app.importer.status.collectAsStateWithLifecycle()
        BackHandler(screen!=Page.Library){back()}
        Surface(Modifier.fillMaxSize()){
            Column(Modifier.safeDrawingPadding().imePadding()){
                if(screen!=Page.Reader) Row(Modifier.fillMaxWidth().padding(horizontal=10.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically){
                    if(screen==Page.Library){
                        Icon(icons.GraphicEq,null,Modifier.padding(start=10.dp),tint=colors.primary)
                        Text("Folio Voice",Modifier.weight(1f).padding(start=7.dp),fontWeight=FontWeight.Bold,fontSize=19.sp,letterSpacing=(-0.5).sp)
                        Action(icons.RecordVoiceOver,"Narration"){nav(Page.Voice)}
                        Action(icons.Bookmarks,"Bookmarks"){nav(Page.Marks)}
                        Action(icons.Settings,"Settings"){nav(Page.Settings)}
                    } else {
                        Action(Icons.AutoMirrored.Filled.ArrowBack,"Back"){back()}
                        Text(screen.label,fontSize=23.sp,fontWeight=FontWeight.SemiBold)
                    }
                }
                if(progress.isNotBlank()){
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Hint(progress,Modifier.padding(12.dp))
                }
                if(r.error!=null) Row(Modifier.fillMaxWidth().background(colors.errorContainer).padding(start=16.dp),verticalAlignment=Alignment.CenterVertically){
                    Text(r.error,Modifier.weight(1f),color=colors.onErrorContainer)
                    Action(icons.Close,"Dismiss"){app.player.fail(null)}
                }
                Crossfade(screen,modifier=Modifier.weight(1f),label="Screen"){ page ->
                    when(page){
                        Page.Library -> LibraryView()
                        Page.Reader -> ReaderView()
                        Page.Contents -> Contents()
                        Page.Marks -> Bookmarks()
                        Page.Rules -> Rules()
                        Page.Voice -> Voices()
                        Page.Sleep -> Sleep()
                        Page.Learn -> Learn()
                        Page.Settings -> Settings()
                        Page.Appearance -> Appearance()
                        Page.Audio -> EqualizerView()
                    }
                }
                if(screen!=Page.Reader && r.book!=null && (screen!=Page.Library || r.playing)) {
                    Surface(color=colors.primaryContainer,shape=RoundedCornerShape(20.dp),modifier=Modifier.padding(10.dp)){
                        Row(Modifier.fillMaxWidth().clickable { nav(Page.Reader) }.padding(horizontal=12.dp,vertical=5.dp),verticalAlignment=Alignment.CenterVertically){
                            Column(Modifier.weight(1f)){
                                Text(r.book.title,maxLines=1,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.SemiBold)
                                Text(r.chapter?.title.orEmpty(),fontSize=12.sp,maxLines=1)
                            }
                            Action(if(r.playing) icons.Pause else icons.PlayArrow,"Play or pause"){app.player.toggle()}
                            Action(icons.SkipNext,"Next sentence"){app.player.step(1)}
                        }
                    }
                }
            }
        }
    }
}
