package app.narrio.ui

import app.narrio.data.BookmarkEntry
import app.narrio.data.LibraryDao
import app.narrio.data.contentCursor
import app.narrio.domain.Audiobook
import app.narrio.domain.formatTime
import app.narrio.playback.audioCursor
import app.narrio.reader.Highlight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*

internal enum class NotebookFilter(val label: String) {
    ALL("All"), NOTES("Notes"), HIGHLIGHTS("Highlights"), BOOKMARKS("Bookmarks")
}

internal data class NotebookSearch(val query: String = "", val filter: NotebookFilter = NotebookFilter.ALL) {
    private val terms = folded(query).split(Regex("\\s+")).filter(String::isNotBlank)

    fun matches(item: NotebookItem): Boolean = when (filter) {
        NotebookFilter.ALL -> true
        NotebookFilter.NOTES -> item.note.isNotBlank()
        NotebookFilter.HIGHLIGHTS -> item.highlight != null
        NotebookFilter.BOOKMARKS -> item.bookmark != null
    } && terms.all { it in item.searchText }
}

/** Only stored places are offered. A mapped estimate must never masquerade as an exact saved time. */
internal class NotebookItem(val book: Audiobook, val highlight: Highlight? = null, val bookmark: BookmarkEntry? = null) {
    init { require((highlight == null) != (bookmark == null)) }
    val key = highlight?.let { "highlight:${it.id}" } ?: "bookmark:${bookmark!!.id}"
    val created = highlight?.createdAtMs ?: bookmark!!.createdAt
    val cursor = highlight?.range?.start ?: bookmark?.contentCursor()
    val audio = bookmark?.audioCursor()
    val passage = highlight?.text ?: bookmark!!.label
    val note = highlight?.note.orEmpty()
    val kind = when {
        note.isNotBlank() -> "Note"
        highlight != null -> "Highlight"
        audio != null -> "Bookmark · ${formatTime(audio.positionMs)}"
        else -> "Reading bookmark"
    }
    val searchText = folded("${book.title} ${book.author} $passage $note ${highlight?.color?.label.orEmpty()} $kind")
}

/** Subscribe only while the notebook is visible. Playback ticks don't invalidate the text index. */
internal fun LibraryDao.notebook() = combine(
    observeShelf().map { entries -> entries.associate { it.bookId to it.bookJson } }.distinctUntilChanged()
        .map { books -> books.mapValues { app.narrio.data.NarrioJson.decodeFromString<Audiobook>(it.value) } },
    allAnnotations().map { entries -> entries.mapNotNull(Highlight::of) },
    allBookmarks(),
) { books, highlights, bookmarks ->
    buildList {
        highlights.forEach { mark -> books[mark.bookId]?.let { add(NotebookItem(it, highlight = mark)) } }
        bookmarks.forEach { mark -> books[mark.bookId]?.let { add(NotebookItem(it, bookmark = mark)) } }
    }.sortedWith(compareByDescending<NotebookItem> { it.created }.thenBy { it.key })
}.flowOn(Dispatchers.Default)
