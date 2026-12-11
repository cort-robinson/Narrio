package app.narrio.ui

import app.narrio.data.*
import app.narrio.domain.*
import app.narrio.playback.newBookmark
import app.narrio.reader.CursorRange
import app.narrio.reader.Highlight
import app.narrio.reader.HighlightColor
import org.junit.Assert.*
import org.junit.Test

class NotebookTest {
    private val book = Audiobook("b", "Jane Eyre", "Charlotte Brontë")
    private val cursor = ContentCursor("edition", "chapter", 20)
    private val mark = Highlight("h", book.id, CursorRange(cursor, cursor.copy(offset = 40)), HighlightColor.BLUE,
        "A turning point", "Reader, I married him.", 1, 1)

    @Test fun wordsCanSpanTheBookPassageColorAndNote() {
        val item = NotebookItem(book, highlight = mark)
        assertTrue(NotebookSearch("BRONTE married Blue point", NotebookFilter.NOTES).matches(item))
        assertTrue(NotebookSearch("eyre", NotebookFilter.HIGHLIGHTS).matches(item))
        assertFalse(NotebookSearch("eyre", NotebookFilter.BOOKMARKS).matches(item))
        assertFalse(NotebookSearch("eyre rain").matches(item))
        assertFalse(NotebookSearch(filter = NotebookFilter.NOTES).matches(NotebookItem(book, mark.copy(note = ""))))
    }

    @Test fun aListeningBookmarkKeepsItsRecordingAndDoesNotInventAPage() {
        val audio = AudioCursor("other", "p3", 56800)
        val item = NotebookItem(book, bookmark = newBookmark(book.id, "First meeting", audio = audio))
        assertTrue(NotebookSearch("meeting jane", NotebookFilter.BOOKMARKS).matches(item))
        assertEquals(audio, item.audio)
        assertNull(item.cursor)
    }

    @Test fun offlineAudioRequiresACompleteRecordingOrPhoneFiles() {
        val source = AudioSource("s", "Recording", "MP3", listOf(AudioPart("p", "p", "First")))
        val copy = OfflineBook(book, source, 0, 1, 0, 100, false, false, true)
        val item = ShelfItem(ShelfEntry(book.id, "{}"), book.copy(sources = listOf(source)), BookFormats(book.id, audio = true))
        assertFalse(ShelfView.OFFLINE.includes(item, offlineBookIds(listOf(copy))))
        assertTrue(ShelfView.OFFLINE.includes(item, offlineBookIds(listOf(copy.copy(completedFiles = 1, waiting = false)))))
        assertTrue(ShelfView.OFFLINE.includes(item.copy(book = book.copy(sources = listOf(source.copy(delivery = LocalAudio.DELIVERY)))), emptySet()))
        val done = item.copy(entry = item.entry.copy(playedAt = 1, finishedAt = 2))
        assertTrue(ShelfView.FINISHED.includes(done, emptySet()))
        assertFalse(ShelfView.STARTED.includes(done, emptySet()))
        assertFalse(ShelfView.SAVED.includes(done, emptySet()))
    }
}
