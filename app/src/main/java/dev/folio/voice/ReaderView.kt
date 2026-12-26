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
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.PopupPositionProvider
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

private class ParagraphLayout {
    var result:TextLayoutResult?=null
    var coordinates:LayoutCoordinates?=null
}
private data class SentenceChoice(val pos:Int,val text:String,val word:String,val point:IntOffset)

@OptIn(ExperimentalFoundationApi::class)
@Composable fun MainActivity.ReaderView(){
    val n=player
    val active by n.textState.collectAsStateWithLifecycle()
    val preview=previewChapter?.takeIf {it.book==active.book?.id}
    val r=if(preview==null) active else key(preview.book,preview.start){
        val lines by produceState<List<String>?>(null){
            value=withContext(Dispatchers.IO){
                try {
                    app.directory(preview.book).linesAt(preview)
                } catch(e:java.io.IOException){
                    null
                }
            }
            if(value==null){
                previewChapter=null
                message("Unable to open this chapter")
            }
        }
        active.copy(lines=lines.orEmpty(),pos=preview.start,waiting=false,loading=lines==null)
    }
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
    var selected by remember(book.id,chapter.start){mutableStateOf<SentenceChoice?>(null)}
    var pronunciation by remember(book.id){mutableStateOf<String?>(null)}
    val sepia=p.on("sepia")
    val bg=if(sepia) Color(0xfff4e7d0) else colors.surface
    val ink=if(sepia) Color(0xff3e3127) else colors.onSurface
    val highlight=if(sepia) Color(0xffd7c1e2) else colors.secondaryContainer
    val chapterIndex=remember(r.chapters,chapter.start){r.chapters.binarySearchBy(chapter.start){it.start}}
    val previous=remember(r.chapters,chapter.start){r.chapters.lastOrNull {!it.excluded && it.start<chapter.start}}
    val next=remember(r.chapters,chapter.start){r.chapters.firstOrNull {!it.excluded && it.start>chapter.start}}
    Column(Modifier.fillMaxSize().background(bg)){
        if(!fullScreen) Row(Modifier.fillMaxWidth().height(40.dp).padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically){
            IconButton({previous?.let(::browseChapter)},enabled=previous!=null,modifier=Modifier.size(34.dp)){
                Icon(icons.FirstPage,"Previous chapter",Modifier.size(19.dp))
            }
            Text("${chapterIndex+1}. ${chapter.title}",Modifier.weight(1f).clickable {nav(Page.Contents)}.padding(vertical=8.dp),
                color=colors.primary,maxLines=1,textAlign=TextAlign.Center,overflow=TextOverflow.Ellipsis,fontSize=12.sp)
            IconButton({next?.let(::browseChapter)},enabled=next!=null,modifier=Modifier.size(34.dp)){
                Icon(icons.LastPage,"Next chapter",Modifier.size(19.dp))
            }
        }
        if(!fullScreen) HorizontalDivider(color=colors.surfaceVariant)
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
                val follow=p.on("scroll",true) && selected==null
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
                        val active=((selected?.pos ?: r.pos)-start).takeIf {it in lines.indices} ?: -1
                        ReadingParagraph(lines,start,active,highlight,ink,selected!=null || p.on("highlight",true),
                            follow,if(heading) 20 else font,fontFamily,spacing,if(heading) 18 else paragraphGap,heading,
                            onSelect={previewChapter=null;n.seek(it)},onMenu={selected=it})
                    }
                    if(next!=null) item {TextButton({browseChapter(next)}){Text("Next chapter →")}}
                }
            }
        }
    }
    selected?.let {choice ->
        SentenceMenu(choice.point,fullScreen,{selected=null},
            read={previewChapter=null;n.seek(choice.pos,true)}, bookmark={mark=choice.pos},
            pronounce={pronunciation=choice.word},
            copy={
                getSystemService(android.content.ClipboardManager::class.java)
                    .setPrimaryClip(android.content.ClipData.newPlainText("Sentence",choice.text))
                if(Build.VERSION.SDK_INT<33) message("Sentence copied")
            },toggle={fullScreen=!fullScreen})
    }
    pronunciation?.let {word ->
        var pattern by rememberSaveable {mutableStateOf(word)}
        var replacement by rememberSaveable {mutableStateOf("")}
        AlertDialog(onDismissRequest={pronunciation=null},title={Text("Pronunciation")},
            text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
                OutlinedTextField(pattern,{pattern=it},label={Text("Word or phrase")})
                OutlinedTextField(replacement,{replacement=it},label={Text("Speak instead")})
                Hint("Applies to all books. Edit or remove it in Pronunciation.")
            }},
            confirmButton={TextButton({
                val rule=Rule(pattern=pattern.trim(),replacement=replacement.trim())
                task {app.dao.save(rule);message("Pronunciation saved")}
                pronunciation=null
            },enabled=pattern.isNotBlank() && replacement.isNotBlank()){Text("Save rule")}},
            dismissButton={TextButton({pronunciation=null}){Text("Cancel")}})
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
    follow:Boolean,font:Int,family:FontFamily,spacing:Int,gap:Int,heading:Boolean,onSelect:(Int)->Unit,onMenu:(SentenceChoice)->Unit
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
    val openMenu by rememberUpdatedState(onMenu)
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
            .onGloballyPositioned {layout.coordinates=it}
            .pointerInput(start,displayed){
                fun choose(tap:androidx.compose.ui.geometry.Offset){
                    val result=layout.result ?: return
                    val offset=result.getOffsetForPosition(tap)
                    val i=starts.indexOfLast {it<=offset}.coerceAtLeast(0)
                    val sentence=lines[i]
                    if(sentence.isBlank())return
                    val point=layout.coordinates?.takeIf {it.isAttached}?.localToWindow(tap) ?: return
                    val word=Regex("""[\p{L}\p{M}\p{N}]+(?:['\u2019-][\p{L}\p{M}\p{N}]+)*""")
                        .findAll(sentence).firstOrNull {offset-starts[i] in it.range}?.value ?: sentence
                    openMenu(SentenceChoice(start+i,sentence,word,IntOffset(point.x.toInt(),point.y.toInt())))
                }
                detectTapGestures(onTap=::choose,onLongPress={tap ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    choose(tap)
                })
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

@Composable private fun MainActivity.bookMinutesRemaining(r:Reading):Long? {
    val book=r.book ?: return null
    if(r.done) return 0
    val current=r.chapter ?: return null
    val directory=app.directory(book.id)
    val lengths by produceState<Map<Int,Long>?>(null){
        value=withContext(Dispatchers.IO){
            try {
                r.chapters.associate { chapter ->
                    ensureActive()
                    val count=directory.resolve("${chapter.start}.txt").useLines { lines ->
                        lines.sumOf {it.length.toLong()}
                    }
                    chapter.start to count
                }
            } catch(e:java.io.IOException){
                null
            }
        }
    }
    val later=remember(lengths,r.chapters,current.start){
        lengths?.let { counts ->
            r.chapters.sumOf { chapter ->
                if(chapter.excluded || chapter.start<=current.start) 0L else counts.getValue(chapter.start)
            }
        }
    }
    val remaining=remember(r.lines){
        LongArray(r.lines.size+1).apply {
            for(i in r.lines.indices.reversed()) this[i]=this[i+1]+r.lines[i].length
        }
    }
    val speed=options.num("speed.${player.lang}",100).coerceAtLeast(1)
    val within=if(current.excluded) 0L else remaining.getOrElse(r.index){0L}
    // Use the reader's existing 16 characters per second at normal speed.
    return later?.let { kotlin.math.ceil((it+within)*100.0/(16.0*speed*60.0)).toLong() }
}

@Composable fun MainActivity.Contents(){
    val r=reading
    val n=player
    val book=r.book ?: return
    val minutes=key(book.id){bookMinutesRemaining(r)}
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
                    if(minutes!=null) Text("${minutes/60} h ${minutes%60} min remaining",
                        color=colors.onSurfaceVariant,fontSize=11.sp)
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
                .semantics {selected=current}.clickable {browseChapter(c)}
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


@Composable private fun SentenceMenu(
    point:IntOffset,fullScreen:Boolean,dismiss:()->Unit,read:()->Unit,bookmark:()->Unit,
    pronounce:()->Unit,copy:()->Unit,toggle:()->Unit
){
    val gap=with(androidx.compose.ui.platform.LocalDensity.current){14.dp.roundToPx()}
    val position=remember(point,gap){object:PopupPositionProvider{
        override fun calculatePosition(anchorBounds:IntRect,windowSize:IntSize,layoutDirection:LayoutDirection,popupContentSize:IntSize):IntOffset{
            val maxX=windowSize.width-popupContentSize.width-gap
            val maxY=windowSize.height-popupContentSize.height-gap
            val y=if(point.y+gap<=maxY) point.y+gap else point.y-gap-popupContentSize.height
            return IntOffset((point.x-gap).coerceIn(gap,maxX.coerceAtLeast(gap)),y.coerceIn(gap,maxY.coerceAtLeast(gap)))
        }
    }}
    Popup(position,onDismissRequest=dismiss,properties=PopupProperties(focusable=true)){
        Surface(Modifier.width(208.dp),shape=RoundedCornerShape(14.dp),color=Color(0xff242426),
            contentColor=Color(0xfff0eff1),border=BorderStroke(1.dp,Color(0xff5c5c61)),shadowElevation=9.dp){
            Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical=5.dp)){
                @Composable fun item(icon:ImageVector,label:String,action:()->Unit){
                    Row(Modifier.fillMaxWidth().clickable {dismiss();action()}.heightIn(min=48.dp)
                        .padding(horizontal=14.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.spacedBy(12.dp)){
                        Icon(icon,null,Modifier.size(22.dp),tint=if(icon==icons.PlayArrow) Color(0xffff514a) else Color(0xffdedde0))
                        Text(label,fontSize=15.sp,lineHeight=20.sp)
                    }
                }
                item(icons.PlayArrow,"Read from here",read)
                item(icons.BookmarkBorder,"Bookmark",bookmark)
                item(icons.RecordVoiceOver,"Pronunciation",pronounce)
                item(icons.ContentCopy,"Copy",copy)
                item(if(fullScreen) icons.FullscreenExit else icons.Fullscreen,
                    if(fullScreen) "Exit full screen" else "Full screen",toggle)
            }
        }
    }
}
