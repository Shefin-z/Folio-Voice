package dev.folio.voice

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import java.io.File
import java.time.Duration
import kotlinx.coroutines.*
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.*
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Folio::class,qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenTest {
    @Test(timeout=60000) fun readerScreens(){
        val controller=Robolectric.buildActivity(MainActivity::class.java).setup()
        var activity=controller.get()
        val app=activity.app
        val loop=Shadows.shadowOf(Looper.getMainLooper())
        fun frame(name:String){
            val root=activity.window.decorView
            repeat(44){
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                root.invalidate()
                loop.idleFor(Duration.ofMillis(17))
            }
            val bitmap=Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bitmap))
            val folder=File("build/screens").apply {mkdirs()}
            folder.resolve("$name.png").outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
            bitmap.recycle()
        }
        frame("Library")
        val id=runBlocking(Dispatchers.IO){
            app.importer.add(shared="Chapter 1 · The landing\nAt nine each evening a little ferry crossed the river with every light on.\nMina could tell the hour from her bedroom wall. The windows of the boat painted seven gold squares across the plaster, and the squares slid slowly over her map of the world.\nOn the first night of summer, there were eight.\nChapter 2 · Across\nThe end.",name="The Night Ferry.txt")
        }
        activity.open(id)
        for(i in 1..100){
            loop.idleFor(Duration.ofMillis(20))
            if(app.player.state.value.book!=null) break
            Thread.sleep(20)
        }
        assertEquals(id,app.player.state.value.book?.id)
        app.player.seek(1)
        controller.pause().stop().destroy()
        val reader=Robolectric.buildActivity(MainActivity::class.java)
        activity=reader.get()
        activity.screen=Page.Reader
        reader.setup()
        frame("Reader")
        app.player.state.value=app.player.state.value.copy(playing=true)
        frame("ReaderPlaying")
        app.player.state.value=app.player.state.value.copy(playing=false)
        reader.pause().stop().destroy()
        // A simulated engine has no Android service to deliver an init callback.
        // End its loading state before rendering the voice screen's animation.
        app.player.speech.catalog.value=Catalog(loading=false,error="No speech engine installed")
        for(page in Page.entries.filter {it!=Page.Reader}){
            val next=Robolectric.buildActivity(MainActivity::class.java)
            activity=next.get()
            activity.screen=page
            next.setup()
            frame(page.name+"View")
            next.pause().stop().destroy()
        }
    }
    @Test fun pdfText(){
        val app=RuntimeEnvironment.getApplication() as Folio
        PDFBoxResourceLoader.init(app)
        val file=File(app.cacheDir,"sample.pdf")
        PDDocument().use {doc ->
            val page=PDPage()
            doc.addPage(page)
            PDPageContentStream(doc,page).use {out ->
                out.beginText();out.setFont(PDType1Font.HELVETICA,12f)
                out.newLineAtOffset(20f,600f);out.showText("A river at night.");out.endText()
            }
            doc.save(file)
        }
        PDDocument.load(file).use {doc -> assertEquals("A river at night.",PDFTextStripper().getText(doc).trim())}
    }
}
