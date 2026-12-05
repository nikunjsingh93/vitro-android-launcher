package com.vitro.launcher

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** What the launcher draws behind everything. [sharp] null means "show the system wallpaper through the window". */
data class Wall(
    val sharp: ImageBitmap?,
    val blurred: ImageBitmap?,
    val lightTop: Boolean,
    /** Lightly blurred copy, for the frost inside Liquid Glass. */
    val soft: ImageBitmap? = null,
    /** A saturated colour picked from the wallpaper, used to tint icons. */
    val accent: Int = 0xFF8AB4FF.toInt(),
)

class Preset(val name: String, val top: Int, val bottom: Int, val blobs: List<Blob>)
class Blob(val x: Float, val y: Float, val r: Float, val color: Int)

class WallpaperStore(private val ctx: Context, private val prefs: Prefs) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _wall = MutableStateFlow<Wall?>(null)
    val wall: StateFlow<Wall?> = _wall
    private val customFile get() = File(ctx.filesDir, "wallpaper.jpg")

    init { reload() }

    fun reload() {
        val mode = prefs.wallpaper
        scope.launch {
            _wall.value = withContext(Dispatchers.Default) { build(mode) }
        }
    }

    private fun build(mode: String): Wall {
        val bmp: Bitmap? = when {
            mode.startsWith("preset:") -> renderPreset(PRESETS[(mode.substringAfter(':').toIntOrNull() ?: 0).coerceIn(PRESETS.indices)], 1200, 1200)
            mode == "custom" && customFile.exists() -> decodeSampled(customFile, 2000)
            else -> runCatching { (WallpaperManager.getInstance(ctx).drawable as? BitmapDrawable)?.bitmap }.getOrNull()
        }
        if (bmp == null) return Wall(null, null, false)
        val blurred = blur(bmp)
        val soft = blur(bmp, 360, 3, 2)
        return Wall(bmp.asImageBitmap(), blurred.asImageBitmap(), isLightTop(blurred), soft.asImageBitmap(), accentOf(blurred))
    }

    fun choosePreset(index: Int, applyToSystem: Boolean) {
        prefs.wallpaper = "preset:$index"
        reload()
        if (applyToSystem) scope.launch(Dispatchers.IO) {
            val dm = ctx.resources.displayMetrics
            val w = minOf(dm.widthPixels, dm.heightPixels); val h = maxOf(dm.widthPixels, dm.heightPixels)
            setSystem(renderPreset(PRESETS[index], w, h))
        }
    }

    fun chooseCustom(uri: Uri, applyToSystem: Boolean) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    ctx.contentResolver.openInputStream(uri)!!.use { inp -> customFile.outputStream().use { inp.copyTo(it) } }
                }.isSuccess
            }
            if (!ok) return@launch
            prefs.wallpaper = "custom"
            reload()
            if (applyToSystem) launch(Dispatchers.IO) { decodeSampled(customFile, 3000)?.let { setSystem(it) } }
        }
    }

    fun useSystem() {
        prefs.wallpaper = "system"
        reload()
    }

    private fun setSystem(b: Bitmap) {
        runCatching {
            WallpaperManager.getInstance(ctx).setBitmap(b, null, true, WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK)
        }
    }

    companion object {
        val PRESETS = listOf(
            Preset("Bloom", 0xFF1B1F6B.toInt(), 0xFF0A0B2E.toInt(), listOf(
                Blob(0.15f, 0.2f, 0.7f, 0xFF6A3DF0.toInt()), Blob(0.9f, 0.35f, 0.6f, 0xFFE0448F.toInt()),
                Blob(0.3f, 0.85f, 0.7f, 0xFF1E8BFF.toInt()), Blob(0.85f, 0.95f, 0.5f, 0xFF7A2BD8.toInt()))),
            Preset("Sunset", 0xFFFF8A4C.toInt(), 0xFF5B1A6E.toInt(), listOf(
                Blob(0.8f, 0.1f, 0.7f, 0xFFFFC36B.toInt()), Blob(0.1f, 0.45f, 0.6f, 0xFFFF4F7B.toInt()),
                Blob(0.75f, 0.75f, 0.7f, 0xFF9B2FAE.toInt()), Blob(0.2f, 1.0f, 0.6f, 0xFF3B1C8C.toInt()))),
            Preset("Ocean", 0xFF0B4F6C.toInt(), 0xFF021B2B.toInt(), listOf(
                Blob(0.2f, 0.15f, 0.7f, 0xFF20C3D0.toInt()), Blob(0.95f, 0.5f, 0.6f, 0xFF1572D6.toInt()),
                Blob(0.15f, 0.8f, 0.6f, 0xFF0C8F8F.toInt()), Blob(0.8f, 1.0f, 0.5f, 0xFF123D9C.toInt()))),
            Preset("Aurora", 0xFF06281F.toInt(), 0xFF050816.toInt(), listOf(
                Blob(0.25f, 0.25f, 0.65f, 0xFF19D18B.toInt()), Blob(0.85f, 0.3f, 0.55f, 0xFF16A0B8.toInt()),
                Blob(0.6f, 0.7f, 0.6f, 0xFF5B2DBE.toInt()), Blob(0.1f, 0.95f, 0.5f, 0xFF0E5E7A.toInt()))),
            Preset("Graphite", 0xFF3A3A40.toInt(), 0xFF0E0E10.toInt(), listOf(
                Blob(0.2f, 0.2f, 0.6f, 0xFF6E6E78.toInt()), Blob(0.9f, 0.6f, 0.6f, 0xFF2C2C34.toInt()),
                Blob(0.3f, 0.9f, 0.6f, 0xFF4A4A55.toInt()))),
            Preset("Dawn", 0xFFFFD9C2.toInt(), 0xFFC9B8F2.toInt(), listOf(
                Blob(0.1f, 0.15f, 0.6f, 0xFFFFB3A1.toInt()), Blob(0.9f, 0.3f, 0.6f, 0xFFFFE2A8.toInt()),
                Blob(0.25f, 0.75f, 0.6f, 0xFFB6A3FF.toInt()), Blob(0.85f, 0.95f, 0.6f, 0xFF8FC7FF.toInt()))),
            Preset("Meadow", 0xFF9BE15D.toInt(), 0xFF0E6B4E.toInt(), listOf(
                Blob(0.85f, 0.1f, 0.6f, 0xFFF9F871.toInt()), Blob(0.1f, 0.5f, 0.6f, 0xFF2BB673.toInt()),
                Blob(0.8f, 0.85f, 0.7f, 0xFF0B7A75.toInt()))),
            Preset("Midnight", 0xFF000000.toInt(), 0xFF0A0F24.toInt(), listOf(
                Blob(0.8f, 0.2f, 0.55f, 0xFF1C2A6B.toInt()), Blob(0.2f, 0.7f, 0.6f, 0xFF311B5C.toInt()))),
        )

        fun renderPreset(p: Preset, w: Int, h: Int): Bitmap {
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
            paint.shader = LinearGradient(0f, 0f, w * 0.3f, h.toFloat(), p.top, p.bottom, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
            val m = maxOf(w, h).toFloat()
            for (blob in p.blobs) {
                val cx = blob.x * w; val cy = blob.y * h; val r = blob.r * m
                paint.shader = RadialGradient(cx, cy, r,
                    intArrayOf(blob.color, (blob.color and 0x00FFFFFF) or 0x88000000.toInt(), blob.color and 0x00FFFFFF),
                    floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
                c.drawCircle(cx, cy, r, paint)
            }
            return b
        }

        fun decodeSampled(f: File, max: Int): Bitmap? = runCatching {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, o)
            var s = 1
            while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= max) s *= 2
            BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })
        }.getOrNull()

        /** Small, heavily blurred copy used for frosted glass; drawn scaled up with filtering. */
        fun blur(src: Bitmap, w: Int = 120, radius: Int = 5, passes: Int = 3): Bitmap {
            val h = (w * src.height / src.width.toFloat()).toInt().coerceAtLeast(1)
            val small = Bitmap.createScaledBitmap(src, w, h, true).copy(Bitmap.Config.ARGB_8888, true)
            val px = IntArray(w * h)
            small.getPixels(px, 0, w, 0, 0, w, h)
            repeat(passes) { boxBlur(px, w, h, radius) }
            small.setPixels(px, 0, w, 0, 0, w, h)
            return small
        }

        private fun boxBlur(px: IntArray, w: Int, h: Int, r: Int) {
            val tmp = IntArray(px.size)
            fun pass(src: IntArray, dst: IntArray, len: Int, lines: Int, stride: Int, step: Int) {
                for (l in 0 until lines) {
                    val base = l * stride
                    for (i in 0 until len) {
                        var a = 0; var rr = 0; var g = 0; var b = 0; var n = 0
                        for (k in -r..r) {
                            val j = (i + k).coerceIn(0, len - 1)
                            val c = src[base + j * step]
                            a += c ushr 24; rr += (c shr 16) and 255; g += (c shr 8) and 255; b += c and 255; n++
                        }
                        dst[base + i * step] = ((a / n) shl 24) or ((rr / n) shl 16) or ((g / n) shl 8) or (b / n)
                    }
                }
            }
            pass(px, tmp, w, h, w, 1)
            pass(tmp, px, h, w, 1, w)
        }

        /** The most saturated region of the wallpaper, lifted to a readable tint. */
        private fun accentOf(b: Bitmap): Int {
            val hsv = FloatArray(3)
            var best = FloatArray(3).also { it[0] = 215f; it[1] = 0.45f; it[2] = 1f }
            var bestScore = -1f
            for (y in 0 until b.height step 6) for (x in 0 until b.width step 6) {
                android.graphics.Color.colorToHSV(b.getPixel(x, y), hsv)
                val score = hsv[1] * (0.4f + hsv[2])
                if (score > bestScore) { bestScore = score; best = hsv.copyOf() }
            }
            best[1] = (best[1] * 0.75f).coerceIn(0.25f, 0.6f)
            best[2] = 1f
            return android.graphics.Color.HSVToColor(best)
        }

        private fun isLightTop(b: Bitmap): Boolean {
            var sum = 0.0; var n = 0
            val rows = (b.height * 0.12f).toInt().coerceAtLeast(1)
            for (y in 0 until rows) for (x in 0 until b.width step 4) {
                val c = b.getPixel(x, y)
                sum += 0.2126 * ((c shr 16) and 255) + 0.7152 * ((c shr 8) and 255) + 0.0722 * (c and 255); n++
            }
            return sum / n > 170
        }
    }
}
