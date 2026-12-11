package app.narrio.ui

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.narrio.data.AppleBooks
import app.narrio.data.ShelfEntry
import app.narrio.domain.*

@Composable
fun DiscoverScreen(vm: NarrioViewModel, modifier: Modifier = Modifier) {
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val category by vm.category.collectAsStateWithLifecycle()
    val shelf by vm.shelf.collectAsStateWithLifecycle()
    val formats by vm.shelfFormats.collectAsStateWithLifecycle()
    val playing by vm.playback.collectAsStateWithLifecycle()
    val connected by vm.connected.collectAsStateWithLifecycle()
    val torBoxNudge = rememberTorBoxNudge(vm.graph.preferences)
    val recent by vm.recentSearches.collectAsStateWithLifecycle()
    var searchFocused by remember { mutableStateOf(false) }
    // Narrowing results to free recordings lasts for one search; a new search shows everything again.
    var freeOnly by remember(catalog.query) { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val browse = query.isBlank() && (category == "All" || category == vm.homeCategory)
    // A book already on the shelf wears the cover it has there (its recording's own), so it looks the same everywhere.
    val savedBooks = rememberShelfItems(shelf, emptyMap())
    val shelfCovers = remember(savedBooks) { savedBooks.associate { it.entry.bookId to it.book.coverUrl } }
    val localMatches = remember(savedBooks, query) { if (query.isBlank()) 0 else savedBooks.count { matchesShelfQuery(it.book, query) } }
    // Short windows, such as a folding phone's cover screen, tighten the gaps so more books show.
    val short = LocalConfiguration.current.screenHeightDp < SHORT_WINDOW_DP
    LazyColumn(modifier.fillMaxSize().testTag("discover-list"), contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = if (short) 12.dp else 20.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(if (short) 16.dp else 24.dp)) {
        // While searching, results start under the search field; the name returns when the search is cleared. The item
        // itself stays, so the list keeps its top and the name is always back in view.
        item(key = "heading") {
            AnimatedVisibility(query.isBlank(), enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    NarrioMark(); Spacer(Modifier.width(10.dp))
                    Text("narrio", style = MaterialTheme.typography.headlineMedium)
                }
            }
        }
        item(key = "search") {
            OutlinedTextField(query, onValueChange = { vm.search(it) }, modifier = Modifier.fillMaxWidth().onFocusChanged { searchFocused = it.isFocused }.testTag("discover-search"), singleLine = true,
                placeholder = { Text("Search books or authors") },
                // While a search shows, the leading icon goes back to browsing, as the clear button does.
                leadingIcon = { if (query.isNotEmpty()) IconButton({ vm.search(""); focus.clearFocus() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back to browsing") } else Icon(Icons.Rounded.Search, null) },
                // While a typed query loads, the field itself says so; the last results stay readable below it.
                trailingIcon = { AnimatedVisibility(query.isNotEmpty(), enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                    IconButton(onClick = { vm.search("") }) {
                        Crossfade(catalog.loading, label = "searching") { searching ->
                            if (searching) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Icon(Icons.Rounded.Close, "Clear search")
                        }
                    }
                } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { vm.rememberSearch(); focus.clearFocus() }),
                shape = RoundedCornerShape(14.dp))
            AnimatedVisibility(searchFocused && query.isEmpty() && recent.isNotEmpty(), enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                RecentSearchList(recent, { vm.search(it); vm.rememberSearch(it); focus.clearFocus() }, vm::forgetSearch, vm::clearRecentSearches, Modifier.padding(top = 8.dp))
            }
            AnimatedVisibility(query.isBlank(), enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                // The chips run to the screen's edges, so a cut-off chip reads as more to scroll.
                LazyRow(Modifier.padding(top = 10.dp).bleed(24.dp), contentPadding = PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // All, then Classics, whose free public recordings play without TorBox; the check shows where Discover opened.
                    items(AppleBooks.genres.keys.sortedBy { when (it) { "All" -> 0; "Classics" -> 1; else -> 2 } }) { FilterChip(category == it, { vm.search(cat = it) }, { Text(if (it == "All") "All genres" else it) },
                        leadingIcon = { AnimatedVisibility(category == it, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) { Icon(Icons.Rounded.Check, null, Modifier.size(FilterChipDefaults.IconSize)) } }) }
                }
            }
        }
        // While a book plays the listener is already listening; the hint waits for a quieter moment.
        val allFree = catalog.books.isNotEmpty() && catalog.books.all { it.id in catalog.free }
        // Books come first; the hint follows the first few, where it's seen without pushing the list down.
        val nudge = query.isBlank() && torBoxNudge.visible(connected) && playing.book == null
        if (localMatches > 0) item(key = "local-matches") {
            TextButton({ focus.clearFocus(); vm.showShelf(ShelfView.ALL, query) }, Modifier.fillMaxWidth().testTag("local-matches")) {
                Icon(Icons.Rounded.AutoStories, null, Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text("$localMatches ${if (localMatches == 1) "match" else "matches"} on your shelf", Modifier.weight(1f))
                Icon(Icons.Rounded.ChevronRight, null)
            }
        }
        catalog.notice?.let { item(key = "notice") { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        catalog.error?.let { error -> item(key = "error") { RecoveryState("Couldn't load book metadata", error, { vm.search() }) } }
        if (browse) {
            // A book already in the mini-player stays off the row unless reading it is its own thread.
            continueItems(shelf, formats, playing.book?.id, limit = 6).takeIf { it.isNotEmpty() }?.let { going -> item(key = "resume") {
                ContinueRow(going.take(5), vm::continueBook, { vm.open(it.book()) }, Modifier.animateItem(fadeInSpec = androidx.compose.animation.core.tween(240, delayMillis = 160)),
                    seeAll = if (going.size > 5) ({ vm.showShelf(ShelfView.STARTED) }) else null)
            } }
        }
        val freeHere = catalog.books.count { it.id in catalog.free }
        val canFilterFree = query.isNotBlank() && !connected && freeHere > 0 && !catalog.loading
        // The heading shows while books load too, so it is already in place and the rows below it don't move when they arrive.
        if (catalog.loading || catalog.books.isNotEmpty()) {
            if (query.isBlank()) item(key = "browse-title") {
                Column(Modifier.animateItem()) {
                    Text(browseTitle(category), style = MaterialTheme.typography.headlineSmall)
                    // When every book here has a free reading, the heading says so once instead of every row repeating it.
                    AnimatedVisibility(allFree, enter = fadeIn(), exit = fadeOut()) { FreeMark(Modifier.padding(top = 4.dp), "All free to listen") }
                    // Once the TorBox hint is gone, the list itself still says what most of it needs.
                    if (!connected && category != "Classics" && !(torBoxNudge.visible(connected) && playing.book == null)) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Most of these need TorBox.", Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(vm::requestTorBoxConnect) { Text("Connect TorBox") }
                    }
                }
            }
            if (query.isNotBlank()) item(key = "results-title") {
                // Once free recordings are marked, the count says how many, and that count narrows the list to them.
                val count = "${catalog.books.size} ${if (catalog.books.size == 1) "book" else "books"}"
                // Tall enough for the free chip from the start, so the rows don't move down when it appears.
                Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AnimatedContent(if (catalog.loading) "Searching…" else count, Modifier.weight(1f, fill = false),
                        transitionSpec = { fadeIn().togetherWith(fadeOut()) }, label = "results title") {
                        Text(it, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (canFilterFree) FilterChip(freeOnly, { freeOnly = !freeOnly }, { Text("$freeHere free to listen") },
                        leadingIcon = { Icon(Icons.Rounded.Headphones, null, Modifier.size(16.dp)) }, modifier = Modifier.testTag("free-only"))
                }
            }
        }
        if (catalog.loading && catalog.books.isEmpty()) {
            items(4, key = { "skeleton$it" }) { SkeletonBookRow(Modifier.animateItem()) }
        } else if (catalog.books.isNotEmpty()) {
            val listed = if (canFilterFree && freeOnly) catalog.books.filter { it.id in catalog.free } else catalog.books
            val nudgeAfter = if (nudge) minOf(NUDGE_AFTER, listed.size) else listed.size
            listed.forEachIndexed { index, book -> item(key = book.id) {
                BookRow(shelfCovers[book.id]?.takeIf(String::isNotBlank)?.let { book.copy(coverUrl = it) } ?: book, { vm.rememberSearch(catalog.query); vm.open(book) }, Modifier.animateItem().staleWhile(catalog.loading),
                    // The book in the mini-player says so in words where it appears in the list, as on the shelf.
                    extra = when {
                        playing.book?.id == book.id -> ({ Text(playingLine(playing), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) })
                        book.id in catalog.free && !(allFree && query.isBlank()) -> ({ FreeMark() })
                        book.id in shelfCovers -> ({ Text("On your shelf", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) })
                        else -> null
                    })
            }
                if (index == nudgeAfter - 1 && nudge) item(key = "torbox-nudge") {
                    TorBoxNudgeCard(vm::requestTorBoxConnect, torBoxNudge::dismiss, Modifier.animateItem(), marked = catalog.free.isNotEmpty(), compact = true, allFree = allFree)
                }
            }
        } else if (!catalog.loading && catalog.error == null) item(key = "empty") {
            EmptyState(if (localMatches > 0) "No catalog matches" else "No books found", "Try another title or author, or clear the category.", Icons.Rounded.Search)
        }
    }
}

/** "Playing · 10 h 22 m left", "Loading · …" or "Paused · …": the book in the mini-player, in its words, wherever it's listed. */
internal fun playingLine(playing: app.narrio.playback.ListeningState): String {
    // Until the stream reports its length, the book's own length stands in, so the line never loses its time.
    val left = playing.bookTime?.remainingMs ?: (playing.durationMs - playing.positionMs).takeIf { playing.durationMs > 0 }
        ?: playing.book?.durationMs?.takeIf { it > 0 }?.let { it - playing.positionMs }
    val state = when { playing.playing -> "Playing"; playing.buffering -> "Loading"; else -> "Paused" }
    return left?.let { "$state · ${timeLeftLabel(it)} left" } ?: state
}

/** How many books Discover shows before its first-run TorBox hint. */
private const val NUDGE_AFTER = 4

/** Below this height, Discover and a book's page tighten their spacing and cover so actions stay in view. */
internal const val SHORT_WINDOW_DP = 800

/** A book LibriVox has a free reading of. */
@Composable
private fun FreeMark(modifier: Modifier = Modifier, label: String = "Free to listen") {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Headphones, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.secondary)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
    }
}

/** Names what the browse list holds, including what the playful "Wonder" category covers. */
internal fun browseTitle(category: String) = when (category) {
    "Fiction" -> "Popular fiction"
    "Thriller & mystery" -> "Popular thrillers & mysteries"
    "Horror" -> "Popular horror"
    "Wonder" -> "Popular fantasy & science fiction"
    "Romance" -> "Popular romance"
    "Comedy" -> "Popular comedy"
    "Classics" -> "Popular classics"
    "Kids & teens" -> "Popular with kids & teens"
    "Nonfiction" -> "Popular nonfiction"
    "Biography" -> "Popular biographies & memoirs"
    "History" -> "Popular history"
    "Science" -> "Popular science & nature"
    "Self-help" -> "Popular self-help"
    "Business" -> "Popular business & money"
    "Travel" -> "Popular travel & adventure"
    else -> "Popular audiobooks"
}

@Composable
fun BookRow(book: Audiobook, open: () -> Unit, modifier: Modifier = Modifier, recording: Boolean = true, extra: (@Composable ColumnScope.() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null) {
    val interaction = remember { MutableInteractionSource() }
    Row(modifier.fillMaxWidth().pressScale(interaction, .985f).clip(RoundedCornerShape(12.dp)).clickable(interaction, LocalIndication.current, onClick = open),
        // Cover, title and controls share one top edge, so rows of different heights still line up.
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
        BookCover(book, Modifier.size(76.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(book.author, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // An ebook-only book has no narration or delivery to describe; a catalog result's metadata source isn't the listener's concern.
            if (recording && book.provider != "catalog")
                Text(narrationLabel(book), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (recording && book.durationMs > 0) Text(durationLabel(book.durationMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (recording && book.provider != "catalog" && (book.provider != "archive" || book.cacheState != "unchecked")) Text(if (book.provider == "local") "On this phone · Plays offline" else if (book.cacheState == "cached") "Ready in TorBox · ${book.cachedFormats.joinToString(" / ")}" else "${providerLabel(book)} · ${if (book.cacheState == "uncached") "Not cached" else "Cache not checked"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            extra?.invoke(this)
        }
        trailing?.invoke()
    }
}

@Composable
fun LibraryScreen(vm: NarrioViewModel, modifier: Modifier = Modifier) {
    val notebook by vm.notebookSearch.collectAsStateWithLifecycle()
    AnimatedContent(notebook != null, transitionSpec = { Motion.sharedAxisX(targetState) }, label = "shelf notebook") { open ->
        val page = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
        if (open) NotebookScreen(vm, notebook ?: NotebookSearch(), page)
        else ShelfScreen(vm, page)
    }
}

@Composable
private fun ShelfScreen(vm: NarrioViewModel, modifier: Modifier) {
    val view by vm.shelfView.collectAsStateWithLifecycle()
    val shelf by vm.shelf.collectAsStateWithLifecycle()
    val formats by vm.shelfFormats.collectAsStateWithLifecycle()
    val filter by vm.shelfFilter.collectAsStateWithLifecycle()
    val importing by vm.ebookImport.collectAsStateWithLifecycle()
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val playing by vm.playback.collectAsStateWithLifecycle()
    val sort by vm.shelfSort.collectAsStateWithLifecycle()
    val connected by vm.connected.collectAsStateWithLifecycle()
    val needsTorBox by vm.needsTorBox.collectAsStateWithLifecycle()
    val typed by vm.shelfQuery.collectAsStateWithLifecycle()
    var remove by remember { mutableStateOf<Audiobook?>(null) }
    var showFinished by rememberSaveable { mutableStateOf(false) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { vm.importEbook(it) }
    val addEbook: () -> Unit = { vm.beginEbookImport(null); chooser.launch(arrayOf("application/epub+zip", "text/plain", "application/octet-stream")) }
    val items = rememberShelfItems(shelf, formats)
    // A large shelf always shows its search; a smaller one opens it from the search button. A leftover query stays visible.
    val alwaysSearchable = shelf.size > SHELF_SEARCH_AT
    // A shelf of a couple of books needs no filters, search, or sort; they appear once there's something to organize.
    val organizable = view != ShelfView.ALL || shelf.size >= SHELF_ORGANIZE_AT || filter != ShelfFilter.ALL || typed.isNotEmpty()
    val searchable = alwaysSearchable || typed.isNotEmpty() || searchOpen
    val query = if (searchable) typed.trim() else ""
    // By recent activity, the book being listened to leads, so coming back finds it in the same place on every screen.
    val playingId = playing.book?.id
    val byBook = remember(downloads) { downloads.groupBy { it.book.id } }
    val downloaded = remember(downloads) { offlineBookIds(downloads) }
    val visible = remember(items, filter, view, downloaded, query, sort, playingId) {
        sortShelf(items.filter { view.includes(it, downloaded) && filter.matches(it.formats) && matchesShelfQuery(it.book, query) }, sort)
            .let { sorted -> if (sort == ShelfSort.RECENT) sorted.sortedByDescending { it.entry.bookId == playingId } else sorted }
    }
    val (finished, going) = remember(visible) { visible.partition { it.finished } }
    // Finished books fold away under their own heading, unless they're all that's left to show.
    val finishedCollapsible = going.isNotEmpty() && query.isEmpty()
    val finishedOpen = showFinished || !finishedCollapsible
    LazyColumn(modifier.fillMaxSize().testTag("shelf"), contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        item(key = "heading") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("My shelf", Modifier.weight(1f), style = MaterialTheme.typography.displaySmall)
                TextButton({ vm.notebookSearch.value = NotebookSearch() }, Modifier.testTag("open-notebook")) {
                    Icon(Icons.Rounded.Bookmarks, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Notebook")
                }
            }
            if (organizable) ShelfFilters(filter, vm::setShelfFilter, Modifier.padding(top = 12.dp))
            if (view != ShelfView.ALL) InputChip(true, { vm.shelfView.value = ShelfView.ALL }, { Text(view.label) },
                trailingIcon = { Icon(Icons.Rounded.Close, "Clear shelf view", Modifier.size(18.dp)) })
            if (searchable) ShelfSearchField(typed, vm::setShelfQuery, Modifier.padding(top = 16.dp),
                close = if (alwaysSearchable) null else ({ vm.setShelfQuery(""); searchOpen = false }), focus = searchOpen)
            if (organizable) ShelfSortBar(visible.size, shelf.size, sort, vm::setShelfSort, view, { vm.shelfView.value = it }, Modifier.padding(top = 8.dp),
                search = if (searchable) null else ({ searchOpen = true }))
        }
        if (importing.working || importing.error != null) item(key = "import") { EbookImportStatus(importing, addEbook, vm::dismissEbookImport, Modifier.animateItem()) }
        if (shelf.isEmpty()) item(key = "empty") {
            Spacer(Modifier.height(30.dp))
            EmptyState("Nothing saved yet", "Save a book or start listening, or add an ebook file. Your books, progress, and bookmarks stay here on this device.", Icons.Rounded.AutoStories)
            Spacer(Modifier.height(20.dp))
            Button({ vm.navigate(0) }, Modifier.fillMaxWidth()) { Text("Discover books") }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(addEbook, Modifier.fillMaxWidth(), enabled = !importing.working) { Text("Add an EPUB or text file") }
        } else if (visible.isEmpty() && view != ShelfView.ALL) item(key = "empty-view") {
            val message = when {
                filter != ShelfFilter.ALL || query.isNotEmpty() -> "Try another format or clear your search."
                view == ShelfView.OFFLINE -> "Download a recording or add audio files from your phone."
                view == ShelfView.STARTED -> "Start reading or listening to see your unfinished books here."
                view == ShelfView.FINISHED -> "Finish a book or mark one as finished from its menu."
                else -> "Books you save for later appear here until you start reading or listening."
            }
            EmptyState("No matches in ${view.label}", message, Icons.Rounded.SearchOff)
            TextButton({ vm.showShelf(ShelfView.ALL) }, Modifier.fillMaxWidth()) { Text("Show all books") }
        } else if (visible.isEmpty() && query.isNotEmpty()) item(key = "empty-search") {
            EmptyState("No books match", "Nothing on your shelf has “$query” in its title or author${if (filter == ShelfFilter.ALL) "" else " under ${filter.label}"}.", Icons.Rounded.SearchOff)
            Spacer(Modifier.height(12.dp))
            TextButton({ vm.setShelfQuery(""); vm.setShelfFilter(ShelfFilter.ALL) }, Modifier.fillMaxWidth()) { Text("Show all ${shelf.size} ${if (shelf.size == 1) "book" else "books"}") }
        } else if (visible.isEmpty()) item(key = "empty-filter") {
            val (title, message) = emptyFilterCopy(filter)
            EmptyState(title, message, if (filter == ShelfFilter.EBOOKS) Icons.AutoMirrored.Rounded.MenuBook else Icons.Rounded.AutoStories)
            Spacer(Modifier.height(12.dp))
            if (filter == ShelfFilter.EBOOKS) OutlinedButton(addEbook, Modifier.fillMaxWidth(), enabled = !importing.working) { Text("Add an EPUB or text file") }
            TextButton({ vm.setShelfFilter(ShelfFilter.ALL) }, Modifier.fillMaxWidth()) { Text("Show all ${shelf.size} ${if (shelf.size == 1) "book" else "books"}") }
        }
        val row: @Composable LazyItemScope.(ShelfItem) -> Unit = { (entry, book, bookFormats) ->
            Column(Modifier.animateItem()) {
                val here = playing.book?.id == entry.bookId
                // The book in the mini-player shows its live place, so the row and the player never disagree.
                val live = if (!here) null else playingLine(playing)
                ShelfRow(entry, book, bookFormats, here, live, !connected && entry.bookId in needsTorBox, { vm.continueBook(entry) }, { vm.open(book) },
                    { vm.setFinished(entry.bookId, it) }, removeBook = { remove = book }, connect = vm::requestTorBoxConnect,
                    offlineOnly = view == ShelfView.OFFLINE, livePlace = if (here) PlaceSummary(PositionOrigin.LISTENING, live.orEmpty(), playing.progress) else null)
                if (view == ShelfView.OFFLINE) book.phoneSources().forEach { source ->
                    val recording = remember(book, source) { vm.phoneRecording(book, source) }
                    FilledTonalButton({ vm.start(recording, source, source.delivery) }, Modifier.padding(top = 12.dp)) {
                        Icon(Icons.Rounded.PlayArrow, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Play offline · ${recording.releaseTitle.ifBlank { source.label }}")
                    }
                }
                byBook[entry.bookId].orEmpty().forEach { download ->
                    if (view != ShelfView.OFFLINE || download.complete) {
                        Spacer(Modifier.height(14.dp))
                        OfflineStatus(vm, download)
                    }
                }
                Spacer(Modifier.height(20.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        items(going, key = { it.entry.bookId }, itemContent = row)
        if (finished.isNotEmpty()) {
            item(key = "finished-header") { FinishedHeader(finished.size, finishedOpen, finishedCollapsible, { showFinished = !showFinished }, Modifier.animateItem()) }
            if (finishedOpen) items(finished, key = { it.entry.bookId }, itemContent = row)
        }
        // The Ebooks filter offers adding one under its list; a book's own page adds an ebook or audio file for that book.
        if (shelf.isNotEmpty() && filter == ShelfFilter.EBOOKS && visible.isNotEmpty()) item(key = "add-file") {
            // A footer action under the last row's divider, so the list holds only books.
            Column(Modifier.animateItem()) {
                TextButton({ if (!importing.working) addEbook() }, Modifier.padding(top = 8.dp).heightIn(min = 48.dp).testTag("shelf-add-ebook")) {
                    Icon(Icons.Rounded.UploadFile, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Add an ebook from your phone")
                }
            }
        }
    }
    remove?.let { book -> AlertDialog(onDismissRequest = { remove = null }, title = { Text("Remove from your shelf?") },
        text = { Text("This removes phone downloads, ebooks, saved progress, highlights, notes, and bookmarks for ${book.title} on this device.") },
        confirmButton = { TextButton({ vm.remove(book); remove = null }) { Text("Remove") } }, dismissButton = { TextButton({ remove = null }) { Text("Keep book") } }) }
}

@Composable
private fun ShelfRow(entry: ShelfEntry, book: Audiobook, formats: BookFormats, nowPlaying: Boolean, live: String?, needsTorBox: Boolean, resume: () -> Unit, details: () -> Unit, setFinished: (Boolean) -> Unit, removeBook: () -> Unit,
                     connect: (() -> Unit)? = null, offlineOnly: Boolean = false, livePlace: PlaceSummary? = null) {
    val finished = entry.finishedAt > 0
    val mode = formats.leadingMode
    var menu by remember { mutableStateOf(false) }
    // A shelf row is the book, its formats, and its place; the recording's details live on the book's page.
    // Formats and the place sit in the text column beside the cover.
    BookRow(book, details, recording = false, extra = {
        FormatMarks(formats, Modifier.padding(top = 2.dp), needsTorBox, connect)
        if (finished) FinishedMark(Modifier.padding(top = 6.dp))
        // A book just started has no saved place yet; the player's place stands in, so the row keeps its line and bar.
        else (placeSummary(formats) ?: livePlace)?.let { place -> ShelfProgress(place, Modifier.padding(top = 6.dp), live = live) }
    }) {
        // Continue and the overflow sit together at the row's edge, so a shelf entry is one line of controls.
        Row(verticalAlignment = Alignment.CenterVertically) {
            when {
                // A different recording may have played last. Only the named offline copies below play here.
                offlineOnly -> Unit
                mode == PositionOrigin.READING -> IconButton(resume) {
                    Icon(Icons.AutoMirrored.Rounded.MenuBook, "${if (formats.lastMode == PositionOrigin.READING) "Continue reading" else "Read"} ${book.title}", tint = MaterialTheme.colorScheme.primary)
                }
                // The book playing now is controlled from the mini-player below; its row says so instead.
                nowPlaying -> Unit
                entry.sourceJson.isNotBlank() -> IconButton(resume) { Icon(Icons.Rounded.PlayArrow, "Resume ${book.title}", tint = MaterialTheme.colorScheme.primary) }
            }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "More for ${book.title}") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text(if (finished) "Mark as not finished" else "Mark as finished") },
                        leadingIcon = { Icon(if (finished) Icons.Rounded.RemoveDone else Icons.Rounded.TaskAlt, null) }, onClick = { menu = false; setFinished(!finished) })
                    DropdownMenuItem(text = { Text("Remove from shelf") }, leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null) }, onClick = { menu = false; removeBook() })
                }
            }
        }
    }
    shelfPreparationLabel(entry.state)?.let { label ->
        Spacer(Modifier.height(12.dp))
        Text(label, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.labelMedium,
            color = if (entry.state == "failed") MaterialTheme.colorScheme.error else if (entry.state == "paused") MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun RecoveryState(title: String, message: String, retry: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(14.dp)).padding(20.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp)); Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(retry) { Text("Try again") }
    }
}

@Composable
fun EmptyState(title: String, message: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Column(Modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.secondary)
        Spacer(Modifier.height(20.dp)); Text(title, style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(12.dp)); Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
