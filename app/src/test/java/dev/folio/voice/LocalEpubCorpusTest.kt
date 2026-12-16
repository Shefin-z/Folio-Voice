package dev.folio.voice

import android.net.Uri
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import org.robolectric.shadows.ShadowContentResolver
import java.io.File

/** Local-only fixtures remain outside the repository and release assets. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Folio::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LocalEpubCorpusTest {
    @Test fun realLocalEpubsImportAndCoversDecode(){
        val directory=System.getenv("FOLIO_EPUB_CORPUS")?.let(::File)
        assumeTrue("Set FOLIO_EPUB_CORPUS to run with private local files",directory?.isDirectory==true)
        val all=directory!!.walkTopDown().filter {it.isFile && it.extension.equals("epub",true)}.toList().sortedBy {it.absolutePath}
        assertTrue(all.isNotEmpty())
        val chosen=(all.take(6)+all.sortedByDescending {it.length()}.take(5)+all.filterIndexed {i,_->i%(all.size/12).coerceAtLeast(1)==0}.take(12)).distinct()
        val app=RuntimeEnvironment.getApplication() as Folio
        val summary=StringBuilder("cases,sections,sentences,cover\n")
        runBlocking(Dispatchers.IO){
            for((index,file) in chosen.withIndex()){
                val uri=Uri.parse("content://folio-test/books/$index")
                Shadows.shadowOf(app.contentResolver).registerInputStream(uri,file.inputStream())
                val id=app.importer.add(uri,name=file.name)
                val b=app.dao.book(id)!!
                val cs=app.dao.chapters(id).first()
                assertTrue("Case $index has no readable text",b.count>0)
                assertTrue(cs.isNotEmpty())
                assertEquals(b.count,cs.sumOf {it.size})
                assertTrue(app.directory(id).linesAt(cs.first()).isNotEmpty())
                val cover=app.directory(id).resolve("cover")
                val image=sampled(cover,780)
                if(cover.exists()) assertNotNull("Case $index cover failed",image)
                image?.recycle()
                summary.append("$index,${cs.size},${b.count},${cover.exists()}\n")
                // The imported text is private test data, never included in reports.
                app.dao.remove(id)
                app.directory(id).deleteRecursively()
            }
        }
        File("../.tools/local-epub-results.csv").writeText(summary.toString())
        assertTrue(chosen.size>=10)
    }
}
