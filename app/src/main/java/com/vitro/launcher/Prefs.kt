package com.vitro.launcher

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Launcher settings, backed by SharedPreferences and observable from Compose. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("vitro", Context.MODE_PRIVATE)

    private fun bool(key: String, def: Boolean) = mutableStateOf(sp.getBoolean(key, def))
    private fun int(key: String, def: Int) = mutableStateOf(sp.getInt(key, def))

    private val _wallpaper = mutableStateOf(sp.getString("wallpaper", "preset:0") ?: "preset:0")
    var wallpaper: String
        get() = _wallpaper.value
        set(v) { _wallpaper.value = v; sp.edit().putString("wallpaper", v).apply() }

    private val _cols = int("cols", 0)
    var cols: Int get() = _cols.value; set(v) { _cols.value = v; sp.edit().putInt("cols", v).apply() }

    private val _rows = int("rows", 0)
    var rows: Int get() = _rows.value; set(v) { _rows.value = v; sp.edit().putInt("rows", v).apply() }

    private val _iconScale = int("iconScale", 100)
    var iconScale: Int get() = _iconScale.value; set(v) { _iconScale.value = v; sp.edit().putInt("iconScale", v).apply() }

    private val _labels = bool("labels", true)
    var showLabels: Boolean get() = _labels.value; set(v) { _labels.value = v; sp.edit().putBoolean("labels", v).apply() }

    /**
     * Free placement: icons stay exactly where they are; moving or removing one never shifts the
     * others (they are all pinned when rearranging starts). Off = iOS-style flow.
     */
    private val _freePlacement = bool("freePlacement", false)
    var freePlacement: Boolean get() = _freePlacement.value; set(v) { _freePlacement.value = v; sp.edit().putBoolean("freePlacement", v).apply() }

    private val _searchPill = bool("searchPill", true)
    var searchPill: Boolean get() = _searchPill.value; set(v) { _searchPill.value = v; sp.edit().putBoolean("searchPill", v).apply() }

    private val _badges = bool("badges", true)
    var badges: Boolean get() = _badges.value; set(v) { _badges.value = v; sp.edit().putBoolean("badges", v).apply() }

    private val _newAppsHome = bool("newAppsHome", true)
    var newAppsToHome: Boolean get() = _newAppsHome.value; set(v) { _newAppsHome.value = v; sp.edit().putBoolean("newAppsHome", v).apply() }

    private val _today = bool("today", true)
    var todayView: Boolean get() = _today.value; set(v) { _today.value = v; sp.edit().putBoolean("today", v).apply() }

    private val _library = bool("library", true)
    var appLibrary: Boolean get() = _library.value; set(v) { _library.value = v; sp.edit().putBoolean("library", v).apply() }

    /** App Library opens as the A–Z list instead of the category grid. */
    private val _libraryList = bool("libraryList", false)
    var libraryList: Boolean get() = _libraryList.value; set(v) { _libraryList.value = v; sp.edit().putBoolean("libraryList", v).apply() }

    private val _dockRecents = bool("dockRecents", true)
    var dockRecents: Boolean get() = _dockRecents.value; set(v) { _dockRecents.value = v; sp.edit().putBoolean("dockRecents", v).apply() }

    /** 0 = auto-detect, 1 = phone, 2 = small (8") tablet, 3 = large (11") tablet. */
    private val _layoutMode = int("layoutMode", 0)
    var layoutMode: Int get() = _layoutMode.value; set(v) { _layoutMode.value = v; sp.edit().putInt("layoutMode", v).apply() }

    private val _darkDock = bool("darkGlass", false)
    var darkGlass: Boolean get() = _darkDock.value; set(v) { _darkDock.value = v; sp.edit().putBoolean("darkGlass", v).apply() }

    /** 0 = Liquid Glass (iOS 26 style, default), 1 = Frosted (classic blur). */
    private val _glassStyle = int("glassStyle", 0)
    var glassStyle: Int get() = _glassStyle.value; set(v) { _glassStyle.value = v; sp.edit().putInt("glassStyle", v).apply() }

    /** 0 = follow system, 1 = light, 2 = dark. */
    private val _appearance = int("appearance", 0)
    var appearance: Int get() = _appearance.value; set(v) { _appearance.value = v; sp.edit().putInt("appearance", v).apply() }

    /** 0 = automatic (light/dark with appearance), 1 = light, 2 = dark, 3 = clear, 4 = tinted. */
    private val _iconStyle = int("iconStyle", 0)
    var iconStyle: Int get() = _iconStyle.value; set(v) { _iconStyle.value = v; sp.edit().putInt("iconStyle", v).apply() }

    /** Tinted icon colour: hue in degrees 0..359, or -1 to use the wallpaper's accent. */
    private val _tintHue = int("tintHue", -1)
    var tintHue: Int get() = _tintHue.value; set(v) { _tintHue.value = v; sp.edit().putInt("tintHue", v).apply() }

    /** Icon pack package name, or "" for the apps' own icons (see [IconPacks]). */
    private val _iconPack = mutableStateOf(sp.getString("iconPack", "") ?: "")
    var iconPack: String get() = _iconPack.value; set(v) { _iconPack.value = v; sp.edit().putString("iconPack", v).apply() }

    /** Android (third-party) widgets: 0 = their own look, 1 = recoloured to match Clear/Tinted icons. */
    private val _appWidgetStyle = int("appWidgetStyle", 0)
    var appWidgetStyle: Int get() = _appWidgetStyle.value; set(v) { _appWidgetStyle.value = v; sp.edit().putInt("appWidgetStyle", v).apply() }

    /** Tinted icon tone 0..100: 0 = white, 50 = pure colour, 100 = darkest. */
    private val _tintTone = int("tintTone", 50)
    var tintTone: Int get() = _tintTone.value; set(v) { _tintTone.value = v; sp.edit().putInt("tintTone", v).apply() }

    /** Dims the wallpaper in dark appearance, like iOS. */
    private val _dimWall = bool("dimWall", true)
    var dimWallpaper: Boolean get() = _dimWall.value; set(v) { _dimWall.value = v; sp.edit().putBoolean("dimWall", v).apply() }

    /** Animations: 0 = follow system, 1 = on, 2 = off. */
    private val _animations = int("animations", 0)
    var animations: Int get() = _animations.value; set(v) { _animations.value = v; sp.edit().putInt("animations", v).apply() }

    /** Home-screen swipe down: 0 = Search, 1 = Notifications, 2 = nothing. */
    private val _swipeDown = int("swipeDown", 0)
    var swipeDown: Int get() = _swipeDown.value; set(v) { _swipeDown.value = v; sp.edit().putInt("swipeDown", v).apply() }

    /** Home-screen swipe up: 0 = nothing, 1 = Search, 2 = Notifications. */
    private val _swipeUp = int("swipeUp", 0)
    var swipeUp: Int get() = _swipeUp.value; set(v) { _swipeUp.value = v; sp.edit().putInt("swipeUp", v).apply() }

    /** Most-recent-first list of launched app keys. */
    private val _recents = mutableStateOf(sp.getString("recents", "")!!.split('\n').filter { it.isNotBlank() })
    val recents: List<String> get() = _recents.value

    private val counts = HashMap<String, Int>().apply {
        sp.getString("counts", "")!!.split('\n').forEach { line ->
            val i = line.lastIndexOf('=')
            if (i > 0) put(line.substring(0, i), line.substring(i + 1).toIntOrNull() ?: 0)
        }
    }
    private val _countsVersion = mutableStateOf(0)

    fun recordLaunch(key: String) {
        val list = listOf(key) + _recents.value.filter { it != key }
        _recents.value = list.take(30)
        counts[key] = (counts[key] ?: 0) + 1
        _countsVersion.value++
        sp.edit()
            .putString("recents", _recents.value.joinToString("\n"))
            .putString("counts", counts.entries.joinToString("\n") { "${it.key}=${it.value}" })
            .apply()
    }

    /** Frecency-ranked app keys: recent launches weighted up, frequent launches next. */
    fun suggestions(): List<String> {
        _countsVersion.value
        val score = HashMap<String, Double>()
        _recents.value.forEachIndexed { i, k -> score[k] = (score[k] ?: 0.0) + (30 - i) * 2.0 }
        counts.forEach { (k, c) -> score[k] = (score[k] ?: 0.0) + c * 1.5 }
        return score.entries.sortedByDescending { it.value }.map { it.key }
    }
}
