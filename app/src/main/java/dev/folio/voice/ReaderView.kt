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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import android.media.MediaPlayer
import androidx.core.content.ContextCompat

private data class TextFrame(
    val book:Book?,val chapters:List<Chapter>,val lines:List<String>,
    val pos:Int,val waiting:Boolean,val loading:Boolean
){
    val chapter get()=chapters.at(pos)
    val index get()=pos-(chapter?.start ?: 0)
}
private fun Reading.textFrame()=TextFrame(book,chapters,lines,pos,waiting,loading)
private class ParagraphLayout {var result:TextLayoutResult?=null}

@OptIn(ExperimentalFoundationApi::class)
@Composable fun MainActivity.ReaderView(){
    val n=player
    val textFlow=remember(n){n.state.map {it.textFrame()}.distinctUntilChanged()}
    val r by textFlow.collectAsStateWithLifecycle(n.state.value.textFrame())
    val p=options
    val book=r.book
    val chapter=r.chapter
    if(r.loading){
        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){
            Column(horizontalAlignment=Alignment.CenterHorizontally){
                CircularProgressIndicator()
                Text("Opening book…",Modifier.padding(16.dp))
            }
        }
        return
    }
    if(book==null || chapter==null){
        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){TextButton({nav(Page.Library)}){Text("Open library")}}
        return
    }
    var mark by remember {mutableStateOf<Int?>(null)}
    var selected by remember {mutableStateOf<Int?>(null)}
    val sepia=p.on("sepia")
    val bg=if(sepia) Color(0xfff4e7d0) else colors.surface
    val ink=if(sepia) Color(0xff3e3127) else colors.onSurface
    val highlight=if(sepia) Color(0xffd7c1e2) else colors.secondaryContainer
    val chapterIndex=remember(r.chapters,chapter.start){r.chapters.binarySearchBy(chapter.start){it.start}}
    val canPrevious=remember(r.chapters,chapter.start){r.chapters.any {!it.excluded && it.start<chapter.start}}
    val canNext=remember(r.chapters,chapter.start){r.chapters.any {!it.excluded && it.start>chapter.start}}
    Column(Modifier.fillMaxSize().background(bg)){
        Row(Modifier.fillMaxWidth().height(40.dp).padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically){
            IconButton({n.chapter(-1)},enabled=canPrevious,modifier=Modifier.size(34.dp)){
                Icon(icons.FirstPage,"Previous chapter",Modifier.size(19.dp))
            }
            Text("${chapterIndex+1}. ${chapter.title}",Modifier.weight(1f).clickable {nav(Page.Contents)}.padding(vertical=8.dp),
                color=colors.primary,maxLines=1,textAlign=TextAlign.Center,overflow=TextOverflow.Ellipsis,fontSize=12.sp)
            IconButton({n.chapter(1)},enabled=canNext,modifier=Modifier.size(34.dp)){
                Icon(icons.LastPage,"Next chapter",Modifier.size(19.dp))
            }
        }
        HorizontalDivider(color=colors.surfaceVariant)
        if(r.waiting) TextButton(n::proceed,Modifier.fillMaxWidth()){Text("Your turn · Continue")}
        Box(Modifier.fillMaxWidth().weight(1f),contentAlignment=Alignment.TopCenter){
            if(originalPdf && chapter.page>=0){
                val image by produceState<ImageBitmap?>(null,book.id,chapter.page){
                    value=withContext(Dispatchers.IO){runCatching {pageBitmap(app.directory(book.id).resolve("page.pdf"),chapter.page).asImageBitmap()}.getOrNull()}
                }
                var zoom by remember(chapter.page){mutableFloatStateOf(1f)}
                var offset by remember(chapter.page){mutableStateOf(androidx.compose.ui.geometry.Offset.Zero)}
                image?.let {
                    Image(it,chapter.title,Modifier.fillMaxSize().clip(RectangleShape).pointerInput(chapter.page){
                        detectTransformGestures { _,pan,z,_ ->
                            zoom=(zoom*z).coerceIn(1f,4f)
                            val x=size.width*(zoom-1)/2
                            val y=size.height*(zoom-1)/2
                            offset=androidx.compose.ui.geometry.Offset((offset.x+pan.x).coerceIn(-x,x),(offset.y+pan.y).coerceIn(-y,y))
                        }
                    }.graphicsLayer(scaleX=zoom,scaleY=zoom,translationX=offset.x,translationY=offset.y))
                }
            } else key(book.id,chapter.start){
                val titleLine=r.lines.firstOrNull()?.trim()==chapter.title.trim()
                val paragraphCount=if(titleLine) 1+(r.lines.size-1+2)/3 else (r.lines.size+2)/3
                val group=if(titleLine && r.index>0) 1+(r.index-1)/3 else if(titleLine) 0 else r.index/3
                val list=rememberLazyListState((group+1).coerceAtMost(paragraphCount))
                val follow=p.on("scroll",true)
                val font=p.num("font",17)
                val fontFamily=if(p.on("sans",true)) FontFamily.SansSerif else FontFamily.Serif
                val spacing=p.num("line",145)
                val paragraphGap=p.num("gap",14)
                LaunchedEffect(group,follow){
                    val item=group+1
                    if(follow && list.layoutInfo.visibleItemsInfo.none {it.index==item})
                        list.scrollToItem(item)
                }
                LazyColumn(Modifier.widthIn(max=760.dp).fillMaxSize(),state=list,
                    contentPadding=PaddingValues(start=15.dp,end=15.dp,top=20.dp,bottom=88.dp)){
                    item {
                        if(!titleLine){
                            Text(chapter.title,Modifier.padding(bottom=18.dp),fontSize=20.sp,fontWeight=FontWeight.SemiBold,color=ink)
                        }
                    }
                    items(paragraphCount,key={it}){i ->
                        val heading=titleLine && i==0
                        val offset=if(titleLine && i>0) 1+(i-1)*3 else i*3
                        val lines=remember(r.lines,offset,heading){
                            r.lines.subList(offset,minOf(r.lines.size,offset+if(heading) 1 else 3))
                        }
                        val start=chapter.start+offset
                        val active=(r.pos-start).takeIf {it in lines.indices} ?: -1
                        ReadingParagraph(lines,start,active,highlight,ink,p.on("highlight",true),
                            follow,if(heading) 20 else font,fontFamily,spacing,if(heading) 18 else paragraphGap,heading,
                            onSelect={n.seek(it)},onLongPress={selected=it})
                    }
                    if(canNext) item {TextButton({n.chapter(1)}){Text("Next chapter →")}}
                }
            }
        }
    }
    selected?.let {pos ->
        AlertDialog({selected=null},title={Text("Reading position")},
            confirmButton={TextButton({selected=null;n.seek(pos,true)}){Text("Read from here")}},
            dismissButton={TextButton({mark=pos;selected=null}){Text("Bookmark")}})
    }
    mark?.let {pos ->
        InputDialog("New bookmark","Sentence ${pos+1}","Save",{mark=null}){
            task {app.dao.save(Mark(book=book.id,pos=pos,note=it))};mark=null
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable private fun ReadingParagraph(
    lines:List<String>,start:Int,selected:Int,highlight:Color,ink:Color,showHighlight:Boolean,
    follow:Boolean,font:Int,family:FontFamily,spacing:Int,gap:Int,heading:Boolean,onSelect:(Int)->Unit,onLongPress:(Int)->Unit
){
    val displayed=remember(lines){lines.map {it.ifBlank {"No text detected on this page. Open the original PDF from the menu."}}}
    val starts=remember(displayed){
        var offset=0
        displayed.map {line -> offset.also {offset+=line.length+1}}
    }
    val text=remember(displayed,selected,showHighlight,highlight){
        buildAnnotatedString {
            displayed.forEachIndexed {i,line ->
                if(i>0) append(" ")
                if(showHighlight && i==selected) withStyle(SpanStyle(background=highlight)){append(line)}
                else append(line)
            }
        }
    }
    val layout=remember {ParagraphLayout()}
    var measured by remember {mutableStateOf(false)}
    val relocation=remember {BringIntoViewRequester()}
    val haptic=LocalHapticFeedback.current
    val select by rememberUpdatedState(onSelect)
    val longPress by rememberUpdatedState(onLongPress)
    LaunchedEffect(selected,follow,measured,font,spacing){
        val result=layout.result
        if(follow && selected in displayed.indices && result!=null){
            val first=starts[selected]
            val last=first+displayed[selected].length
            val bounds=result.getPathForRange(first,last).getBounds()
            relocation.bringIntoView(bounds)
        }
    }
    Text(text,
        Modifier.fillMaxWidth().padding(bottom=gap.dp).bringIntoViewRequester(relocation)
            .pointerInput(start,displayed){
                fun sentenceAt(tap:androidx.compose.ui.geometry.Offset):Int? {
                    val result=layout.result ?: return null
                    val offset=result.getOffsetForPosition(tap)
                    return start+starts.indexOfLast {it<=offset}.coerceAtLeast(0)
                }
                detectTapGestures(
                    onTap={tap -> sentenceAt(tap)?.let(select)},
                    onLongPress={tap -> sentenceAt(tap)?.let {haptic.performHapticFeedback(HapticFeedbackType.LongPress);longPress(it)}}
                )
            }
            .semantics {
                customActions=displayed.indices.map {i ->
                    CustomAccessibilityAction("Read sentence ${start+i+1}"){select(start+i);true}
                }
            },
        fontFamily=family,fontSize=font.sp,letterSpacing=0.sp,lineHeight=(font*spacing/100f).sp,color=ink,
        fontWeight=if(heading) FontWeight.SemiBold else FontWeight.Normal,
        onTextLayout={layout.result=it;measured=true})
}

@Composable fun MainActivity.BookCoverView(){
    val r=reading
    val b=r.book ?: return
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start=24.dp,end=24.dp,top=28.dp,bottom=88.dp),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)){
        Cover(b,230,fit=true)
        Text(b.title,fontFamily=FontFamily.Serif,fontWeight=FontWeight.SemiBold,fontSize=23.sp,textAlign=TextAlign.Center)
        if(b.author.isNotBlank()) Hint(b.author)
        Hint("${r.chapters.size} chapters · ${(r.progress*100).toInt()}% complete")
        FolioProgress(r.progress,Modifier.fillMaxWidth(.8f))
        Button({nav(Page.Reader)},shape=RoundedCornerShape(9.dp)){Text("Continue reading");Spacer(Modifier.width(8.dp));Icon(Icons.AutoMirrored.Filled.ArrowForward,null,Modifier.size(18.dp))}
    }
}

@Composable fun MainActivity.Contents(){
    val r=reading
    val n=player
    val book=r.book ?: return
    val activeIndex=r.chapters.binarySearchBy(r.chapter?.start ?: -1){it.start}
    val completeStored=remember(r.chapters){r.chapters.count {it.readCount==it.size}}
    val activeChapter=r.chapter
    val completed=completeStored+if(activeChapter!=null && activeChapter.readCount<activeChapter.size && r.activeRead==activeChapter.size) 1 else 0
    val state=rememberLazyListState((activeIndex+1).coerceAtLeast(0).let {if(it<=3) 0 else it})
    LaunchedEffect(book.id,activeIndex){
        if(activeIndex>=0){
            val target=activeIndex+1
            if(target<=3) {
                if(state.layoutInfo.visibleItemsInfo.none {it.index==target})state.scrollToItem(0)
            } else if(state.layoutInfo.visibleItemsInfo.none {it.index==target}) state.scrollToItem(target)
        }
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal=15.dp),state=state,contentPadding=PaddingValues(top=16.dp,bottom=90.dp)){
        item {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
                Cover(book,58)
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(7.dp)){
                    Text(book.title,fontWeight=FontWeight.SemiBold,fontSize=16.sp,maxLines=3,overflow=TextOverflow.Ellipsis)
                    if(book.author.isNotBlank()) Text(book.author,color=colors.onSurfaceVariant,fontSize=12.sp)
                    Text("${(r.progress*100).toInt()}% of book read · $completed of ${r.chapters.size} chapters complete",
                        color=colors.primary,fontSize=11.sp,lineHeight=15.sp)
                    FolioProgress(r.progress,Modifier.fillMaxWidth())
                }
            }
            Row(Modifier.fillMaxWidth().padding(top=20.dp,bottom=10.dp),horizontalArrangement=Arrangement.SpaceBetween){
                Text("Chapters",fontSize=11.sp,color=colors.onSurfaceVariant)
                Text("Include in audio",fontSize=11.sp,color=colors.onSurfaceVariant)
            }
            HorizontalDivider(color=colors.surfaceVariant)
        }
        itemsIndexed(r.chapters,key={_,chapter -> chapter.start}){i,c ->
            val current=c.start==r.chapter?.start
            val count=r.readCount(c)
            val pct=(100L*count/c.size.coerceAtLeast(1)).toInt()
            Row(Modifier.fillMaxWidth().padding(vertical=3.dp).clip(RoundedCornerShape(8.dp))
                .background(if(current) colors.secondaryContainer else Color.Transparent)
                .semantics {selected=current}.clickable {n.seek(c.start);nav(Page.Reader)}
                .padding(start=7.dp,end=5.dp,top=11.dp,bottom=11.dp),verticalAlignment=Alignment.CenterVertically){
                Text((i+1).toString().padStart(2,'0'),Modifier.width(31.dp),fontSize=12.sp,color=colors.onSurfaceVariant)
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)){
                    if(current) Text("Currently reading",color=colors.primary,fontWeight=FontWeight.SemiBold,fontSize=11.sp)
                    Text(c.title,fontWeight=FontWeight.SemiBold,fontSize=14.sp,lineHeight=19.sp)
                    Text("$pct% read"+if(count==c.size) " · Completed" else "",fontSize=11.sp,color=colors.onSurfaceVariant)
                    FolioProgress(count.toFloat()/c.size.coerceAtLeast(1),Modifier.fillMaxWidth(),
                        track=if(current) Color.White.copy(alpha=.16f) else colors.surfaceVariant)
                }
                Checkbox(!c.excluded,{n.include(c,it)})
            }
            if(!current) HorizontalDivider(color=colors.surfaceVariant)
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
