package dev.folio.voice

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import android.net.Uri
import org.robolectric.Shadows
import kotlinx.coroutines.flow.first
import android.os.Looper
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Folio::class,qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BookSelectionUiTest {
    @get:org.junit.Rule val ui=createAndroidComposeRule<MainActivity>()
    @Test fun eachBooksReadButtonOpensThatBook(){
        val a=ui.activity
        val ids=runBlocking(Dispatchers.IO){
            listOf(a.app.importer.add(shared="First document. Another line.",name="First manual book.txt"),
                   a.app.importer.add(shared="Second document. Next line.",name="Second manual book.txt"))
        }
        ui.onNodeWithContentDescription("Read Second manual book").performScrollTo().performClick()
        ui.waitUntil(10000){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10));a.app.player.state.value.book?.id==ids[1]}
        assertFalse(a.app.player.state.value.playing)
        ui.onNodeWithContentDescription("Library").performClick()
        ui.onNodeWithContentDescription("Read First manual book").performScrollTo().performClick()
        ui.waitUntil(10000){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10));a.app.player.state.value.book?.id==ids[0]}
        assertTrue(a.app.player.state.value.lines.first().contains("First"))
        ui.onNodeWithText("Another line.").performClick()
        ui.waitUntil(10000){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10));a.app.player.state.value.pos==1}
        ui.onNodeWithContentDescription("Library").performClick()
        ui.onNodeWithContentDescription("Read Second manual book").performScrollTo().performClick()
        ui.waitUntil(10000){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10));a.app.player.state.value.book?.id==ids[1]}
        ui.onNodeWithContentDescription("Library").performClick()
        ui.onNodeWithContentDescription("Read First manual book").performScrollTo().performClick()
        ui.waitUntil(10000){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10));a.app.player.state.value.book?.id==ids[0]}
        assertEquals(1,a.app.player.state.value.pos)
    }
    @Test fun contentsMarksTheChapterAtTheReadingPosition(){
        val a=ui.activity
        ui.onNodeWithText("Try a story").performClick()
        ui.waitUntil(10000){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10));a.app.player.state.value.chapters.size>1}
        val chapters=a.app.player.state.value.chapters
        ui.runOnUiThread {a.nav(Page.Contents)}
        ui.onNode(hasText(chapters.first().title) and hasText("Currently reading")).assertIsSelected()
        ui.onNodeWithText(chapters[1].title).performClick()
        ui.waitUntil(10000){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10));a.app.player.state.value.chapter?.start==chapters[1].start}
        ui.runOnUiThread {a.nav(Page.Contents)}
        ui.onNode(hasText(chapters[1].title) and hasText("Currently reading")).assertIsSelected()
        ui.onNodeWithText(chapters.first().title).assertIsNotSelected()
    }
    @Test fun folderImportOnlyImportsCheckedBooks(){
        val a=ui.activity
        val first=Uri.parse("content://folio-test/First-folder-book.txt")
        val second=Uri.parse("content://folio-test/Second-folder-book.txt")
        Shadows.shadowOf(a.contentResolver).registerInputStream(first,"First selected file.".byteInputStream())
        Shadows.shadowOf(a.contentResolver).registerInputStream(second,"Second unselected file.".byteInputStream())
        ui.runOnUiThread {a.importChoices=listOf(first to "First-folder-book.txt",second to "Second-folder-book.txt")}
        ui.onNodeWithText("Import selected").assertIsNotEnabled()
        ui.onNodeWithText("First-folder-book.txt").performClick()
        ui.onNodeWithText("Import selected").performClick()
        ui.waitUntil(10000){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10));a.app.player.state.value.book?.title=="First-folder-book"}
        val books=runBlocking(Dispatchers.IO){a.app.dao.books().first()}
        assertEquals(1,books.size)
        assertEquals("First-folder-book",books.single().title)
    }
}
