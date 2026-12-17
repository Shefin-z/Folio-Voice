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

import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription

private val sample="""Chapter 1 · The landing
At nine each evening a little ferry crossed the river with every light on.
Mina could tell the hour from her bedroom wall. The windows of the boat painted seven gold squares across the plaster, and the squares slid slowly over her map of the world.
On the first night of summer, there were eight.
The extra light was blue. It stopped on the tiny island she had drawn in the middle of the ocean.
She put on her shoes and ran down to the landing.
Chapter 2 · A crossing
An old man in a green coat was untying the last rope.
“Have you room for one more?” she called.
He handed her a small brass lamp. Behind its blue glass, a moth was asleep.
“Hold it high,” he said. “We have a new stop tonight.”
The river opened like a book. Somewhere beyond the last row of houses, a shore of white sand began to shine."""

@Composable fun Cover(book:Book?,width:Int,fit:Boolean=false){
    val app=activity.app
    val img by produceState<ImageBitmap?>(null,book?.id,width){
        if(book!=null) value=withContext(Dispatchers.IO){
            try { sampled(app.directory(book.id).resolve("cover"),width*3)?.asImageBitmap() }
            catch(e:CancellationException){throw e}
            catch(_:Exception){null}
        }
    }
    Box(Modifier.width(width.dp).aspectRatio(.71f).clip(RoundedCornerShape(4.dp,10.dp,10.dp,4.dp))){
        if(img!=null) Image(img!!,null,Modifier.fillMaxSize(),contentScale=if(fit) ContentScale.Fit else ContentScale.Crop)
        else {
            val tone=when((book?.title?.length ?: 15)%3){1->Color(0xff633c4c);2->Color(0xff344d70);else->Color(0xff14564d)}
            Canvas(Modifier.fillMaxSize()){
                val w=size.width; val h=size.height
                drawRect(tone)
                drawCircle(Color(0xffffc178),w*.24f,Offset(w*.68f,h*.55f))
                for(i in 0..14) {
                    val y=h*(.6f+.035f*i)
                    val path=Path().apply {moveTo(0f,y); cubicTo(w*.37f,y-h*.26f,w*.6f,y+h*.18f,w,y-h*.05f)}
                    drawPath(path,if(i<2) tone else Color(0xffb7e6ce),style=Stroke(w*(if(i<2) .08f else .009f)))
                }
                drawRect(Color.Black.copy(.18f),size=Size(w*.08f,h))
            }
            Text(book?.title ?: "The Night Ferry",Modifier.padding(start=(width*.13).dp,end=4.dp,top=(width*.16).dp),fontFamily=FontFamily.Serif,fontWeight=FontWeight.Bold,
                fontSize=(width*.156).sp,lineHeight=(width*.17).sp,maxLines=3,color=Color(0xfffff3d6),overflow=TextOverflow.Ellipsis)
        }
    }
}
@Composable fun MainActivity.LibraryView(){
    val books by app.books.collectAsStateWithLifecycle()
    val p=options
    var query by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var paste by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf<Book?>(null) }
    val picker=rememberLauncherForActivityResult(OpenDocument()){it?.let {u -> files(listOf(u))}}
    val multiple=rememberLauncherForActivityResult(OpenMultipleDocuments()){files(it)}
    val folder=rememberLauncherForActivityResult(OpenDocumentTree()){it?.let {u -> scanFolder(u)}}
    val idFlow=remember {app.player.state.map {it.book?.id}.distinctUntilChanged()}
    val current by idFlow.collectAsStateWithLifecycle(app.player.state.value.book?.id)
    val sort=p["sort"] ?: "Recent"
    val shown=remember(books,query,sort){
        books.filter { it.title.contains(query,true) || it.author.contains(query,true) }.let { list ->
            when(sort){"Title"->list.sortedBy { it.title.lowercase() };"Author"->list.sortedBy { it.author.lowercase() };"Added"->list.sortedByDescending { it.added };else->list}
        }
    }
    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.TopCenter){
        LazyColumn(Modifier.widthIn(max=760.dp).fillMaxSize(),contentPadding=PaddingValues(start=15.dp,end=15.dp,top=16.dp,bottom=18.dp),
            verticalArrangement=Arrangement.spacedBy(10.dp)){
            item {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Column(Modifier.weight(1f)){
                        Text("Your books",fontSize=25.sp,fontWeight=FontWeight.SemiBold,letterSpacing=(-.6).sp)
                        Text("${books.size} in library",fontSize=12.sp,color=colors.onSurfaceVariant)
                    }
                    Box{
                        Button({menu=true},shape=RoundedCornerShape(9.dp),contentPadding=PaddingValues(horizontal=14.dp,vertical=9.dp)){
                            Icon(icons.Add,null,Modifier.size(18.dp));Spacer(Modifier.width(5.dp));Text("Add book",fontSize=12.sp)
                        }
                        DropdownMenu(menu,{menu=false}){
                            DropdownMenuItem({Text("Choose one book")},{menu=false;picker.launch(arrayOf("*/*"))},leadingIcon={Icon(icons.FileOpen,null)})
                            DropdownMenuItem({Text("Choose multiple files")},{menu=false;multiple.launch(arrayOf("*/*"))},leadingIcon={Icon(icons.LibraryBooks,null)})
                            DropdownMenuItem({Text("Choose books from folder")},{menu=false;folder.launch(null)},leadingIcon={Icon(icons.FolderOpen,null)})
                            DropdownMenuItem({Text("Paste text")},{menu=false;paste=true},leadingIcon={Icon(icons.ContentPaste,null)})
                        }
                    }
                }
                if(books.isNotEmpty()){
                    Spacer(Modifier.height(16.dp))
                    OutlinedTextField(query,{query=it},leadingIcon={Icon(icons.Search,null)},placeholder={Text("Search books and authors",fontSize=13.sp)},singleLine=true,
                        modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(9.dp),
                        trailingIcon={if(query.isNotBlank()) Action(icons.Clear,"Clear"){query=""}})
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text("${shown.size} books",fontSize=12.sp,color=colors.onSurfaceVariant)
                        Spacer(Modifier.weight(1f))
                        var sorting by remember {mutableStateOf(false)}
                        Box{
                            TextButton({sorting=true}){Text(sort,fontSize=12.sp);Icon(icons.ArrowDropDown,null,Modifier.size(16.dp))}
                            DropdownMenu(sorting,{sorting=false}){
                                listOf("Recent","Title","Author","Added").forEach {value ->
                                    DropdownMenuItem({Text(value)},{app.set("sort",value);sorting=false})
                                }
                            }
                        }
                    }
                } else {
                    Spacer(Modifier.height(18.dp))
                    Surface(color=colors.surfaceContainer,shape=RoundedCornerShape(10.dp),border=BorderStroke(1.dp,colors.outline)){
                        Row(Modifier.fillMaxWidth().padding(12.dp),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically){
                            Cover(null,76)
                            Column(Modifier.weight(1f)){
                                Text("The Night Ferry",fontWeight=FontWeight.SemiBold,fontSize=15.sp)
                                Hint("Original Folio story")
                                TextButton({text(sample,"The Night Ferry.txt")}){Text("Try a story")}
                            }
                        }
                    }
                }
            }
            items(shown,key={it.id}){b ->
                val active=b.id==current
                val reached=if(b.readCount>=0) b.readCount else b.pos
                val pct=(100L*reached/b.count.coerceAtLeast(1)).toInt()
                Surface(shape=RoundedCornerShape(10.dp),color=if(active) colors.tertiaryContainer else colors.surfaceContainer,
                    border=BorderStroke(1.dp,if(active) colors.primary else colors.outline)){
                    Column {
                        Row(Modifier.fillMaxWidth().padding(start=12.dp,end=4.dp,top=12.dp,bottom=9.dp),verticalAlignment=Alignment.Top){
                            Box(Modifier.clickable {open(b.id)}){Cover(b,76)}
                            Column(Modifier.weight(1f).padding(start=12.dp,end=3.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                                Text(b.title,Modifier.clickable {open(b.id)},maxLines=3,overflow=TextOverflow.Ellipsis,fontSize=15.sp,fontWeight=FontWeight.SemiBold,lineHeight=20.sp)
                                Text(listOf(b.author,b.format.uppercase()).filter {it.isNotBlank()}.joinToString(" · "),
                                    fontSize=11.sp,color=colors.onSurfaceVariant,lineHeight=15.sp)
                                Text(if(!app.directory(b.id).isDirectory) "Reimport file" else (if(active) "Current book · " else "")+"$pct% read",
                                    fontSize=11.sp,color=if(active) colors.primary else colors.onSurfaceVariant)
                                Row(horizontalArrangement=Arrangement.spacedBy(3.dp)){
                                    TextButton({open(b.id)},modifier=Modifier.semantics {contentDescription="Read ${b.title}"},
                                        contentPadding=PaddingValues(horizontal=6.dp)){
                                        Text(if(b.pos>0) "Resume" else "Read",fontSize=12.sp)
                                    }
                                    TextButton({open(b.id,play=true)},modifier=Modifier.semantics {contentDescription="Listen to ${b.title}"},
                                        contentPadding=PaddingValues(horizontal=6.dp)){
                                        Icon(icons.PlayArrow,null,Modifier.size(15.dp));Text("Listen",fontSize=12.sp)
                                    }
                                }
                            }
                            IconButton({remove=b},modifier=Modifier.size(32.dp)){Icon(icons.MoreVert,"Book details",Modifier.size(20.dp))}
                        }
                        FolioProgress(pct/100f,Modifier.fillMaxWidth())
                    }
                }
            }
            if(books.isNotEmpty() && shown.isEmpty()) item {Hint("No books match your search.")}
            item {Link(icons.FolderOpen,"Scan a folder"){folder.launch(null)}}
        }
    }
    if(paste) InputDialog("Paste text","","Add to library",{paste=false}){text(it,"Quick read.txt");paste=false}
    remove?.let { b ->
        AlertDialog(onDismissRequest={remove=null},title={Text(b.title)},text={Text("${b.author}\n${b.format.uppercase()}  ·  ${b.lang.ifBlank { "No language tag" }}\n${b.count} sentences\n\nRemoving this book deletes its local copy, progress and bookmarks. Your source file stays intact.")},
            confirmButton={TextButton({remove=null;open(b.id)}){Text("Read")}},
            dismissButton={TextButton({
                if(app.player.state.value.book?.id==b.id) app.player.close()
                task { app.progressWriter.flush();app.dao.remove(b.id); withContext(Dispatchers.IO){ app.directory(b.id).deleteRecursively() } }
                remove=null
            }){Text("Remove",color=colors.error)}})
    }
}
