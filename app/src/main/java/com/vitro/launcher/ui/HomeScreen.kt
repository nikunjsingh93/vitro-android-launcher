package com.vitro.launcher.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import android.view.HapticFeedbackConstants
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import com.vitro.launcher.AlertButton
import com.vitro.launcher.AlertState
import com.vitro.launcher.AppInfo
import com.vitro.launcher.ContextMenuState
import com.vitro.launcher.DockGeo
import com.vitro.launcher.GridGeo
import com.vitro.launcher.HomeItem
import com.vitro.launcher.LauncherApp
import com.vitro.launcher.LauncherState
import com.vitro.launcher.MenuTarget
import com.vitro.launcher.Badges
import com.vitro.launcher.Gestures
import com.vitro.launcher.Motion
import com.vitro.launcher.placeItems
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Gap between dock icons, as a fraction of the icon size (iPad: about 0.3). */
const val DOCK_GAP = 0.3f

/** Pref icon style (0 auto, 1 light, 2 dark, 3 clear, 4 tinted) → rendered style (0 light, 1 dark, 2 clear, 3 tinted). */
fun iconStyleFor(pref: Int, dark: Boolean) = when (pref) { 1 -> 0; 2 -> 1; 3 -> 2; 4 -> 3; else -> if (dark) 1 else 0 }

/** Plain holder for a measured position: written every layout pass, so kept out of snapshot state. */
class PosRef { var pos: Offset = Offset.Zero }

/** Geometry shared by home pages, dock and drag layer for the current window size. */
class HomeMetrics(
    val profile: DeviceProfile,
    val top: Dp,
    val gridHeight: Dp,
    val cellW: Dp,
    val cellH: Dp,
    val icon: Dp,
    val dockIcon: Dp,
    val dockPad: Dp,
    val dockBottom: Dp,
    val indicatorH: Dp,
)

fun openMenu(state: LauncherState, target: MenuTarget, anchor: Rect) {
    val shortcuts = if (target is MenuTarget.App) state.apps.shortcuts(target.app) else emptyList()
    state.contextMenu = ContextMenuState(target, anchor, shortcuts)
}

fun askRemoveApp(state: LauncherState, app: AppInfo, itemId: String?, folderId: String? = null) {
    val buttons = buildList {
        if (state.apps.canUninstall(app)) add(AlertButton("Delete App", destructive = true) { state.apps.uninstall(app) })
        if (folderId != null) add(AlertButton("Remove from Home Screen") { state.removeFromFolder(folderId, app.key) })
        else if (itemId != null) add(AlertButton("Remove from Home Screen") { state.removeFromHome(itemId) })
        add(AlertButton("Cancel", bold = true))
    }
    state.alert = AlertState(
        "Remove “${app.label}”?",
        if (app.isShortcut) "This removes the shortcut only. Nothing is deleted from the app that made it."
        else if (itemId != null || folderId != null) "Removing from Home Screen will keep the app in your App Library." else "Deleting this app will also delete its data.",
        buttons,
    )
}

@Composable
fun LauncherRoot(onOpenSettings: () -> Unit) {
    val state = LocalState.current
    val prefs = LocalPrefs.current
    val profile = rememberProfile(prefs)
    val wall by LauncherApp.instance.wallpapers.wall.collectAsState()
    val density = LocalDensity.current
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LaunchedEffect(profile.cols, profile.rows, profile.dockCapacity) { state.setGrid(profile.cols, profile.rows, profile.dockCapacity) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenPx = with(density) { Size(maxWidth.toPx(), maxHeight.toPx()) }
        state.screenWidth = screenPx.width

        // ---- metrics
        val indicatorH = 34.dp
        val baseIcon = profile.icon
        val dockPad = if (profile.isTablet) (baseIcon * 0.21f).coerceIn(9.dp, 15.dp) else 15.dp
        val dockBottom = navBottom + if (profile.isTablet) 10.dp else 8.dp
        // The floating tablet dock must fit the screen: shrink icons if the dock holds many apps.
        val dockIcon = if (profile.isTablet) {
            val n = state.layout.dock.size.coerceAtLeast(1)
            val avail = maxWidth - 32.dp - dockPad * 2
            minOf(baseIcon, avail / (n + DOCK_GAP * (n - 1)))
        } else baseIcon
        val dockH = dockIcon + dockPad * 2
        val top = statusTop + if (profile.isTablet) 18.dp else 10.dp
        val gridHeight = maxHeight - top - dockH - dockBottom - indicatorH - 6.dp
        val gridW = maxWidth - profile.gridPadH * 2
        val cellW = gridW / profile.cols
        val cellH = gridHeight / profile.rows
        val icon = minOf(baseIcon, cellW * 0.8f, cellH - profile.labelHeight - 8.dp)
        val metrics = HomeMetrics(profile, top, gridHeight, cellW, cellH, icon, if (profile.isTablet) minOf(dockIcon, icon) else minOf(dockIcon, icon * 1.05f), dockPad, dockBottom, indicatorH)

        SideEffect {
            with(density) {
                state.gridGeo = GridGeo(Offset(profile.gridPadH.toPx(), top.toPx()), cellW.toPx(), cellH.toPx(), profile.cols, profile.rows)
            }
        }

        val pages = state.layout.pages
        val hasToday = prefs.todayView
        val hasLib = prefs.appLibrary
        val off = if (hasToday) 1 else 0
        val count = off + pages.size + if (hasLib) 1 else 0
        val pager = rememberPagerState(initialPage = off) { count }
        val scope = rememberCoroutineScope()
        val libIndex = if (hasLib) off + pages.size else -1

        LaunchedEffect(pager.currentPage, pages.size) {
            state.currentHomePage = (pager.currentPage - off).let { if (it in pages.indices) it else -1 }
        }
        LaunchedEffect(state.pageRequest) {
            state.pageRequest?.let { pager.animateScrollToPage(off + it); state.pageRequest = null }
        }
        LaunchedEffect(state.goHomeSignal) {
            if (state.goHomeSignal > 0) pager.animateScrollToPage(off)
        }
        BackHandler {
            if (state.anyOverlay || state.editMode) state.onHomePressed(true) else if (pager.currentPage != off) state.goHomeSignal++
        }

        // Game controller: page changes and the screen size for the focus ring.
        Pad.state = state
        Pad.scope = scope
        Pad.screen = screenPx
        Pad.onLibraryPage = { hasLib && pager.currentPage == libIndex }
        Pad.pageBy = { d ->
            val to = pager.currentPage + d
            if (to in 0 until count) { scope.launch { pager.animateScrollToPage(to) }; true } else false
        }
        Pad.pageEnd = { last ->
            val to = if (last) count - 1 else 0
            if (to != pager.currentPage) { scope.launch { pager.animateScrollToPage(to) }; true } else false
        }
        LaunchedEffect(pager.settledPage) { if (Pad.active) { delay(80); Pad.settle() } }

        // A haptic tick when the icons start jiggling (long press on the Home Screen, Edit Home Screen, or a drag).
        val hapticView = LocalView.current
        LaunchedEffect(state.editMode) { if (state.editMode) hapticView.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS) }

        // While dragging, poll the drag target so dwell timers fire even if the finger rests.
        LaunchedEffect(state.drag != null) {
            if (state.drag != null && pager.currentPageOffsetFraction != 0f) launch { pager.animateScrollToPage(pager.currentPage) }
            while (state.drag != null) { state.dragTick(); delay(40) }
        }

        val overlayAnim = animateFloatAsState(if (state.anyOverlay) 1f else 0f, tween(260), label = "overlay")
        // Read scroll position only inside draw/layer lambdas so swiping doesn't recompose the home screen.
        val sideP: () -> Float = {
            val pos = pager.currentPage + pager.currentPageOffsetFraction
            val libP = if (hasLib) (pos - (libIndex - 1)).coerceIn(0f, 1f) else 0f
            val todayP = if (hasToday) (1f - pos).coerceIn(0f, 1f) else 0f
            max(libP, todayP)
        }
        val wallBlur: () -> Float = { max(sideP(), overlayAnim.value) }
        val overlayVisible = state.anyOverlay || overlayAnim.value > 0.01f

        val enter = remember { Animatable(1f) }
        LaunchedEffect(state.resumeSignal) {
            // iOS-style zoom back to the home screen; skipped entirely when animations are off.
            if (state.resumeSignal > 0 && Motion.enabled) { enter.snapTo(0f); enter.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) }
            else enter.snapTo(1f)
        }

        val sysDark = isSystemInDarkTheme()
        val dark = when (prefs.appearance) { 1 -> false; 2 -> true; else -> sysDark }
        CompositionLocalProvider(
            LocalProfile provides profile,
            LocalWall provides wall,
            LocalScreenPx provides screenPx,
            LocalDarkGlass provides (prefs.darkGlass || dark),
            LocalDarkMode provides dark,
            LocalLiquid provides (prefs.glassStyle == 0),
            LocalIconStyle provides iconStyleFor(prefs.iconStyle, dark),
            LocalWallDim provides if (dark && prefs.dimWallpaper) 0.22f else 0f,
        ) {
            val slop = LocalViewConfiguration.current.touchSlop
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) { rootDragWatcher(state, slop) }
                    // A controller key takes Android out of touch mode, which would hand Compose focus to
                    // the first focusable thing (on Today view) and scroll the pager there. The launcher
                    // runs its own controller focus (Pad), so refuse that automatic entry.
                    // Only while a controller is in use: with touch, search fields must be able to take focus
                    // (blocking always broke the keyboard in 1.7.1).
                    .focusProperties { @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class) this.enter = { if (Pad.active) androidx.compose.ui.focus.FocusRequester.Cancel else androidx.compose.ui.focus.FocusRequester.Default } }
                    .focusGroup(),
            ) {
                // 1. wallpaper
                WallpaperLayer(wallBlur)

                // 2. home content
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val e = enter.value
                            val s = 1.07f - 0.07f * e
                            scaleX = s; scaleY = s
                            alpha = 0.4f + 0.6f * e
                        }
                        .graphicsLayer {
                            val p = overlayAnim.value
                            renderEffect = if (p > 0.01f) BlurEffect(p * 26.dp.toPx(), p * 26.dp.toPx(), TileMode.Decal) else null
                        },
                ) {
                    HorizontalPager(
                        state = pager,
                        modifier = Modifier.fillMaxSize(),
                        beyondViewportPageCount = 1,
                        userScrollEnabled = state.drag == null,
                        key = { i ->
                            when {
                                hasToday && i == 0 -> "today"
                                i == libIndex -> "library"
                                else -> "home${i - off}"
                            }
                        },
                    ) { i ->
                        when {
                            hasToday && i == 0 -> TodayView(metrics)
                            i == libIndex -> AppLibraryPage(metrics)
                            else -> HomePage(i - off, metrics)
                        }
                    }

                    // Indicator + dock hide on Today view and App Library, as on iOS. Once fully
                    // hidden they leave composition so their invisible buttons cannot catch taps.
                    val sideHidden by remember(hasToday, hasLib, libIndex) { derivedStateOf { sideP() > 0.98f } }
                    if (!sideHidden) Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .graphicsLayer {
                                val sp = sideP()
                                alpha = 1f - sp
                                translationY = sp * (dockH + dockBottom).toPx() * 0.6f
                            },
                    ) {
                        PageIndicator(
                            pages = pages.size, current = pager.currentPage - off, scrolling = pager.isScrollInProgress,
                            onScrub = { p -> scope.launch { pager.animateScrollToPage(off + p) } },
                            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = dockBottom + dockH + 4.dp).height(indicatorH),
                        )
                        Dock(metrics, Modifier.align(Alignment.BottomCenter).padding(bottom = dockBottom))
                    }

                    EditBar(onOpenSettings, Modifier.align(Alignment.TopCenter).padding(top = statusTop + 4.dp))
                }

                // 3. overlays
                if (overlayVisible) {
                    Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black.copy(alpha = 0.18f * overlayAnim.value)) })
                }
                FolderOverlay(metrics)
                CategoryOverlay(metrics)
                SpotlightOverlay(metrics)
                ContextMenuOverlay(metrics)
                WidgetGallery(metrics)
                AlertOverlay()
                PadFocusRing()

                // 4. dragged item
                DragLayer(metrics)
            }
        }
    }
}

/** Watches every pointer event before children do, to run icon drags in root coordinates. */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.rootDragWatcher(state: LauncherState, slop: Float) {
    awaitPointerEventScope {
        while (true) {
            val ev = awaitPointerEvent(PointerEventPass.Initial)
            val ch = ev.changes.firstOrNull() ?: continue
            if (state.drag != null) {
                if (ch.pressed) {
                    state.onDragMove(ch.position)
                    ev.changes.forEach { it.consume() }
                } else {
                    state.endDrag()
                    state.armed = null
                    ev.changes.forEach { it.consume() }
                }
                continue
            }
            val a = state.armed ?: continue
            if (!ch.pressed) { state.armed = null; continue }
            val dist = (ch.position - a.downPos).getDistance()
            // After a long press the gesture belongs to us: keep the pager from scrolling.
            if (a.immediate) ev.changes.forEach { it.consume() }
            if (dist > slop * if (a.immediate) 0.9f else 0.7f) {
                val held = SystemClock.uptimeMillis() - a.time
                if (a.immediate || held > 140) {
                    state.armed = null
                    state.startDrag(a.item, a.downPos - a.itemPos, a.size, ch.position, a.fromFolder)
                    ev.changes.forEach { it.consume() }
                } else {
                    state.armed = null
                }
            }
        }
    }
}

@Composable
private fun WallpaperLayer(blurAmount: () -> Float) {
    val wall = LocalWall.current
    val screen = LocalScreenPx.current
    val dim = LocalWallDim.current
    Canvas(Modifier.fillMaxSize()) {
        val blur = blurAmount()
        val sharp = wall?.sharp
        val b = wall?.blurred
        if (sharp != null) drawWallpaperCrop(sharp, screen, Offset.Zero)
        if (b != null && blur > 0.001f) drawWallpaperCrop(b, screen, Offset.Zero, alpha = blur)
        if (blur > 0.001f) drawRect(Color.Black.copy(alpha = 0.12f * blur))
        if (dim > 0f) drawRect(Color.Black.copy(alpha = dim))
    }
}

// ------------------------------------------------------------------------------------------------ pages

@Composable
private fun HomePage(index: Int, m: HomeMetrics) {
    val state = LocalState.current
    val prefs = LocalPrefs.current
    val profile = m.profile
    val items = state.layout.pages.getOrNull(index) ?: emptyList()
    val density = LocalDensity.current
    val pullPx = with(density) { 48.dp.toPx() }
    val ctx = LocalContext.current
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(state.editMode, prefs.swipeDown, prefs.swipeUp) {
                if (state.editMode) return@pointerInput
                var total = 0f
                var fired = false
                var shadeOnLift = false
                // Gesture actions: 1 = Search, 2 = Notifications (see Prefs.swipeDown / swipeUp).
                // Search opens mid-swipe like iOS. The notification shade opens once the finger
                // lifts: expanding it while this window still received the touch stream made the
                // shade's contents jitter.
                fun run(action: Int) {
                    when (action) {
                        1 -> state.spotlight = true
                        2 -> shadeOnLift = true
                    }
                }
                detectVerticalDragGestures(
                    onDragStart = { total = 0f; fired = false; shadeOnLift = false },
                    onDragEnd = { if (shadeOnLift) Gestures.expandNotifications(ctx); shadeOnLift = false },
                    onDragCancel = { shadeOnLift = false },
                    onVerticalDrag = { ch, dy ->
                        total += dy
                        if (fired) { ch.consume(); return@detectVerticalDragGestures }
                        if (state.spotlight || state.drag != null) return@detectVerticalDragGestures
                        if (total > pullPx) {
                            val a = when (prefs.swipeDown) { 0 -> 1; 1 -> 2; else -> 0 }
                            if (a != 0) { fired = true; run(a); ch.consume() }
                        } else if (total < -pullPx && prefs.swipeUp != 0) {
                            fired = true; run(prefs.swipeUp); ch.consume()
                        }
                    },
                )
            },
    ) {
        // Empty-space gestures: long-press to edit, tap to leave edit mode.
        Box(
            Modifier.fillMaxSize().pointerInput(state.editMode) {
                detectTapGestures(
                    onLongPress = { if (!state.editMode) state.enterEditMode() },
                    onTap = { if (state.editMode) state.exitEditMode() },
                )
            },
        )
        val pos = state.layout.pos
        val (placed, _) = remember(items, pos, profile.cols, profile.rows) { placeItems(items, profile.cols, profile.rows, pos) }
        Box(Modifier.padding(start = profile.gridPadH, top = m.top).size(m.cellW * profile.cols, m.gridHeight)) {
            for (p in placed) key(p.item.id) {
                val target = with(density) { IntOffset((p.x * m.cellW.toPx()).roundToInt(), (p.y * m.cellH.toPx()).roundToInt()) }
                val o by animateIntOffsetAsState(target, spring(Spring.DampingRatioLowBouncy, 380f), label = "pos")
                Box(
                    Modifier.offset { o }.size(m.cellW * p.item.spanX, m.cellH * p.item.spanY),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    HomeItemView(p.item, m, showLabel = prefs.showLabels, inDock = false)
                }
            }
        }
    }
}

/** Renders an app, folder or widget slot on a page or in the dock, with all its gestures. */
@Composable
fun HomeItemView(item: HomeItem, m: HomeMetrics, showLabel: Boolean, inDock: Boolean) {
    val state = LocalState.current
    val prefs = LocalPrefs.current
    val appsList by state.apps.apps.collectAsState()
    val badges by Badges.counts.collectAsState()
    val edit = state.editMode
    val hidden = state.drag?.item?.id == item.id
    var pressed by remember { mutableStateOf(false) }
    val areaRef = remember { PosRef() }
    val iconRef = remember { PosRef() }
    val density = LocalDensity.current
    val iconSize = if (inDock) m.dockIcon else m.icon
    val topPad = if (inDock) 0.dp else ((m.cellH - m.icon - m.profile.labelHeight - 5.dp) / 2).coerceAtLeast(0.dp)

    fun gestureModifier(sizePx: Size, onTap: () -> Unit, menu: () -> MenuTarget?): Modifier =
        Modifier
            .onGloballyPositioned { areaRef.pos = it.positionInRoot() }
            .pointerInput(item.id, edit) {
                detectTapGestures(
                    onPress = { off ->
                        pressed = true
                        if (state.editMode) state.armed = LauncherState.Armed(item, areaRef.pos + off, iconRef.pos, sizePx, false, SystemClock.uptimeMillis(), null)
                        tryAwaitRelease()
                        pressed = false
                        if (state.drag == null) state.armed = null
                    },
                    onLongPress = { off ->
                        if (!state.editMode) {
                            menu()?.let { openMenu(state, it, Rect(iconRef.pos, sizePx)) }
                            state.armed = LauncherState.Armed(item, areaRef.pos + off, iconRef.pos, sizePx, true, SystemClock.uptimeMillis(), null)
                            pressed = false
                        }
                    },
                    onTap = { onTap() },
                )
            }

    when (item) {
        is HomeItem.App -> {
            state.apps.iconEpoch // pinned shortcuts can change without the app list changing
            val app = appsList.let { state.apps.byKey[item.appKey] } ?: return
            val px = with(density) { iconSize.toPx() }
            IconCell(
                iconSize = iconSize,
                label = if (showLabel && !inDock) app.label else null,
                labelSize = m.profile.labelSize,
                jiggleSeed = if (edit) item.id else null,
                badge = if (prefs.badges) badges[app.badgePackage] ?: 0 else 0,
                pressed = pressed && !edit,
                onMinus = if (edit && !hidden) ({ askRemoveApp(state, app, item.id) }) else null,
                hidden = hidden,
                folderHover = state.hoverFolderTarget == item.id,
                modifier = Modifier.padding(top = topPad).then(
                    gestureModifier(Size(px, px), onTap = {
                        if (!state.editMode) state.launch(app, Rect(iconRef.pos, Size(px, px)))
                    }) { MenuTarget.App(app, item.id, false) },
                ),
            ) {
                IconImage(item.appKey, iconSize, Modifier
                    .onGloballyPositioned { iconRef.pos = it.positionInRoot() }
                    .padTarget("h:" + item.id, Pad.Layer.HOME, iconSize * 0.225f,
                        onMenu = { if (!state.editMode) openMenu(state, MenuTarget.App(app, item.id, false), Rect(iconRef.pos, Size(px, px))) },
                    ) { if (!state.editMode) state.launch(app, Rect(iconRef.pos, Size(px, px))) })
            }
        }
        is HomeItem.Folder -> {
            val px = with(density) { iconSize.toPx() }
            val count = if (prefs.badges) item.apps.sumOf { k -> state.apps.byKey[k]?.let { badges[it.badgePackage] } ?: 0 } else 0
            IconCell(
                iconSize = iconSize,
                label = if (showLabel && !inDock) item.name else null,
                labelSize = m.profile.labelSize,
                jiggleSeed = if (edit) item.id else null,
                badge = count,
                pressed = pressed && !edit,
                onMinus = null,
                hidden = hidden,
                folderHover = state.hoverFolderTarget == item.id,
                modifier = Modifier.padding(top = topPad).then(
                    gestureModifier(Size(px, px), onTap = { state.openFolderId = item.id }) { MenuTarget.Folder(item) },
                ),
            ) {
                FolderIconView(item.apps, iconSize, Modifier
                    .onGloballyPositioned { iconRef.pos = it.positionInRoot() }
                    .padTarget("h:" + item.id, Pad.Layer.HOME, iconSize * 0.225f,
                        onMenu = { if (!state.editMode) openMenu(state, MenuTarget.Folder(item), Rect(iconRef.pos, Size(px, px))) },
                    ) { state.openFolderId = item.id })
            }
        }
        is HomeItem.Widget -> {
            val w = m.cellW * (item.spanX - 1) + m.icon
            val h = m.cellH * (item.spanY - 1) + m.icon + m.profile.labelHeight
            val sz = with(density) { Size(w.toPx(), h.toPx()) }
            val scale by animateFloatAsState(if (pressed && !edit) 0.96f else 1f, label = "wpress")
            Box(
                Modifier
                    .padding(top = topPad)
                    .graphicsLayer { alpha = if (hidden) 0f else 1f }
                    .jiggle(edit, item.id),
            ) {
                Box(
                    Modifier
                        .size(w, h)
                        .graphicsLayer { scaleX = scale; scaleY = scale }
                        .onGloballyPositioned { iconRef.pos = it.positionInRoot() }
                        .then(gestureModifier(sz, onTap = {}) { MenuTarget.Widget(item) }),
                ) {
                    WidgetSlotView(item, Modifier.fillMaxSize()) { key ->
                        state.apps.byKey[key]?.let { if (!state.editMode) state.launch(it, null) }
                    }
                }
                if (edit && !hidden) MinusBadge(
                    {
                        state.alert = AlertState(
                            if (item.isAppWidget) "Remove widget?" else "Remove “${item.type.title}” widget?", "Removing this widget will not delete any data.",
                            listOf(AlertButton("Remove", destructive = true) { state.removeFromHome(item.id) }, AlertButton("Cancel", bold = true)),
                        )
                    },
                    Modifier.align(Alignment.TopStart).offset((-8).dp, (-8).dp),
                )
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ dock

@Composable
private fun Dock(m: HomeMetrics, modifier: Modifier) {
    val state = LocalState.current
    val prefs = LocalPrefs.current
    val density = LocalDensity.current
    val appsList by state.apps.apps.collectAsState()
    val items = state.layout.dock
    val icon = m.dockIcon
    val profile = m.profile
    var origin by remember { mutableStateOf(Offset.Zero) }

    val recents: List<AppInfo> = if (profile.isTablet && prefs.dockRecents) {
        val onHome = items.flatMap { if (it is HomeItem.App) listOf(it.appKey) else emptyList() }.toSet()
        prefs.recents.filter { it !in onHome }.mapNotNull { k -> appsList.firstOrNull { it.key == k } }.take(3)
    } else emptyList()

    if (profile.isTablet) {
        val gap = icon * DOCK_GAP
        val n = items.size
        // Only as many recent apps as still fit on screen.
        val maxContent = profile.widthDp - 32.dp - m.dockPad * 2
        var nr = recents.size
        while (nr > 0 && icon * (n + nr) + gap * (n + nr + 1) + 1.dp > maxContent) nr--
        val recents = recents.take(nr)
        val divider = if (recents.isNotEmpty()) gap * 2 + 1.dp else 0.dp
        val contentW = icon * (n + recents.size) + gap * ((n + recents.size - 1).coerceAtLeast(0)) + divider - (if (recents.isNotEmpty()) gap else 0.dp)
        val width by animateDpAsState((contentW + m.dockPad * 2).coerceAtLeast(icon + m.dockPad * 2), spring(0.85f, 400f), label = "dockw")
        SideEffect {
            with(density) {
                val slots = items.mapIndexed { i, it -> it.id to Rect(origin + Offset((m.dockPad + (icon + gap) * i).toPx(), m.dockPad.toPx()), Size(icon.toPx(), icon.toPx())) }
                state.dockGeo = DockGeo(Rect(origin, Size(width.toPx(), (icon + m.dockPad * 2).toPx())), slots)
            }
        }
        Box(
            modifier
                .size(width, icon + m.dockPad * 2)
                .onGloballyPositioned { origin = it.positionInRoot() }
                .glass(RoundedCornerShape((icon + m.dockPad * 2) * 0.34f)),
        ) {
            items.forEachIndexed { i, item ->
                key(item.id) {
                    val target = with(density) { IntOffset((m.dockPad + (icon + gap) * i).roundToPx(), m.dockPad.roundToPx()) }
                    val o by animateIntOffsetAsState(target, spring(Spring.DampingRatioLowBouncy, 380f), label = "dock")
                    Box(Modifier.offset { o }) { HomeItemView(item, m, showLabel = false, inDock = true) }
                }
            }
            if (recents.isNotEmpty()) {
                val dx = m.dockPad + (icon + gap) * n - gap + gap
                Box(Modifier.offset(dx, m.dockPad + icon * 0.15f).size(1.dp, icon * 0.7f).background(Color.White.copy(alpha = 0.35f)))
                recents.forEachIndexed { i, app ->
                    key("recent" + app.key) {
                        Box(Modifier.offset(dx + gap + 1.dp + (icon + gap) * i, m.dockPad)) { RecentDockIcon(app, icon) }
                    }
                }
            }
        }
    } else {
        Box(
            modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp)
                .height(icon + m.dockPad * 2)
                .onGloballyPositioned { origin = it.positionInRoot() }
                .glass(RoundedCornerShape(32.dp)),
        ) {
            val innerW = m.profile.widthDp - 20.dp
            val g = (m.cellW - icon).coerceAtLeast(8.dp)
            val n = items.size
            val total = icon * n + g * (n - 1).coerceAtLeast(0)
            val start = (innerW - total) / 2
            SideEffect {
                with(density) {
                    val slots = items.mapIndexed { i, it -> it.id to Rect(origin + Offset((start + (icon + g) * i).toPx(), m.dockPad.toPx()), Size(icon.toPx(), icon.toPx())) }
                    state.dockGeo = DockGeo(Rect(origin, Size(innerW.toPx(), (icon + m.dockPad * 2).toPx())), slots)
                }
            }
            items.forEachIndexed { i, item ->
                key(item.id) {
                    val target = with(density) { IntOffset((start + (icon + g) * i).roundToPx(), m.dockPad.roundToPx()) }
                    val o by animateIntOffsetAsState(target, spring(Spring.DampingRatioLowBouncy, 380f), label = "dock")
                    Box(Modifier.offset { o }) { HomeItemView(item, m, showLabel = false, inDock = true) }
                }
            }
        }
    }
}

@Composable
private fun RecentDockIcon(app: AppInfo, size: Dp) {
    val state = LocalState.current
    var pos by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current
    val px = with(density) { size.toPx() }
    var pressed by remember { mutableStateOf(false) }
    IconCell(size, null, 12.sp, if (state.editMode) app.key else null, 0, pressed, null,
        modifier = Modifier
            .onGloballyPositioned { pos = it.positionInRoot() }
            .pointerInput(app.key) {
                detectTapGestures(
                    onPress = { pressed = true; tryAwaitRelease(); pressed = false },
                    onTap = { if (!state.editMode) state.launch(app, Rect(pos, Size(px, px))) },
                    onLongPress = { if (!state.editMode) openMenu(state, MenuTarget.App(app, null, true), Rect(pos, Size(px, px))) },
                )
            },
    ) {
        IconImage(app.key, size, Modifier.padTarget("r:" + app.key, Pad.Layer.HOME, size * 0.225f,
            onMenu = { if (!state.editMode) openMenu(state, MenuTarget.App(app, null, true), Rect(pos, Size(px, px))) },
        ) { if (!state.editMode) state.launch(app, Rect(pos, Size(px, px))) })
    }
}

// ------------------------------------------------------------------------------------------------ indicator & edit bar

private val SCRUB_STEP = 32.dp

/**
 * Page dots, or the Search pill in their place when idle. Dragging sideways on either scrubs
 * through the Home pages like iOS: one page per [SCRUB_STEP] of finger travel, with a haptic tick
 * on each page change. A tap on the pill still opens Search.
 */
@Composable
private fun PageIndicator(pages: Int, current: Int, scrolling: Boolean, onScrub: (Int) -> Unit, modifier: Modifier) {
    val state = LocalState.current
    val prefs = LocalPrefs.current
    val view = LocalView.current
    var scrubbing by remember { mutableStateOf(false) }
    val latestCurrent by rememberUpdatedState(current)
    val latestPages by rememberUpdatedState(pages)
    val scrubbingOrScrolling = scrolling || scrubbing
    val showPill = prefs.searchPill && !scrubbingOrScrolling && !state.editMode && state.drag == null
    val pillA by animateFloatAsState(if (showPill) 1f else 0f, tween(if (showPill) 400 else 120, delayMillis = if (showPill) 450 else 0), label = "pill")
    Box(
        modifier
            .pointerInput(Unit) {
                var start = 0; var shown = 0; var acc = 0f
                detectHorizontalDragGestures(
                    onDragStart = { start = latestCurrent; shown = latestCurrent; acc = 0f; scrubbing = latestPages > 1 },
                    onDragEnd = { scrubbing = false },
                    onDragCancel = { scrubbing = false },
                ) { ch, dx ->
                    if (latestPages <= 1 || state.drag != null) return@detectHorizontalDragGestures
                    ch.consume()
                    acc += dx
                    val target = (start + (acc / SCRUB_STEP.toPx()).toInt()).coerceIn(0, latestPages - 1)
                    if (target != shown) {
                        shown = target
                        view.performHapticFeedback(
                            if (android.os.Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK,
                        )
                        onScrub(target)
                    }
                }
            }
            // A wider, taller touch area than the dots themselves.
            .padding(horizontal = 36.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (pages > 1 || !prefs.searchPill) Row(
            Modifier.graphicsLayer { alpha = 1f - pillA; val s = if (scrubbing) 1.15f else 1f; scaleX = s; scaleY = s }
                .glass(CircleShape, tint = Color.White.copy(alpha = if (scrubbingOrScrolling) 0.15f else 0f)).padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (i in 0 until pages) Box(
                Modifier.size(7.dp).background(Color.White.copy(alpha = if (i == current) 1f else 0.4f), CircleShape),
            )
        }
        if (pillA > 0.01f) Row(
            Modifier
                .graphicsLayer { alpha = pillA }
                .glass(CircleShape)
                .clickableNoRipple { state.spotlight = true }
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Search, null, tint = Color.White, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text("Search", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun EditBar(onOpenSettings: () -> Unit, modifier: Modifier) {
    val state = LocalState.current
    AnimatedVisibility(state.editMode && state.drag == null, modifier.fillMaxWidth(), enter = fadeIn(), exit = fadeOut()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            EditPill(onClick = { state.galleryForToday = false; state.widgetGallery = true }) { Icon(Icons.Default.Add, null, tint = Color.Black, modifier = Modifier.size(20.dp)) }
            Spacer(Modifier.width(10.dp))
            EditPill(onClick = { state.exitEditMode(); onOpenSettings() }) { Icon(Icons.Default.Settings, null, tint = Color.Black, modifier = Modifier.size(18.dp)) }
            Spacer(Modifier.weight(1f))
            EditPill(onClick = { state.exitEditMode() }) {
                Text("Done", color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 8.dp))
            }
        }
    }
}

@Composable
fun EditPill(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .height(34.dp)
            .defaultMinSize(minWidth = 34.dp)
            .glass(CircleShape, tint = Color.White.copy(alpha = 0.7f), dark = false)
            .clickableNoRipple(onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) { content() }
}

// ------------------------------------------------------------------------------------------------ drag layer

@Composable
private fun DragLayer(m: HomeMetrics) {
    val state = LocalState.current
    val d = state.drag ?: return
    val density = LocalDensity.current
    val w = with(density) { d.size.width.toDp() }
    val h = with(density) { d.size.height.toDp() }
    val lift = remember { Animatable(1f) }
    LaunchedEffect(d.item.id) { lift.animateTo(1.12f, spring(0.6f, 500f)) }
    Box(
        Modifier
            .offset { (state.dragPos - d.touchOffset).round() }
            .size(w, h)
            .graphicsLayer { scaleX = lift.value; scaleY = lift.value; alpha = 0.95f },
    ) {
        when (val it = d.item) {
            is HomeItem.App -> IconImage(it.appKey, w)
            is HomeItem.Folder -> FolderIconView(it.apps, w)
            is HomeItem.Widget -> WidgetSlotView(it, Modifier.fillMaxSize(), live = false)
        }
    }
}
