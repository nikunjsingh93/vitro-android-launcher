package com.vitro.launcher.ui

import android.appwidget.AppWidgetProviderInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.vitro.launcher.HomeItem
import com.vitro.launcher.LauncherApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min

/** Any widget slot: a built-in widget, or a real Android widget ([live] false shows a still preview). */
@Composable
fun WidgetSlotView(item: HomeItem.Widget, modifier: Modifier = Modifier, live: Boolean = true, onLaunch: ((String) -> Unit)? = null) {
    if (!item.isAppWidget) {
        WidgetView(item.type, item.size, modifier, onLaunch)
        return
    }
    val mgr = LauncherApp.instance.widgets
    val info = remember(item.appWidgetId) { mgr.info(item.appWidgetId) }
    val edit = LocalState.current.editMode
    BoxWithConstraints(modifier) {
        val radius = (min(maxWidth.value, maxHeight.value) * 0.13f).coerceIn(14f, 28f).dp
        val shape = RoundedCornerShape(radius)
        when {
            info == null -> MissingWidget(Modifier.fillMaxSize().clip(shape))
            !live -> Box(Modifier.fillMaxSize().clip(shape).glass(shape)) {
                WidgetPreviewImage(info, Modifier.fillMaxSize().padding(6.dp))
            }
            else -> {
                val w = maxWidth.value; val h = maxHeight.value
                val filter = appWidgetFilter()
                Box(Modifier.fillMaxSize().clip(shape).then(if (filter != null) Modifier.glass(shape) else Modifier)) {
                    AndroidView(
                        factory = { ctx -> mgr.viewFor(ctx, item.appWidgetId, info).apply { setPadding(0, 0, 0, 0) } },
                        update = { v ->
                            mgr.updateSize(v, w, h)
                            // The filter applies to everything the widget draws, via a hardware layer.
                            if (filter == null) v.setLayerType(android.view.View.LAYER_TYPE_NONE, null)
                            else v.setLayerType(android.view.View.LAYER_TYPE_HARDWARE, android.graphics.Paint().apply { colorFilter = filter })
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                    // While jiggling, the widget itself must not react to touches.
                    if (edit) Box(Modifier.fillMaxSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } })
                }
            }
        }
    }
}

/**
 * Colour filter that makes an Android widget match the Clear or Tinted icon style when Settings →
 * Android Widgets is Match Icons: Clear turns it into translucent greys over glass, Tinted maps
 * its brightness onto the tint colour. Null keeps the widget's own look.
 */
@Composable
private fun appWidgetFilter(): android.graphics.ColorFilter? {
    val style = LocalIconStyle.current
    val match = LocalPrefs.current.appWidgetStyle == 1
    val tint = tintColor()
    return remember(style, match, tint) {
        if (!match || style < 2) return@remember null
        val r = 0.2126f; val g = 0.7152f; val b = 0.0722f
        val m = if (style == 2) floatArrayOf(
            r, g, b, 0f, 0f,
            r, g, b, 0f, 0f,
            r, g, b, 0f, 0f,
            0f, 0f, 0f, 0.82f, 0f,
        ) else floatArrayOf(
            r * tint.red, g * tint.red, b * tint.red, 0f, 0f,
            r * tint.green, g * tint.green, b * tint.green, 0f, 0f,
            r * tint.blue, g * tint.blue, b * tint.blue, 0f, 0f,
            0f, 0f, 0f, 0.9f, 0f,
        )
        android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix(m))
    }
}

@Composable
private fun MissingWidget(modifier: Modifier) {
    Box(modifier.background(Color(0x55000000)), contentAlignment = Alignment.Center) {
        Text("Widget unavailable", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}

private fun Drawable.toImage(maxPx: Int): ImageBitmap {
    val iw = intrinsicWidth.takeIf { it > 0 } ?: maxPx
    val ih = intrinsicHeight.takeIf { it > 0 } ?: maxPx
    val s = min(1f, maxPx / maxOf(iw, ih).toFloat())
    val w = (iw * s).toInt().coerceAtLeast(1); val h = (ih * s).toInt().coerceAtLeast(1)
    val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    setBounds(0, 0, w, h); draw(Canvas(b))
    return b.asImageBitmap()
}

/** The provider's preview picture, or its icon when it has none. */
@Composable
fun WidgetPreviewImage(info: AppWidgetProviderInfo, modifier: Modifier) {
    val ctx = LocalContext.current
    // (image, isIconFallback)
    val img by produceState<Pair<ImageBitmap, Boolean>?>(null, info.provider) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val dpi = ctx.resources.displayMetrics.densityDpi
                info.loadPreviewImage(ctx, dpi)?.let { it.toImage(640) to false }
                    ?: info.loadIcon(ctx, dpi)?.let { it.toImage(192) to true }
            }.getOrNull()
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        img?.let { (bmp, isIcon) ->
            Image(bmp, null, if (isIcon) Modifier.fillMaxSize(0.42f) else Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
    }
}

/** A gallery tile for an Android widget: preview sized to its span, with its name under it. */
@Composable
fun AppWidgetTile(info: AppWidgetProviderInfo, sx: Int, sy: Int, unit: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val label = remember(info.provider) { runCatching { info.loadLabel(ctx.packageManager) }.getOrNull() ?: "" }
    val w = unit * sx + 8.dp * (sx - 1)
    val h = unit * sy + 8.dp * (sy - 1)
    val shape = RoundedCornerShape((min(w.value, h.value) * 0.13f).coerceIn(14f, 26f).dp)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(w, h).clip(shape).background(Color(0x1FFFFFFF)).clickableNoRipple(onClick)) {
            WidgetPreviewImage(info, Modifier.fillMaxSize().padding(6.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(
            label, color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center, modifier = Modifier.size(width = maxOf(w, 90.dp), height = 18.dp),
        )
        Text("$sx × $sy", color = Color.White.copy(alpha = 0.45f), fontSize = 11.sp)
    }
}
