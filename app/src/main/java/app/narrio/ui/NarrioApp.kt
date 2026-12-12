package app.narrio.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.*
import androidx.lifecycle.compose.*
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.window.layout.*
import app.narrio.domain.Audiobook
import app.narrio.domain.ThemeContrast
import app.narrio.domain.forBook
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Compact navigation states. Identity is by key so detail refreshes never restart a transition. */
private sealed interface Screen { val depth: Int }
private data object Home : Screen { override val depth = 0 }
/** A book has one page however it was reached, so its key is the book alone. */
private data class Details(val id: String) : Screen { override val depth = 1 }
private data object Listening : Screen { override val depth = 3 }
private data class Reading(val id: String) : Screen { override val depth = 3 }

@Composable
fun NarrioApp(activity: ComponentActivity, vm: NarrioViewModel = viewModel()) {
    val appearance by vm.appearance.collectAsStateWithLifecycle()
    val selected by vm.selection.collectAsStateWithLifecycle()
    val playerOpen by vm.playerOpen.collectAsStateWithLifecycle()
    val startingBook by vm.startingBook.collectAsStateWithLifecycle()
    val state by vm.playback.collectAsStateWithLifecycle()
    val destination by vm.destination.collectAsStateWithLifecycle()
    val reader by vm.reader.collectAsStateWithLifecycle()
    val ebookWebsite by vm.ebookWebsite.collectAsStateWithLifecycle()
    val windowInfo by remember(activity) { WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity).map { it as WindowLayoutInfo? } }.collectAsStateWithLifecycle(null)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) vm.graph.playback.visible = true
            if (event == Lifecycle.Event.ON_STOP) vm.graph.playback.visible = false
            vm.graph.offline.visible = vm.graph.playback.visible
            if (event == Lifecycle.Event.ON_START || event == Lifecycle.Event.ON_STOP) vm.graph.updates.visibility(vm.graph.playback.visible)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        vm.graph.playback.visible = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        vm.graph.offline.visible = vm.graph.playback.visible
        vm.graph.updates.visibility(vm.graph.playback.visible)
        onDispose { vm.graph.playback.visible = false; vm.graph.offline.visible = false; vm.graph.updates.visibility(false); lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    // Asked once per install: at the first playback, or when TorBox starts getting a book ready, whichever comes first.
    val askNotifications = {
        if (Build.VERSION.SDK_INT >= 33 && !vm.graph.preferences.getBoolean("notificationAsked", false)) {
            vm.graph.preferences.edit().putBoolean("notificationAsked", true).apply()
            if (ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(state.playing) { if (state.playing) askNotifications() }
    LaunchedEffect(vm) { vm.notificationsWanted.collect { askNotifications() } }
    // Exiting detail content keeps rendering the book it showed, even after the selection clears.
    val recentBooks = remember { HashMap<String, Audiobook>() }
    selected.book?.let { recentBooks[it.id] = it }
    val bookFor: (String) -> Audiobook? = { id -> selected.book?.takeIf { it.id == id } ?: recentBooks[id] }
    // Each book keeps its scroll position, so returning to a book lands where the listener left it.
    val detailScroll = remember { object : LinkedHashMap<String, LazyListState>(16, .75f, true) { override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LazyListState>) = size > 12 } }
    val scrollFor: (String) -> LazyListState = { id -> detailScroll.getOrPut(id) { LazyListState() } }
    // A closing reader keeps rendering the book it showed while it animates away.
    var recentReader by remember { mutableStateOf<ReaderRequest?>(null) }
    reader?.let { recentReader = it }
    val backEnabled = selected.book != null || playerOpen || reader != null || destination != 0
    val goBack: () -> Unit = { when {
        playerOpen || selected.book != null || reader != null -> vm.back()
        destination == 1 && vm.notebookSearch.value != null -> vm.notebookSearch.value = null
        else -> vm.navigate(0)
    } }

    // The book being read, or heard in the open Listening room, colours the whole window, system bars included.
    val bookThemes by vm.bookThemes.collectAsStateWithLifecycle()
    val themedBook = reader?.book ?: state.book?.takeIf { playerOpen }
    val bookChoice = themedBook?.let { bookThemes.choice(it.id, appearance) }
    LaunchedEffect(themedBook?.id, bookChoice) { themedBook?.let(vm::ensureCoverColours) }
    val themed = remember(appearance, bookThemes, themedBook?.id, reader != null) { appearance.forBook(themedBook?.id, bookThemes, reading = reader != null) }
    NarrioTheme(themed) {
        val dark = ThemeContrast.foreground(MaterialTheme.colorScheme.background.toArgb()) == 0xFFFFFF
        SideEffect { WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark } }
        val snackbar = remember { SnackbarHostState() }
        LaunchedEffect(vm) { vm.messages.collect { snackbar.showSnackbar(it) } }
        LaunchedEffect(vm) { vm.positionJumps.collectLatest { jump -> try { snackbar.showJump(jump) } finally { vm.finishJump(jump) } } }
        LaunchedEffect(vm) {
            vm.dismissedPlayback.collectLatest { dismissed ->
                if (snackbar.showSnackbar("Closed ${dismissed.book?.title}. Your place is saved.", "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) vm.undoDismissPlayback(dismissed)
            }
        }
        val updates by vm.graph.updates.state.collectAsStateWithLifecycle()
        var announcedUpdate by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(-1L) }
        LaunchedEffect(updates.phase, updates.available?.code, state.playing, state.buffering) {
            val candidate = updates.available
            if (updates.phase == app.narrio.updates.UpdatePhase.READY && candidate != null &&
                candidate.code != announcedUpdate && !state.playing && !state.buffering) {
                announcedUpdate = candidate.code
                if (snackbar.showSnackbar("Narrio update ready", "Settings", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) vm.navigate(2)
            }
        }
        val density = LocalDensity.current
        val fold = windowInfo?.displayFeatures?.filterIsInstance<FoldingFeature>()?.firstOrNull()
        // Tabletop takes the whole window for the open player, or for reading along with the narration.
        val tabletop = fold?.orientation == FoldingFeature.Orientation.HORIZONTAL && fold.state == FoldingFeature.State.HALF_OPENED && (playerOpen || reader?.together == true)
        var barHeight by remember { mutableStateOf(0.dp) }
        val snackbarLift = remember { mutableStateOf(0.dp) }
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground, LocalFold provides fold, LocalSnackbarLift provides snackbarLift) {
        // Screens pad themselves below the status bar and beside cutouts; the reader alone draws edge to edge.
        val shellInsets = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            val windowWidth = maxWidth
            val expanded = maxWidth >= 600.dp && !tabletop
            val statusTop = WindowInsets.statusBars.getTop(density)
            val current: Screen = when {
                reader != null -> Reading(reader!!.book.id)
                playerOpen && (state.book != null || startingBook != null) -> Listening
                selected.book != null -> Details(selected.book!!.id)
                else -> Home
            }
            when {
                tabletop -> {
                    BackHandler(backEnabled, goBack)
                    val hingeY = with(density) { (fold!!.bounds.top - statusTop).toDp().value }
                    val gap = with(density) { fold!!.bounds.height().toDp().value }
                    val open = reader
                    if (open != null) ReaderScreen(vm, open.book.id, vm::closeReader, open.together, open.fromListening)
                    else PlayerScreen(vm, true, shellInsets.fillMaxSize().navigationBarsPadding(), hingeY, gap)
                }
                expanded -> {
                    BackHandler(backEnabled, goBack)
                    // A landscape phone has width but little height: give an open player the whole canvas.
                    val fullPlayer = maxHeight < 480.dp && playerOpen && (state.book != null || startingBook != null)
                    // The reader takes the whole window, rail included: a book open on the inner display is just the book.
                    AnimatedContent(reader != null, Modifier.fillMaxSize(), transitionSpec = { Motion.sharedAxisX(targetState) }, label = "reading") { reading ->
                        if (reading) recentReader?.let { ReaderScreen(vm, it.book.id, vm::closeReader, it.together, it.fromListening) }
                        else Row(shellInsets.fillMaxSize().navigationBarsPadding()) {
                            NavigationRail(containerColor = MaterialTheme.colorScheme.background, modifier = Modifier.width(80.dp), header = { Spacer(Modifier.height(24.dp)) }) {
                                navItems.forEachIndexed { index, item -> NavigationRailItem(destination == index && !fullPlayer, { vm.navigate(index) }, icon = { Icon(item.icon, item.label) }, label = { Text(item.label) }, modifier = Modifier.padding(bottom = 18.dp)) }
                            }
                            AnimatedContent(fullPlayer, Modifier.weight(1f).fillMaxHeight(), transitionSpec = { if (targetState) Motion.rise() else Motion.fall() }, label = "full canvas") { player ->
                                if (player) PlayerScreen(vm, true, Modifier.fillMaxSize())
                                else ExpandedPanes(vm, windowWidth, fold, density, destination, bookFor, scrollFor, playerOpen, state.book != null, selected.book?.id)
                            }
                        }
                    }
                }
                else -> CompactShell(vm, current, destination, state.book != null, bookFor, { recentReader }, scrollFor, backEnabled, goBack, barHeight, shellInsets) { barHeight = it }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).then(when {
                snackbarLift.value > 0.dp -> Modifier.padding(bottom = snackbarLift.value)
                !expanded && !tabletop && (current == Home || current is Details && state.book != null) -> Modifier.padding(bottom = barHeight)
                else -> Modifier.navigationBarsPadding()
            })) { NarrioSnackbar(it) }
        }
        }
        ebookWebsite.request?.let { request -> EbookWebsiteBrowser(request, ebookWebsite, vm::closeEbookWebsite) { vm.downloadWebsiteEbook(request, it) } }
        ConnectTorBoxSheet(vm)
    }
}

@Composable
private fun CompactShell(vm: NarrioViewModel, current: Screen, destination: Int, hasPlayback: Boolean, bookFor: (String) -> Audiobook?, readerFor: () -> ReaderRequest?, scrollFor: (String) -> LazyListState,
                         backEnabled: Boolean, goBack: () -> Unit, barHeight: Dp, shellInsets: Modifier, onBarHeight: (Dp) -> Unit) {
    val seekState = remember { SeekableTransitionState(current) }
    LaunchedEffect(current) { seekState.animateTo(current) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    // Predictive Back scrubs the real transition: the listener sees where Back leads before letting go.
    PredictiveBackHandler(backEnabled) { events ->
        val target = predictBack(vm, current)
        try {
            events.collect { event -> if (target != current) seekState.seekTo(event.progress, target) }
            goBack()
        } catch (cancelled: CancellationException) {
            scope.launch { seekState.animateTo(current) }
            throw cancelled
        }
    }
    val transition = rememberTransition(seekState, label = "screen")
    Box(Modifier.fillMaxSize()) {
        // While the Listening room rises or drops it draws above the mini-player and tabs, so they never show over it.
        val roomMoving = transition.currentState == Listening || transition.targetState == Listening
        transition.AnimatedContent(Modifier.fillMaxSize().zIndex(if (roomMoving) 1f else 0f), transitionSpec = {
            when {
                targetState == Listening -> Motion.rise()
                initialState == Listening -> Motion.fall()
                else -> Motion.sharedAxisX(targetState.depth > initialState.depth)
            }
        }, contentKey = { it }) { screen ->
            // Each screen is opaque, so one sliding over another hides it rather than showing through. Screens with the
            // tabs stop short of them, so the tabs and mini-player below show through while the Listening room moves.
            Box(Modifier.fillMaxSize().padding(bottom = if (screen == Home || screen is Details) barHeight else 0.dp)
                .background(MaterialTheme.colorScheme.background)) {
            when (screen) {
                Home -> Box(shellInsets.fillMaxSize()) {
                    HomeDestinations(vm, destination)
                    // Scrolled rows fade out under the status bar rather than being cut through at its edge.
                    val page = MaterialTheme.colorScheme.background
                    Box(Modifier.fillMaxWidth().height(24.dp).background(androidx.compose.ui.graphics.Brush.verticalGradient(0f to page, .4f to page, 1f to page.copy(alpha = 0f))))
                }
                // A book's page keeps the tabs (and the mini-player above them), so going back never moves either.
                is Details -> bookFor(screen.id)?.let { DetailPane(vm, it, true, shellInsets, scrollFor(it.id)) }
                // The room's surface reaches the top edge, so as it rises nothing of the page shows above it.
                Listening -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    PlayerScreen(vm, true, shellInsets.fillMaxSize().navigationBarsPadding())
                }
                is Reading -> readerFor()?.takeIf { it.book.id == screen.id }?.let { ReaderScreen(vm, it.book.id, vm::closeReader, it.together, it.fromListening) }
            }
            }
        }
        // While a book plays, its controls stay at the bottom of every screen, above the tabs. The Listening room and
        // the reader carry their own.
        Column(Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .onSizeChanged { onBarHeight(with(density) { it.height.toDp() }) }) {
            // The bottom bar draws above the screens, so when the Listening room or the reader rises it fades away at
            // once rather than sliding over them.
            // Coming back from the reader, it waits for the reader to drop most of the way, so it never draws over it.
            // The Listening room draws above it while it moves, uncovering the mini-player and tabs as it drops.
            val fromRoom = transition.currentState == Listening
            val barDelay = if (fromRoom) 200 else Motion.MEDIUM * 2 / 3
            // From the room they're already in place underneath it, so the page's bottom is never empty; the room fades
            // as it passes them, so the two players never stand out together.
            val barEnter = if (fromRoom) EnterTransition.None else fadeIn(androidx.compose.animation.core.tween(Motion.SHORT, delayMillis = barDelay))
            transition.AnimatedVisibility({ it == Home || it is Details },
                enter = barEnter,
                exit = fadeOut(androidx.compose.animation.core.tween(Motion.SHORT / 2))) {
                AnimatedVisibility(hasPlayback, enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    // A short fade above it, so a page scrolling underneath trails off rather than being cut through.
                    val page = MaterialTheme.colorScheme.background
                    MiniPlayer(vm, Modifier.drawBehind {
                        val fade = 20.dp.toPx()
                        drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(page.copy(alpha = 0f), page), startY = -fade, endY = 0f),
                            topLeft = androidx.compose.ui.geometry.Offset(0f, -fade), size = androidx.compose.ui.geometry.Size(size.width, fade))
                    })
                }
            }
            // The tabs stay on home and a book's page alike, so moving between them leaves the bottom of the screen still.
            transition.AnimatedVisibility({ it == Home || it is Details },
                enter = barEnter,
                exit = fadeOut(androidx.compose.animation.core.tween(Motion.SHORT / 2))) {
                // Without a mini-player above it, the tabs carry the same short fade, so text scrolling under them trails off.
                val page = MaterialTheme.colorScheme.background
                NavigationBar(Modifier.drawBehind {
                    if (!hasPlayback) {
                        val fade = 20.dp.toPx()
                        drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(page.copy(alpha = 0f), page), startY = -fade, endY = 0f),
                            topLeft = androidx.compose.ui.geometry.Offset(0f, -fade), size = androidx.compose.ui.geometry.Size(size.width, fade))
                    }
                }, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    navItems.forEachIndexed { index, item -> NavigationBarItem(destination == index, { vm.navigate(index) }, icon = { Icon(item.icon, item.label) }, label = { Text(item.label) }) }
                }
            }
        }
    }
}

/** Mirrors [NarrioViewModel.back] so a gesture can preview its destination before committing. */
private fun predictBack(vm: NarrioViewModel, current: Screen): Screen {
    val selected = vm.selection.value.book
    val reader = vm.reader.value
    return when {
        // Back from read along returns to the Listening room, or stays in the reader with read along turned off.
        current is Reading && reader?.together == true -> if (reader.fromListening && vm.playback.value.book != null) Listening else current
        current == Listening || current is Reading -> selected?.let { Details(it.id) } ?: Home
        else -> Home
    }
}

@Composable
private fun ExpandedPanes(vm: NarrioViewModel, windowWidth: Dp, fold: FoldingFeature?, density: androidx.compose.ui.unit.Density, destination: Int,
                          bookFor: (String) -> Audiobook?, scrollFor: (String) -> LazyListState, playerOpen: Boolean, hasPlayback: Boolean, selectedId: String?) {
    Row(Modifier.fillMaxSize()) {
        val available = windowWidth - 80.dp
        val separating = fold?.isSeparating == true && fold.orientation == FoldingFeature.Orientation.VERTICAL
        val leftWidth = if (separating) with(density) { fold!!.bounds.left.toDp() } - 80.dp else available * .53f
        val pane = when {
            playerOpen && hasPlayback -> "player"
            selectedId != null -> "detail:$selectedId"
            hasPlayback -> "player"
            else -> "welcome"
        }
        Column(Modifier.width(leftWidth.coerceIn(250.dp, available - 250.dp)).fillMaxHeight()) {
            Box(Modifier.weight(1f)) { HomeDestinations(vm, destination) }
            // The mini-player earns its place only while a book's details cover the listening room.
            AnimatedVisibility(hasPlayback && pane != "player", enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(), exit = shrinkVertically() + fadeOut()) { MiniPlayer(vm) }
        }
        if (separating) Spacer(Modifier.width(with(density) { fold!!.bounds.width().toDp() }.coerceAtLeast(1.dp)))
        else VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        AnimatedContent(pane, Modifier.weight(1f).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceContainerLow),
            transitionSpec = { Motion.fadeThrough() }, label = "secondary pane") { key ->
            when {
                key == "player" -> PlayerScreen(vm, false)
                key.startsWith("detail:") -> bookFor(key.removePrefix("detail:"))?.let { DetailPane(vm, it, false, listState = scrollFor(it.id)) }
                else -> WelcomePane()
            }
        }
    }
}

@Composable
private fun HomeDestinations(vm: NarrioViewModel, destination: Int) {
    AnimatedContent(destination, transitionSpec = { Motion.fadeThrough() }, label = "destination") { MainDestination(vm, it) }
}

private data class NavItem(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)
private val navItems = listOf(NavItem("Discover", Icons.Rounded.Explore), NavItem("My shelf", Icons.Rounded.AutoStories), NavItem("Settings", Icons.Rounded.Tune))
@Composable
private fun MainDestination(vm: NarrioViewModel, destination: Int, modifier: Modifier = Modifier) {
    when (destination) { 1 -> LibraryScreen(vm, modifier); 2 -> SettingsScreen(vm, modifier); else -> DiscoverScreen(vm, modifier) }
}
@Composable
private fun WelcomePane() {
    BoxWithConstraints(Modifier.fillMaxSize()) {
    // The garden scales down on short panes so its invitation and action always stay visible.
    val coverHeight = (maxHeight * .42f).coerceIn(120.dp, 278.dp)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        BookCover(NarrioViewModel.curated.first(), Modifier.width(coverHeight / 1.46f).height(coverHeight), coverHeight > 200.dp)
        Spacer(Modifier.height(32.dp))
        Text("Choose a book", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(12.dp))
        Text("Its details, ebook, and listening sources open here.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
    }
}
