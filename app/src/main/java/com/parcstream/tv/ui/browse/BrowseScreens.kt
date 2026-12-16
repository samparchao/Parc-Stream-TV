package com.parcstream.tv.ui.browse

import android.content.Intent
import android.speech.RecognizerIntent
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.widget.doAfterTextChanged
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import com.parcstream.tv.ui.components.Facts
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.parcstream.tv.data.Addon
import com.parcstream.tv.data.MetaPreview
import com.parcstream.tv.ui.Screen
import com.parcstream.tv.ui.app
import com.parcstream.tv.ui.components.CenterMessage
import com.parcstream.tv.ui.components.PosterCard
import com.parcstream.tv.ui.components.PosterWidth
import com.parcstream.tv.ui.components.ScreenPadding
import com.parcstream.tv.ui.components.TopBar
import com.parcstream.tv.ui.home.toPreview
import com.parcstream.tv.ui.theme.Parc
import com.parcstream.tv.ui.theme.Type

/** Title, rating and description of the poster under focus, so browsing always shows what you're looking at. */
@Composable
private fun rememberFocusMeta(meta: MetaPreview?): MetaPreview? {
    val app = app()
    val addons by app.repository.addons.collectAsState()
    val full by produceState(meta, meta) {
        value = meta
        if (meta != null && (meta.description == null || meta.imdbRating == null)) {
            app.repository.catalogs.meta(addons, meta.type, meta.id)?.let { f ->
                value = meta.copy(description = meta.description ?: f.description, imdbRating = meta.imdbRating ?: f.imdbRating, runtime = meta.runtime ?: f.runtime, genres = meta.genres ?: f.genres)
            }
        }
    }
    return full
}

/** Full-bleed fanart behind the top bar and info, fading into the page on the left and at the bottom. */
@Composable
private fun BrowseBackdrop(shown: MetaPreview?) {
    com.parcstream.tv.ui.components.HeroBackdrop(
        shown?.let { com.parcstream.tv.ui.components.Art.backdrop(it.id, it.background) },
        height = 300.dp,
        startFraction = 0.2f,
    )
}

@Composable
private fun FocusInfo(shown: MetaPreview?, modifier: Modifier = Modifier) {
    // Fixed height, so moving focus never shifts the rows below.
    androidx.compose.foundation.layout.Box(modifier.fillMaxWidth().height(150.dp)) {
        if (shown != null) {
            androidx.compose.animation.Crossfade(targetState = shown, animationSpec = androidx.compose.animation.core.tween(250), label = "focusInfo") { m ->
                Column(Modifier.fillMaxWidth(0.55f).padding(start = ScreenPadding, top = 6.dp)) {
                    val logo = com.parcstream.tv.ui.components.Art.logo(m.id, m.logo)
                    val nameText: @Composable () -> Unit = {
                        Text(m.name, style = Type.title, color = Parc.Text, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                    androidx.compose.foundation.layout.Box(Modifier.height(48.dp), contentAlignment = androidx.compose.ui.Alignment.CenterStart) {
                        if (logo != null) {
                            coil.compose.SubcomposeAsyncImage(
                                model = logo,
                                contentDescription = m.name,
                                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                                alignment = androidx.compose.ui.Alignment.CenterStart,
                                modifier = Modifier.height(48.dp),
                                error = { nameText() },
                            )
                        } else nameText()
                    }
                    Facts(m, null, Modifier.padding(top = 6.dp))
                    m.description?.let {
                        Text(it, style = Type.body, color = androidx.compose.ui.graphics.Color(0xD9FFFFFF), maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun PosterGrid(
    items: List<MetaPreview>,
    state: LazyGridState,
    progress: Map<String, Float>,
    watched: Set<String>,
    modifier: Modifier = Modifier,
    onFocus: (MetaPreview) -> Unit = {},
    onEnd: () -> Unit = {},
) {
    val app = app()
    // Near the bottom: ask for the next page.
    val nearEnd by remember(state, items.size) { derivedStateOf { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= items.size - 24 } }
    LaunchedEffect(nearEnd, items.size) { if (nearEnd && items.isNotEmpty()) onEnd() }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(PosterWidth + 8.dp),
        state = state,
        contentPadding = PaddingValues(start = ScreenPadding, end = ScreenPadding, top = 8.dp, bottom = 120.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        items(items, key = { it.id }) { meta ->
            PosterCard(meta, onClick = { app.navigator.open(Screen.Details(meta)) }, progress = progress[meta.id] ?: 0f, watched = meta.id in watched, onFocus = { onFocus(meta) })
        }
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, quiet: Boolean = false, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(16.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Parc.Text else if (quiet) androidx.compose.ui.graphics.Color.Transparent else Parc.Surface,
            contentColor = if (selected) Parc.OnFocus else if (quiet) Parc.TextMuted else Parc.Text,
            focusedContainerColor = Parc.Focus,
            focusedContentColor = Parc.OnFocus,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
    ) {
        Text(text, style = Type.bodyStrong, modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp))
    }
}

/** Movies or Series: a grid of one add-on catalog, with genre chips when it has them. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BrowseScreen(screen: Screen, type: String) {
    val app = app()
    val repo = app.repository
    val addons by repo.addons.collectAsState()
    val library by repo.library.collectAsState()

    val sources = remember(addons, type) {
        addons.flatMap { addon ->
            addon.manifest.catalogs.filter { it.type == type && it.isBoardCatalog }.map { addon to it }
        }
    }
    var sourceIndex by rememberSaveable(type) { mutableStateOf(0) }
    var genre by rememberSaveable(type) { mutableStateOf<String?>(null) }
    val source = sources.getOrNull(sourceIndex.coerceIn(0, (sources.size - 1).coerceAtLeast(0)))

    // Catalogs page with "skip": the first page loads at once, and more is added while you scroll down.
    var items by remember { mutableStateOf<List<MetaPreview>?>(null) }
    var exhausted by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var loadFailed by remember { mutableStateOf(false) }
    var focusedMeta by remember { mutableStateOf<MetaPreview?>(null) }
    val selection = "${source?.first?.transportUrl}|${source?.second?.id}|$genre"
    // Bumped on every selection change, so a page requested for an earlier selection is dropped even when you switch back to it.
    val generation = remember { IntArray(1) }
    // How far into the add-on's own list we are: "skip" counts what it sent, not what survived de-duplication.
    val rawOffset = remember { IntArray(1) }
    LaunchedEffect(selection) {
        generation[0]++
        items = null; exhausted = false; loadingMore = false; loadFailed = false; focusedMeta = null; rawOffset[0] = 0
        if (source == null) return@LaunchedEffect
        val extra = genre?.let { mapOf("genre" to it) } ?: emptyMap()
        val first = runCatching { repo.catalogs.catalog(source.first, type, source.second.id, extra) }.getOrDefault(emptyList())
        rawOffset[0] = first.size
        items = first
        if (first.isEmpty() || !source.second.supportsSkip) exhausted = true
    }
    suspend fun loadMore() {
        if (items == null || source == null || exhausted || loadingMore || loadFailed) return
        val mine = generation[0]
        loadingMore = true
        var overlapping = 0
        while (true) {
            val extra = (genre?.let { mapOf("genre" to it) } ?: emptyMap()) + ("skip" to rawOffset[0].toString())
            val result = runCatching { repo.catalogs.catalog(source.first, type, source.second.id, extra) }
            // The selection changed while this page was loading: it belongs to the old one, so drop it.
            if (mine != generation[0]) return
            val more = result.getOrNull()
            if (more == null) { loadFailed = true; break }
            if (more.isEmpty()) { exhausted = true; break }
            rawOffset[0] += more.size
            val current = items ?: break
            val known = current.map { it.id }.toHashSet()
            val fresh = more.filter { known.add(it.id) }
            if (fresh.isNotEmpty()) { items = current + fresh; break }
            // A page of titles we already have: move on, but give up if the add-on keeps repeating itself (it may ignore "skip").
            if (++overlapping >= 3) { exhausted = true; break }
        }
        loadingMore = false
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val progress = remember(library) { library.filter { it.state.timeOffset > 0 }.associate { it.id to it.progress } }
    val watchedIds by repo.seen.collectAsState()
    var showGrid by rememberSaveable(type) { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = showGrid) { showGrid = false; genre = null }
    val gridState = rememberLazyGridState()
    LaunchedEffect(source?.second?.id, genre) { gridState.scrollToItem(0) }

    if (!showGrid) {
        BrowseOverview(screen, type, sources, progress, watchedIds) { index, g ->
            sourceIndex = index; genre = g; showGrid = true
        }
        return
    }
    val gridShown = rememberFocusMeta(focusedMeta ?: items?.firstOrNull())
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
    BrowseBackdrop(gridShown)
    Column(Modifier.fillMaxSize()) {
        TopBar(screen, onOpen = app.navigator::open)
        if (sources.size > 1) {
            LazyRow(contentPadding = PaddingValues(horizontal = ScreenPadding), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                items(sources.size) { index ->
                    val (addon, catalog) = sources[index]
                    val label = (catalog.name ?: catalog.id.replaceFirstChar { it.uppercase() }) +
                        if (addon.flags.official) "" else " · ${addon.manifest.name}"
                    Chip(label, index == sourceIndex) { sourceIndex = index; genre = null }
                }
            }
        }
        val genres = source?.second?.genres.orEmpty()
        if (genres.isNotEmpty()) {
            LazyRow(contentPadding = PaddingValues(horizontal = ScreenPadding), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                item { Chip("All", genre == null) { genre = null } }
                items(genres) { g -> Chip(g, genre == g) { genre = g } }
            }
        }
        when {
            sources.isEmpty() -> CenterMessage("None of your add-ons have a $type catalog.")
            items == null -> CenterMessage("Loading…")
            items!!.isEmpty() -> CenterMessage("Nothing here.")
            else -> {
                FocusInfo(gridShown)
                if (loadFailed) {
                    Row(Modifier.padding(horizontal = ScreenPadding, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("Couldn't load more titles.", style = Type.body, color = Parc.TextMuted)
                        Chip("Retry", false) { loadFailed = false; scope.launch { loadMore() } }
                    }
                }
                PosterGrid(items!!, gridState, progress, watchedIds, onFocus = { focusedMeta = it }, onEnd = { scope.launch { loadMore() } })
            }
        }
    }
    }
}

/** Everything you've added, plus what you've watched, newest first. */
@Composable
fun MyListScreen() {
    val app = app()
    val library by app.repository.library.collectAsState()
    val seenIds by app.repository.seen.collectAsState()
    val session by app.repository.session.collectAsState()
    val items = remember(library, seenIds) {
        library.filter { it.inLibrary && it.id !in seenIds }.sortedByDescending { it.state.lastWatched ?: it.mtime ?: "" }
    }
    val seen = remember(library, seenIds) {
        library.filter { it.inLibrary && it.id in seenIds }.sortedByDescending { it.state.lastWatched ?: it.mtime ?: "" }
    }
    val progress = remember(library) { library.filter { it.state.timeOffset > 0 }.associate { it.id to it.progress } }
    Column(Modifier.fillMaxSize()) {
        TopBar(Screen.MyList, onOpen = app.navigator::open)
        val films = items.filter { it.type == "movie" }
        val shows = items.filter { it.type == "series" }
        val other = items.filter { it.type != "movie" && it.type != "series" }
        when {
            (items.isNotEmpty() || seen.isNotEmpty()) -> LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = 120.dp)) {
                listOf("Films" to films, "Shows" to shows, "Other" to other, "Watched" to seen).filter { it.second.isNotEmpty() }.forEach { (title, list) ->
                    item(key = title) {
                        com.parcstream.tv.ui.components.CardRow(
                            title = "$title · ${list.size}",
                            items = list,
                            key = { it.id },
                            modifier = Modifier.padding(bottom = 14.dp),
                        ) { entry ->
                            val meta = entry.toPreview()
                            PosterCard(meta, onClick = { app.navigator.open(Screen.Details(meta)) }, progress = progress[entry.id] ?: 0f, watched = entry.id in seenIds)
                        }
                    }
                }
            }
            session == null -> CenterMessage("Sign in under Settings to see your list from your Stremio account.")
            else -> CenterMessage("Nothing here yet. Add titles with “Add to My List”.")
        }
    }
}

/** Search with voice, recent searches, and what's trending when the box is empty. */
@Composable
fun SearchScreen() {
    val app = app()
    val repo = app.repository
    val addons by repo.addons.collectAsState()
    val seen by repo.seen.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf("") }
    var recents by remember { mutableStateOf(repo.prefs.recentSearches) }
    val context = androidx.compose.ui.platform.LocalContext.current

    fun run(text: String, remember: Boolean = true) {
        val clean = text.trim()
        if (remember) query = clean
        submitted = clean
        if (remember && clean.length >= 2) {
            recents = (listOf(clean) + recents.filterNot { it.equals(clean, true) }).take(8)
            repo.prefs.recentSearches = recents
        }
    }

    // Request transcription only. Never launch a web search or the system assistant.
    val dictation = remember {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a movie or series title")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
    }
    var supportsDictation by remember { mutableStateOf(dictation.resolveActivity(context.packageManager) != null) }
    val dictate = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull { it.isNotBlank() }?.let { run(it) }
        }
    }

    // Search as you type: wait for a short pause so the keyboard (or voice dictation) can finish.
    LaunchedEffect(query) {
        if (query.trim() == submitted) return@LaunchedEffect
        kotlinx.coroutines.delay(700)
        run(query, remember = false)
    }

    val results by produceState<List<Pair<String, List<MetaPreview>>>?>(null, submitted, addons) {
        if (submitted.length < 2) { value = emptyList(); return@produceState }
        value = null
        val sources = addons.flatMap { addon ->
            addon.manifest.catalogs.filter { it.supportsSearch && (it.type == "movie" || it.type == "series") }.map { addon to it }
        }
        val found = kotlinx.coroutines.coroutineScope {
            sources.map { (addon, catalog) ->
                async {
                    val metas = runCatching { repo.catalogs.catalog(addon, catalog.type, catalog.id, mapOf("search" to submitted)) }.getOrDefault(emptyList())
                    (if (catalog.type == "movie") "Movies" else "Series") to metas
                }
            }.map { it.await() }
        }
        value = found.groupBy({ it.first }, { it.second }).map { (title, lists) -> title to lists.flatMap { it }.distinctBy { it.id } }
            .filter { it.second.isNotEmpty() }
    }
    // Trending: the first catalogue of each type, shown while the box is empty.
    val trending by produceState<List<Pair<String, List<MetaPreview>>>>(emptyList(), addons) {
        val rows = mutableListOf<Pair<String, List<MetaPreview>>>()
        for ((title, type) in listOf("Trending films" to "movie", "Trending shows" to "series")) {
            val source = addons.firstNotNullOfOrNull { addon -> addon.manifest.catalogs.firstOrNull { it.type == type && it.isBoardCatalog }?.let { addon to it } } ?: continue
            val metas = runCatching { repo.catalogs.catalog(source.first, type, source.second.id) }.getOrDefault(emptyList())
            if (metas.isNotEmpty()) rows += title to metas.take(20)
            value = rows.toList()
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(Screen.Search, onOpen = app.navigator::open)
        Row(Modifier.padding(horizontal = ScreenPadding, vertical = 6.dp).fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SearchField(query, onChange = { query = it }, onSearch = { run(it) })
            if (supportsDictation) {
                Chip("Dictate", false) {
                    try {
                        dictate.launch(dictation)
                    } catch (_: android.content.ActivityNotFoundException) {
                        supportsDictation = false
                    } catch (_: SecurityException) {
                        supportsDictation = false
                    }
                }
            }
            if (query.isNotEmpty()) Chip("Clear text", false) { run("") }
        }
        Text("If the keyboard shows a microphone, hold the remote’s voice button to dictate a title.",
            style = Type.small, color = Parc.TextMuted, modifier = Modifier.padding(horizontal = ScreenPadding, vertical = 6.dp))
        val list = results
        when {
            submitted.length < 2 -> LazyColumn(contentPadding = PaddingValues(bottom = 120.dp)) {
                if (recents.isNotEmpty()) item("recent") {
                    Column(Modifier.padding(bottom = 10.dp)) {
                        Text("Recent searches", style = Type.rowTitle, color = Parc.Text, modifier = Modifier.padding(start = ScreenPadding, bottom = 8.dp))
                        LazyRow(contentPadding = PaddingValues(horizontal = ScreenPadding), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(recents) { r -> Chip(r, false) { run(r) } }
                            item { Chip("Clear", false) { recents = emptyList(); repo.prefs.recentSearches = emptyList() } }
                        }
                    }
                }
                trending.forEach { (title, metas) ->
                    item(key = title) {
                        com.parcstream.tv.ui.components.CardRow(title = title, items = metas, key = { it.id }, modifier = Modifier.padding(bottom = 8.dp)) { meta ->
                            PosterCard(meta, onClick = { app.navigator.open(Screen.Details(meta)) }, watched = meta.id in seen)
                        }
                    }
                }
            }
            list == null -> CenterMessage("Searching…")
            list.isEmpty() -> CenterMessage("No results for “$submitted”. Names of actors and directors work too.")
            else -> {
                val all = list.flatMap { it.second }.distinctBy { it.id }
                PosterGrid(all, rememberLazyGridState(), emptyMap(), seen)
            }
        }
    }
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, onSearch: (String) -> Unit) {
    val change by rememberUpdatedState(onChange)
    val submit by rememberUpdatedState(onSearch)
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    AndroidView(
        modifier = Modifier.fillMaxWidth(0.5f).height(42.dp)
            .background(Parc.Surface, shape)
            .border(2.dp, if (focused) Parc.Focus else Parc.Surface, shape)
            .padding(horizontal = 16.dp),
        factory = { context ->
            EditText(context).apply {
                background = null
                setPadding(0, 0, 0, 0)
                // Let the system keyboard own the text session, including voice composition.
                id = android.R.id.edit
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL
                setSingleLine(true)
                textSize = 14f
                hint = "Search movies and series"
                setTextColor(Parc.Text.toArgb())
                setHintTextColor(Parc.TextDim.toArgb())
                imeOptions = EditorInfo.IME_ACTION_DONE
                isSaveEnabled = false
                setOnFocusChangeListener { _, active -> focused = active }
                setOnEditorActionListener { editor, action, _ ->
                    if (action == EditorInfo.IME_ACTION_DONE || action == EditorInfo.IME_ACTION_SEARCH) {
                        submit(editor.text.toString())
                    }
                    // Keep the native Done and D-pad behavior, including keyboard dismissal.
                    false
                }
                doAfterTextChanged { change(it.toString()) }
            }
        },
        update = { field ->
            if (field.text.toString() != value) {
                field.setText(value)
                field.setSelection(value.length)
            }
        },
    )
}

/** The front page of Movies / Series: genres to jump into, every catalogue as a row, "see all" for the grid. */
@Composable
private fun BrowseOverview(
    screen: Screen,
    type: String,
    sources: List<Pair<Addon, com.parcstream.tv.data.ManifestCatalog>>,
    progress: Map<String, Float>,
    watched: Set<String>,
    open: (sourceIndex: Int, genre: String?) -> Unit,
) {
    val app = app()
    val repo = app.repository
    val genreSource = sources.indexOfFirst { it.second.genres.isNotEmpty() }
    var focusedMeta by remember { mutableStateOf<MetaPreview?>(null) }
    // Before anything is focused, show the first title of the first list instead of an empty hero.
    val first = sources.firstOrNull()
    val firstList by produceState<List<MetaPreview>?>(null, first?.first?.transportUrl, first?.second?.id) {
        value = first?.let { (a, c) -> runCatching { repo.catalogs.catalog(a, type, c.id, emptyMap()) }.getOrNull() }
    }
    val overviewShown = rememberFocusMeta(focusedMeta ?: firstList?.firstOrNull())
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
    BrowseBackdrop(overviewShown)
    Column(Modifier.fillMaxSize()) {
        TopBar(screen, onOpen = app.navigator::open)
        if (sources.isEmpty()) {
            CenterMessage("None of your add-ons have a $type catalog.")
            return
        }
        FocusInfo(overviewShown)
        LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = 120.dp)) {
            item(key = "jump") {
                // One slim row: the lists as solid chips, a divider, then the genres as quiet text.
                LazyRow(
                    contentPadding = PaddingValues(horizontal = ScreenPadding),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = 10.dp),
                ) {
                    itemsIndexed(sources) { index, (addon, catalog) ->
                        Chip((catalog.name ?: catalog.id.replaceFirstChar { it.uppercase() }) + if (addon.flags.official) "" else " · ${addon.manifest.name}", false) { open(index, null) }
                    }
                    if (genreSource >= 0) {
                        item {
                            androidx.compose.foundation.layout.Box(Modifier.padding(horizontal = 8.dp).width(1.dp).height(20.dp).background(Parc.TextMuted.copy(alpha = 0.4f)))
                        }
                        items(sources[genreSource].second.genres) { g -> Chip(g, false, quiet = true) { open(genreSource, g) } }
                    }
                }
            }
            sources.forEachIndexed { index, (addon, catalog) ->
                item(key = "${addon.transportUrl}/${catalog.id}") {
                    val list by produceState<List<MetaPreview>?>(null, addon.transportUrl, catalog.id) {
                        value = runCatching { repo.catalogs.catalog(addon, type, catalog.id, emptyMap()) }.getOrDefault(emptyList())
                    }
                    val name = (catalog.name ?: catalog.id.replaceFirstChar { it.uppercase() }) +
                        if (addon.flags.official) "" else " · ${addon.manifest.name}"
                    val loaded = list
                    if (loaded == null) {
                        Text(name, style = Type.rowTitle, color = Parc.TextMuted, modifier = Modifier.padding(start = ScreenPadding, top = 8.dp, bottom = 20.dp))
                    } else if (loaded.isNotEmpty()) {
                        com.parcstream.tv.ui.components.CardRow(title = name, items = loaded, key = { it.id }, modifier = Modifier.padding(bottom = 6.dp)) { meta ->
                            PosterCard(meta, onClick = { app.navigator.open(Screen.Details(meta)) }, progress = progress[meta.id] ?: 0f, watched = meta.id in watched, onFocus = { focusedMeta = meta })
                        }
                    }
                }
            }
            // One row per genre, so there is always more to scroll through than the few top lists.
            if (genreSource >= 0) {
                val (gAddon, gCatalog) = sources[genreSource]
                items(gCatalog.genres, key = { "genre/${gAddon.transportUrl}/${gCatalog.id}/$it" }) { g ->
                    val list by produceState<List<MetaPreview>?>(null, gAddon.transportUrl, gCatalog.id, g) {
                        value = runCatching { repo.catalogs.catalog(gAddon, type, gCatalog.id, mapOf("genre" to g)) }.getOrDefault(emptyList())
                    }
                    val loaded = list
                    if (loaded == null) {
                        Text(g, style = Type.rowTitle, color = Parc.TextMuted, modifier = Modifier.padding(start = ScreenPadding, top = 8.dp, bottom = 20.dp))
                    } else if (loaded.isNotEmpty()) {
                        com.parcstream.tv.ui.components.CardRow(title = g, items = loaded, key = { it.id }, modifier = Modifier.padding(bottom = 6.dp)) { meta ->
                            PosterCard(meta, onClick = { app.navigator.open(Screen.Details(meta)) }, progress = progress[meta.id] ?: 0f, watched = meta.id in watched, onFocus = { focusedMeta = meta })
                        }
                    }
                }
            }
        }
    }
    }
}
