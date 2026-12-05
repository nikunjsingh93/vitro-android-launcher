package com.vitro.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Remove
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.input.pointer.pointerInput
import com.vitro.launcher.HomeItem
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vitro.launcher.WidgetSize
import com.vitro.launcher.WidgetType
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * The leftmost page: a scrolling stack of widgets, like the iOS Today View. "Edit" at the bottom
 * (or a long press) lets the user add widgets from the gallery, remove them and reorder them.
 */
@Composable
fun TodayView(m: HomeMetrics) {
    val state = LocalState.current
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val now = rememberNow(60_000)
    val profile = m.profile
    val columns = if (profile.isTablet && profile.landscape) 2 else 1
    val edit = state.todayEdit
    LaunchedEffect(state.goHomeSignal, state.searchReset) { state.todayEdit = false }
    Column(
        Modifier.fillMaxSize()
            .pointerInput(edit) { detectTapGestures(onLongPress = { state.todayEdit = true }, onTap = { if (edit) state.todayEdit = false }) }
            .verticalScroll(rememberScrollState()).padding(top = top + 10.dp, bottom = bottom + 30.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val maxW = if (profile.isTablet) (if (profile.landscape) 780.dp else 420.dp) else 600.dp
        Column(Modifier.widthIn(max = maxW).fillMaxWidth().padding(horizontal = 20.dp)) {
            if (edit) {
                Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                    EditPill(onClick = { state.galleryForToday = true; state.widgetGallery = true }) {
                        Icon(Icons.Default.Add, "Add widget", tint = Color.Black, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    EditPill(onClick = { state.todayEdit = false }) {
                        Text("Done", color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 6.dp))
                    }
                }
            } else {
                Row(
                    Modifier.fillMaxWidth().height(40.dp).glass(RoundedCornerShape(12.dp), tint = Color.White.copy(alpha = 0.22f))
                        .clickableNoRipple { state.spotlight = true }.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.Search, null, tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Search", color = Color.White.copy(alpha = 0.6f), fontSize = 17.sp)
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(now), style = TextStyle(color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, shadow = IOS.LabelShadow))
            Spacer(Modifier.height(14.dp))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val gap = 18.dp
                val colW = (maxWidth - gap * (columns - 1)) / columns
                val rowsOf = todayRows(state.today)
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    for (c in 0 until columns) Column(Modifier.width(colW), verticalArrangement = Arrangement.spacedBy(gap)) {
                        rowsOf.filterIndexed { i, _ -> i % columns == c }.forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                                for (w in row) {
                                    val half = isHalf(w)
                                    val ww = if (half) (colW - gap) / 2 else colW
                                    TodayWidget(w, ww, edit)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            if (!edit) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.height(34.dp).glass(CircleShape, tint = Color.White.copy(alpha = 0.22f))
                        .clickableNoRipple { state.todayEdit = true }.padding(horizontal = 18.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("Edit", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
            }
            if (state.today.isEmpty()) Text(
                "No widgets. Tap Edit, then + to add some.",
                color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp, modifier = Modifier.padding(top = 14.dp).align(Alignment.CenterHorizontally),
            )
        }
    }
}

@Composable
private fun TodayWidget(w: HomeItem.Widget, width: Dp, edit: Boolean) {
    val state = LocalState.current
    val h = heightFor(w, width)
    Box(Modifier.width(width).height(h).jiggle(edit, w.id)) {
        WidgetSlotView(w, Modifier.fillMaxSize()) { k -> state.apps.byKey[k]?.let { state.launch(it, null) } }
        if (edit) {
            // Blocks touches to the widget itself while editing.
            Box(Modifier.fillMaxSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } })
            Box(
                Modifier.offset((-7).dp, (-7).dp).size(24.dp).glass(CircleShape, tint = Color(0xCC8E8E93), dark = false)
                    .clickableNoRipple { state.removeFromToday(w.id) },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.Remove, "Remove widget", tint = Color.Black, modifier = Modifier.size(16.dp)) }
            // Size: tap to step through the sizes this widget supports.
            val sizes = remember(w) { state.sizeOptions(w) }
            if (sizes.size > 1) {
                val i = sizes.indexOfFirst { it.sx == w.spanX && it.sy == w.spanY }
                Box(
                    Modifier.align(Alignment.BottomEnd).padding(6.dp).height(26.dp).background(Color(0xB3FFFFFF), CircleShape)
                        .clickableNoRipple { val n = sizes[(i + 1).mod(sizes.size)]; state.resizeWidget(w.id, n.sx, n.sy) }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("${w.spanX}×${w.spanY}", color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
            }
            Row(Modifier.align(Alignment.TopEnd).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((icon, dir) in listOf(Icons.Default.KeyboardArrowUp to -1, Icons.Default.KeyboardArrowDown to 1)) {
                    Box(
                        Modifier.size(26.dp).background(Color(0xB3FFFFFF), CircleShape).clickableNoRipple { state.moveToday(w.id, dir) },
                        contentAlignment = Alignment.Center,
                    ) { Icon(icon, if (dir < 0) "Move up" else "Move down", tint = Color.Black, modifier = Modifier.size(20.dp)) }
                }
            }
        }
    }
}

/** Small widgets sit two to a row, as on iOS; everything else takes a full row. */
private fun isHalf(w: HomeItem.Widget) = if (w.isAppWidget) w.spanX <= 2 && w.spanY <= 2 else w.size == WidgetSize.SMALL

private fun todayRows(list: List<HomeItem.Widget>): List<List<HomeItem.Widget>> {
    val out = ArrayList<List<HomeItem.Widget>>()
    var pending: HomeItem.Widget? = null
    for (w in list) {
        if (isHalf(w)) {
            if (pending == null) pending = w else { out += listOf(pending, w); pending = null }
        } else {
            pending?.let { out += listOf(it); pending = null }
            out += listOf(w)
        }
    }
    pending?.let { out += listOf(it) }
    return out
}

private fun heightFor(w: HomeItem.Widget, width: Dp): Dp = when {
    w.isAppWidget -> if (isHalf(w)) (if (w.spanY < w.spanX) width * 0.47f else width) else width * (0.94f * w.spanY / w.spanX.coerceAtLeast(1)).coerceIn(0.35f, 1.4f)
    w.size == WidgetSize.SMALL -> width
    w.size == WidgetSize.MEDIUM -> width * 0.47f
    else -> width * 1.05f
}
