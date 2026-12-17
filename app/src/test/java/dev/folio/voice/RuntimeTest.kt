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
            app.dao.recordRead(id,chapters.first().start,1)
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
            assertEquals(1,app.dao.chapters(id).first().first().readCount)
            assertEquals(1,app.dao.book(id)!!.readCount)
        }
    }
    @Test fun upgradeRetainsLibraryAndSeedsChapterProgress(){
        val app=RuntimeEnvironment.getApplication() as Folio
        val path=app.getDatabasePath("upgrade-test.db")
        path.parentFile?.mkdirs()
        val schema=org.json.JSONObject(File("schemas/dev.folio.voice.Library/1.json").readText())
            .getJSONObject("database").getJSONArray("entities")
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(path,null).use {db ->
            for(i in 0 until schema.length()){
                val entity=schema.getJSONObject(i)
                db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}",entity.getString("tableName")))
            }
            db.execSQL("INSERT INTO Book VALUES ('book','An older book','Author','en','txt',1,15,1,12,0)")
            db.execSQL("INSERT INTO Chapter VALUES ('book',0,'First',5,-1,0)")
            db.execSQL("INSERT INTO Chapter VALUES ('book',5,'Skipped',5,-1,1)")
            db.execSQL("INSERT INTO Chapter VALUES ('book',10,'Current',5,-1,0)")
            db.execSQL("INSERT INTO Mark VALUES (1,'book',12,'Saved passage')")
            db.version=1
        }
        val db=androidx.room.Room.databaseBuilder(app,Library::class.java,"upgrade-test.db")
            .addMigrations(libraryMigration1To2).build()
        try {
            runBlocking(Dispatchers.IO){
                val dao=db.shelf()
                assertEquals(12,dao.book("book")!!.pos)
                assertEquals(7,dao.book("book")!!.readCount)
                assertEquals(listOf(5,0,2),dao.chapters("book").first().map {it.readCount})
                assertEquals("Saved passage",dao.marks().first().single().note)
                dao.recordRead("book",10,4);dao.recordRead("book",10,2)
                assertEquals(9,dao.book("book")!!.readCount)
            }
        } finally {db.close()}
    }
    @Test fun rapidReadingSavesPreserveLatestPositionAndMonotonicChapterProgress(){
        val app=RuntimeEnvironment.getApplication() as Folio
        runBlocking(Dispatchers.IO){
            val id=app.importer.add(shared="Chapter 1\nFirst sentence. Second sentence. Third sentence.\nChapter 2\nFirst line. Second line.",name="Progress writer.txt")
            val book=app.dao.book(id)!!
            val chapters=app.dao.chapters(id).first()
            val first=chapters.first()
            val second=chapters.last()
            assertTrue(second.start>0)
            val writer=app.progressWriter
            val opening=Reading(book,chapters,pos=first.start,activeRead=first.size,totalRead=first.size)
            writer.save(opening)
            repeat(40){
                writer.save(opening.copy(pos=first.start+1,activeRead=1))
                writer.save(opening.copy(pos=second.start,activeRead=0))
            }
            writer.save(opening.copy(pos=second.start+1,activeRead=1))
            writer.flush()
            val saved=app.dao.book(id)!!
            assertEquals(second.start+1,saved.pos)
            assertEquals(first.size+1,saved.readCount)
            assertEquals(listOf(first.size,1),app.dao.chapters(id).first().map {it.readCount})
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