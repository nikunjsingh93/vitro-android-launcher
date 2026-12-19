package com.vitro.launcher.ui

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.spring
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.Image
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vitro.launcher.AlertState
import com.vitro.launcher.AppInfo
import com.vitro.launcher.ContextMenuState
import com.vitro.launcher.FolderGeo
import com.vitro.launcher.HomeItem
import com.vitro.launcher.LauncherApp
import com.vitro.launcher.LauncherState
import com.vitro.launcher.LibraryCategory
import com.vitro.launcher.MenuTarget
import com.vitro.launcher.WidgetSize
import com.vitro.launcher.WidgetType
import kotlin.math.ceil
import kotlin.math.roundToInt

private val MenuText = Color(0xFF000000)
private val MenuTint = Color(0xD9F2F2F7)

// ------------------------------------------------------------------------------------------------ folder

@Composable
fun FolderOverlay(m: HomeMetrics) {
    val state = LocalState.current
    val f = state.folder(state.openFolderId)
    var last by remember { mutableStateOf<HomeItem.Folder?>(null) }
    if (f != null) last = f
    AnimatedVisibility(
        f != null,
        enter = fadeIn(tween(200)) + scaleIn(spring(0.75f, 420f), initialScale = 0.4f),
        exit = fadeOut(tween(180)) + scaleOut(tween(220), targetScale = 0.4f),
    ) {
        val folder = f ?: last ?: return@AnimatedVisibility
        FolderContent(folder, m)
    }
}

@Composable
private fun FolderContent(folder: HomeItem.Folder, m: HomeMetrics) {
    val state = LocalState.current
    val density = LocalDensity.current
    val profile = m.profile
    val cols = if (profile.isTablet) 4 else 3
    val cellW = if (profile.isTablet) m.cellW.coerceAtMost(m.icon * 1.8f) else (profile.widthDp * 0.8f - 40.dp) / 3
    val cellH = m.icon + profile.labelHeight + 22.dp
    val pad = if (profile.isTablet) 24.dp else 20.dp
    val draggingKey = (state.drag?.item as? HomeItem.App)?.appKey.takeIf { state.drag?.fromFolder == folder.id }
    val rowsTotal = ceil(folder.apps.size / cols.toFloat()).toInt().coerceAtLeast(1)
    val maxRows = if (profile.isTablet) 4 else 3
    val cardW = cellW * cols + pad * 2
    val cardH = cellH * minOf(rowsTotal, maxRows) + pad * 2
    var cardPos by remember { mutableStateOf(Offset.Zero) }

    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { state.closeFolder() } }) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            if (state.editMode || state.folderRenaming) {
                var text by remember(folder.id) { mutableStateOf(folder.name) }
                val fr = remember { FocusRequester() }
                LaunchedEffect(state.folderRenaming) { if (state.folderRenaming) runCatching { fr.requestFocus() } }
                Box(
                    Modifier.width(cardW).glass(RoundedCornerShape(14.dp), tint = Color.White.copy(alpha = 0.25f)).padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicTextField(
                        text, { text = it; state.renameFolder(folder.id, it) },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center),
                        cursorBrush = SolidColor(Color.White),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { state.folderRenaming = false }),
                        modifier = Modifier.fillMaxWidth().focusRequester(fr),
                    )
                }
            } else {
                // Tap the name to rename, as on iOS.
                Text(
                    folder.name, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, style = TextStyle(shadow = IOS.LabelShadow),
                    modifier = Modifier.clickableNoRipple { state.folderRenaming = true },
                )
            }
            Spacer(Modifier.height(22.dp))
            Box(
                Modifier
                    .size(cardW, cardH)
                    .onGloballyPositioned { cardPos = it.positionInRoot() }
                    .glass(RoundedCornerShape(40.dp), tint = Color.White.copy(alpha = 0.22f))
                    .pointerInput(Unit) { detectTapGestures { } }
                    .verticalScroll(rememberScrollState()),
            ) {
                LaunchedEffect(cardPos, cardW, cardH) {
                    with(density) {
                        state.folderGeo = FolderGeo(
                            Rect(cardPos, Size(cardW.toPx(), cardH.toPx())),
                            cardPos + Offset(pad.toPx(), pad.toPx()), cellW.toPx(), cellH.toPx(), cols,
                        )
                    }
                }
                Box(Modifier.padding(pad).size(cellW * cols, cellH * rowsTotal)) {
                    folder.apps.forEachIndexed { i, k ->
                        key(k) {
                            val target = with(density) { IntOffset(((i % cols) * cellW.toPx()).roundToInt(), ((i / cols) * cellH.toPx()).roundToInt()) }
                            val o by animateIntOffsetAsState(target, spring(Spring.DampingRatioLowBouncy, 380f), label = "fpos")
                            Box(Modifier.offset { o }.size(cellW, cellH), contentAlignment = Alignment.TopCenter) {
                                FolderAppCell(folder, k, m, hidden = k == draggingKey)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderAppCell(folder: HomeItem.Folder, key: String, m: HomeMetrics, hidden: Boolean) {
    val state = LocalState.current
    state.apps.iconEpoch // pinned shortcuts can change without the app list changing
    val app = state.apps.byKey[key] ?: return
    val density = LocalDensity.current
    val px = with(density) { m.icon.toPx() }
    var pressed by remember { mutableStateOf(false) }
    var areaPos by remember { mutableStateOf(Offset.Zero) }
    var iconPos by remember { mutableStateOf(Offset.Zero) }
    val dragItem = remember(key) { HomeItem.App(HomeItem.newId(), key) }
    IconCell(
        m.icon, app.label, m.profile.labelSize,
        jiggleSeed = if (state.editMode) key else null, badge = 0,
        pressed = pressed && !state.editMode, hidden = hidden,
        onMinus = if (state.editMode && !hidden) ({ askRemoveApp(state, app, null, folder.id) }) else null,
        modifier = Modifier
            .padding(top = 10.dp)
            .onGloballyPositioned { areaPos = it.positionInRoot() }
            .pointerInput(key, state.editMode) {
                detectTapGestures(
                    onPress = { off ->
                        pressed = true
                        if (state.editMode) state.armed = LauncherState.Armed(dragItem, areaPos + off, iconPos, Size(px, px), false, SystemClock.uptimeMillis(), folder.id)
                        tryAwaitRelease(); pressed = false
                        if (state.drag == null) state.armed = null
                    },
                    onLongPress = { off ->
                        if (!state.editMode) {
                            openMenu(state, MenuTarget.App(app, null, false), Rect(iconPos, Size(px, px)))
                            state.armed = LauncherState.Armed(dragItem, areaPos + off, iconPos, Size(px, px), true, SystemClock.uptimeMillis(), folder.id)
                        }
                    },
                    onTap = {
                        if (!state.editMode) { state.launch(app, Rect(iconPos, Size(px, px))); state.closeFolder() }
                    },
                )
            },
    ) {
        IconImage(key, m.icon, Modifier
            .onGloballyPositioned { iconPos = it.positionInRoot() }
            .padTarget("f:$key", Pad.Layer.FOLDER, m.icon * 0.225f,
                onMenu = { if (!state.editMode) openMenu(state, MenuTarget.App(app, null, false), Rect(iconPos, Size(px, px))) },
            ) { if (!state.editMode) { state.launch(app, Rect(iconPos, Size(px, px))); state.closeFolder() } })
    }
}

// ------------------------------------------------------------------------------------------------ app library category

@Composable
fun CategoryOverlay(m: HomeMetrics) {
    val state = LocalState.current
    val cat = state.openCategory
    var last by remember { mutableStateOf<LibraryCategory?>(null) }
    if (cat != null) last = cat
    AnimatedVisibility(
        cat != null,
        enter = fadeIn(tween(200)) + scaleIn(spring(0.8f, 420f), initialScale = 0.5f),
        exit = fadeOut(tween(160)) + scaleOut(tween(200), targetScale = 0.5f),
    ) {
        val c = cat ?: last ?: return@AnimatedVisibility
        val cols = if (m.profile.isTablet) 4 else 3
        val cellW = if (m.profile.isTablet) m.icon * 1.8f else (m.profile.widthDp * 0.8f - 40.dp) / 3
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { state.openCategory = null } }) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(c.name, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, style = TextStyle(shadow = IOS.LabelShadow))
                Spacer(Modifier.height(22.dp))
                LazyVerticalGrid(
                    GridCells.Fixed(cols),
                    Modifier
                        .width(cellW * cols + 40.dp)
                        .heightIn(max = m.profile.heightDp * 0.6f)
                        .glass(RoundedCornerShape(40.dp), tint = Color.White.copy(alpha = 0.22f))
                        .pointerInput(Unit) { detectTapGestures { } },
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(c.apps, key = { it.key }) { app -> LibraryAppCell(app, m.icon, m.profile.labelSize) { state.openCategory = null } }
                }
            }
        }
    }
}

/** An app icon that launches on tap and offers the App Library menu on long press. */
@Composable
fun LibraryAppCell(
    app: AppInfo, size: Dp, labelSize: androidx.compose.ui.unit.TextUnit, showLabel: Boolean = true,
    padId: String = "c:" + app.key, padLayer: Pad.Layer = Pad.Layer.CATEGORY, onLaunched: () -> Unit = {},
) {
    val state = LocalState.current
    val density = LocalDensity.current
    val px = with(density) { size.toPx() }
    var pressed by remember { mutableStateOf(false) }
    var iconPos by remember { mutableStateOf(Offset.Zero) }
    IconCell(
        size, if (showLabel) app.label else null, labelSize, null, 0, pressed, null,
        modifier = Modifier.pointerInput(app.key) {
            detectTapGestures(
                onPress = { pressed = true; tryAwaitRelease(); pressed = false },
                onTap = { state.launch(app, Rect(iconPos, Size(px, px))); onLaunched() },
                onLongPress = { openMenu(state, MenuTarget.App(app, null, true), Rect(iconPos, Size(px, px))) },
            )
        },
    ) {
        IconImage(app.key, size, Modifier
            .onGloballyPositioned { iconPos = it.positionInRoot() }
            .padTarget(padId, padLayer, size * 0.225f,
                onMenu = { openMenu(state, MenuTarget.App(app, null, true), Rect(iconPos, Size(px, px))) },
            ) { state.launch(app, Rect(iconPos, Size(px, px))); onLaunched() })
    }
}

// ------------------------------------------------------------------------------------------------ context menu

private class MenuRow(val text: String, val icon: ImageVector?, val image: ImageBitmap? = null, val destructive: Boolean = false, val groupEnd: Boolean = false, val action: () -> Unit)

private fun menuRows(state: LauncherState, cm: ContextMenuState): List<MenuRow> {
    val rows = ArrayList<MenuRow>()
    when (val t = cm.target) {
        is MenuTarget.App -> {
            cm.shortcuts.forEachIndexed { i, s ->
                rows += MenuRow(
                    (s.shortLabel ?: s.longLabel ?: "").toString(), null, state.apps.shortcutIcon(s),
                    groupEnd = i == cm.shortcuts.lastIndex,
                ) { state.apps.startShortcut(s, null) }
            }
            if (t.inLibrary) {
                if (!state.isOnHome(t.app.key)) rows += MenuRow("Add to Home Screen", Icons.Default.AddBox) { state.addToHome(t.app) }
                rows += MenuRow("App Info", Icons.Default.Info) { state.apps.openAppInfo(t.app) }
                if (state.apps.canUninstall(t.app)) rows += MenuRow("Delete App", Icons.Default.Delete, destructive = true) { askRemoveApp(state, t.app, null) }
            } else {
                rows += MenuRow("Edit Home Screen", Icons.Default.Apps) { state.enterEditMode() }
                rows += MenuRow("App Info", Icons.Default.Info) { state.apps.openAppInfo(t.app) }
                if (t.itemId != null) rows += MenuRow(if (t.app.isShortcut) "Remove Shortcut" else "Remove App", Icons.Default.RemoveCircleOutline, destructive = true) { askRemoveApp(state, t.app, t.itemId) }
            }
        }
        is MenuTarget.Folder -> {
            rows += MenuRow("Rename", Icons.Default.Edit) { state.openFolderId = t.folder.id; state.folderRenaming = true }
            rows += MenuRow("Edit Home Screen", Icons.Default.Apps) { state.enterEditMode() }
        }
        is MenuTarget.Widget -> {
            val sizes = state.sizeOptions(t.widget)
            if (sizes.size > 1) sizes.forEachIndexed { i, o ->
                val on = o.sx == t.widget.spanX && o.sy == t.widget.spanY
                rows += MenuRow(o.label, if (on) Icons.Default.Check else null, groupEnd = i == sizes.lastIndex) {
                    state.resizeWidget(t.widget.id, o.sx, o.sy)
                }
            }
            rows += MenuRow("Edit Home Screen", Icons.Default.Apps) { state.enterEditMode() }
            rows += MenuRow("Remove Widget", Icons.Default.RemoveCircleOutline, destructive = true) { state.removeFromHome(t.widget.id) }
        }
    }
    return rows
}

@Composable
fun ContextMenuOverlay(m: HomeMetrics) {
    val state = LocalState.current
    val cm = state.contextMenu
    var last by remember { mutableStateOf<ContextMenuState?>(null) }
    if (cm != null) last = cm
    // Haptic "thunk" each time a context menu opens (long press on an icon, folder or widget).
    val view = androidx.compose.ui.platform.LocalView.current
    LaunchedEffect(cm) { if (cm != null) view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS) }
    val density = LocalDensity.current
    val screen = LocalScreenPx.current
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val dark = LocalDarkMode.current
    val liquid = LocalLiquid.current
    val menuText = if (dark) Color.White else MenuText
    val menuTint = when {
        dark -> if (liquid) Color(0xB82C2C2E) else Color(0xD92C2C2E)
        else -> if (liquid) Color(0xB8F2F2F7) else MenuTint
    }
    AnimatedVisibility(cm != null, enter = fadeIn(tween(160)), exit = fadeOut(tween(160))) {
        val c = cm ?: last ?: return@AnimatedVisibility
        val rows = remember(c) { menuRows(state, c) }
        val rowH = 46.dp
        val menuW = 250.dp
        val menuH = rowH * rows.size + 8.dp * rows.count { it.groupEnd }
        val a = c.anchor
        val (mx, my, below) = with(density) {
            val w = menuW.toPx(); val h = menuH.toPx(); val gap = 14.dp.toPx(); val margin = 12.dp.toPx()
            val x = a.left.coerceIn(margin, (screen.width - w - margin).coerceAtLeast(margin))
            val fitsBelow = a.bottom + gap + h < screen.height - navBottom.toPx() - margin
            val y = if (fitsBelow) a.bottom + gap else (a.top - gap - h).coerceAtLeast(margin)
            Triple(x, y, fitsBelow)
        }
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { state.contextMenu = null } }) {
            // Lifted preview of the pressed item.
            val pw = with(density) { a.width.toDp() }
            val ph = with(density) { a.height.toDp() }
            Box(Modifier.offset { IntOffset(a.left.roundToInt(), a.top.roundToInt()) }.size(pw, ph)) {
                when (val t = c.target) {
                    is MenuTarget.App -> IconImage(t.app.key, pw)
                    is MenuTarget.Folder -> FolderIconView(t.folder.apps, pw)
                    is MenuTarget.Widget -> WidgetSlotView(t.widget, Modifier.fillMaxSize(), live = false)
                }
            }
            AnimatedVisibility(
                visible = true,
                enter = scaleIn(spring(0.7f, 500f), initialScale = 0.3f, transformOrigin = TransformOrigin(0f, if (below) 0f else 1f)),
                modifier = Modifier.offset { IntOffset(mx.roundToInt(), my.roundToInt()) },
            ) {
                Column(
                    Modifier
                        .width(menuW)
                        .glass(RoundedCornerShape(if (liquid) 22.dp else 14.dp), tint = menuTint, dark = dark, frost = 0.9f)
                        .pointerInput(Unit) { detectTapGestures { } },
                ) {
                    rows.forEachIndexed { i, r ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .height(rowH)
                                .padTarget("m:$i", Pad.Layer.MENU, 8.dp, growTo = 1f) { state.contextMenu = null; r.action() }
                                .clickable { state.contextMenu = null; r.action() }
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(r.text, color = if (r.destructive) IOS.Red else menuText, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            if (r.image != null) Image(r.image, null, Modifier.size(22.dp))
                            else if (r.icon != null) Icon(r.icon, null, tint = if (r.destructive) IOS.Red else menuText, modifier = Modifier.size(20.dp))
                        }
                        if (r.groupEnd) Box(Modifier.fillMaxWidth().height(8.dp).background(if (dark) Color(0x33000000) else Color(0x14000000)))
                        else if (i < rows.lastIndex) Box(Modifier.fillMaxWidth().height(0.5.dp).background(if (dark) Color(0x33FFFFFF) else Color(0x33000000)))
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ alert

@Composable
fun AlertOverlay() {
    val state = LocalState.current
    val al = state.alert
    var last by remember { mutableStateOf<AlertState?>(null) }
    if (al != null) last = al
    val dark = LocalDarkMode.current
    val liquid = LocalLiquid.current
    val ink = if (dark) Color.White else Color.Black
    val sep = if (dark) Color(0x5C545458) else Color(0x4D3C3C43)
    AnimatedVisibility(al != null, enter = fadeIn(tween(150)) + scaleIn(tween(200), 1.15f), exit = fadeOut(tween(150))) {
        val a = al ?: last ?: return@AnimatedVisibility
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.2f)).pointerInput(Unit) { detectTapGestures { } }, contentAlignment = Alignment.Center) {
            Column(Modifier.width(270.dp).glass(RoundedCornerShape(if (liquid) 26.dp else 14.dp), tint = if (dark) Color(0xE62C2C2E) else Color(0xE6F2F2F7), dark = dark, frost = 1f)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(a.title, color = ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    a.message?.let {
                        Spacer(Modifier.height(4.dp))
                        Text(it, color = ink, fontSize = 13.sp, textAlign = TextAlign.Center)
                    }
                }
                // Side by side only when both labels are short, as iOS does.
                val horizontal = a.buttons.size == 2 && a.buttons.all { it.text.length <= 12 }
                Box(Modifier.fillMaxWidth().height(0.5.dp).background(sep))
                if (horizontal) Row(Modifier.fillMaxWidth().height(44.dp)) {
                    a.buttons.forEachIndexed { i, b ->
                        if (i > 0) Box(Modifier.width(0.5.dp).fillMaxHeight().background(sep))
                        AlertButtonView(b, Modifier.weight(1f).padTarget("a:$i", Pad.Layer.ALERT, 8.dp, growTo = 1f) { state.alert = null; b.action() }) { state.alert = null; b.action() }
                    }
                } else a.buttons.forEachIndexed { i, b ->
                    if (i > 0) Box(Modifier.fillMaxWidth().height(0.5.dp).background(sep))
                    AlertButtonView(b, Modifier.fillMaxWidth().padTarget("a:$i", Pad.Layer.ALERT, 8.dp, growTo = 1f) { state.alert = null; b.action() }) { state.alert = null; b.action() }
                }
            }
        }
    }
}

@Composable
private fun AlertButtonView(b: com.vitro.launcher.AlertButton, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.height(44.dp).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(
            b.text, color = if (b.destructive) IOS.Red else if (LocalDarkMode.current) IOS.Blue else IOS.BlueLight, fontSize = 17.sp,
            fontWeight = if (b.bold) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

// ------------------------------------------------------------------------------------------------ widget gallery

@Composable
fun WidgetGallery(m: HomeMetrics) {
    val state = LocalState.current
    val dark = LocalDarkMode.current
    AnimatedVisibility(
        state.widgetGallery,
        enter = slideInVertically(spring(0.9f, 350f)) { it } + fadeIn(),
        exit = slideOutVertically(tween(250)) { it } + fadeOut(),
    ) {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val mgr = com.vitro.launcher.LauncherApp.instance.widgets
        // Android widgets grouped by app, alphabetically.
        val groups by androidx.compose.runtime.produceState(emptyList<Pair<String, List<android.appwidget.AppWidgetProviderInfo>>>()) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val pm = ctx.packageManager
                mgr.providers().groupBy { it.provider.packageName }.map { (pkg, list) ->
                    val label = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
                    label to list
                }.sortedBy { it.first.lowercase() }
            }
        }
        // Pulling the grabber/header down drags the sheet; far or fast enough closes it.
        val pull = remember { androidx.compose.animation.core.Animatable(0f) }
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        val closeAt = with(androidx.compose.ui.platform.LocalDensity.current) { 120.dp.toPx() }
        val tracker = remember { androidx.compose.ui.input.pointer.util.VelocityTracker() }
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { state.widgetGallery = false } }) {
            BoxWithConstraints(
                Modifier
                    .align(Alignment.BottomCenter)
                    .offset { androidx.compose.ui.unit.IntOffset(0, pull.value.toInt()) }
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .fillMaxHeight(0.88f)
                    .glass(RoundedCornerShape(topStart = 38.dp, topEnd = 38.dp), tint = if (dark) Color(0xE6121214) else Color(0xD91C1C1E), dark = true, frost = 1f)
                    .pointerInput(Unit) { detectTapGestures { } },
            ) {
                val pad = 22.dp
                val gap = 14.dp
                val inner = maxWidth - pad * 2
                Column(Modifier.fillMaxSize()) {
                  Column(
                    Modifier.fillMaxWidth().pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { tracker.resetTracking() },
                            onDragEnd = {
                                val v = tracker.calculateVelocity().y
                                if (pull.value > closeAt || v > 1500f) state.widgetGallery = false
                                else scope.launch { pull.animateTo(0f, spring(0.8f, 500f)) }
                            },
                            onDragCancel = { scope.launch { pull.animateTo(0f) } },
                        ) { ch, dy ->
                            ch.consume()
                            tracker.addPosition(ch.uptimeMillis, ch.position)
                            scope.launch { pull.snapTo((pull.value + dy).coerceAtLeast(0f)) }
                        }
                    }.padding(top = 10.dp, bottom = 2.dp),
                  ) {
                    // Grabber + header
                    Box(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 5.dp).background(Color(0x66FFFFFF), CircleShape))
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth().padding(horizontal = pad), verticalAlignment = Alignment.CenterVertically) {
                        Text("Widgets", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Box(
                            Modifier.size(30.dp).background(Color(0x33FFFFFF), CircleShape).clickableNoRipple { state.widgetGallery = false },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Default.Close, null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(18.dp)) }
                    }
                  }
                    LazyColumn(
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 40.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
                    ) {
                        items(WidgetType.entries.toList()) { type ->
                            Column(Modifier.padding(top = 20.dp, start = pad, end = pad)) {
                                Text(type.title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                                Text(type.description, color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
                                // Every size of a widget fits on one row: scale the unit to the sheet width.
                                val spans = type.sizes.sumOf { it.spanX }
                                val unit = ((inner - gap * (type.sizes.size - 1) - 8.dp * (spans - type.sizes.size)) / spans).coerceAtMost(74.dp)
                                Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.Top) {
                                    type.sizes.forEach { size ->
                                        val w = unit * size.spanX + 8.dp * (size.spanX - 1)
                                        val h = unit * size.spanY + 8.dp * (size.spanY - 1)
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            WidgetView(type, size, Modifier.size(w, h).clickableNoRipple { state.addWidget(type, size) })
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                when (size) { WidgetSize.SMALL -> "Small"; WidgetSize.MEDIUM -> "Medium"; WidgetSize.LARGE -> "Large" },
                                                color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (groups.isNotEmpty()) item {
                            Text(
                                "App Widgets", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(start = pad, end = pad, top = 30.dp),
                            )
                        }
                        items(groups, key = { it.first }) { (label, list) ->
                            Column(Modifier.padding(top = 18.dp)) {
                                Text(label, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = pad))
                                Spacer(Modifier.height(8.dp))
                                val unit = (inner / 6.5f).coerceIn(44.dp, 64.dp)
                                LazyRow(
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = pad),
                                    horizontalArrangement = Arrangement.spacedBy(gap),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    items(list, key = { it.provider.flattenToString() + it.profile.hashCode() }) { info ->
                                        val (sx, sy) = remember(info, m.profile.cols) {
                                            mgr.spanFor(info, m.cellW.value, m.cellH.value, m.profile.cols, m.profile.rows)
                                        }
                                        AppWidgetTile(info, sx, sy.coerceAtMost(4), unit) { state.requestAppWidget?.invoke(info, sx, sy) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
