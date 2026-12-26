package dev.folio.voice

import androidx.compose.ui.test.*
import androidx.datastore.preferences.core.edit
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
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
        val paragraph=ui.onNodeWithText("First document. Another line.")
        val textLayouts=mutableListOf<TextLayoutResult>()
        paragraph.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(textLayouts)}
        val tap=textLayouts.single().getBoundingBox("First document. ".length+2).center
        paragraph.performTouchInput {click(tap)}
        ui.onNodeWithText("Read from here").assertIsDisplayed()
        ui.onNodeWithText("Ask AI").assertDoesNotExist()
        assertEquals(0,a.app.player.state.value.pos)
        ui.onNodeWithText("Copy").performClick()
        val clip=a.getSystemService(android.content.ClipboardManager::class.java)
        ui.runOnIdle {assertEquals("Another line.",clip.primaryClip!!.getItemAt(0).text.toString())}
        paragraph.performTouchInput {longClick(tap)}
        ui.onNodeWithText("Pronunciation").assertExists()
        ui.onNodeWithText("Bookmark").assertExists()
        ui.onNodeWithText("Full screen").performClick()
        ui.onNodeWithContentDescription("Library").assertDoesNotExist()
        ui.onNodeWithText("Contents").assertDoesNotExist()
        ui.onNodeWithContentDescription("Play").assertExists()
        paragraph.performTouchInput {click(tap)}
        ui.onNodeWithText("Exit full screen").performClick()
        ui.onNodeWithContentDescription("More").performClick()
        ui.onNodeWithText("Full screen").performClick()
        ui.runOnIdle {assertTrue(a.fullScreen);a.onBackPressedDispatcher.onBackPressed()}
        ui.onNodeWithContentDescription("Library").assertExists()
        paragraph.performTouchInput {click(tap)}
        ui.onNodeWithText("Read from here").performClick()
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
        ui.onNodeWithContentDescription("Play").assertExists()
        ui.onNodeWithContentDescription("Next sentence").assertDoesNotExist()
        ui.onNodeWithContentDescription("Narration").assertExists()
        ui.onNodeWithText("Cover").performClick()
        ui.onNodeWithText("Continue reading").performClick()
        ui.runOnUiThread {a.app.player.seek(chapters[0].start+1)}
        ui.waitUntil(10000){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10));a.app.player.state.value.index==1}
        ui.runOnUiThread {a.nav(Page.Contents)}
        ui.onNode(hasText(chapters.first().title) and hasText("Currently reading")).assertIsSelected()
        ui.onNode(hasText(chapters.first().title) and hasText("${100/chapters.first().size}% read")).assertExists()
        ui.onNode(hasText(chapters[1].title) and hasText("0% read")).assertExists()
        val savedPosition=a.app.player.state.value.pos
        ui.onNodeWithText(chapters[1].title).performClick()
        ui.waitUntil(10000){a.previewChapter?.start==chapters[1].start}
        assertEquals(savedPosition,a.app.player.state.value.pos)
        assertFalse(a.app.player.state.value.playing)
        ui.onNodeWithContentDescription("Play").assertExists()
        ui.runOnUiThread {a.nav(Page.Contents)}
        ui.onNode(hasText(chapters.first().title) and hasText("Currently reading")).assertIsSelected()
        ui.onNodeWithText(chapters[1].title).assertIsNotSelected()
        ui.onNode(hasText(chapters.first().title) and hasText("${100/chapters.first().size}% read")).assertExists()
        ui.onNodeWithText("Read").performClick()
        // Test the actual horizontal gesture against the reader, away from the play button.
        ui.onRoot().performTouchInput {
            swipe(start=center.copy(x=width*.8f),end=center.copy(x=width*.2f),durationMillis=300)
        }
        ui.waitUntil(5000){a.screen==Page.Sleep}
    }
    @Test fun remainingTimeTracksTheBookAndSpeedDuringPreview(){
        val a=ui.activity
        val id=runBlocking(Dispatchers.IO){
            a.app.settings.edit { it[androidx.datastore.preferences.core.stringPreferencesKey("language")]="en-US" }
            a.app.importer.add(shared="Chapter 1\n"+"a".repeat(960)+"\nChapter 2\n"+"b".repeat(950),name="Timing.txt")
        }
        fun await(condition:()->Boolean){
            ui.waitUntil(10000){
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
                condition()
            }
        }
        fun estimate(minutes:Int){
            await {ui.onAllNodesWithText("0 h $minutes min remaining").fetchSemanticsNodes().isNotEmpty()}
        }
        val player=a.app.player
        ui.runOnUiThread {a.open(id)}
        await {player.state.value.book?.id==id}
        ui.runOnUiThread {a.nav(Page.Contents)}
        estimate(3)
        ui.runOnUiThread {player.seek(1)}
        await {player.state.value.pos==1}
        estimate(2)
        ui.runOnUiThread {a.app.set("speed.en-US",200)}
        estimate(1)
        ui.onNodeWithText("Chapter 2").performClick()
        await {ui.onAllNodesWithText("b".repeat(950)).fetchSemanticsNodes().isNotEmpty()}
        assertEquals(1,player.state.value.pos)
        ui.onNodeWithContentDescription("Previous chapter").performClick()
        assertNull(a.previewChapter)
        assertEquals(1,player.state.value.pos)
        ui.onNodeWithContentDescription("Next chapter").performClick()
        ui.onNodeWithContentDescription("Play").performClick()
        await {player.state.value.chapter?.title=="Chapter 2"}
        assertTrue(player.state.value.playing)
        ui.runOnUiThread {player.pause()}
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
