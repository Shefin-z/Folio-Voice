package dev.folio.voice

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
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
    Library("Library"),Cover("Cover"),Reader("Reader"),Contents("Contents"),Voice("Narration"),Rules("Pronunciation"),
    Marks("Bookmarks"),Sleep("Sleep timer"),Settings("Settings"),Learn("Learn mode"),Appearance("Reading style"),Audio("Equalizer")
}
val readingPages=listOf(Page.Cover,Page.Contents,Page.Reader,Page.Sleep,Page.Learn)

class MainActivity:ComponentActivity(){
    val app get()=application as Folio
    var screen by mutableStateOf(Page.Library)
    val stack=mutableListOf<Page>()
    var importChoices by mutableStateOf<List<Pair<Uri,String>>>(emptyList())
    var importError by mutableStateOf<String?>(null)
    var importing by mutableStateOf(false)
    var previewChapter by mutableStateOf<Chapter?>(null)
    fun browseChapter(chapter:Chapter){
        previewChapter=chapter.takeUnless {it.start==app.player.state.value.chapter?.start}
        nav(Page.Reader)
    }
    var fullScreen by mutableStateOf(false)
    var originalPdf by mutableStateOf(false)
    fun nav(to:Page){
        if(screen==to) return
        fullScreen=false
        if(to==Page.Library){
            previewChapter=null
            stack.clear()
        }
        else if(to==Page.Reader || (to in readingPages && app.player.state.value.book!=null)){
            stack.clear()
            stack.add(Page.Library)
        }
        else stack.add(screen)
        screen=to
    }
    fun back(){
        screen=stack.removeLastOrNull() ?: Page.Library
        if(screen==Page.Library) previewChapter=null
    }
    fun message(s:String){Toast.makeText(this,s,Toast.LENGTH_LONG).show()}
    fun task(body:suspend ()->Unit) {
        app.scope.launch {
            try { body() } catch(e:CancellationException){throw e}
            catch(e:Exception){importError=e.message ?: "Unable to open file"}
        }
    }
    fun open(id:String,at:Int?=null,play:Boolean=false) {
        if(!app.directory(id).resolve("0.txt").exists()){message("Add the original file again to reconnect this book."); return}
        previewChapter=null
        if(app.player.state.value.book?.id!=id) originalPdf=false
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
        if(i.getBooleanExtra("reader",false)){
            previewChapter=null
            nav(Page.Reader)
        }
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
            fullScreen=savedInstanceState.getBoolean("fullScreen")
            screen=Page.valueOf(savedInstanceState.getString("screen","Library"))
            savedInstanceState.getStringArrayList("stack")?.forEach { stack.add(Page.valueOf(it)) }
        }
        setContent { Home() }
    }
    override fun onSaveInstanceState(outState:Bundle){
        outState.putBoolean("fullScreen",fullScreen)
        outState.putString("screen",screen.name)
        outState.putStringArrayList("stack",ArrayList(stack.map { it.name }))
        super.onSaveInstanceState(outState)
    }
}
val Light=lightColorScheme(
    primary=Color(0xff236d62),onPrimary=Color.White,primaryContainer=Color(0xffe8edf2),
    onPrimaryContainer=Color(0xff212933),background=Color(0xfff6f7f8),surface=Color(0xfffafbfc),
    onSurface=Color(0xff27313b),surfaceVariant=Color(0xffd9e0e5),onSurfaceVariant=Color(0xff626e7a),
    surfaceContainer=Color.White,secondaryContainer=Color(0xffded4ee),onSecondaryContainer=Color(0xff27313b),
    tertiaryContainer=Color(0xffe0eeeb),onTertiaryContainer=Color(0xff236d62),outline=Color(0xffd9e0e5))
val Dark=darkColorScheme(
    primary=Color(0xff91d5c8),onPrimary=Color(0xff183c38),primaryContainer=Color(0xff252f3b),
    onPrimaryContainer=Color(0xffedf0f2),background=Color(0xff171b21),surface=Color(0xff171b21),
    onSurface=Color(0xffe6e9ed),surfaceVariant=Color(0xff353e48),onSurfaceVariant=Color(0xffa2adba),
    surfaceContainer=Color(0xff212831),secondaryContainer=Color(0xff514363),onSecondaryContainer=Color(0xffedf0f2),
    tertiaryContainer=Color(0xff263e40),onTertiaryContainer=Color(0xff91d5c8),outline=Color(0xff353e48))
val activity @Composable get()=LocalActivity.current as MainActivity
val colors @Composable get()=MaterialTheme.colorScheme
val icons get()=Icons.Default
val options @Composable get()=activity.app.options.collectAsStateWithLifecycle().value
val player @Composable get()=activity.app.player
val reading @Composable get()=player.state.collectAsStateWithLifecycle().value
@Composable private fun MainActivity.chrome()=app.player.chromeState.collectAsStateWithLifecycle().value
@Composable fun Action(icon:ImageVector,label:String,enabled:Boolean=true,click:()->Unit) {
    IconButton(onClick=click,enabled=enabled){Icon(icon,label)}
}
@Composable fun FolioProgress(progress:Float,modifier:Modifier=Modifier,track:Color=colors.surfaceVariant) {
    val amount=progress.coerceIn(0f,1f)
    Box(modifier.height(3.dp).clip(RoundedCornerShape(2.dp)).background(track)
        .semantics {progressBarRangeInfo=ProgressBarRangeInfo(amount,0f..1f)}){
        Box(Modifier.fillMaxWidth(amount).fillMaxHeight().background(colors.primary))
    }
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
        val r=chrome()
        val progress by app.importer.status.collectAsStateWithLifecycle()
        var lastChapter by remember {mutableStateOf<Pair<String,Int>?>(null)}
        LaunchedEffect(r.book?.id,r.chapter?.start){
            val next=r.book?.id?.let {id -> r.chapter?.start?.let {id to it}}
            if(next!=null && lastChapter?.first==next.first && lastChapter!=next && p.on("flip")){
                runCatching {android.media.MediaPlayer.create(this@Home,R.raw.page,
                    android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),0)?.apply {setOnCompletionListener {it.release()};start()}}
            }
            lastChapter=next
        }
        val inReader=r.book!=null && screen in readingPages
        val folder=rememberLauncherForActivityResult(OpenDocumentTree()){it?.let(::scanFolder)}
        val immersive=inReader && screen==Page.Reader && fullScreen
        DisposableEffect(immersive){
            val bars=androidx.core.view.WindowCompat.getInsetsController(window,window.decorView)
            val types=androidx.core.view.WindowInsetsCompat.Type.systemBars()
            val previous=bars.systemBarsBehavior
            if(immersive){
                bars.systemBarsBehavior=androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                bars.hide(types)
            }
            onDispose {if(immersive){bars.show(types);bars.systemBarsBehavior=previous}}
        }
        BackHandler(screen!=Page.Library){if(fullScreen) fullScreen=false else back()}
        Surface(Modifier.fillMaxSize()){
            Column(Modifier.safeDrawingPadding().imePadding()){
                when {
                    inReader && !immersive -> {ReadingToolbar();ReadingTabs()}
                    screen!=Page.Reader -> Row(
                        Modifier.fillMaxWidth().height(54.dp).background(colors.primaryContainer).padding(horizontal=8.dp),
                        verticalAlignment=Alignment.CenterVertically
                    ){
                        if(screen==Page.Library){
                            Icon(icons.GraphicEq,null,tint=colors.primary,modifier=Modifier.padding(start=6.dp))
                            Text("Library",Modifier.weight(1f).padding(start=8.dp),fontWeight=FontWeight.SemiBold,fontSize=18.sp)
                            Action(icons.FolderOpen,"Scan a folder"){folder.launch(null)}
                            Action(icons.RecordVoiceOver,"Narration"){nav(Page.Voice)}
                            Action(icons.Settings,"Settings"){nav(Page.Settings)}
                        } else {
                            Action(Icons.AutoMirrored.Filled.ArrowBack,"Back"){back()}
                            Text(screen.label,Modifier.weight(1f),fontSize=18.sp,fontWeight=FontWeight.SemiBold)
                            Action(icons.LibraryBooks,"Library"){nav(Page.Library)}
                        }
                    }
                }
                if(progress.isNotBlank() || importing){
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Hint(progress.ifBlank {"Preparing import…"},Modifier.padding(12.dp))
                }
                if(r.error!=null) Row(Modifier.fillMaxWidth().background(colors.errorContainer).padding(start=16.dp),verticalAlignment=Alignment.CenterVertically){
                    Text(r.error,Modifier.weight(1f),color=colors.onErrorContainer)
                    Action(icons.Close,"Dismiss"){app.player.fail(null)}
                }
                val swipe=if(inReader && !immersive && !(screen==Page.Reader && originalPdf)) Modifier.pointerInput(screen){
                    var distance=0f
                    detectHorizontalDragGestures(
                        onDragStart={distance=0f},
                        onHorizontalDrag={change,amount -> change.consume();distance+=amount},
                        onDragEnd={
                            if(kotlin.math.abs(distance)>72.dp.toPx()){
                                val next=readingPages.indexOf(screen)+(if(distance<0) 1 else -1)
                                readingPages.getOrNull(next)?.let(::nav)
                            }
                        }
                    )
                } else Modifier
                Box(Modifier.weight(1f).fillMaxWidth().then(swipe)){
                    when(screen){
                        Page.Library -> LibraryView()
                        Page.Reader -> ReaderView()
                        Page.Cover -> BookCoverView()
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
                    if(inReader) FloatingPlay(Modifier.align(Alignment.BottomEnd).padding(end=17.dp,bottom=16.dp))
                }
                if(!inReader && screen!=Page.Reader && r.book!=null && (screen!=Page.Library || r.playing)) {
                    Surface(color=colors.surfaceContainer,shape=RoundedCornerShape(10.dp),modifier=Modifier.padding(horizontal=10.dp,vertical=6.dp)){
                        Row(Modifier.fillMaxWidth().clickable { nav(Page.Reader) }.padding(horizontal=12.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
                            Column(Modifier.weight(1f)){
                                Text(r.book.title,maxLines=1,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.SemiBold,fontSize=13.sp)
                                Text(r.chapter?.title.orEmpty(),fontSize=11.sp,maxLines=1,overflow=TextOverflow.Ellipsis,color=colors.onSurfaceVariant)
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

@Composable fun MainActivity.FloatingPlay(modifier:Modifier=Modifier){
    val playing by app.player.playingState.collectAsStateWithLifecycle()
    val bookId=chrome().book?.id
    val preview=previewChapter?.takeIf {screen==Page.Reader && it.book==bookId}
    val controlsPlaying=playing && preview==null
    val notify=rememberLauncherForActivityResult(RequestPermission()){}
    var asked by rememberSaveable {mutableStateOf(false)}
    FloatingActionButton(
        onClick={
            if(!controlsPlaying && !asked && Build.VERSION.SDK_INT>=33 &&
                androidx.core.content.ContextCompat.checkSelfPermission(this,android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
                asked=true;notify.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
            if(preview!=null){
                previewChapter=null
                app.player.seek(preview.start,true)
            } else app.player.toggle()
        },
        shape=CircleShape,
        containerColor=Color(0xfff08b7b),
        contentColor=Color(0xff281b1a),
        modifier=modifier.size(54.dp).alpha(if(controlsPlaying) .45f else 1f),
        elevation=FloatingActionButtonDefaults.elevation(defaultElevation=3.dp)
    ){
        Icon(if(controlsPlaying) icons.Pause else icons.PlayArrow,if(controlsPlaying) "Pause" else "Play",Modifier.size(25.dp))
    }
}

@Composable fun MainActivity.ReadingToolbar(){
    val r=chrome()
    val book=r.book ?: return
    val n=player
    var menu by remember {mutableStateOf(false)}
    var mark by remember {mutableStateOf<Int?>(null)}
    @Composable fun tool(icon:ImageVector,label:String,click:()->Unit){
        IconButton(click,modifier=Modifier.size(35.dp)){Icon(icon,label,Modifier.size(20.dp))}
    }
    Row(Modifier.fillMaxWidth().height(54.dp).background(colors.primaryContainer).padding(horizontal=8.dp),
        verticalAlignment=Alignment.CenterVertically){
        tool(Icons.AutoMirrored.Filled.ArrowBack,"Library"){nav(Page.Library)}
        Text(book.title,Modifier.weight(1f).padding(horizontal=4.dp),maxLines=1,overflow=TextOverflow.Ellipsis,
            fontWeight=FontWeight.SemiBold,fontSize=16.sp)
        tool(icons.GraphicEq,"Narration"){nav(Page.Voice)}
        tool(icons.BookmarkAdd,"Add bookmark"){mark=n.state.value.pos}
        tool(icons.TextFields,"Reading style"){nav(Page.Appearance)}
        Box{
            tool(icons.MoreVert,"More"){menu=true}
            DropdownMenu(menu,{menu=false}){
                if(screen==Page.Reader) DropdownMenuItem({Text("Full screen")},{menu=false;fullScreen=true},
                    leadingIcon={Icon(icons.Fullscreen,null)})
                DropdownMenuItem({Text("Previous sentence")},{menu=false;previewChapter=null;n.step(-1)})
                DropdownMenuItem({Text("Next sentence")},{menu=false;previewChapter=null;n.step(1)})
                DropdownMenuItem({Text("Rewind 30 seconds")},{menu=false;previewChapter=null;n.skip(-1)})
                DropdownMenuItem({Text("Forward 30 seconds")},{menu=false;previewChapter=null;n.skip(1)})
                if(r.chapter?.page?.let {it>=0}==true) DropdownMenuItem(
                    {Text(if(originalPdf) "Text reflow" else "Original PDF")},{menu=false;originalPdf=!originalPdf;nav(Page.Reader)})
                listOf(Page.Marks,Page.Rules,Page.Audio,Page.Settings).forEach {target ->
                    DropdownMenuItem({Text(target.label)},{menu=false;nav(target)})
                }
                DropdownMenuItem({Text("Stop playback")},{menu=false;n.stop()})
            }
        }
    }
    mark?.let {pos ->
        InputDialog("New bookmark","Sentence ${pos+1}","Save",{mark=null}){
            task {app.dao.save(Mark(book=book.id,pos=pos,note=it))};mark=null
        }
    }
}

@Composable fun MainActivity.ReadingTabs(){
    Row(Modifier.fillMaxWidth().background(colors.primaryContainer).padding(start=9.dp,end=9.dp,bottom=8.dp,top=4.dp),
        horizontalArrangement=Arrangement.spacedBy(3.dp)){
        readingPages.forEach {target ->
            val active=screen==target
            Box(Modifier.weight(1f).height(34.dp).clip(RoundedCornerShape(7.dp))
                .background(if(active) colors.tertiaryContainer else Color.Transparent)
                .selectable(selected=active,role=Role.Tab,onClick={nav(target)}),contentAlignment=Alignment.Center){
                Text(when(target){Page.Reader->"Read";Page.Sleep->"Sleep";Page.Learn->"Learn";else->target.label},
                    fontSize=12.sp,color=if(active) colors.primary else colors.onSurfaceVariant,
                    fontWeight=if(active) FontWeight.SemiBold else FontWeight.Normal,maxLines=1)
            }
        }
    }
    HorizontalDivider(color=colors.surfaceVariant)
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
