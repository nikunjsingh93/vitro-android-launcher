package com.vitro.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.drawable.Drawable
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

/**
 * Third-party icon packs in the common ADW / Nova / Go format, as used by most packs on Play:
 * the pack declares one of [THEME_ACTIONS] and ships an `appfilter.xml` (res/xml or assets)
 * mapping `ComponentInfo{pkg/cls}` to drawable names. Apps the pack has no icon for are fitted
 * onto its `iconback` / `iconmask` / `iconupon` images (scaled by `scale`) when it defines them.
 */
object IconPacks {
    private val THEME_ACTIONS = listOf(
        "org.adw.launcher.THEMES", "com.novalauncher.THEME", "com.gau.go.launcherex.theme",
        "org.adw.ActivityStarter.THEMES", "com.anddoes.launcher.THEME", "com.teslacoilsw.launcher.THEME",
    )

    data class Pack(val pkg: String, val label: String)

    /** Installed icon packs, by label. */
    fun installed(ctx: Context): List<Pack> {
        val pm = ctx.packageManager
        return THEME_ACTIONS.flatMap { a -> runCatching { pm.queryIntentActivities(Intent(a), PackageManager.GET_META_DATA) }.getOrDefault(emptyList()) }
            .map { it.activityInfo.packageName }.distinct()
            .mapNotNull { p -> runCatching { Pack(p, pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString()) }.getOrNull() }
            .sortedBy { it.label.lowercase() }
    }

    /** A loaded pack. Created off the main thread; cheap to query afterwards. */
    class Loaded(private val ctx: Context, val pkg: String) {
        private val res: Resources = ctx.packageManager.getResourcesForApplication(pkg)
        private val map = HashMap<String, String>()        // "pkg/cls" -> drawable name
        private val byPackage = HashMap<String, String>()  // "pkg" -> drawable name (first seen)
        private val backs = ArrayList<String>()
        private var mask: String? = null
        private var upon: String? = null
        private var scale = 1f

        init {
            parser()?.let { xp ->
                var ev = xp.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG) when (xp.name) {
                        "item" -> {
                            val comp = xp.getAttributeValue(null, "component")
                            val draw = xp.getAttributeValue(null, "drawable")
                            if (comp != null && draw != null && comp.startsWith("ComponentInfo{") && comp.endsWith("}")) {
                                val c = comp.substring(14, comp.length - 1)
                                val cn = ComponentName.unflattenFromString(c)
                                if (cn != null) {
                                    map.putIfAbsent("${cn.packageName}/${cn.className}", draw)
                                    byPackage.putIfAbsent(cn.packageName, draw)
                                }
                            }
                        }
                        "iconback" -> for (i in 0 until xp.attributeCount) xp.getAttributeValue(i)?.let { backs += it }
                        "iconmask" -> mask = xp.getAttributeValue(null, "img1")
                        "iconupon" -> upon = xp.getAttributeValue(null, "img1")
                        "scale" -> scale = xp.getAttributeValue(null, "factor")?.toFloatOrNull() ?: 1f
                    }
                    ev = xp.next()
                }
            }
        }

        private fun parser(): XmlPullParser? {
            val id = res.getIdentifier("appfilter", "xml", pkg)
            if (id != 0) return res.getXml(id)
            return runCatching {
                val s = res.assets.open("appfilter.xml")
                XmlPullParserFactory.newInstance().newPullParser().apply { setInput(s, "UTF-8") }
            }.getOrNull()
        }

        private fun drawable(name: String): Drawable? {
            val id = res.getIdentifier(name, "drawable", pkg).takeIf { it != 0 } ?: res.getIdentifier(name, "mipmap", pkg)
            if (id == 0) return null
            return runCatching { res.getDrawableForDensity(id, ctx.resources.displayMetrics.densityDpi, null) }.getOrNull()
        }

        /** The pack's own icon for [cn] (exact activity, else any of the app's activities). */
        fun iconFor(cn: ComponentName): Drawable? =
            (map["${cn.packageName}/${cn.className}"] ?: byPackage[cn.packageName])?.let { drawable(it) }

        val hasBack get() = backs.isNotEmpty()

        /** [original] fitted onto the pack's back/mask/upon, so unthemed apps match the pack. */
        fun fit(original: Bitmap, size: Int, seed: Int): Bitmap {
            val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            backs.getOrNull(Math.floorMod(seed, backs.size))?.let { drawable(it) }?.let { it.setBounds(0, 0, size, size); it.draw(c) }
            val tmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val tc = Canvas(tmp)
            val s = (size * scale).toInt(); val o = (size - s) / 2
            tc.drawBitmap(original, null, Rect(o, o, o + s, o + s), Paint(Paint.FILTER_BITMAP_FLAG))
            mask?.let { drawable(it) }?.let { m ->
                val mb = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                m.setBounds(0, 0, size, size); m.draw(Canvas(mb))
                tc.drawBitmap(mb, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
            }
            c.drawBitmap(tmp, 0f, 0f, null)
            upon?.let { drawable(it) }?.let { it.setBounds(0, 0, size, size); it.draw(c) }
            return out
        }
    }
}
