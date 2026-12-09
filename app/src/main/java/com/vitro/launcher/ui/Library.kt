package com.vitro.launcher.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vitro.launcher.AppInfo
import com.vitro.launcher.LibraryCategory
import com.vitro.launcher.MenuTarget
import kotlinx.coroutines.delay
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.platform.LocalView
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.graphics.graphicsLayer
import androidx.activity.compose.BackHandler

@Composable
fun AppLibraryPage(m: HomeMetrics) {
    val state = LocalState.current
    val prefs = LocalPrefs.current
    val apps by state.apps.apps.collectAsState()
    var searching by remember { mutableStateOf(false) }
    // A–Z list without the keyboard, opened by pulling down on the categories (as on iOS).
    var browsing by remember { mutableStateOf(false) }
    val catScroll = rememberScrollState()
    // Watches the finger directly (Initial pass, nothing consumed): a mostly vertical pull of
    // 56 dp starting with the categories at the top. Nested-scroll leftovers were unreliable
    // (stretch overscroll on the S26 swallowed them).
    val pull = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val atTop = catScroll.value == 0
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                val c = e.changes.firstOrNull { it.id == down.id } ?: break
                if (!c.pressed) break
                val d = c.position - down.position
                if (atTop && d.y > 56.dp.toPx() && d.y > kotlin.math.abs(d.x) * 1.5f) { browsing = true; break }
            }
        }
    }
    var q by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val kb = LocalSoftwareKeyboardController.current
    val fm = LocalFocusManager.current
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val profile = m.profile
    val cols = when {
        !profile.isTablet -> 2
        profile.landscape -> 4
        else -> 3
    }
    val cats = remember(apps, prefs.recents) { LibraryCategory.build(apps, prefs.suggestions()) }

    LaunchedEffect(searching) { if (searching) { delay(50); runCatching { focus.requestFocus() }; kb?.show() } }
    // While typing in the search field the controller drives the keyboard, not the launcher.
    LaunchedEffect(searching) { Pad.textInput = searching }
    val screenH = with(LocalDensity.current) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    DisposableEffect(catScroll) {
        Pad.scrollers[Pad.Layer.LIBRARY] = { f -> catScroll.animateScrollBy(f * screenH) }
        onDispose { }
    }
    LaunchedEffect(state.goHomeSignal, state.searchReset) { searching = false; browsing = false; q = ""; fm.clearFocus() }

    Column(
        Modifier
            .fillMaxSize()
            .padding(top = top + 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val maxW = if (profile.isTablet) (if (profile.landscape) 860.dp else 640.dp) else 600.dp
        Row(Modifier.widthIn(max = maxW).fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                SearchField(q, { q = it; searching = true }, "App Library", focus, onSubmit = {
                    searchApps(apps, q).firstOrNull()?.let { state.launch(it, null) }
                })
                if (!searching) Box(Modifier.matchParentSizeCompat().clickableNoRipple { searching = true })
            }
            if (searching || browsing) {
                Spacer(Modifier.width(12.dp))
                Text("Cancel", color = Color.White, fontSize = 17.sp, modifier = Modifier.clickableNoRipple {
                    searching = false; browsing = false; q = ""; fm.clearFocus(); kb?.hide()
                })
            }
        }
        Spacer(Modifier.height(16.dp))
        BackHandler(searching || browsing) { searching = false; browsing = false; q = ""; fm.clearFocus(); kb?.hide() }
        // "Show App Library as List" makes the A–Z list the normal view (no Cancel, nothing to close).
        if (searching || browsing || prefs.libraryList) {
            val list = if (q.isBlank()) apps else searchApps(apps, q)
            AlphaList(list, Modifier.widthIn(max = maxW).fillMaxWidth().imePadding(), showIndex = !searching) { a ->
                fm.clearFocus(); kb?.hide()
                state.launch(a, null)
            }
        } else {
            BoxWithConstraints(Modifier.widthIn(max = maxW).fillMaxWidth()) {
                val gap = if (profile.isTablet) 26.dp else 22.dp
                val boxW = (maxWidth - 40.dp - gap * (cols - 1)) / cols
                Column(
                    Modifier.fillMaxSize().then(pull).verticalScroll(catScroll).padding(start = 20.dp, end = 20.dp, bottom = bottom + 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    cats.chunked(cols).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                            row.forEach { c -> CategoryBox(c, boxW, m) }
                        }
                    }
                }
            }
        }
    }
}

private fun Modifier.matchParentSizeCompat() = this.then(Modifier.fillMaxWidth().height(40.dp))

@Composable
private fun CategoryBox(c: LibraryCategory, w: Dp, m: HomeMetrics) {
    val state = LocalState.current
    val pad = w * 0.09f
    val gap = w * 0.08f
    val big = (w - pad * 2 - gap) / 2
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(w).glass(RoundedCornerShape(w * 0.2f), tint = Color.White.copy(alpha = 0.16f)).padding(pad)) {
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                for (r in 0 until 2) Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    for (col in 0 until 2) {
                        val i = r * 2 + col
                        when {
                            i < 3 || c.allLarge || c.apps.size <= 4 -> c.apps.getOrNull(i)?.let { LibraryAppCell(it, big, m.profile.labelSize, showLabel = false, padId = "g:${c.name}:${it.key}", padLayer = Pad.Layer.LIBRARY) }
                                ?: Spacer(Modifier.size(big))
                            else -> MiniCluster(c.apps.drop(3).take(4), big, "gm:" + c.name) { state.openCategory = c }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            c.name, style = labelStyle(12.sp), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(w).clickableNoRipple { state.openCategory = c },
        )
    }
}

@Composable
private fun MiniCluster(apps: List<AppInfo>, size: Dp, padId: String, onClick: () -> Unit) {
    val g = size * 0.1f
    val s = (size - g) / 2
    Column(Modifier.size(size).padTarget(padId, Pad.Layer.LIBRARY, size * 0.2f, onActivate = onClick).clickableNoRipple(onClick), verticalArrangement = Arrangement.spacedBy(g)) {
        for (r in 0 until 2) Row(horizontalArrangement = Arrangement.spacedBy(g)) {
            for (c in 0 until 2) apps.getOrNull(r * 2 + c)?.let { IconImage(it.key, s) } ?: Spacer(Modifier.size(s))
        }
    }
}

@Composable
private fun AlphaList(apps: List<AppInfo>, modifier: Modifier, showIndex: Boolean = false, onOpen: (AppInfo) -> Unit) {
    val state = LocalState.current
    val grouped = remember(apps) {
        apps.groupBy { a -> a.label.firstOrNull()?.uppercaseChar()?.let { if (it.isLetter()) it.toString() else "#" } ?: "#" }
            .toSortedMap(compareBy<String> { if (it == "#") "￿" else it })
    }
    // Not saveable: the pager would restore an old scroll position when the page comes back.
    val listState = remember { androidx.compose.foundation.lazy.LazyListState() }
    val scope = rememberCoroutineScope()
    // Back at the top after going Home, as with the category grid.
    LaunchedEffect(state.goHomeSignal, state.searchReset) { listState.scrollToItem(0) }
    val screenH = with(LocalDensity.current) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    DisposableEffect(listState) {
        val sc: suspend (Float) -> Unit = { f -> listState.animateScrollBy(f * screenH) }
        val before = Pad.scrollers[Pad.Layer.LIBRARY]
        Pad.scrollers[Pad.Layer.LIBRARY] = sc
        onDispose { if (Pad.scrollers[Pad.Layer.LIBRARY] === sc) { if (before != null) Pad.scrollers[Pad.Layer.LIBRARY] = before else Pad.scrollers.remove(Pad.Layer.LIBRARY) } }
    }
    // Header item index per letter (each letter is a header item and a group item).
    val headerIndex = remember(grouped) { grouped.keys.withIndex().associate { (i, k) -> k to i * 2 } }
    BoxWithConstraints(modifier) {
    // Only letters that have apps, centred on the right edge; each letter gets up to 28 dp so a
    // short list stays comfortably spread out but never taller than ~85% of the list.
    val rowH = (maxHeight * 0.85f / grouped.size.coerceAtLeast(1)).coerceIn(14.dp, 28.dp)
    if (showIndex && grouped.size > 1) AlphaIndex(grouped.keys.toList(), rowH, Modifier.align(Alignment.CenterEnd).width(28.dp)) { letter ->
        headerIndex[letter]?.let { scope.launch { listState.scrollToItem(it) } }
    }
    LazyColumn(Modifier.fillMaxSize().padding(start = 20.dp, end = if (showIndex) 30.dp else 20.dp), state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
        grouped.forEach { (letter, list) ->
            item(key = "h$letter") {
                Text(letter, color = Color.White.copy(alpha = 0.8f), fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp, top = 10.dp, bottom = 6.dp))
            }
            item(key = "g$letter") {
                Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp))) {
                    list.forEachIndexed { i, a ->
                        var pos by remember { mutableStateOf(Offset.Zero) }
                        val density = LocalDensity.current
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .onGloballyPositioned { pos = it.positionInRoot() }
                                .padTarget("l:" + a.key, Pad.Layer.LIBRARY, 12.dp, growTo = 1f,
                                    onMenu = {
                                        val px = with(density) { 40.dp.toPx() }
                                        openMenu(state, MenuTarget.App(a, null, true), Rect(pos + Offset(with(density) { 12.dp.toPx() }, with(density) { 8.dp.toPx() }), Size(px, px)))
                                    },
                                ) { onOpen(a) }
                                .pointerInput(a.key) {
                                    detectTapGestures(
                                        onTap = { onOpen(a) },
                                        onLongPress = {
                                            val px = with(density) { 40.dp.toPx() }
                                            openMenu(state, MenuTarget.App(a, null, true), Rect(pos + Offset(with(density) { 12.dp.toPx() }, with(density) { 8.dp.toPx() }), Size(px, px)))
                                        },
                                    )
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconImage(a.key, 40.dp)
                            Spacer(Modifier.width(14.dp))
                            Text(a.label, color = Color.White, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (i < list.lastIndex) Box(Modifier.padding(start = 66.dp).fillMaxWidth().height(0.5.dp).background(Color.White.copy(alpha = 0.18f)))
                    }
                }
            }
        }
    }
    }
}

/** iOS-style A–Z index: touch or drag along it to jump to that letter, with a tick per letter. */
@Composable
private fun AlphaIndex(letters: List<String>, rowH: Dp, modifier: Modifier, onPick: (String) -> Unit) {
    val view = LocalView.current
    var active by remember { mutableStateOf<String?>(null) }
    Column(
        modifier.pointerInput(letters) {
            awaitEachGesture {
                fun pick(y: Float) {
                    val l = letters[(y / size.height * letters.size).toInt().coerceIn(0, letters.lastIndex)]
                    if (l != active) {
                        active = l
                        view.performHapticFeedback(if (android.os.Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK)
                        onPick(l)
                    }
                }
                val down = awaitFirstDown()
                down.consume(); pick(down.position.y)
                while (true) {
                    val e = awaitPointerEvent()
                    val c = e.changes.firstOrNull { it.id == down.id } ?: break
                    if (!c.pressed) break
                    c.consume(); pick(c.position.y)
                }
                active = null
            }
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        letters.forEach { l ->
            Text(
                l, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 14.sp, textAlign = TextAlign.Center,
                color = if (l == active) Color.White else Color.White.copy(alpha = 0.7f),
                modifier = Modifier.height(rowH).wrapContentHeight().graphicsLayer { val k = if (l == active) 1.6f else 1f; scaleX = k; scaleY = k },
            )
        }
    }
}
