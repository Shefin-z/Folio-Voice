package dev.folio.voice

import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import android.net.Uri
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import androidx.datastore.preferences.core.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Folio::class)
class RuntimeTest {
    @Test fun booksAndBackup() {
        val app=RuntimeEnvironment.getApplication() as Folio
        runBlocking(Dispatchers.IO) {
            val original="Chapter 1\nThe secret manuscript. Another line.\nChapter 2\nGoodbye."
            val id=app.importer.add(shared=original,name="Example.txt")
            assertEquals(id,app.importer.add(shared=original,name="Duplicate.txt"))
            assertEquals(1,app.dao.books().first().size)
            val chapters=app.dao.chapters(id).first()
            assertEquals(2,chapters.size)
            app.dao.save(listOf(chapters.last().copy(excluded=true)))
            app.dao.position(id,1,false)
            app.dao.save(Mark(book=id,pos=1,note="Here"))
            app.dao.save(Rule(pattern="city",replacement="town"))
            app.settings.edit {it[stringPreferencesKey("font")]="22"}
            val file=File(app.cacheDir,"export.json")
            app.exportData(Uri.fromFile(file))
            assertFalse(file.readText().contains("secret manuscript"))
            app.dao.remove(id)
            app.directory(id).deleteRecursively()
            app.settings.edit {it.clear()}
            app.restoreData(Uri.fromFile(file))
            app.restoreData(Uri.fromFile(file))
            assertEquals(1,app.dao.marks().first().size)
            assertEquals(1,app.dao.rules().first().size)
            assertEquals("22",app.settings.data.first()[stringPreferencesKey("font")])
            app.importer.add(shared=original,name="Reconnected.txt")
            assertEquals(1,app.dao.book(id)!!.pos)
            assertTrue(app.dao.chapters(id).first().last().excluded)
        }
    }
    @Test fun activityLaunch(){
        val controller=Robolectric.buildActivity(MainActivity::class.java).setup()
        assertEquals(Page.Library,controller.get().screen)
        controller.get().nav(Page.Settings)
        controller.get().back()
        assertEquals(Page.Library,controller.get().screen)
        controller.pause().stop().destroy()
    }
}