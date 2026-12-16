package dev.folio.voice

import android.graphics.Bitmap
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration
import android.os.Looper
import kotlinx.coroutines.*
import org.robolectric.Shadows
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Folio::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImportRegressionTest {
    @Test fun realCoverCanBeSampledWithoutCrashing(){
        val app=RuntimeEnvironment.getApplication() as Folio
        val cover=File(app.cacheDir,"cover.jpg")
        Bitmap.createBitmap(1600,2400,Bitmap.Config.ARGB_8888).also { b ->
            cover.outputStream().use {b.compress(Bitmap.CompressFormat.JPEG,85,it)}
            b.recycle()
        }
        val result=sampled(cover,780)
        assertNotNull(result)
        assertTrue(maxOf(result!!.width,result.height)<=780)
        result.recycle()
    }
    @Test fun damagedCoverDoesNotCrashTheLibrary(){
        val app=RuntimeEnvironment.getApplication() as Folio
        val file=File(app.cacheDir,"bad-cover").apply {writeText("not an image")}
        assertNull(sampled(file,780))
    }
    @Test fun rapidBookSelectionKeepsTheRequestedBook(){
        val app=RuntimeEnvironment.getApplication() as Folio
        val ids=runBlocking(Dispatchers.IO){listOf(app.importer.add(shared="First book. Its next sentence.",name="First.txt"),app.importer.add(shared="Second book. Another sentence.",name="Second.txt"))}
        val n=app.player
        repeat(12){n.open(ids[it%2])}
        for(i in 1..200){
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
            if(n.state.value.book?.id==ids[1] && !n.state.value.loading) break
            Thread.sleep(10)
        }
        assertEquals(ids[1],n.state.value.book?.id)
        assertTrue(n.state.value.lines.first().contains("Second"))
    }
    @Test fun invalidEpubReportsAnErrorAndKeepsLibraryOpen(){
        val controller=org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup()
        val a=controller.get()
        val uri=Uri.parse("content://folio-test/broken.epub")
        Shadows.shadowOf(a.contentResolver).registerInputStream(uri,"not a ZIP archive".byteInputStream())
        a.files(listOf(uri))
        for(i in 1..200){
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
            if(a.importError!=null) break
            Thread.sleep(10)
        }
        assertNotNull(a.importError)
        assertEquals(Page.Library,a.screen)
        assertFalse(a.importing)
        controller.pause().stop().destroy()
    }
    @Test fun opaqueProviderUriWithoutNameOrMimeStillImportsEpub(){
        val app=RuntimeEnvironment.getApplication() as Folio
        val bytes=ByteArrayOutputStream()
        ZipOutputStream(bytes).use {z ->
            listOf("META-INF/container.xml" to "<container><rootfile full-path=\"book.opf\"/></container>",
                "book.opf" to "<package><metadata><dc:title>Opaque provider book</dc:title></metadata><manifest><item id=\"one\" href=\"one.html\"/></manifest><spine><itemref idref=\"one\"/></spine></package>",
                "one.html" to "<p>A readable sentence.</p>").forEach {(name,text) -> z.putNextEntry(ZipEntry(name));z.write(text.toByteArray());z.closeEntry()}
        }
        val uri=Uri.parse("content://folio-test/1387")
        Shadows.shadowOf(app.contentResolver).registerInputStream(uri,bytes.toByteArray().inputStream())
        val b=runBlocking(Dispatchers.IO){app.dao.book(app.importer.add(uri))!!}
        assertEquals("epub",b.format)
        assertEquals("Opaque provider book",b.title)
    }
}
