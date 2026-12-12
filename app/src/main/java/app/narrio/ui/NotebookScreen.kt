package app.narrio.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.narrio.domain.formatTime
import kotlinx.coroutines.flow.catch
import java.text.DateFormat
import java.util.Date

@Composable
internal fun NotebookScreen(vm: NarrioViewModel, search: NotebookSearch, modifier: Modifier = Modifier) {
    val focus = LocalFocusManager.current
    var attempt by remember { mutableIntStateOf(0) }
    var failed by remember(attempt) { mutableStateOf(false) }
    val entries by remember(attempt) { vm.graph.library.notebook().catch { failed = true } }
        .collectAsStateWithLifecycle(null)
    val results = remember(entries, search) { entries.orEmpty().filter(search::matches) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val date = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    LazyColumn(modifier.fillMaxSize().imePadding().testTag("notebook"), contentPadding = PaddingValues(24.dp)) {
        item("controls") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton({ vm.notebookSearch.value = null }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back to my shelf") }
                Text("Notebook", Modifier.semantics { heading() }, style = MaterialTheme.typography.displaySmall)
            }
            if (!entries.isNullOrEmpty()) {
                OutlinedTextField(search.query, { vm.notebookSearch.value = search.copy(query = it) },
                    Modifier.fillMaxWidth().padding(top = 16.dp).testTag("notebook-search"), singleLine = true,
                    placeholder = { Text("Search your notebook", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) }, trailingIcon = {
                        if (search.query.isNotEmpty()) IconButton({ vm.notebookSearch.value = search.copy(query = "") }) {
                            Icon(Icons.Rounded.Close, "Clear notebook search")
                        }
                    }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }), shape = RoundedCornerShape(14.dp))
                LazyRow(Modifier.padding(top = 12.dp).bleed(24.dp), contentPadding = PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(NotebookFilter.entries) { filter ->
                        FilterChip(search.filter == filter, { vm.notebookSearch.value = search.copy(filter = filter) },
                            { Text(filter.label) }, leadingIcon = if (search.filter == filter) {
                                { Icon(Icons.Rounded.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }
                            } else null)
                    }
                }
            }
        }
        when {
            failed -> item { RecoveryState("Couldn't load your notebook", "Your saved places are still on this device.", { attempt++ }) }
            entries == null -> item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 24.dp)) }
            entries.isNullOrEmpty() -> item {
                EmptyState("Keep a favorite passage", "Highlight text or add a note while reading. Bookmark a page or a moment in the player. Search them all here, even offline.", Icons.Rounded.Bookmarks)
            }
            results.isEmpty() -> item {
                EmptyState("No matching entries", "Try a book, author, passage, note, bookmark name or highlight color.", Icons.Rounded.SearchOff)
                TextButton({ vm.notebookSearch.value = NotebookSearch() }) { Text("Show all entries") }
            }
            else -> {
                item("count") {
                    Text("${results.size} ${if (results.size == 1) "entry" else "entries"} · Newest first",
                        Modifier.padding(top = 12.dp, bottom = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.labelMedium, color = muted)
                }
                items(results, key = { it.key }) { item ->
                    Column(Modifier.fillMaxWidth().animateItem().clip(RoundedCornerShape(12.dp))
                        .clickable(onClickLabel = "View entry") { focus.clearFocus(); selected = item.key }
                        .padding(vertical = 20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val color = item.highlight?.color
                            val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
                            Icon(if (color == null) Icons.Rounded.Bookmark else Icons.Rounded.BorderColor, color?.label,
                                Modifier.size(18.dp), tint = color?.let { Color(it.tint(dark)) } ?: MaterialTheme.colorScheme.primary)
                            Text(item.kind, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                            Text(date.format(Date(item.created)), style = MaterialTheme.typography.labelSmall, color = muted)
                        }
                        NotebookText(item, full = false)
                        Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            BookCover(item.book, Modifier.size(40.dp), cacheOnly = true)
                            Column(Modifier.weight(1f)) {
                                Text(item.book.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(item.book.author, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
    selected?.let { id -> entries?.find { it.key == id }?.let { NotebookEntrySheet(vm, it) { selected = null } } }
}

@Composable
private fun NotebookText(item: NotebookItem, full: Boolean) {
    if (item.passage.isNotBlank()) Text(item.passage, Modifier.padding(top = 12.dp),
        style = MaterialTheme.typography.titleLarge, maxLines = if (full) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis)
    if (item.note.isNotBlank()) Text(item.note, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = if (full) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun NotebookEntrySheet(vm: NarrioViewModel, item: NotebookItem, close: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val leave = rememberSheetCloser(state, close)
    val book = item.book
    val editions by remember(book.id) { vm.editions(book.id) }.collectAsStateWithLifecycle(null)
    var editing by rememberSaveable { mutableStateOf(false) }
    var original by rememberSaveable { mutableStateOf("") }
    val edit = when {
        item.bookmark != null -> "Rename bookmark"
        item.note.isBlank() -> "Add note"
        else -> "Edit note"
    }
    ModalBottomSheet(onDismissRequest = close, sheetState = state, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Text(book.title, style = MaterialTheme.typography.headlineSmall)
            Text(book.author, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SelectionContainer { Column { NotebookText(item, full = true) } }
            Spacer(Modifier.height(20.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                item.audio?.let { audio ->
                    Button({ leave { vm.jumpBookmark(book.id, audio) } }) {
                        Icon(Icons.Rounded.PlayArrow, null, Modifier.size(20.dp))
                        Text("Play from ${formatTime(audio.positionMs)}")
                    }
                }
                item.cursor?.let { cursor ->
                    val edition = editions?.find { it.id == cursor.editionId }
                    val switch = edition?.active == false
                    if (editions != null && edition == null) Text("This edition is no longer on your shelf.", style = MaterialTheme.typography.bodyMedium)
                    else FilledTonalButton({ leave { vm.readAt(book.id, cursor, switchEdition = switch) } }, enabled = edition != null) {
                        Icon(Icons.AutoMirrored.Rounded.MenuBook, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (switch) "Switch edition and read" else "Read from here")
                    }
                }
                TextButton({
                    original = if (item.bookmark != null) item.passage else item.note
                    editing = true
                }) { Text(edit) }
            }
        }
    }
    if (editing) {
        var draft by rememberSaveable { mutableStateOf(original) }
        AlertDialog(onDismissRequest = { editing = false }, title = { Text(edit) },
            text = { OutlinedTextField(draft, { draft = it }, Modifier.fillMaxWidth().testTag("notebook-edit"),
                label = { Text(if (item.bookmark != null) "Bookmark name" else "Note") }, maxLines = 6) },
            confirmButton = {
                TextButton({ leave { vm.editMark(item, original, draft) } },
                    enabled = draft.trim() != original && (item.bookmark == null || draft.isNotBlank())) {
                    Text(if (draft.isBlank() && item.bookmark == null) "Remove note" else "Save")
                }
            }, dismissButton = { TextButton({ editing = false }) { Text("Cancel") } })
    }
}
