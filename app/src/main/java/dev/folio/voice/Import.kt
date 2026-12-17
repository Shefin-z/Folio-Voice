package dev.folio.voice

import android.graphics.*
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import androidx.room.withTransaction
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.io.*
import java.security.MessageDigest

private fun renderer(file:File):PdfRenderer {
    val fd=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY)
    // PdfRenderer owns the descriptor once construction succeeds.
    try { return PdfRenderer(fd) } catch(t:Throwable){fd.close();throw t}
}
private fun PdfRenderer.renderPage(page:Int,edge:Int):Bitmap = openPage(page).use { p ->
    val scale=edge.toFloat()/maxOf(p.width,p.height)
    val bitmap=Bitmap.createBitmap((p.width*scale).toInt().coerceAtLeast(1),(p.height*scale).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888)
    try {
        bitmap.eraseColor(Color.WHITE)
        p.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        bitmap
    } catch(t:Throwable){bitmap.recycle();throw t}
}
fun pageBitmap(file:File,page:Int,edge:Int=2100):Bitmap =
    renderer(file).use { it.renderPage(page,edge) }

fun sampled(file:File,edge:Int):Bitmap? {
    require(edge>0)
    val opts=BitmapFactory.Options().apply { inJustDecodeBounds=true; inSampleSize=1 }
    BitmapFactory.decodeFile(file.path,opts)
    if(opts.outWidth<=0 || opts.outHeight<=0) return null
    while(maxOf(opts.outWidth,opts.outHeight)/opts.inSampleSize>edge) opts.inSampleSize*=2
    opts.inJustDecodeBounds=false
    return BitmapFactory.decodeFile(file.path,opts)
}
// Scope one recognizer to an import, allocating it only for image-only pages.
private class Ocr:Closeable {
    private val client=lazy {TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)}
    suspend fun read(bitmap:Bitmap):String {
        // Await native processing even on cancellation before recycling its input.
        return try {
            withContext(NonCancellable){client.value.process(InputImage.fromBitmap(bitmap,0)).await().text}
        } finally { bitmap.recycle() }
    }
    override fun close(){if(client.isInitialized())client.value.close()}
}

// PDFTextStripper normally walks the whole page tree even for a single-page range.
// The outer loop supplies each page once and handles pages without content streams.
private class PageStripper:PDFTextStripper() {
    private lateinit var selected:com.tom_roush.pdfbox.pdmodel.PDPage
    init { startPage=0 }
    override fun processPages(pages:com.tom_roush.pdfbox.pdmodel.PDPageTree) {
        if(selected.hasContents()) processPage(selected)
    }
    fun extract(doc:PDDocument,page:com.tom_roush.pdfbox.pdmodel.PDPage):String {
        selected=page
        return getText(doc).trim()
    }
}
private fun Bitmap.jpeg():ByteArray=try {
    ByteArrayOutputStream().use {compress(Bitmap.CompressFormat.JPEG,86,it);it.toByteArray()}
} finally {recycle()}
private fun sniffFormat(file:File):String {
    val header=file.inputStream().use {input -> val bytes=ByteArray(128);bytes.copyOf(input.read(bytes).coerceAtLeast(0))}
    if(header.take(2)==listOf(80.toByte(),75.toByte())){
        return runCatching {java.util.zip.ZipFile(file).use {z -> when {
            z.getEntry("META-INF/container.xml")!=null -> "epub"
            z.getEntry("word/document.xml")!=null -> "docx"
            z.entries().asSequence().any {it.name.endsWith(".fb2",true)} -> "fb2zip"
            else -> ""
        }}}.getOrDefault("")
    }
    val text=header.toString(Charsets.ISO_8859_1)
    return when {
        text.startsWith("%PDF-") -> "pdf"
        text.startsWith("{\\rtf") -> "rtf"
        text.contains("<html",true) || text.contains("<!doctype html",true) -> "html"
        text.contains("<FictionBook",true) -> "fb2"
        text.contains("BOOKMOBI") -> "mobi"
        else -> ""
    }
}
class Importer(val app:Folio){
    val status=MutableStateFlow("")
    val lock=Mutex()
    private val cr=app.contentResolver
    private suspend fun pdf(file:File,savePart:(Manuscript,Part)->Unit):Manuscript {
        PDFBoxResourceLoader.init(app)
        return PDDocument.load(file,MemoryUsageSetting.setupMixed(16L*1024*1024).setTempDir(app.cacheDir)).use { doc ->
            require(!doc.isEncrypted && doc.currentAccessPermission.canExtractContent()) { "Protected PDF" }
            val info=doc.documentInformation
            val m=Manuscript(info.title.orEmpty(),info.author.orEmpty(),doc.documentCatalog.language.orEmpty())
            val stripper=PageStripper()
            val labels=mutableMapOf<Int,String>()
            runCatching {
                val root=doc.documentCatalog.documentOutline
                var node=root?.firstChild
                var n=0
                while(node!=null && n++<10000){
                    val item=node ?: break
                    item.findDestinationPage(doc)?.let { labels[doc.pages.indexOf(it)]=item.title.orEmpty() }
                    node=item.nextSibling
                }
            }
            var total=0
            val pages=doc.numberOfPages
            renderer(file).use { raster ->
                Ocr().use { ocr ->
                    for((i,page) in doc.pages.withIndex()){
                        currentCoroutineContext().ensureActive()
                        status.value="Reading page ${i+1} of $pages"
                        val text=stripper.extract(doc,page).ifBlank {
                            status.value="Recognizing page ${i+1} on device"
                            ocr.read(raster.renderPage(i,2100))
                        }
                        total+=text.length
                        require(total<24*1024*1024) { "PDF text exceeds 24 MiB" }
                        savePart(m,Part(labels[i] ?: "Page ${i+1}",text,i))
                    }
                }
                if(pages>0) m.cover=raster.renderPage(0,420).jpeg()
            }
            m
        }
    }
    suspend fun scan(tree:Uri):List<Uri> = withContext(Dispatchers.IO) {
        status.value="Looking for books…"
        try {
            val found=mutableListOf<Uri>()
            val seen=mutableSetOf<Uri>()
            val queue=ArrayDeque<DocumentFile>()
            queue.add(requireNotNull(DocumentFile.fromTreeUri(app,tree)))
            while(queue.isNotEmpty()){
                val folder=queue.removeFirst()
                if(!seen.add(folder.uri)) continue
                folder.listFiles().forEach { child ->
                    if(child.isDirectory) queue.add(child)
                    else if(child.name?.substringAfterLast('.')?.lowercase() in types) found.add(child.uri)
                }
            }
            found
        } finally {status.value=""}
    }
    suspend fun add(uri:Uri?=null,shared:String?=null,name:String?=null):String=withContext(Dispatchers.IO){
        lock.withLock {
            var staging:File?=null
            val file=File.createTempFile("incoming-",".tmp",app.cacheDir)
            try {
                require(uri==null || uri.scheme=="content") { "Choose a file using the Android picker." }
                val title=name ?: uri?.let { u ->
                    runCatching {cr.query(u,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use { if(it.moveToFirst()) it.getString(0) else null }}.getOrNull()
                } ?: uri?.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')?.takeIf { it.substringAfterLast('.').lowercase() in types }
                    ?: if(shared!=null) "Shared text.txt" else "Document"
                val mime=uri?.let {runCatching {cr.getType(it)?.substringBefore(';')?.lowercase()}.getOrNull()}
                val named=title.substringAfterLast('.',"").lowercase()
                var ext=if(named in types) named else when(mime){
                    "application/epub+zip" -> "epub"
                    "application/pdf" -> "pdf"
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
                    "text/html" -> "html"
                    "text/plain" -> "txt"
                    else -> android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime).orEmpty()
                }
                status.value="Importing $title"
                val digest=MessageDigest.getInstance("SHA-256")
                (if(shared!=null) shared.byteInputStream() else requireNotNull(cr.openInputStream(requireNotNull(uri)))).use { input ->
                    file.outputStream().buffered().use { out ->
                        val buffer=ByteArray(65536)
                        var size=0L
                        while(true){
                            val n=input.read(buffer)
                            if(n<0) break
                            size+=n
                            require(size<=512L*1024*1024) { "File exceeds 512 MiB" }
                            digest.update(buffer,0,n)
                            out.write(buffer,0,n)
                        }
                    }
                }
                if(ext !in types) ext=sniffFormat(file)
                require(ext in types){"Unsupported document format. Choose an EPUB, PDF or other supported book file."}
                val id=digest.digest().joinToString(""){ "%02x".format(it) }
                val dir=app.directory(id)
                val old=app.dao.book(id)
                if(old!=null && dir.resolve("0.txt").exists()) return@withLock id
                val stage=File(app.cacheDir,"incoming-$id")
                stage.deleteRecursively()
                check(stage.mkdirs()) { "Unable to prepare book storage" }
                staging=stage
                val chapters=mutableListOf<Chapter>()
                var count=0
                val previous=if(old==null) emptyMap() else app.dao.chapters(id).first().associateBy {it.start}
                val excluded=previous.values.filter {it.excluded}.map {it.start}.toSet()
                fun savePart(metadata:Manuscript,part:Part){
                    val lines=sentences(part.text,metadata.lang)
                    if(lines.isEmpty() && ext!="pdf") return
                    val output=lines.ifEmpty { listOf(" ") }
                    stage.resolve("$count.txt").bufferedWriter().use { w -> output.forEach { w.appendLine(it) } }
                    val read=if(old!=null && old.readCount<0) legacyChapterRead(old,count,output.size,count in excluded)
                        else (previous[count]?.readCount ?: 0).coerceIn(0,output.size)
                    chapters.add(Chapter(id,count,part.title.ifBlank { metadata.title.ifBlank {title.substringBeforeLast('.')} },output.size,part.page,count in excluded,read))
                    count+=output.size
                    status.value="Importing $title · ${chapters.size} sections"
                }
                val book=when(ext){
                    "pdf" -> pdf(file,::savePart)
                    "jpg","jpeg","png","bmp","webp" -> Manuscript(cover=sampled(file,480)?.jpeg()).apply {
                        parts.add(Part("Image",Ocr().use { it.read(requireNotNull(sampled(file,2600))) }))
                    }
                    else -> try {parse(file,ext,if(ext=="epub") ::savePart else null)}
                        catch(e:java.util.zip.ZipException){throw IllegalArgumentException("This is not a valid $ext archive. Download the book again or choose the original EPUB file instead of an extracted folder.",e)}
                }
                val label=book.title.ifBlank { title.substringBeforeLast('.') }.take(512)
                for(part in book.parts) savePart(book,part)
                require(count>0) { "No readable text found. OCR supports Latin script." }
                book.cover?.let { stage.resolve("cover").writeBytes(it) }
                if(ext=="pdf") file.copyTo(stage.resolve("page.pdf"))
                dir.parentFile?.mkdirs()
                if(dir.exists()) dir.deleteRecursively()
                check(stage.renameTo(dir)) { "Unable to save the book" }
                app.db.withTransaction {
                    app.dao.clearChapters(id)
                    app.dao.save(chapters)
                    app.dao.save(Book(id,label,book.author.take(512),book.lang.replace('_','-'),ext,System.currentTimeMillis(),count,
                        old?.opened ?: 0,old?.pos?.coerceIn(0,count-1) ?: 0,old?.finished ?: false,chapters.sumOf {it.readCount}))
                }
                id
            } finally {file.delete(); staging?.deleteRecursively(); status.value=""}
        }
    }
}
