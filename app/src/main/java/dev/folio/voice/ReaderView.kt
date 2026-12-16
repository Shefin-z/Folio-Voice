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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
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

import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import android.media.MediaPlayer
import androidx.core.content.ContextCompat

@OptIn(ExperimentalFoundationApi::class)
@Composable fun MainActivity.ReaderView(){
    val n=player
    val r=reading
    val p=options
    val book=r.book
    val c=r.chapter
    if(r.loading){
        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){Column(horizontalAlignment=Alignment.CenterHorizontally){CircularProgressIndicator();Text("Opening book…",Modifier.padding(16.dp))}}
        return
    }
    if(book==null || c==null){
        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){TextButton({nav(Page.Library)}){Text("Open library")}}
        return
    }
    val voices by n.speech.catalog.collectAsStateWithLifecycle()
    val speed=p.num("speed."+speechLanguage(book.lang,p,voices),100)
    val chapterSeconds = remember(r.pos,r.done,r.lines,r.chapters,speed) { r.seconds(speed,false) }
    val bookSeconds = remember(r.pos,r.done,r.lines,r.chapters,speed) { r.seconds(speed,true) }
    val timer by n.timer.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    var mark by remember { mutableStateOf<Int?>(null) }
    var selected by remember { mutableStateOf<Int?>(null) }
    var layout by rememberSaveable(book.id){mutableStateOf(false)}
    val notify=rememberLauncherForActivityResult(RequestPermission()){}
    var asked by rememberSaveable { mutableStateOf(false) }
    val sepia=p.on("sepia")
    val bg=if(sepia) Color(0xfff7e8ca) else colors.surface
    val ink=if(sepia) Color(0xff3c3024) else colors.onSurface
    var previous by remember(book.id) { mutableIntStateOf(c.start) }
    LaunchedEffect(c.start){
        if(previous!=c.start && p.on("flip")){
            runCatching { MediaPlayer.create(this@ReaderView,R.raw.page)?.apply { setOnCompletionListener { it.release() }; start() } }
        }
        previous=c.start
    }
    Column(Modifier.fillMaxSize()){
        Row(Modifier.fillMaxWidth().background(colors.primaryContainer).padding(horizontal=4.dp),verticalAlignment=Alignment.CenterVertically){
            Action(Icons.AutoMirrored.Filled.ArrowBack,"Library"){nav(Page.Library)}
            Text(book.title,Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.SemiBold)
            Action(icons.BookmarkAdd,"Add bookmark"){mark=r.pos}
            Action(icons.TextFields,"Reading style"){nav(Page.Appearance)}
            Box{
                Action(icons.MoreVert,"More"){menu=true}
                DropdownMenu(menu,{menu=false}){
                    if(c.page>=0) DropdownMenuItem({Text(if(layout) "Text reflow" else "Original PDF")},{menu=false;layout=!layout})
                    listOf(Page.Marks,Page.Rules,Page.Learn,Page.Audio,Page.Settings).forEach { page ->
                        DropdownMenuItem({Text(page.label)},{menu=false;nav(page)})
                    }
                    DropdownMenuItem({Text("Stop playback")},{menu=false;n.stop()})
                }
            }
        }
        ReadingTabs()
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            Action(icons.FirstPage,"Previous chapter",r.chapters.any { !it.excluded && it.start<c.start }){n.chapter(-1)}
            Text(c.title,Modifier.weight(1f).clickable { nav(Page.Contents) }.padding(vertical=10.dp),color=colors.primary,maxLines=1,textAlign=TextAlign.Center,overflow=TextOverflow.Ellipsis)
            Action(icons.LastPage,"Next chapter",r.chapters.any { !it.excluded && it.start>c.start }){n.chapter(1)}
        }
        Box(Modifier.fillMaxWidth().weight(1f).background(bg),contentAlignment=Alignment.TopCenter){
            if(layout && c.page>=0) {
                val image by produceState<ImageBitmap?>(null,book.id,c.page){
                    value=withContext(Dispatchers.IO){ runCatching {pageBitmap(app.directory(book.id).resolve("page.pdf"),c.page).asImageBitmap()}.getOrNull() }
                }
                var zoom by remember(c.page){mutableFloatStateOf(1f)}
                var offset by remember(c.page){mutableStateOf(androidx.compose.ui.geometry.Offset.Zero)}
                image?.let {
                    Image(it,c.title,Modifier.fillMaxSize().clip(RectangleShape).pointerInput(c.page){
                        detectTransformGestures { _,pan,z,_ ->
                            zoom=(zoom*z).coerceIn(1f,4f)
                            val x=size.width*(zoom-1)/2
                            val y=size.height*(zoom-1)/2
                            offset=androidx.compose.ui.geometry.Offset((offset.x+pan.x).coerceIn(-x,x),(offset.y+pan.y).coerceIn(-y,y))
                        }
                    }.graphicsLayer(scaleX=zoom,scaleY=zoom,translationX=offset.x,translationY=offset.y))
                }
            } else key(book.id,c.start){
                val list=rememberLazyListState(r.index)
                val haptic=LocalHapticFeedback.current
                LaunchedEffect(r.pos,p.on("scroll",true)){
                    if(p.on("scroll",true)){
                        val view=list.layoutInfo
                        val item=view.visibleItemsInfo.find { it.index==r.index }
                        if(item==null || item.offset+item.size>view.viewportEndOffset-30 || item.offset<0)
                            list.animateScrollToItem(r.index,-view.viewportEndOffset/5)
                    }
                }
                LazyColumn(Modifier.widthIn(max=760.dp).fillMaxSize(),state=list,contentPadding=PaddingValues(horizontal=15.dp,vertical=18.dp)){
                    itemsIndexed(r.lines){i,s ->
                        val pos=i+c.start
                        val active=p.on("highlight",true) && pos==r.pos
                        val font=p.num("font",20)
                        val color by animateColorAsState(if(active) colors.secondaryContainer else Color.Transparent,label="Highlight")
                        Text(s.ifBlank { "No text detected on this page. Open the original PDF from the menu." },
                            Modifier.fillMaxWidth().padding(vertical=(p.num("gap",8)/2).dp).clip(RoundedCornerShape(12.dp))
                                .background(color).combinedClickable(onClick={n.seek(pos)},onLongClick={ haptic.performHapticFeedback(HapticFeedbackType.LongPress);selected=pos },
                                    onLongClickLabel="Read or bookmark").padding(horizontal=10.dp,vertical=4.dp),
                            fontFamily=if(p.on("sans")) FontFamily.SansSerif else FontFamily.Serif,fontSize=font.sp,
                            lineHeight=(font*p.num("line",150)/100f).sp,color=if(active) colors.onSecondaryContainer else ink)
                    }
                    if(c.start+c.size<book.count) item { TextButton({n.chapter(1)}){Text("Next chapter")} }
                }
            }
        }
        Surface(tonalElevation=3.dp,shadowElevation=8.dp,shape=RoundedCornerShape(topStart=26.dp,topEnd=26.dp)){
            Column(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=8.dp),horizontalAlignment=Alignment.CenterHorizontally){
                if(r.waiting) TextButton(n::proceed){Text("Your turn  ·  Continue")}
                else if(p.on("learn") && r.playing) Hint("Repetition ${r.turn} of ${p.num("reps",2)}")
                LinearProgressIndicator(progress={r.progress},modifier=Modifier.fillMaxWidth().padding(top=6.dp))
                Row(Modifier.fillMaxWidth().padding(top=5.dp),horizontalArrangement=Arrangement.SpaceBetween){
                    Text(if(r.done) "Finished" else "${(r.progress*100).toInt()}%  ·  ~${estimate(bookSeconds)} left",fontSize=12.sp)
                    Text("${r.index+1} / ${c.size}  ·  ~${estimate(chapterSeconds)}",fontSize=12.sp)
                }
                Row(Modifier.fillMaxWidth().padding(top=6.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceEvenly){
                    Action(icons.SkipPrevious,"Previous sentence"){n.step(-1)}
                    Action(icons.Replay30,"Rewind 30 seconds"){n.skip(-1)}
                    FloatingActionButton(onClick={
                        if(!asked && Build.VERSION.SDK_INT>=33 && ContextCompat.checkSelfPermission(this@ReaderView,android.Manifest.permission.POST_NOTIFICATIONS)!=0){
                            asked=true; notify.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        }
                        n.toggle()
                    },shape=CircleShape,containerColor=Color(0xffc62828),contentColor=Color.White,modifier=Modifier.size(64.dp)){
                        Icon(if(r.playing) icons.Pause else icons.PlayArrow,if(r.playing) "Pause" else "Play",Modifier.size(36.dp))
                    }
                    Action(icons.Forward30,"Forward 30 seconds"){n.skip(1)}
                    Action(icons.SkipNext,"Next sentence"){n.step(1)}
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
                    TextButton({nav(Page.Contents)}){Icon(Icons.AutoMirrored.Filled.List,null);Text(" Chapters",fontSize=12.sp)}
                    TextButton({nav(Page.Voice)}){Icon(icons.GraphicEq,null);Text(" ${speed/100f}×",fontSize=12.sp)}
                    TextButton({nav(Page.Sleep)}){Icon(icons.Bedtime,null);Text(if(timer>0) " "+clock(timer) else " Sleep",fontSize=12.sp)}
                }
            }
        }
    }
    selected?.let { pos ->
        AlertDialog({selected=null},title={Text("Sentence ${pos+1}")},confirmButton={TextButton({selected=null;n.seek(pos,true)}){Text("Read from here")}},
            dismissButton={TextButton({mark=pos;selected=null}){Text("Bookmark")}})
    }
    mark?.let { pos ->
        InputDialog("New bookmark","Sentence ${pos+1}","Save",{mark=null}){
            task {app.dao.save(Mark(book=book.id,pos=pos,note=it))};mark=null
        }
    }
}
@Composable fun MainActivity.Contents(){
    val r=reading
    val n=player
    val speed=options.num("speed."+n.lang,100)
    val activeStart = r.chapter?.start
    val activeIndex = r.chapters.indexOfFirst {it.start == activeStart}
    val state = rememberLazyListState(activeIndex.coerceAtLeast(0))
    LaunchedEffect(r.book?.id, activeIndex) {
        if (activeIndex >= 0) state.scrollToItem(activeIndex)
    }
    Column {
        Hint("Check the chapters to narrate. Unchecked chapters are skipped.",Modifier.padding(horizontal=20.dp,vertical=10.dp))
        LazyColumn(state=state){
            itemsIndexed(r.chapters,key={_,chapter -> chapter.start}){i,c ->
                val current=c.start==activeStart
                Row(Modifier.fillMaxWidth().background(if(current) colors.secondaryContainer else Color.Transparent)
                    .semantics { selected=current }.clickable {n.seek(c.start);nav(Page.Reader)}.padding(12.dp),verticalAlignment=Alignment.CenterVertically){
                    Text((i+1).toString(),Modifier.width(42.dp),textAlign=TextAlign.Center)
                    Column(Modifier.weight(1f)){
                        if(current) Text("Currently reading",color=colors.onSecondaryContainer,fontWeight=FontWeight.Bold)
                        Text(c.title,fontWeight=FontWeight.SemiBold)
                        val left=if(current) c.size-r.index else c.size
                        Hint((if(current) "${100*r.index/c.size}% · " else "")+"~"+estimate((left*450L/speed.coerceAtLeast(1)).toInt()))
                    }
                    Checkbox(!c.excluded,{n.include(c,it)})
                }
            }
        }
    }
}
@Composable fun MainActivity.Bookmarks(){
    val r=reading
    val marks by remember { app.dao.marks() }.collectAsStateWithLifecycle(emptyList())
    val books by remember { app.dao.books() }.collectAsStateWithLifecycle(emptyList())
    var editing by remember { mutableStateOf<Mark?>(null) }
    var all by remember { mutableStateOf(r.book==null) }
    val shown=marks.filter { all || it.book==r.book?.id }
    LazyColumn(contentPadding=PaddingValues(16.dp)){
        if(r.book!=null) item { FilterChip(all,{all=!all},{Text("All books")}) }
        if(shown.isEmpty()) item {Hint("Tap the bookmark icon in the reader to save a sentence.")}
        items(shown,key={it.id}){m ->
            Row(Modifier.fillMaxWidth().clickable {open(m.book,m.pos)}.padding(vertical=10.dp),verticalAlignment=Alignment.CenterVertically){
                Column(Modifier.weight(1f)){Text(m.note);Hint("${books.find { it.id==m.book }?.title} · ${m.pos+1}")}
                Action(icons.Edit,"Edit"){editing=m}
                Action(icons.Delete,"Delete"){task {app.dao.delete(m)}}
            }
        }
    }
    editing?.let { m -> InputDialog("Bookmark note",m.note,"Save",{editing=null}){task {app.dao.save(m.copy(note=it))};editing=null} }
}
