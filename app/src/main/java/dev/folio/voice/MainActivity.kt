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
    var importChoices by mutableStateOf<List<Pair<Uri,String>>>(emptyList())
    var importError by mutableStateOf<String?>(null)
    var importing by mutableStateOf(false)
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
            try { body() } catch(e:CancellationException){throw e}
            catch(e:Exception){importError=e.message ?: "Unable to open file"}
        }
    }
    fun open(id:String,at:Int?=null,play:Boolean=false) {
        if(!app.directory(id).resolve("0.txt").exists()){message("Add the original file again to reconnect this book."); return}
        app.player.open(id,play,at)
        nav(Page.Reader)
    }
    fun files(uris:List<Uri>){
        task {
            importing=true
            var count=0
            var failure=""
            var lastId:String?=null
            try {
            uris.forEach { u ->
                try {
                    runCatching {contentResolver.takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION)}
                    val id=app.importer.add(u)
                    count++
                    lastId=id
                } catch(e:CancellationException){throw e
                } catch(e:Exception){ failure=e.message ?: "Unreadable document" }
            }
            if(count==1 && uris.size==1) lastId?.let {open(it)}
            else if(failure.isNotBlank()) importError="$count of ${uris.size} added. $failure"
            else message("$count books added. Select Read or Listen in the library.")
            } finally {importing=false}
        }
    }
    fun scanFolder(uri:Uri)=task {
        runCatching {contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)}
        val uris=app.importer.scan(uri)
        importChoices=withContext(Dispatchers.IO){uris.map { u ->
            val name=runCatching {contentResolver.query(u,arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),null,null,null)?.use {if(it.moveToFirst()) it.getString(0) else null}}.getOrNull()
            u to (name ?: u.lastPathSegment.orEmpty())
        }}
        if(importChoices.isEmpty()) importError="No supported books were found in this folder. Choose an EPUB file, or a folder containing EPUB files."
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
val Dark=darkColorScheme(primary=Color(0xffb8ceff),onPrimary=Color(0xff102b52),primaryContainer=Color(0xff2f4874),
    onPrimaryContainer=Color(0xffe5edff),background=Color(0xff101114),surface=Color(0xff101114),
    surfaceContainer=Color(0xff22252c),surfaceVariant=Color(0xff30343e),onSurfaceVariant=Color(0xffc3c8d3),
    secondaryContainer=Color(0xff5b4168),onSecondaryContainer=Color(0xffffe8ff))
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
    val dark=when(p["theme"] ?: "Dark"){"Dark"->true;"Light"->false;else->isSystemInDarkTheme()}
    SideEffect {
        androidx.core.view.WindowCompat.getInsetsController(window,window.decorView).apply {
            isAppearanceLightStatusBars=!dark
            isAppearanceLightNavigationBars=!dark
        }
    }
    MaterialTheme(colorScheme=if(dark) Dark else Light){
        val r=reading
        val progress by app.importer.status.collectAsStateWithLifecycle()
        BackHandler(screen!=Page.Library){back()}
        Surface(Modifier.fillMaxSize()){
            Column(Modifier.safeDrawingPadding().imePadding()){
                if(screen!=Page.Reader) Row(Modifier.fillMaxWidth().background(colors.primaryContainer).padding(horizontal=10.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically){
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
                if(progress.isNotBlank() || importing){
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Hint(progress.ifBlank {"Preparing import…"},Modifier.padding(12.dp))
                }
                if(r.book!=null && screen in listOf(Page.Contents,Page.Sleep,Page.Learn)) ReadingTabs()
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
        importError?.let {error -> AlertDialog(onDismissRequest={importError=null},title={Text("Unable to complete import")},text={Text(error)},confirmButton={TextButton({importError=null}){Text("OK")}})}
        if(importChoices.isNotEmpty()) ImportSelection()
    }
}
@Composable fun MainActivity.ReadingTabs(){
    val pages=listOf(Page.Contents,Page.Reader,Page.Sleep,Page.Learn)
    TabRow(selectedTabIndex=pages.indexOf(screen).coerceAtLeast(0),containerColor=colors.primaryContainer){
        pages.forEach { target -> Tab(selected=screen==target,onClick={nav(target)},text={Text(if(target==Page.Reader) "Read" else if(target==Page.Learn) "Learn" else if(target==Page.Sleep) "Sleep" else "Contents",fontSize=12.sp)}) }
    }
}
@Composable private fun MainActivity.ImportSelection(){
    var selected by remember(importChoices){mutableStateOf(setOf<Uri>())}
    AlertDialog(onDismissRequest={importChoices=emptyList()},title={Text("Choose books to import")},text={
        Column {
            Text("${selected.size} of ${importChoices.size} selected",fontSize=13.sp)
            Row {TextButton({selected=importChoices.map {it.first}.toSet()}){Text("Select all")};TextButton({selected=emptySet()}){Text("Clear")}}
            LazyColumn(Modifier.heightIn(max=380.dp)) {items(importChoices,key={it.first.toString()}){(uri,name) ->
                Row(Modifier.fillMaxWidth().clickable {selected=if(uri in selected) selected-uri else selected+uri}.padding(vertical=5.dp),verticalAlignment=Alignment.CenterVertically){
                    Checkbox(uri in selected,{checked -> selected=if(checked) selected+uri else selected-uri})
                    Text(name,Modifier.weight(1f),fontSize=13.sp,maxLines=3,overflow=TextOverflow.Ellipsis)
                }
            }}
        }
    },confirmButton={TextButton({val chosen=importChoices.filter {it.first in selected}.map {it.first};importChoices=emptyList();files(chosen)},enabled=selected.isNotEmpty()){Text("Import selected")}},dismissButton={TextButton({importChoices=emptyList()}){Text("Cancel")}})
}
