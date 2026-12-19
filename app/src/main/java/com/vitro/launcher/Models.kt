package com.vitro.launcher

import android.content.ComponentName
import android.os.UserHandle
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * One launchable activity. [key] is stable across restarts: "package/class#userSerial".
 * A shortcut another app pinned to Home is also an AppInfo, with [shortcutId] set and the key
 * "shortcut:package/id#userSerial", so it moves, folds and docks like an app.
 */
data class AppInfo(
    val key: String,
    val label: String,
    val component: ComponentName,
    val user: UserHandle,
    val isWorkProfile: Boolean,
    val installTime: Long,
    val category: Int,
    val isSystem: Boolean,
    val shortcutId: String? = null,
) {
    val packageName: String get() = component.packageName
    val isShortcut get() = shortcutId != null
    /** Package whose notification count this icon shows; none for shortcuts (it would be the host app's). */
    val badgePackage: String? get() = if (isShortcut) null else packageName
}

enum class WidgetType(val title: String, val description: String, val sizes: List<WidgetSize>) {
    CALENDAR("Calendar", "See today's date and the month at a glance.", listOf(WidgetSize.SMALL, WidgetSize.MEDIUM, WidgetSize.LARGE)),
    CLOCK("Clock", "Keep track of the time.", listOf(WidgetSize.SMALL)),
    WORLD_CLOCK("World Clock", "See the time in cities around the world.", listOf(WidgetSize.MEDIUM)),
    DIGITAL("Date & Time", "A large, simple view of the time and date.", listOf(WidgetSize.SMALL, WidgetSize.MEDIUM)),
    BATTERY("Batteries", "Check the battery level of this device.", listOf(WidgetSize.SMALL, WidgetSize.MEDIUM)),
    SUGGESTIONS("App Suggestions", "Apps you are likely to use next.", listOf(WidgetSize.MEDIUM)),
    WEATHER("Weather", "Current conditions and the forecast for your location.", listOf(WidgetSize.SMALL, WidgetSize.MEDIUM, WidgetSize.LARGE)),
}

enum class WidgetSize(val spanX: Int, val spanY: Int) { SMALL(2, 2), MEDIUM(4, 2), LARGE(4, 4) }

sealed class HomeItem {
    abstract val id: String
    open val spanX: Int get() = 1
    open val spanY: Int get() = 1

    data class App(override val id: String, val appKey: String) : HomeItem()
    data class Folder(override val id: String, val name: String, val apps: List<String>) : HomeItem()
    /**
     * A widget slot. Built-in widgets use [type]/[size]; a real Android widget has
     * [appWidgetId] >= 0, its [provider] component and its own spans.
     */
    data class Widget(
        override val id: String, val type: WidgetType, val size: WidgetSize,
        val appWidgetId: Int = -1, val provider: String? = null, val sx: Int = 0, val sy: Int = 0,
    ) : HomeItem() {
        val isAppWidget get() = appWidgetId >= 0
        override val spanX get() = if (sx > 0) sx else size.spanX
        override val spanY get() = if (sy > 0) sy else size.spanY
    }

    companion object {
        fun newId() = UUID.randomUUID().toString().take(12)
    }
}

/**
 * [pos] pins home-page items to a cell (x, y) the user dropped them on; items without a pin
 * flow into the remaining free cells in list order.
 */
data class HomeLayout(
    val pages: List<List<HomeItem>>,
    val dock: List<HomeItem>,
    val pos: Map<String, Pair<Int, Int>> = emptyMap(),
) {

    fun allAppKeys(): Set<String> {
        val out = HashSet<String>()
        fun add(i: HomeItem) {
            when (i) {
                is HomeItem.App -> out += i.appKey
                is HomeItem.Folder -> out += i.apps
                else -> {}
            }
        }
        pages.forEach { p -> p.forEach(::add) }
        dock.forEach(::add)
        return out
    }

    fun toJson(): String {
        val o = JSONObject()
        o.put("pages", JSONArray().apply { pages.forEach { p -> put(JSONArray().apply { p.forEach { put(itemJson(it)) } }) } })
        o.put("dock", JSONArray().apply { dock.forEach { put(itemJson(it)) } })
        o.put("pos", JSONObject().apply { pos.forEach { (id, xy) -> put(id, JSONArray(listOf(xy.first, xy.second))) } })
        return o.toString()
    }

    companion object {
        private fun itemJson(i: HomeItem): JSONObject = JSONObject().apply {
            put("id", i.id)
            when (i) {
                is HomeItem.App -> { put("t", "app"); put("k", i.appKey) }
                is HomeItem.Folder -> { put("t", "folder"); put("n", i.name); put("a", JSONArray(i.apps)) }
                is HomeItem.Widget -> {
                    put("t", "widget"); put("w", i.type.name); put("s", i.size.name)
                    if (i.isAppWidget) { put("aw", i.appWidgetId); put("p", i.provider); put("sx", i.sx); put("sy", i.sy) }
                }
            }
        }

        private fun parseItem(o: JSONObject): HomeItem? = runCatching {
            val id = o.getString("id")
            when (o.getString("t")) {
                "app" -> HomeItem.App(id, o.getString("k"))
                "folder" -> {
                    val a = o.getJSONArray("a")
                    HomeItem.Folder(id, o.optString("n", "Folder"), List(a.length()) { a.getString(it) })
                }
                "widget" -> HomeItem.Widget(
                    id, WidgetType.valueOf(o.getString("w")), WidgetSize.valueOf(o.getString("s")),
                    o.optInt("aw", -1), o.optString("p").ifEmpty { null }, o.optInt("sx", 0), o.optInt("sy", 0),
                )
                else -> null
            }
        }.getOrNull()

        fun fromJson(s: String): HomeLayout? = runCatching {
            val o = JSONObject(s)
            val pa = o.getJSONArray("pages")
            val pages = List(pa.length()) { i ->
                val p = pa.getJSONArray(i)
                List(p.length()) { j -> parseItem(p.getJSONObject(j)) }.filterNotNull()
            }
            val da = o.getJSONArray("dock")
            val po = o.optJSONObject("pos")
            val pos = HashMap<String, Pair<Int, Int>>()
            po?.keys()?.forEach { k -> po.optJSONArray(k)?.let { a -> pos[k] = a.getInt(0) to a.getInt(1) } }
            HomeLayout(pages, List(da.length()) { parseItem(da.getJSONObject(it)) }.filterNotNull(), pos)
        }.getOrNull()
    }
}

data class Placement(val item: HomeItem, val x: Int, val y: Int)

/**
 * Places pinned items ([pos]) at their cells first when they fit, then flows the rest
 * (row-major, first free spot that fits the span) in list order. Items that do not fit are
 * returned as overflow; once one item overflows, all later unpinned items do too.
 */
fun placeItems(
    items: List<HomeItem>, cols: Int, rows: Int, pos: Map<String, Pair<Int, Int>> = emptyMap(),
): Pair<List<Placement>, List<HomeItem>> {
    val occ = Array(rows) { BooleanArray(cols) }
    val placed = ArrayList<Placement>()
    val overflow = ArrayList<HomeItem>()
    fun fits(x: Int, y: Int, w: Int, h: Int): Boolean {
        if (x < 0 || y < 0 || x + w > cols || y + h > rows) return false
        for (yy in y until y + h) for (xx in x until x + w) if (occ[yy][xx]) return false
        return true
    }
    fun take(item: HomeItem, x: Int, y: Int, w: Int, h: Int) {
        for (yy in y until y + h) for (xx in x until x + w) occ[yy][xx] = true
        placed += Placement(item, x, y)
    }
    val pinned = HashSet<String>()
    for (item in items) {
        val p = pos[item.id] ?: continue
        val w = item.spanX.coerceAtMost(cols); val h = item.spanY.coerceAtMost(rows)
        if (fits(p.first, p.second, w, h)) { take(item, p.first, p.second, w, h); pinned += item.id }
    }
    for (item in items) {
        if (item.id in pinned) continue
        val w = item.spanX.coerceAtMost(cols)
        val h = item.spanY.coerceAtMost(rows)
        var spot: Pair<Int, Int>? = null
        loop@ for (y in 0..rows - h) for (x in 0..cols - w) if (fits(x, y, w, h)) { spot = x to y; break@loop }
        if (spot == null || overflow.isNotEmpty()) { overflow += item; continue }
        take(item, spot.first, spot.second, w, h)
    }
    return placed to overflow
}
