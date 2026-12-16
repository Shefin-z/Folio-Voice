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

@Composable fun Cover(book:Book?,width:Int){
    val app=activity.app
    val img by produceState<ImageBitmap?>(null,book?.id){
        if(book!=null) value=withContext(Dispatchers.IO){
            try { sampled(app.directory(book.id).resolve("cover"),width*3)?.asImageBitmap() }
            catch(e:CancellationException){throw e}
            catch(_:Exception){null}
        }
    }
    Box(Modifier.width(width.dp).aspectRatio(.71f).clip(RoundedCornerShape(4.dp,10.dp,10.dp,4.dp))){
        if(img!=null) Image(img!!,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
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
    val books by remember { app.dao.books() }.collectAsStateWithLifecycle(emptyList())
    val p=options
    var query by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var paste by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf<Book?>(null) }
    val picker=rememberLauncherForActivityResult(OpenDocument()){it?.let {u -> files(listOf(u))}}
    val multiple=rememberLauncherForActivityResult(OpenMultipleDocuments()){files(it)}
    val folder=rememberLauncherForActivityResult(OpenDocumentTree()){it?.let {u -> scanFolder(u)}}
    val recent=books.firstOrNull { it.opened>0 }
    val sort=p["sort"] ?: "Recent"
    val shown=remember(books,query,sort){
        books.filter { it.title.contains(query,true) || it.author.contains(query,true) }.let { list ->
            when(sort){"Title"->list.sortedBy { it.title.lowercase() };"Author"->list.sortedBy { it.author.lowercase() };"Added"->list.sortedByDescending { it.added };else->list}
        }
    }
    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.TopCenter){
        LazyColumn(Modifier.widthIn(max=760.dp).fillMaxSize(),contentPadding=PaddingValues(start=20.dp,end=20.dp,bottom=110.dp)){
            item {
                Text("Library",fontFamily=FontFamily.Serif,fontSize=40.sp,letterSpacing=(-1.2).sp,modifier=Modifier.padding(top=10.dp,bottom=20.dp))
                if(query.isEmpty() && (recent!=null || books.isEmpty())){
                    val resume={ if(recent!=null) open(recent.id) else text(sample,"The Night Ferry.txt") }
                    Surface(shape=RoundedCornerShape(26.dp),color=Color(0xff123f38),onClick=resume){
                        Row(Modifier.fillMaxWidth().padding(18.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(18.dp)){
                            Cover(recent,100)
                            Column(Modifier.weight(1f)){
                                Text(if(recent==null) "SHORT STORY" else "CONTINUE",color=Color(0xffffd39e),fontWeight=FontWeight.Bold,letterSpacing=1.5.sp,fontSize=11.sp)
                                Spacer(Modifier.height(8.dp))
                                Text(recent?.title ?: "The Night Ferry",fontFamily=FontFamily.Serif,color=Color.White,fontSize=23.sp,lineHeight=26.sp,maxLines=3,overflow=TextOverflow.Ellipsis)
                                Spacer(Modifier.height(6.dp))
                                Text(if(recent==null) "2 chapters  ·  1 min" else if(recent.finished) "Finished" else "${100L*recent.pos/recent.count}% read",color=Color(0xffb6d9cf),fontSize=13.sp)
                                Spacer(Modifier.height(14.dp))
                                FilledTonalButton(onClick=resume,colors=ButtonDefaults.filledTonalButtonColors(containerColor=Color(0xffc1efdb),contentColor=Color(0xff123f38)),contentPadding=PaddingValues(horizontal=16.dp)){
                                    Text(if(recent==null) "Try a story" else "Resume"); Spacer(Modifier.width(6.dp));Icon(Icons.AutoMirrored.Filled.ArrowForward,null,Modifier.size(17.dp))
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(22.dp))
                if(books.isEmpty()){
                    Label("Your bookshelf")
                    Text("Bring a book along",fontFamily=FontFamily.Serif,fontSize=25.sp,modifier=Modifier.padding(vertical=6.dp))
                    Hint("Add books, documents or a photo of a page. Read on screen or listen with a voice installed on your phone.")
                    Spacer(Modifier.height(14.dp))
                    Link(icons.FolderOpen,"Scan a folder"){folder.launch(null)}
                    Link(icons.ContentPaste,"Paste text"){paste=true}
                } else {
                    OutlinedTextField(query,{query=it},leadingIcon={Icon(icons.Search,null)},placeholder={Text("Search titles and authors")},singleLine=true,
                        modifier=Modifier.fillMaxWidth(),shape=CircleShape,trailingIcon={if(query.isNotBlank()) Action(icons.Clear,"Clear"){query=""}})
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Label("Books  ·  ${shown.size}"); Spacer(Modifier.weight(1f))
                        var sorting by remember { mutableStateOf(false) }
                        Box {
                            TextButton({sorting=true}){Text(sort);Icon(icons.ArrowDropDown,null)}
                            DropdownMenu(sorting,{sorting=false}){listOf("Recent","Title","Author","Added").forEach { DropdownMenuItem({Text(it)},{app.set("sort",it); sorting=false}) }}
                        }
                    }
                }
            }
            items(shown,key={it.id}){b ->
                Row(Modifier.fillMaxWidth().clickable {open(b.id)}.padding(vertical=12.dp),verticalAlignment=Alignment.CenterVertically){
                    Cover(b,58)
                    Column(Modifier.weight(1f).padding(horizontal=14.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                        Text(b.title,maxLines=2,overflow=TextOverflow.Ellipsis,fontSize=18.sp,fontWeight=FontWeight.SemiBold)
                        Hint(listOf(b.author,b.format.uppercase(),if(!app.directory(b.id).isDirectory) "Reimport file" else if(b.finished) "Finished" else "${100L*b.pos/b.count}%").filter { it.isNotBlank() }.joinToString("  ·  "))
                        LinearProgressIndicator(progress={ if(b.finished) 1f else b.pos.toFloat()/b.count },modifier=Modifier.fillMaxWidth())
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            FilledTonalButton(onClick={open(b.id)},modifier=Modifier.semantics {contentDescription="Read ${b.title}"},contentPadding=PaddingValues(horizontal=14.dp)){Text(if(b.pos>0) "Resume" else "Read")}
                            OutlinedButton(onClick={open(b.id,play=true)},modifier=Modifier.semantics {contentDescription="Listen to ${b.title}"},contentPadding=PaddingValues(horizontal=14.dp)){Icon(icons.PlayArrow,null,Modifier.size(16.dp));Text("Listen")}
                        }
                    }
                    Action(icons.MoreVert,"Book details"){remove=b}
                }
                HorizontalDivider(color=colors.surfaceVariant)
            }
        }
        Box(Modifier.align(Alignment.BottomEnd).padding(20.dp)){
            ExtendedFloatingActionButton(onClick={menu=true},icon={Icon(icons.Add,null)},text={Text("Add book")},containerColor=colors.primary,contentColor=colors.onPrimary)
            DropdownMenu(menu,{menu=false}){
                DropdownMenuItem({Text("Choose one book")},{menu=false;picker.launch(arrayOf("*/*"))},leadingIcon={Icon(icons.FileOpen,null)})
                DropdownMenuItem({Text("Choose multiple files")},{menu=false;multiple.launch(arrayOf("*/*"))},leadingIcon={Icon(icons.LibraryBooks,null)})
                DropdownMenuItem({Text("Choose books from folder")},{menu=false;folder.launch(null)},leadingIcon={Icon(icons.FolderOpen,null)})
                DropdownMenuItem({Text("Paste text")},{menu=false;paste=true},leadingIcon={Icon(icons.ContentPaste,null)})
            }
        }
    }
    if(paste) InputDialog("Paste text","","Add to library",{paste=false}){text(it,"Quick read.txt");paste=false}
    remove?.let { b ->
        AlertDialog(onDismissRequest={remove=null},title={Text(b.title)},text={Text("${b.author}\n${b.format.uppercase()}  ·  ${b.lang.ifBlank { "No language tag" }}\n${b.count} sentences\n\nRemoving this book deletes its local copy, progress and bookmarks. Your source file stays intact.")},
            confirmButton={TextButton({remove=null;open(b.id)}){Text("Read")}},
            dismissButton={TextButton({
                if(app.player.state.value.book?.id==b.id) app.player.close()
                task { app.dao.remove(b.id); withContext(Dispatchers.IO){ app.directory(b.id).deleteRecursively() } }
                remove=null
            }){Text("Remove",color=colors.error)}})
    }
}
