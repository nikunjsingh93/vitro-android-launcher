package com.vitro.launcher

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.provider.Settings
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

class AppRepository(private val ctx: Context) {
    private val launcherApps = ctx.getSystemService(LauncherApps::class.java)
    private val userManager = ctx.getSystemService(UserManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Visible apps: everything the launcher shows (hidden apps left out). */
    private val _apps = MutableStateFlow<List<AppInfo>>(emptyList())
    val apps: StateFlow<List<AppInfo>> = _apps
    /** Every launchable app, hidden ones included (Settings → Manage Apps). */
    private val _all = MutableStateFlow<List<AppInfo>>(emptyList())
    val allApps: StateFlow<List<AppInfo>> = _all
    /** All apps by key, hidden ones and pinned shortcuts included. */
    @Volatile var byKey: Map<String, AppInfo> = emptyMap(); private set

    // ---- hidden apps: left out of Home, App Library and Search ----
    private val sp = ctx.getSharedPreferences("vitro", Context.MODE_PRIVATE)
    private val _hidden = MutableStateFlow(sp.getStringSet("hiddenApps", emptySet())!!.toSet())
    val hidden: StateFlow<Set<String>> = _hidden

    fun setHidden(key: String, hide: Boolean) {
        val s = if (hide) _hidden.value + key else _hidden.value - key
        _hidden.value = s
        sp.edit().putStringSet("hiddenApps", s).apply()
        publish()
    }

    private fun publish() {
        val h = _hidden.value
        _apps.value = _all.value.filter { it.key !in h }
    }
    private val infos = HashMap<String, LauncherActivityInfo>()

    // ---- shortcuts pinned by other apps ----
    private val shortcutInfos = HashMap<String, ShortcutInfo>()
    /** Users whose pinned shortcuts could be read; for the others a missing shortcut means "unknown", not "gone". */
    @Volatile private var readableUsers: Set<Long> = emptySet()

    private fun shortcutKey(s: ShortcutInfo) = "$SHORTCUT${s.`package`}/${s.id}#${userManager.getSerialNumberForUser(s.userHandle)}"

    fun shortcutLabel(s: ShortcutInfo): String =
        (s.shortLabel?.toString()?.trim()?.ifEmpty { null } ?: s.longLabel?.toString()?.trim()).orEmpty().ifEmpty { s.`package` }

    private fun shortcutApp(s: ShortcutInfo) = AppInfo(
        key = shortcutKey(s), label = shortcutLabel(s),
        component = s.activity ?: ComponentName(s.`package`, s.`package`),
        user = s.userHandle, isWorkProfile = s.userHandle != Process.myUserHandle(),
        installTime = 0L, category = ApplicationInfo.CATEGORY_UNDEFINED, isSystem = false, shortcutId = s.id,
    )

    private fun loadShortcuts(): List<AppInfo> {
        val ok = HashSet<Long>()
        val found = HashMap<String, ShortcutInfo>()
        if (runCatching { launcherApps.hasShortcutHostPermission() }.getOrDefault(false)) for (user in userManager.userProfiles) {
            val q = LauncherApps.ShortcutQuery().setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
            // Throws while the profile is locked or paused.
            val list = runCatching { launcherApps.getShortcuts(q, user) }.getOrNull() ?: continue
            ok += userManager.getSerialNumberForUser(user)
            for (s in list) found[shortcutKey(s)] = s
        }
        synchronized(shortcutInfos) { shortcutInfos.clear(); shortcutInfos.putAll(found) }
        readableUsers = ok
        return found.values.map(::shortcutApp)
    }

    fun pinnedShortcuts(): List<AppInfo> = byKey.values.filter { it.isShortcut }

    /** True when [key] is a pinned shortcut that is certainly gone (its app was removed or took it back). */
    fun shortcutGone(key: String) = key !in byKey && key.substringAfterLast('#').toLongOrNull() in readableUsers

    /** Registers a shortcut the user just accepted, ahead of the reload that will also find it. */
    fun onPinned(s: ShortcutInfo): AppInfo {
        val a = shortcutApp(s)
        synchronized(shortcutInfos) { shortcutInfos[a.key] = s }
        byKey = byKey + (a.key to a)
        scheduleReload() // also cancels a reload that started before the pin
        return a
    }

    /** Releases pinned shortcuts that are no longer anywhere on Home. */
    fun unpinExcept(onHome: Set<String>) {
        val pinned = pinnedShortcuts()
        val gone = pinned.filter { it.key !in onHome }
        if (gone.isEmpty()) return
        byKey = byKey - gone.map { it.key }.toSet()
        for ((where, _) in gone.groupBy { it.packageName to it.user }) {
            val keep = pinned.filter { it.key in onHome && it.packageName == where.first && it.user == where.second }.mapNotNull { it.shortcutId }
            runCatching { launcherApps.pinShortcuts(where.first, keep, where.second) }
        }
    }

    /** Reads shortcuts again if some on Home are missing, e.g. after Vitro became the default Home app. */
    fun retryShortcuts(onHome: Set<String>) {
        if (onHome.any { it.startsWith(SHORTCUT) && it !in byKey }) scheduleReload()
    }

    /** Icon for the "Add to Home Screen?" dialog. */
    fun pinPreview(s: ShortcutInfo): ImageBitmap? = runCatching {
        launcherApps.getShortcutIconDrawable(s, ctx.resources.displayMetrics.densityDpi)?.let { IconFactory.render(it, ICON_PX).asImageBitmap() }
    }.getOrNull()

    private val iconCache = LruCache<String, ImageBitmap>(400)

    // ---- icon pack ----
    @Volatile private var pack: IconPacks.Loaded? = null
    private var packPkg = ""
    private val packed = java.util.Collections.synchronizedSet(HashSet<String>())
    /** Bumped when the icon pack changes, so icons on screen reload. */
    var iconEpoch by androidx.compose.runtime.mutableIntStateOf(0); private set

    /** True when [key]'s icon comes from the icon pack: drawn as is, without the style's glass or tint. */
    fun isPacked(key: String) = key in packed

    /** Switches to the icon pack [pkg] ("" = none). Loads off the main thread. */
    fun setIconPack(pkg: String) {
        packPkg = pkg
        scope.launch {
            val loaded = if (pkg.isEmpty()) null else withContext(Dispatchers.IO) { runCatching { IconPacks.Loaded(ctx, pkg) }.getOrNull() }
            if (pkg != packPkg) return@launch
            pack = loaded
            packed.clear(); iconCache.evictAll()
            iconEpoch++
        }
    }
    private var reloadJob: Job? = null

    init {
        launcherApps.registerCallback(object : LauncherApps.Callback() {
            override fun onPackageRemoved(p: String, u: UserHandle) = scheduleReload(p)
            override fun onPackageAdded(p: String, u: UserHandle) = scheduleReload(p)
            override fun onPackageChanged(p: String, u: UserHandle) = scheduleReload(p)
            override fun onPackagesAvailable(p: Array<out String>, u: UserHandle, r: Boolean) = scheduleReload(*p)
            override fun onPackagesUnavailable(p: Array<out String>, u: UserHandle, r: Boolean) = scheduleReload(*p)
            // Fires for every app's dynamic shortcuts too; only pinned ones matter here.
            override fun onShortcutsChanged(p: String, l: MutableList<ShortcutInfo>, u: UserHandle) {
                if (byKey.values.any { it.isShortcut && it.packageName == p }) scheduleReload(p)
            }
        }, Handler(Looper.getMainLooper()))
        scheduleReload()
    }

    private fun scheduleReload(vararg changed: String) {
        if (packPkg.isNotEmpty() && packPkg in changed) setIconPack(packPkg)
        changed.forEach { pkg -> iconCache.snapshot().keys.filter { it.startsWith("$pkg/") || it.startsWith("$SHORTCUT$pkg/") }.forEach { iconCache.remove(it) } }
        reloadJob?.cancel()
        reloadJob = scope.launch {
            delay(if (_apps.value.isEmpty()) 0 else 250)
            val list = withContext(Dispatchers.IO) { loadApps() }
            val pinned = withContext(Dispatchers.IO) { loadShortcuts() }
            val before = pinnedShortcuts().toSet()
            byKey = (list + pinned).associateBy { it.key }
            _all.value = list
            publish()
            // The app list may be unchanged: make icons and labels on screen re-read theirs.
            if (pinned.isNotEmpty() && (before != pinned.toSet() || changed.isNotEmpty())) iconEpoch++
        }
    }

    private fun loadApps(): List<AppInfo> {
        val me = Process.myUserHandle()
        val out = ArrayList<AppInfo>()
        synchronized(infos) { infos.clear() }
        for (user in userManager.userProfiles) {
            val serial = userManager.getSerialNumberForUser(user)
            val list = runCatching { launcherApps.getActivityList(null, user) }.getOrDefault(emptyList())
            for (info in list) {
                if (info.componentName.packageName == ctx.packageName && info.name.endsWith("MainActivity")) continue
                val key = "${info.componentName.flattenToShortString()}#$serial"
                val ai = info.applicationInfo
                synchronized(infos) { infos[key] = info }
                out += AppInfo(
                    key = key,
                    label = info.label?.toString()?.trim().orEmpty().ifEmpty { info.componentName.packageName },
                    component = info.componentName,
                    user = user,
                    isWorkProfile = user != me,
                    installTime = info.firstInstallTime,
                    category = ai.category,
                    isSystem = (ai.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0,
                )
            }
        }
        return out.sortedBy { it.label.lowercase() }
    }

    /** [style]: 0 light (normal), 1 dark, 2 glyph (white, for clear and tinted icons). */
    fun cachedIcon(key: String, style: Int = 0): ImageBitmap? = iconCache.get(cacheKey(key, style))

    private fun cacheKey(key: String, style: Int) = if (style == 0) key else "$key|$style"

    suspend fun icon(key: String, style: Int = 0): ImageBitmap? {
        val ck = cacheKey(key, style)
        iconCache.get(ck)?.let { return it }
        return withContext(Dispatchers.IO) {
            if (key.startsWith(SHORTCUT)) return@withContext shortcutBitmap(key, style)?.asImageBitmap()?.also { iconCache.put(ck, it) }
            val info = synchronized(infos) { infos[key] } ?: return@withContext null
            val d = runCatching { info.getIcon(0) }.getOrNull() ?: return@withContext null
            val p = pack
            val fromPack = p?.let { runCatching { it.iconFor(info.componentName) }.getOrNull() }
            var bmp = if (fromPack != null) {
                packed += key
                IconFactory.drawableToBitmap(fromPack, ICON_PX)
            } else if (p != null && p.hasBack) {
                packed += key
                p.fit(IconFactory.render(d, ICON_PX), ICON_PX, info.componentName.packageName.hashCode())
            } else when (style) {
                1 -> IconFactory.renderDark(d, ICON_PX)
                2 -> IconFactory.renderGlyph(d, ICON_PX, keepColor = false, lift = glyphLift(info.componentName.packageName), mode = glyphMode(info.componentName.packageName))
                3 -> IconFactory.renderGlyph(d, ICON_PX, keepColor = true)
                else -> IconFactory.render(d, ICON_PX)
            }
            if (info.user != Process.myUserHandle()) {
                val badged = ctx.packageManager.getUserBadgedIcon(BitmapDrawable(ctx.resources, bmp), info.user)
                bmp = IconFactory.drawableToBitmap(badged, ICON_PX)
            }
            bmp.asImageBitmap().also { iconCache.put(ck, it) }
        }
    }

    /** A pinned shortcut's own icon in the current style (icon packs only know apps). */
    private fun shortcutBitmap(key: String, style: Int): Bitmap? {
        val s = synchronized(shortcutInfos) { shortcutInfos[key] } ?: return null
        val d = runCatching { launcherApps.getShortcutIconDrawable(s, ctx.resources.displayMetrics.densityDpi) }.getOrNull()
            ?: runCatching { ctx.packageManager.getApplicationIcon(s.`package`) }.getOrNull() ?: return null
        return when (style) {
            1 -> IconFactory.renderDark(d, ICON_PX)
            // Website icons are mostly a logo on a plain tile: drawing the finished tile first sends them
            // through the tile path, where a black logo becomes solid white instead of translucent.
            2 -> IconFactory.renderGlyph(BitmapDrawable(ctx.resources, IconFactory.render(d, ICON_PX)), ICON_PX)
            3 -> IconFactory.renderGlyph(d, ICON_PX, keepColor = true)
            else -> IconFactory.render(d, ICON_PX)
        }
    }

    // ---- actions ----

    fun launch(app: AppInfo, bounds: Rect?, opts: Bundle?): Boolean = try {
        if (app.shortcutId != null) launcherApps.startShortcut(app.packageName, app.shortcutId, bounds, opts, app.user)
        else launcherApps.startMainActivity(app.component, app.user, bounds, opts)
        true
    } catch (e: Exception) {
        false
    }

    fun openAppInfo(app: AppInfo) {
        runCatching { launcherApps.startAppDetailsActivity(app.component, app.user, null, null) }
    }

    fun uninstall(app: AppInfo) {
        try {
            ctx.startActivity(
                Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}"))
                    .putExtra(Intent.EXTRA_USER, app.user)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: ActivityNotFoundException) {
            ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun canUninstall(app: AppInfo) = !app.isSystem && !app.isShortcut

    fun shortcuts(app: AppInfo): List<ShortcutInfo> {
        if (app.isShortcut) return emptyList()
        if (!runCatching { launcherApps.hasShortcutHostPermission() }.getOrDefault(false)) return emptyList()
        val q = LauncherApps.ShortcutQuery()
            .setPackage(app.packageName)
            .setActivity(app.component)
            .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST)
        return runCatching { launcherApps.getShortcuts(q, app.user) }.getOrNull().orEmpty()
            .filter { it.isEnabled }
            .sortedWith(compareBy({ !it.isDeclaredInManifest }, { it.rank }))
            .take(4)
    }

    fun shortcutIcon(s: ShortcutInfo): ImageBitmap? = runCatching {
        launcherApps.getShortcutIconDrawable(s, ctx.resources.displayMetrics.densityDpi)
            ?.let { IconFactory.drawableToBitmap(it, 96).asImageBitmap() }
    }.getOrNull()

    fun startShortcut(s: ShortcutInfo, bounds: Rect?) {
        runCatching { launcherApps.startShortcut(s, bounds, null) }
    }

    /** Resolves the app that handles an intent to one of our keys, for default dock apps. */
    fun keyForIntent(intent: Intent): String? {
        val ri = ctx.packageManager.resolveActivity(intent, 0) ?: return null
        val pkg = ri.activityInfo?.packageName ?: return null
        if (pkg == "android") return null
        return _apps.value.firstOrNull { it.packageName == pkg && !it.isWorkProfile }?.key
    }

    companion object {
        const val ICON_PX = 192
        /** Key prefix of shortcuts pinned by other apps. */
        const val SHORTCUT = "shortcut:"

        /**
         * Per-app scale of the Clear/Tinted tile glyph's contrast ramp (< 1 brightens faint parts).
         * Samsung Gallery's themed tile has mid-grey petals that otherwise come out nearly black.
         */
        fun glyphLift(pkg: String) = if (pkg == "com.sec.android.gallery3d") 0.3f else 1f

        /** Per-app tile glyph treatment, see [IconFactory.tileGlyph]. Chosen by eye on the test devices. */
        private val IS_TCL = android.os.Build.MANUFACTURER.equals("TCL", ignoreCase = true)
        fun glyphMode(pkg: String) = when (pkg) {
            // TCL: light gear around a dark inside. Samsung's Settings tile is a plain glyph and the
            // two-tone fill broke it, so only on TCL.
            "com.android.settings" -> if (IS_TCL) IconFactory.GLYPH_TWO_TONE else IconFactory.GLYPH_DEFAULT
            "com.android.chrome" -> IconFactory.GLYPH_MEAN // TCL colour tile: keep the segments apart
            "com.tcl.camera" -> IconFactory.GLYPH_SHADED // big dark lens: show its rings, not a white disc
            else -> IconFactory.GLYPH_DEFAULT
        }
    }
}

object IconFactory {
    private val pathCache = HashMap<Float, Path>()

    /** Superellipse (n≈5) — close to the continuous-corner "squircle" used by iOS icons. */
    fun squircle(size: Float): Path = synchronized(pathCache) { pathCache.getOrPut(size) {
        val p = Path()
        val r = size / 2f
        val n = 5.0
        val steps = 128
        for (i in 0..steps) {
            val t = 2 * Math.PI * i / steps
            val c = cos(t); val s = sin(t)
            val x = r + r * sign(c) * abs(c).pow(2 / n)
            val y = r + r * sign(s) * abs(s).pow(2 / n)
            if (i == 0) p.moveTo(x.toFloat(), y.toFloat()) else p.lineTo(x.toFloat(), y.toFloat())
        }
        p.close()
        p
    } }

    fun drawableToBitmap(d: Drawable, size: Int): Bitmap {
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        d.setBounds(0, 0, size, size)
        d.draw(c)
        return b
    }

    fun render(d: Drawable, size: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        if (d is AdaptiveIconDrawable) {
            // Show the full 72dp visible area of the 108dp adaptive canvas, edge to edge.
            val ext = size / 4
            d.background?.let { it.setBounds(-ext, -ext, size + ext, size + ext); it.draw(c) }
                ?: c.drawColor(Color.WHITE)
            d.foreground?.let { it.setBounds(-ext, -ext, size + ext, size + ext); it.draw(c) }
        } else {
            val raw = tileOrRaw(d, size)
            if (isFullBleed(raw)) {
                val inset = -(size * 0.04f).toInt()
                c.drawBitmap(raw, null, Rect(inset, inset, size - inset, size - inset), Paint(Paint.FILTER_BITMAP_FLAG))
            } else {
                c.drawColor(Color.WHITE)
                val pad = (size * 0.16f).toInt()
                c.drawBitmap(raw, null, Rect(pad, pad, size - pad, size - pad), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            }
        }
        // Mask to the squircle with an antialiased edge.
        val mask = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        Canvas(mask).drawPath(squircle(size.toFloat()), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK })
        c.drawBitmap(mask, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        mask.recycle()
        return out
    }

    private fun maskSquircle(out: Bitmap) {
        val size = out.width
        val mask = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        Canvas(mask).drawPath(squircle(size.toFloat()), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK })
        Canvas(out).drawBitmap(mask, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        mask.recycle()
    }

    /** iOS 18+ dark icon: the app's artwork on a near-black squircle. */
    fun renderDark(d: Drawable, size: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawPaint(Paint().apply {
            shader = android.graphics.LinearGradient(0f, 0f, 0f, size.toFloat(), 0xFF3A3A3C.toInt(), 0xFF141416.toInt(), android.graphics.Shader.TileMode.CLAMP)
        })
        val ext = size / 4
        if (d is AdaptiveIconDrawable) {
            val fg = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            d.foreground?.let { it.setBounds(-ext, -ext, size + ext, size + ext); it.draw(Canvas(fg)) }
            // Some foregrounds carry their own white card (e.g. Maps): drop it so the art sits on dark.
            plateAt(fg)?.let { removePlate(fg, it) }
            removeInnerPlate(fg)
            if (meanLum(fg) < 0.16f || coverage(fg) < 0.03f) {
                // A black glyph would vanish on the dark plate: show the normal icon, dimmed.
                val full = render(d, size)
                c.drawBitmap(full, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply {
                    colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setScale(0.8f, 0.8f, 0.8f, 1f) })
                })
            } else c.drawBitmap(fg, 0f, 0f, null)
        } else {
            val raw = tileOrRaw(d, size)
            if (isFullBleed(raw)) {
                // Opaque square artwork: swap a light plate for the dark one, keep the artwork.
                val dk = darkenPlate(raw)
                if (coverage(dk) < 0.03f) {
                    // The art was the same tone as its plate and went with it: show the icon, dimmed.
                    c.drawBitmap(raw, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply {
                        colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setScale(0.8f, 0.8f, 0.8f, 1f) })
                    })
                } else c.drawBitmap(dk, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
            } else {
                val pad = (size * 0.16f).toInt()
                c.drawBitmap(raw, null, Rect(pad, pad, size - pad, size - pad), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            }
        }
        maskSquircle(out)
        return out
    }

    /**
     * Replaces the flat light background of a square icon with the dark gradient, so only the
     * artwork remains (pixels close to the corner colour become transparent). Coloured plates are
     * just dimmed.
     */
    private fun darkenPlate(raw: Bitmap): Bitmap {
        val s = raw.width
        val bg = raw.getPixel((s * 0.12f).toInt(), (s * 0.12f).toInt())
        val lum = (0.2126f * ((bg shr 16) and 255) + 0.7152f * ((bg shr 8) and 255) + 0.0722f * (bg and 255)) / 255f
        val out = raw.copy(Bitmap.Config.ARGB_8888, true)
        val at = plateAt(out)
        if (at != null) { removePlate(out, at); return out }
        if (lum >= 0.72f) { removePlate(out); return out }
        val px = IntArray(s * s)
        out.getPixels(px, 0, s, 0, 0, s, s)
        for (i in px.indices) {
            val p = px[i]
            px[i] = (p and 0xFF000000.toInt()) or ((((p shr 16) and 255) * 0.75f).toInt() shl 16) or
                ((((p shr 8) and 255) * 0.75f).toInt() shl 8) or ((p and 255) * 0.75f).toInt()
        }
        out.setPixels(px, 0, s, 0, 0, s, s)
        return out
    }

    /** Mean luminance of the opaque pixels. */
    private fun meanLum(b: Bitmap): Float {
        val s = b.width
        val px = IntArray(s * s)
        b.getPixels(px, 0, s, 0, 0, s, s)
        var sum = 0f; var n = 0
        for (p in px) if ((p ushr 24) > 128) {
            sum += (0.2126f * ((p shr 16) and 255) + 0.7152f * ((p shr 8) and 255) + 0.0722f * (p and 255)) / 255f; n++
        }
        return if (n == 0) 1f else sum / n
    }

    /** Where a plate can be sampled clear of the artwork, if the icon has one. */
    private fun plateAt(b: Bitmap): Float? = listOf(0.12f, 0.07f, 0.17f).firstOrNull { uniformAt(b, it) }

    /**
     * True when the four points [at] in from the corners are opaque and look like one plate:
     * the same colour, or a gradient of one hue (e.g. a blue-to-cyan tile).
     */
    private fun uniformAt(b: Bitmap, at: Float): Boolean {
        val s = b.width
        val pts = listOf(at to at, 1 - at to at, at to 1 - at, 1 - at to 1 - at).map { (x, y) -> b.getPixel((s * x).toInt(), (s * y).toInt()) }
        if (pts.any { (it ushr 24) < 230 }) return false
        val c0 = pts[0]
        if (pts.all { p -> kotlin.math.abs(((p shr 16) and 255) - ((c0 shr 16) and 255)) + kotlin.math.abs(((p shr 8) and 255) - ((c0 shr 8) and 255)) + kotlin.math.abs((p and 255) - (c0 and 255)) < 36 }) return true
        val hsv = pts.map { FloatArray(3).also { h -> Color.colorToHSV(it, h) } }
        if (hsv.any { it[1] < 0.3f }) return false
        val h0 = hsv[0][0]
        return hsv.all { val d = kotlin.math.abs(it[0] - h0); minOf(d, 360 - d) < 44 }
    }

    /** Removes a light card that fills the middle of a foreground layer (all four inner corners the same light colour). */
    private fun removeInnerPlate(b: Bitmap) {
        val s = b.width
        val pts = listOf(0.27f to 0.27f, 0.73f to 0.27f, 0.27f to 0.73f, 0.73f to 0.73f).map { (x, y) -> b.getPixel((s * x).toInt(), (s * y).toInt()) }
        val c0 = pts[0]
        fun lum(p: Int) = (0.2126f * ((p shr 16) and 255) + 0.7152f * ((p shr 8) and 255) + 0.0722f * (p and 255)) / 255f
        val same = pts.all { p -> (p ushr 24) > 230 && kotlin.math.abs(((p shr 16) and 255) - ((c0 shr 16) and 255)) + kotlin.math.abs(((p shr 8) and 255) - ((c0 shr 8) and 255)) + kotlin.math.abs((p and 255) - (c0 and 255)) < 30 }
        if (same && lum(c0) > 0.8f) removePlate(b, 0.27f)
    }

    /** Makes an opaque plate (the colour near the top-left corner) transparent, in place, leaving the artwork. */
    private fun removePlate(b: Bitmap, at: Float = 0.12f) {
        val s = b.width
        val q = listOf(at to at, 1 - at to at, at to 1 - at, 1 - at to 1 - at).map { (x, y) -> b.getPixel((s * x).toInt(), (s * y).toInt()) }
        if (q.any { (it ushr 24) < 220 }) return
        // The plate colour at any point, interpolated from the four samples (handles gradient tiles).
        fun ch(c: Int, sh: Int) = ((c shr sh) and 255).toFloat()
        val px = IntArray(s * s)
        b.getPixels(px, 0, s, 0, 0, s, s)
        val span = (1 - 2 * at) * s
        for (y in 0 until s) {
            val v = ((y - at * s) / span).coerceIn(0f, 1f)
            for (x in 0 until s) {
                val u = ((x - at * s) / span).coerceIn(0f, 1f)
                val i = y * s + x
                val p = px[i]
                var d = 0f
                for (sh in intArrayOf(16, 8, 0)) {
                    val top = ch(q[0], sh) * (1 - u) + ch(q[1], sh) * u
                    val bot = ch(q[2], sh) * (1 - u) + ch(q[3], sh) * u
                    d += kotlin.math.abs(((p shr sh) and 255) - (top * (1 - v) + bot * v))
                }
                val k = ((d / 765f - 0.05f) / 0.12f).coerceIn(0f, 1f)
                px[i] = ((((p ushr 24) * k).toInt()) shl 24) or (p and 0xFFFFFF)
            }
        }
        b.setPixels(px, 0, s, 0, 0, s, s)
    }

    /**
     * iOS 26 clear/tinted icon artwork: a white glyph on transparent, alpha following the art's
     * brightness. Uses the themed-icon monochrome layer when the app ships one.
     */
    fun renderGlyph(d: Drawable, size: Int, keepColor: Boolean = false, lift: Float = 1f, mode: Int = GLYPH_DEFAULT): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val ext = size / 4
        var mono = false
        if (d is AdaptiveIconDrawable) {
            val m = if (android.os.Build.VERSION.SDK_INT >= 33) d.monochrome else null
            val layer = m ?: d.foreground
            mono = m != null
            layer?.let { it.setBounds(-ext, -ext, size + ext, size + ext); it.draw(c) }
        } else {
            if (!keepColor) {
                val r = drawableToBitmap(d, size)
                if (isTile(r)) { tileGlyph(r, out, lift, mode); r.recycle(); maskSquircle(out); return out }
                r.recycle()
            }
            val raw = tileOrRaw(d, size)
            if (isFullBleed(raw)) c.drawBitmap(raw, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
            else {
                val pad = (size * 0.16f).toInt()
                c.drawBitmap(raw, null, Rect(pad, pad, size - pad, size - pad), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            }
        }
        if (!mono) {
            val src = out.copy(Bitmap.Config.ARGB_8888, false)
            removePlate(out); removeInnerPlate(out)
            if (coverage(out) < 0.03f) {
                // Art and plate share a tone (e.g. light-on-light): build the glyph from contrast instead.
                contrastGlyph(src, out); mono = true
            }
            src.recycle()
        }
        val px = IntArray(size * size)
        out.getPixels(px, 0, size, 0, 0, size, size)
        for (i in px.indices) {
            val p = px[i]
            val a = p ushr 24
            if (a == 0) continue
            val lum = (0.2126f * ((p shr 16) and 255) + 0.7152f * ((p shr 8) and 255) + 0.0722f * (p and 255)) / 255f
            // Dual tone: light parts of the artwork become solid white, dark parts a translucent white.
            val t = ((lum - 0.32f) / 0.3f).coerceIn(0f, 1f)
            val tone = 0.42f + 0.58f * t * t * (3 - 2 * t)
            val na = if (mono) a else (a * tone).toInt().coerceIn(0, 255)
            px[i] = if (keepColor && !mono) {
                // iOS 26 clear (light): the artwork's colours, washed toward white.
                val r = (255 * 0.5f + ((p shr 16) and 255) * 0.5f).toInt()
                val g = (255 * 0.5f + ((p shr 8) and 255) * 0.5f).toInt()
                val bl = (255 * 0.5f + (p and 255) * 0.5f).toInt()
                (na shl 24) or (r shl 16) or (g shl 8) or bl
            } else (na shl 24) or 0xFFFFFF
        }
        out.setPixels(px, 0, size, 0, 0, size, size)
        // Nearly nothing left (a photo-like icon, or art the plate removal took away entirely):
        // build the glyph from the contrast of the whole rendered icon instead of an empty tile.
        if (visibleShare(px, size) < 0.04f) {
            val full = render(d, size)
            out.eraseColor(Color.TRANSPARENT)
            // Light plate (art on a white tile): contrast with it. Dark or photo-like: brightness,
            // so the picture reads as a monochrome image.
            if (plateLum(full) > 0.6f) contrastGlyph(full, out) else brightnessGlyph(full, out)
            full.recycle()
        }
        maskSquircle(out)
        return out
    }

    private fun plateLum(b: Bitmap): Float {
        val s = b.width
        return listOf(0.12f to 0.12f, 0.88f to 0.12f, 0.12f to 0.88f, 0.88f to 0.88f).map { (x, y) ->
            val p = b.getPixel((s * x).toInt(), (s * y).toInt())
            (0.2126f * Color.red(p) + 0.7152f * Color.green(p) + 0.0722f * Color.blue(p)) / 255f
        }.average().toFloat()
    }

    /** White glyph whose alpha follows each pixel's brightness (dark → clear, light → solid). */
    private fun brightnessGlyph(src: Bitmap, out: Bitmap) {
        val s = src.width
        val px = IntArray(s * s)
        src.getPixels(px, 0, s, 0, 0, s, s)
        for (i in px.indices) {
            val p = px[i]
            val l = (0.2126f * ((p shr 16) and 255) + 0.7152f * ((p shr 8) and 255) + 0.0722f * (p and 255)) / 255f
            val k = (0.15f + 0.85f * ((l - 0.1f) / 0.75f).coerceIn(0f, 1f))
            px[i] = ((((p ushr 24) * k).toInt()) shl 24) or 0xFFFFFF
        }
        out.setPixels(px, 0, s, 0, 0, s, s)
    }

    /** Average opacity of the middle 70% of the icon, 0..1. */
    private fun visibleShare(px: IntArray, size: Int): Float {
        val lo = (size * 0.15f).toInt(); val hi = (size * 0.85f).toInt()
        var sum = 0L; var n = 0
        for (y in lo until hi) for (x in lo until hi) { sum += px[y * size + x] ushr 24; n++ }
        return if (n == 0) 0f else sum / (255f * n)
    }

    /** The icon as a bitmap; a pre-shaped tile (see [expandTile]) comes back as a full square. */
    private fun tileOrRaw(d: Drawable, size: Int): Bitmap {
        val raw = drawableToBitmap(d, size)
        return expandTile(raw) ?: raw
    }

    /**
     * Icon themes (Samsung Theme Park, some packs) hand out a finished rounded tile with
     * transparent corners. Corners that round fail [isFullBleed], so the tile would be shrunk onto
     * a second plate (an icon inside an icon). Returns the tile as a full square instead: the
     * plate colour fills the corners and the tile is scaled up slightly. Null if not such a tile.
     */
    private fun expandTile(raw: Bitmap): Bitmap? {
        if (!isTile(raw)) return null
        val s = raw.width
        fun px(x: Float, y: Float) = raw.getPixel((s * x).toInt().coerceIn(0, s - 1), (s * y).toInt().coerceIn(0, s - 1))
        val inner = listOf(0.5f to 0.05f, 0.05f to 0.5f, 0.95f to 0.5f, 0.5f to 0.95f).map { (x, y) -> px(x, y) }
        val r = inner.sumOf { Color.red(it) } / 4; val g = inner.sumOf { Color.green(it) } / 4; val b = inner.sumOf { Color.blue(it) } / 4
        val out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.rgb(r, g, b))
        val grow = (s * 0.03f).toInt()
        c.drawBitmap(raw, null, Rect(-grow, -grow, s + grow, s + grow), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    const val GLYPH_DEFAULT = 0
    const val GLYPH_TWO_TONE = 1
    const val GLYPH_MEAN = 2
    const val GLYPH_SHADED = 3
    private val LUM_W = floatArrayOf(0.2126f, 0.7152f, 0.0722f)

    /** A finished rounded tile: opaque edge midpoints, transparent corners. */
    private fun isTile(raw: Bitmap): Boolean {
        val s = raw.width
        fun px(x: Float, y: Float) = raw.getPixel((s * x).toInt().coerceIn(0, s - 1), (s * y).toInt().coerceIn(0, s - 1))
        val edges = listOf(0.5f to 0.03f, 0.03f to 0.5f, 0.97f to 0.5f, 0.5f to 0.97f)
        if (edges.any { (x, y) -> Color.alpha(px(x, y)) < 200 }) return false
        val corners = listOf(0.01f to 0.01f, 0.99f to 0.01f, 0.01f to 0.99f, 0.99f to 0.99f)
        return corners.none { (x, y) -> Color.alpha(px(x, y)) > 60 }
    }

    /**
     * Clear/Tinted glyph for a themed tile (see [isTile]): white wherever the artwork differs
     * from the plate, in proportion to that difference. Cutting the plate out by colour instead
     * left dark art as flat grey with a bright, jagged fringe where its anti-aliased edge met the
     * plate. The tile's rim is faded out so it does not show as a white outline, and
     * low-contrast shading (theme "lighting") is ignored. The difference is the largest of the
     * three channels, so saturated colours on a white tile (Chrome's yellow) count fully.
     * [mode]: [GLYPH_TWO_TONE] makes light art enclosed by dark art solid white and the dark art
     * translucent (TCL's Settings gear); [GLYPH_MEAN] measures the mean channel
     * difference instead, so colours of different brightness get different opacities;
     * [GLYPH_SHADED] makes the darkest art translucent and its lighter detail solid, so a big dark
     * shape keeps its inner detail. Writes into [out].
     */
    private fun tileGlyph(raw: Bitmap, out: Bitmap, lift: Float = 1f, mode: Int = GLYPH_DEFAULT) {
        val twoTone = mode == GLYPH_TWO_TONE
        val s = raw.width
        val px = IntArray(s * s)
        raw.getPixels(px, 0, s, 0, 0, s, s)
        // Inner mask: the tile shrunk past its rim, then feathered.
        var m = FloatArray(s * s) { if ((px[it] ushr 24) > 128) 1f else 0f }
        m = erode(m, s, Math.round(s * 0.045f))
        m = boxBlur(m, s, Math.round(s * 0.015f).coerceAtLeast(1))
        // Plate colour at any point: bilinear between four corner samples (median of a 5×5 patch).
        val at = 0.14f
        fun patch(x: Float, y: Float): FloatArray {
            val cx = (s * x).toInt(); val cy = (s * y).toInt()
            val ps = (-2..2).flatMap { dy -> (-2..2).map { dx -> px[(cy + dy).coerceIn(0, s - 1) * s + (cx + dx).coerceIn(0, s - 1)] } }
            return FloatArray(3) { ch -> ps.map { ((it shr (16 - 8 * ch)) and 255).toFloat() }.sorted()[12] }
        }
        var q = listOf(patch(at, at), patch(1 - at, at), patch(at, 1 - at), patch(1 - at, 1 - at))
        // Art that nearly fills the tile (Samsung themes zoom some icons) puts the corner samples on
        // the art itself, and the glyph comes out inverted. When the corners disagree, take the
        // plate as the most common colour on a ring just inside the tile edge instead.
        val ql = q.map { LUM_W[0] * it[0] + LUM_W[1] * it[1] + LUM_W[2] * it[2] }
        if (ql.max() - ql.min() > 38f) ringPlate(px, s)?.let { r -> q = List(4) { r } }
        val span = (1 - 2 * at) * s
        val d = FloatArray(s * s)
        val lum = FloatArray(s * s); val plum = FloatArray(s * s)
        for (y in 0 until s) {
            val v = ((y - at * s) / span).coerceIn(0f, 1f)
            for (x in 0 until s) {
                val u = ((x - at * s) / span).coerceIn(0f, 1f)
                val p = px[y * s + x]
                var dm = 0f; var sum = 0f; var l = 0f; var pl = 0f
                for (ch in 0..2) {
                    val plate = (q[0][ch] * (1 - u) + q[1][ch] * u) * (1 - v) + (q[2][ch] * (1 - u) + q[3][ch] * u) * v
                    val c = (p shr (16 - 8 * ch)) and 255
                    val diff = c - plate
                    dm = maxOf(dm, abs(diff)); sum += abs(diff)
                    val w = LUM_W[ch]; l += w * c; pl += w * plate
                }
                d[y * s + x] = if (mode == GLYPH_MEAN) sum / 765f else dm / 255f
                lum[y * s + x] = l / 255f; plum[y * s + x] = pl / 255f
            }
        }
        // Normalise by the strongest contrast inside the tile, so faint and bold themes both reach white.
        val inner = d.indices.filter { m[it] > 0.9f }.map { d[it] }.sorted()
        val mx = maxOf(if (inner.isEmpty()) 1f else inner[(inner.size * 0.99f).toInt().coerceAtMost(inner.size - 1)], 0.12f)
        // GLYPH_TWO_TONE: the plate is what is reachable from the tile edge without crossing dark
        // art; everything it encloses is light art (solid) or dark art (translucent). Brightness
        // alone fails here because the theme lights the tile from the top, so the gear's lower
        // teeth are no lighter than the plate next to them.
        var plateArea: BooleanArray? = null
        var cut = 0f
        if (twoTone) {
            val ins = lum.indices.filter { (px[it] ushr 24) > 128 }.map { lum[it] }.sorted()
            val darkL = if (ins.isEmpty()) 0f else ins[(ins.size * 0.05f).toInt()]
            val plateL = q.minOf { LUM_W[0] * it[0] + LUM_W[1] * it[1] + LUM_W[2] * it[2] } / 255f
            cut = (darkL + plateL) / 2
            val reach = BooleanArray(s * s)
            val queue = ArrayDeque<Int>()
            for (i in 0 until s) for (j in intArrayOf(i, (s - 1) * s + i, i * s, i * s + s - 1)) if (!reach[j]) { reach[j] = true; queue.add(j) }
            while (queue.isNotEmpty()) {
                val j = queue.removeFirst(); val x = j % s; val y = j / s
                for ((nx, ny) in arrayOf(x + 1 to y, x - 1 to y, x to y + 1, x to y - 1)) {
                    if (nx !in 0 until s || ny !in 0 until s) continue
                    val n = ny * s + nx
                    if (!reach[n] && (lum[n] >= cut || (px[n] ushr 24) < 128)) { reach[n] = true; queue.add(n) }
                }
            }
            plateArea = reach
        }
        // GLYPH_SHADED: brightness of the darkest art (5th percentile of clearly-art pixels).
        val dark = if (mode != GLYPH_SHADED) 0f else d.indices
            .filter { m[it] > 0.9f && (d[it] - 0.18f * mx) / (0.6f * mx) > 0.5f }.map { lum[it] }.sorted()
            .let { if (it.isEmpty()) 0f else it[(it.size * 0.05f).toInt()] }
        for (i in px.indices) {
            if (plateArea != null) {
                val a = (if (plateArea[i]) ((cut - lum[i]) / 0.1f).coerceIn(0f, 1f) * 0.45f
                    else ((cut + 0.06f - lum[i]) / 0.12f).coerceIn(0f, 1f).let { k -> k * 0.45f + (1 - k) }) *
                    m[i] * ((px[i] ushr 24) / 255f)
                px[i] = ((a * 255).toInt() shl 24) or 0xFFFFFF
                continue
            }
            var a = ((d[i] - 0.18f * mx) / (0.6f * mx * lift)).coerceIn(0f, 1f).let { if (lift < 1f) it.pow(0.6f) else it }
            if (mode == GLYPH_SHADED) a *= 0.5f + 0.5f * ((lum[i] - dark) / maxOf(plum[i] - dark, 0.05f) * 1.6f).coerceIn(0f, 1f)
            a *= m[i] * ((px[i] ushr 24) / 255f)
            px[i] = ((a * 255).toInt() shl 24) or 0xFFFFFF
        }
        val g = Bitmap.createBitmap(px, s, s, Bitmap.Config.ARGB_8888)
        // Same 3% enlargement as [expandTile], so the glyph matches the other styles' size.
        val grow = (s * 0.03f).toInt()
        Canvas(out).drawBitmap(g, null, Rect(-grow, -grow, s + grow, s + grow), Paint(Paint.FILTER_BITMAP_FLAG))
        g.recycle()
    }

    /** Most common colour (32-level buckets, averaged) on the ring 3% inside the edge; null if none. */
    private fun ringPlate(px: IntArray, s: Int): FloatArray? {
        val i = (s * 0.03f).toInt()
        val buckets = HashMap<Int, IntArray>() // key -> [count, r, g, b]
        fun add(x: Int, y: Int) {
            val p = px[y * s + x]
            if ((p ushr 24) <= 200) return
            val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
            val k = (r / 32) * 64 + (g / 32) * 8 + b / 32
            val e = buckets.getOrPut(k) { IntArray(4) }
            e[0]++; e[1] += r; e[2] += g; e[3] += b
        }
        for (x in 0 until s) { add(x, i); add(x, s - 1 - i) }
        for (y in 0 until s) { add(i, y); add(s - 1 - i, y) }
        val best = buckets.values.maxByOrNull { it[0] } ?: return null
        return floatArrayOf(best[1].toFloat() / best[0], best[2].toFloat() / best[0], best[3].toFloat() / best[0])
    }

    /** Separable square min filter (erosion) of radius [r] on an s×s mask; outside counts as 0. */
    private fun erode(m: FloatArray, s: Int, r: Int): FloatArray {
        val t = FloatArray(s * s); val o = FloatArray(s * s)
        for (y in 0 until s) for (x in 0 until s) {
            var v = 1f
            for (k in -r..r) { val xx = x + k; v = minOf(v, if (xx in 0 until s) m[y * s + xx] else 0f) }
            t[y * s + x] = v
        }
        for (y in 0 until s) for (x in 0 until s) {
            var v = 1f
            for (k in -r..r) { val yy = y + k; v = minOf(v, if (yy in 0 until s) t[yy * s + x] else 0f) }
            o[y * s + x] = v
        }
        return o
    }

    /** Separable box blur of radius [r] on an s×s mask. */
    private fun boxBlur(m: FloatArray, s: Int, r: Int): FloatArray {
        val t = FloatArray(s * s); val o = FloatArray(s * s); val n = 2 * r + 1
        for (y in 0 until s) for (x in 0 until s) {
            var v = 0f
            for (k in -r..r) v += m[y * s + (x + k).coerceIn(0, s - 1)]
            t[y * s + x] = v / n
        }
        for (y in 0 until s) for (x in 0 until s) {
            var v = 0f
            for (k in -r..r) v += t[(y + k).coerceIn(0, s - 1) * s + x]
            o[y * s + x] = v / n
        }
        return o
    }

    /** Share of the middle of the icon that is still opaque. */
    private fun coverage(b: Bitmap): Float {
        val s = b.width
        val lo = (s * 0.15f).toInt(); val hi = (s * 0.85f).toInt()
        val w = hi - lo
        val px = IntArray(w * w)
        b.getPixels(px, 0, w, lo, lo, w, w)
        return px.count { (it ushr 24) > 128 }.toFloat() / px.size
    }

    /**
     * White glyph whose alpha is how far each pixel's brightness is from the plate's, for icons
     * whose artwork is too close to the plate colour to be cut out.
     */
    private fun contrastGlyph(src: Bitmap, out: Bitmap) {
        val s = src.width
        fun lum(p: Int) = (0.2126f * ((p shr 16) and 255) + 0.7152f * ((p shr 8) and 255) + 0.0722f * (p and 255)) / 255f
        val plate = listOf(0.12f to 0.12f, 0.88f to 0.12f, 0.12f to 0.88f, 0.88f to 0.88f)
            .map { (x, y) -> lum(src.getPixel((s * x).toInt(), (s * y).toInt())) }.average().toFloat()
        val px = IntArray(s * s)
        src.getPixels(px, 0, s, 0, 0, s, s)
        for (i in px.indices) {
            val p = px[i]
            val k = (kotlin.math.abs(lum(p) - plate) * 5f).coerceIn(0f, 1f)
            px[i] = ((((p ushr 24) * k).toInt()) shl 24) or 0xFFFFFF
        }
        out.setPixels(px, 0, s, 0, 0, s, s)
    }

    private fun isFullBleed(b: Bitmap): Boolean {
        val s = b.width
        val p = (s * 0.1f).toInt()
        val pts = listOf(p to p, s - p to p, p to s - p, s - p to s - p, s / 2 to 1, 1 to s / 2)
        return pts.all { (x, y) -> Color.alpha(b.getPixel(x.coerceIn(0, s - 1), y.coerceIn(0, s - 1))) > 220 }
    }
}

