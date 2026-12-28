package com.vitro.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Telephony
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.floor
import kotlin.math.hypot

class GridGeo(val origin: Offset, val cellW: Float, val cellH: Float, val cols: Int, val rows: Int)
class DockGeo(val bounds: Rect, val slots: List<Pair<String, Rect>>)
class FolderGeo(val card: Rect, val origin: Offset, val cellW: Float, val cellH: Float, val cols: Int)

class DragState(
    val item: HomeItem,
    val touchOffset: Offset,
    val size: androidx.compose.ui.geometry.Size,
    val fromFolder: String?,
)

sealed class MenuTarget {
    data class App(val app: AppInfo, val itemId: String?, val inLibrary: Boolean) : MenuTarget()
    data class Folder(val folder: HomeItem.Folder) : MenuTarget()
    data class Widget(val widget: HomeItem.Widget) : MenuTarget()
}

class ContextMenuState(val target: MenuTarget, val anchor: Rect, val shortcuts: List<ShortcutInfo>)

class AlertButton(val text: String, val destructive: Boolean = false, val bold: Boolean = false, val action: () -> Unit = {})
class AlertState(val title: String, val message: String?, val buttons: List<AlertButton>)

class LauncherState(private val ctx: Context, private val prefs: Prefs, val apps: AppRepository) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val layoutFile = File(ctx.filesDir, "layout.json")
    private val knownFile = File(ctx.filesDir, "known_apps.txt")
    private val todayFile = File(ctx.filesDir, "today.json")

    /** Widgets on the Today view, top to bottom. Stored as a one-page HomeLayout in today.json. */
    var today by mutableStateOf<List<HomeItem.Widget>>(emptyList()); private set
    var todayEdit by mutableStateOf(false)
    /** True while the widget gallery was opened from the Today view: picks go there, not to Home. */
    var galleryForToday = false

    var layout by mutableStateOf(HomeLayout(listOf(emptyList()), emptyList())); private set
    var loaded by mutableStateOf(false); private set

    var cols = 4; private set
    var rows = 6; private set
    var dockCapacity = 4; private set

    var editMode by mutableStateOf(false); private set
    var openFolderId by mutableStateOf<String?>(null)
    var folderRenaming by mutableStateOf(false)
    var openCategory by mutableStateOf<LibraryCategory?>(null)
    var spotlight by mutableStateOf(false)
    var contextMenu by mutableStateOf<ContextMenuState?>(null)
    var alert by mutableStateOf<AlertState?>(null)
    var widgetGallery by mutableStateOf(false)

    var drag by mutableStateOf<DragState?>(null); private set

    /** A press that may turn into a drag once the finger moves (set by items, consumed by the root watcher). */
    class Armed(val item: HomeItem, val downPos: Offset, val itemPos: Offset, val size: androidx.compose.ui.geometry.Size, val immediate: Boolean, val time: Long, val fromFolder: String?)
    var armed: Armed? = null
    var dragPos by mutableStateOf(Offset.Zero); private set
    var hoverFolderTarget by mutableStateOf<String?>(null); private set

    /** Home page (index into layout.pages) the pager shows; -1 when on Today view or App Library. */
    var currentHomePage by mutableStateOf(0)
    /** Set to a home page index to ask the pager to scroll there. */
    var pageRequest by mutableStateOf<Int?>(null)
    var goHomeSignal by mutableStateOf(0)
    var resumeSignal by mutableStateOf(0)
    /** Bumped when the launcher goes to the background: search fields clear and drop focus. */
    var searchReset by mutableStateOf(0)

    var gridGeo: GridGeo? = null
    var dockGeo: DockGeo? = null
    var folderGeo: FolderGeo? = null
    var screenWidth = 0f

    var launcher: ((AppInfo, Rect?) -> Unit)? = null
    /** Starts adding a real Android widget (bind permission, then its configure screen). Set by MainActivity. */
    var requestAppWidget: ((android.appwidget.AppWidgetProviderInfo, Int, Int) -> Unit)? = null

    private val gridReady = kotlinx.coroutines.CompletableDeferred<Unit>()
    private var knownKeys: MutableSet<String>? = null
    private var saveJob: Job? = null

    init {
        scope.launch {
            apps.apps.collect { list -> if (list.isNotEmpty()) onAppsChanged(list) }
        }
    }

    val anyOverlay: Boolean
        get() = openFolderId != null || openCategory != null || spotlight || contextMenu != null || alert != null || widgetGallery

    // ------------------------------------------------------------------ loading & syncing

    private suspend fun onAppsChanged(list: List<AppInfo>) {
        val present = list.map { it.key }.toSet()
        gridReady.await()
        if (!loaded) {
            val (stored, known) = withContext(Dispatchers.IO) {
                (if (layoutFile.exists()) HomeLayout.fromJson(layoutFile.readText()) else null) to
                    (if (knownFile.exists()) knownFile.readLines().filter { it.isNotBlank() }.toMutableSet() else null)
            }
            layout = stored ?: defaultLayout(list)
            today = withContext(Dispatchers.IO) {
                if (todayFile.exists()) HomeLayout.fromJson(todayFile.readText())?.pages?.firstOrNull()?.filterIsInstance<HomeItem.Widget>() else null
            } ?: defaultToday()
            knownKeys = known ?: present.toMutableSet()
            // Shortcuts accepted while the Home Screen wasn't loaded yet.
            val lost = apps.pinnedShortcuts().filter { it.key !in layout.allAppKeys() }
            if (lost.isNotEmpty()) layout = layout.copy(pages = layout.pages.dropLast(1) + listOf(layout.pages.lastOrNull().orEmpty() + lost.map { HomeItem.App(HomeItem.newId(), it.key) }))
            loaded = true
        }
        val known = knownKeys!!
        val added = list.filter { it.key !in known && it.key !in layout.allAppKeys() }
        known.retainAll(present); known.addAll(present)

        var l = removeMissing(layout, present)
        if (added.isNotEmpty() && prefs.newAppsToHome) {
            val pages = l.pages.toMutableList()
            pages[pages.lastIndex] = pages.last() + added.map { HomeItem.App(HomeItem.newId(), it.key) }
            l = l.copy(pages = pages)
        }
        layout = normalize(l)
        save()
    }

    private fun removeMissing(l: HomeLayout, present: Set<String>): HomeLayout {
        fun here(key: String) = if (key.startsWith(AppRepository.SHORTCUT)) !apps.shortcutGone(key) else key in present
        fun fix(i: HomeItem): HomeItem? = when (i) {
            is HomeItem.App -> if (here(i.appKey)) i else null
            is HomeItem.Folder -> i.copy(apps = i.apps.filter(::here)).takeIf { it.apps.isNotEmpty() }
            is HomeItem.Widget -> i
        }
        return l.copy(pages = l.pages.map { p -> p.mapNotNull(::fix) }, dock = l.dock.mapNotNull(::fix))
    }

    private fun defaultLayout(list: List<AppInfo>): HomeLayout {
        val tablet = dockCapacity > 4
        val intents = buildList {
            if (!tablet) add(Intent(Intent.ACTION_DIAL))
            Telephony.Sms.getDefaultSmsPackage(ctx)?.let { pkg ->
                ctx.packageManager.getLaunchIntentForPackage(pkg)?.let { if (!tablet) add(it) }
            }
            add(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")))
            add(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_EMAIL))
            add(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
            add(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY))
            add(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC))
            add(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR))
            add(Intent(android.provider.Settings.ACTION_SETTINGS))
        }
        val dockKeys = LinkedHashSet<String>()
        for (i in intents) {
            if (dockKeys.size >= minOf(dockCapacity, if (tablet) 7 else 4)) break
            apps.keyForIntent(i)?.let { dockKeys += it }
        }
        val dock = dockKeys.map { HomeItem.App(HomeItem.newId(), it) }
        val first = mutableListOf<HomeItem>(
            HomeItem.Widget(HomeItem.newId(), WidgetType.CALENDAR, WidgetSize.SMALL),
            HomeItem.Widget(HomeItem.newId(), WidgetType.CLOCK, WidgetSize.SMALL),
        )
        val rest = list.filter { it.key !in dockKeys && it.packageName != ctx.packageName }
        first += rest.map { HomeItem.App(HomeItem.newId(), it.key) }
        return HomeLayout(listOf(first), dock)
    }

    fun resetLayout() {
        layout = normalize(defaultLayout(apps.apps.value))
        save()
    }

    fun setGrid(c: Int, r: Int, dock: Int) {
        if (!gridReady.isCompleted) { cols = c; rows = r; dockCapacity = dock; gridReady.complete(Unit); return }
        if (c == cols && r == rows && dock == dockCapacity) return
        val before = Triple(cols, rows, layout)
        cols = c; rows = r; dockCapacity = dock
        if (!loaded) return
        // Back on the grid the layout was arranged for, with nothing changed meanwhile: restore it exactly.
        gridBackup?.let { (bc, br, bl) ->
            if (bc == c && br == r && layout === reflowed) { layout = bl; gridBackup = null; reflowed = null; return }
        }
        // Positions are kept: pins that fit stay, the rest flow, overflow moves to the next page. Not saved,
        // so a brief size change (a game in landscape, split screen) leaves the stored layout as it was.
        if (gridBackup == null || layout !== reflowed) gridBackup = before
        layout = normalize(layout)
        reflowed = layout
    }

    /** Layout and grid from before a grid size change, restored if the grid comes back untouched. */
    private var gridBackup: Triple<Int, Int, HomeLayout>? = null
    private var reflowed: HomeLayout? = null

    /** Flows overflow forward, keeps the dock within capacity and tidies folders and empty pages. */
    private fun normalize(l: HomeLayout): HomeLayout {
        val dock = l.dock.filter { it !is HomeItem.Widget }.toMutableList()
        val spill = ArrayList<HomeItem>()
        while (dock.size > dockCapacity) spill += dock.removeAt(dock.lastIndex)

        val src = l.pages.map { p -> p.map(::tidyFolder).filterNotNull() }.toMutableList()
        if (src.isEmpty()) src += emptyList<HomeItem>()
        if (spill.isNotEmpty()) src[src.lastIndex] = src.last() + spill

        val out = ArrayList<List<HomeItem>>()
        val pos = HashMap<String, Pair<Int, Int>>()
        var carry: List<HomeItem> = emptyList()
        var i = 0
        while (i < src.size || carry.isNotEmpty()) {
            // Carried items arrive on a new page, so their old pins no longer apply.
            val carried = carry.map { it.id }.toSet()
            val items = carry + (src.getOrNull(i) ?: emptyList())
            val (placed, overflow) = placeItems(items, cols, rows, l.pos - carried)
            val ids = placed.map { it.item.id }.toSet()
            out += items.filter { it.id in ids }
            for (it in items) if (it.id in ids && it.id !in carried) l.pos[it.id]?.let { xy -> pos[it.id] = xy }
            carry = overflow
            i++
        }
        val keepEmpty = editMode || drag != null
        val pages = if (keepEmpty) {
            val p = out.toMutableList()
            if (editMode && p.last().isNotEmpty()) p += emptyList<HomeItem>()
            p
        } else out.filter { it.isNotEmpty() }.ifEmpty { listOf(emptyList()) }
        return HomeLayout(pages, dock.map { tidyFolder(it) }.filterNotNull(), pos)
    }

    private fun tidyFolder(i: HomeItem): HomeItem? {
        if (i !is HomeItem.Folder) return i
        if (i.id == openFolderId || i.id == drag?.fromFolder) return i
        return when (i.apps.size) {
            0 -> null
            1 -> HomeItem.App(i.id, i.apps.first())
            else -> i
        }
    }

    private fun save() {
        saveJob?.cancel()
        val snapshot = layout
        // Mid-drag an item can be briefly off the layout; endDrag saves again.
        if (loaded && drag == null) apps.unpinExcept(snapshot.allAppKeys())
        val known = knownKeys?.toList().orEmpty()
        saveJob = scope.launch {
            delay(300)
            withContext(Dispatchers.IO) {
                layoutFile.writeText(snapshot.toJson())
                knownFile.writeText(known.joinToString("\n"))
            }
        }
    }

    // ------------------------------------------------------------------ helpers

    fun folder(id: String?): HomeItem.Folder? {
        if (id == null) return null
        return (layout.pages.flatten() + layout.dock).firstOrNull { it.id == id } as? HomeItem.Folder
    }

    private sealed class Loc {
        data class Page(val page: Int, val index: Int) : Loc()
        data class Dock(val index: Int) : Loc()
    }

    private fun locate(id: String): Loc? {
        layout.pages.forEachIndexed { p, items -> items.indexOfFirst { it.id == id }.takeIf { it >= 0 }?.let { return Loc.Page(p, it) } }
        layout.dock.indexOfFirst { it.id == id }.takeIf { it >= 0 }?.let { return Loc.Dock(it) }
        return null
    }

    private fun removeItem(l: HomeLayout, id: String) =
        l.copy(pages = l.pages.map { p -> p.filter { it.id != id } }, dock = l.dock.filter { it.id != id })

    private fun replaceItem(l: HomeLayout, id: String, with: HomeItem) =
        l.copy(
            pages = l.pages.map { p -> p.map { if (it.id == id) with else it } },
            dock = l.dock.map { if (it.id == id) with else it },
            pos = l.pos[id]?.let { l.pos - id + (with.id to it) } ?: l.pos,
        )

    // ------------------------------------------------------------------ user actions

    fun launch(app: AppInfo, bounds: Rect?) {
        if (!app.isShortcut) prefs.recordLaunch(app.key)
        launcher?.invoke(app, bounds)
    }

    fun enterEditMode() {
        contextMenu = null
        if (editMode) return
        editMode = true
        layout = normalize(pinAllIfFree(layout))
    }

    /** With [Prefs.freePlacement], pins every Home item to its current cell so nothing reflows. */
    private fun pinAllIfFree(l: HomeLayout): HomeLayout {
        if (!prefs.freePlacement) return l
        val pos = l.pos.toMutableMap()
        for (page in l.pages) for (p in placeItems(page, cols, rows, l.pos).first) pos[p.item.id] = p.x to p.y
        return l.copy(pos = pos)
    }

    fun exitEditMode() {
        if (!editMode) return
        editMode = false
        folderRenaming = false
        layout = normalize(layout)
        save()
    }

    fun closeOverlays() {
        contextMenu = null
        alert = null
        widgetGallery = false
        spotlight = false
        openCategory = null
        closeFolder()
    }

    fun closeFolder() {
        if (openFolderId == null) return
        openFolderId = null
        folderRenaming = false
        layout = normalize(layout)
        save()
    }

    fun onHomePressed(alreadyOnHome: Boolean) {
        val hadOverlay = anyOverlay
        closeOverlays()
        if (editMode) { exitEditMode(); return }
        if (alreadyOnHome && !hadOverlay) goHomeSignal++
    }

    fun renameFolder(id: String, name: String) {
        val f = folder(id) ?: return
        layout = replaceItem(layout, id, f.copy(name = name))
        save()
    }

    fun removeFromHome(itemId: String) {
        val item = (layout.pages.flatten() + layout.dock).firstOrNull { it.id == itemId }
        if (item is HomeItem.Widget && item.isAppWidget) LauncherApp.instance.widgets.delete(item.appWidgetId)
        layout = normalize(removeItem(pinAllIfFree(layout), itemId))
        save()
    }

    fun removeFromFolder(folderId: String, key: String) {
        val f = folder(folderId) ?: return
        layout = replaceItem(layout, folderId, f.copy(apps = f.apps - key))
        save()
        if (f.apps.size <= 1 && openFolderId == folderId) closeFolder()
    }

    /** Puts a just accepted shortcut on Home. Before the layout is loaded, loading picks it up. */
    fun addPinned(app: AppInfo) {
        if (!loaded) return
        if (!isOnHome(app.key)) addToHome(app)
        // Home opens on the page where it landed.
        layout.pages.indexOfFirst { p -> p.any { (it as? HomeItem.App)?.appKey == app.key } }.takeIf { it >= 0 }?.let { pageRequest = it }
    }

    fun addToHome(app: AppInfo) {
        val pages = layout.pages.toMutableList()
        val target = pages.indexOfLast { it.isNotEmpty() }.coerceAtLeast(0)
        pages[target] = pages[target] + HomeItem.App(HomeItem.newId(), app.key)
        layout = normalize(layout.copy(pages = pages))
        save()
    }

    fun addWidget(type: WidgetType, size: WidgetSize) {
        if (galleryForToday) {
            storeToday(listOf(HomeItem.Widget(HomeItem.newId(), type, size)) + today)
            widgetGallery = false
            return
        }
        val page = currentHomePage.coerceIn(0, layout.pages.lastIndex)
        val pages = layout.pages.toMutableList()
        pages[page] = listOf(HomeItem.Widget(HomeItem.newId(), type, size)) + pages[page]
        layout = normalize(layout.copy(pages = pages))
        widgetGallery = false
        save()
    }

    fun addAppWidget(appWidgetId: Int, provider: String, sx: Int, sy: Int) {
        val page = currentHomePage.coerceIn(0, layout.pages.lastIndex)
        val pages = layout.pages.toMutableList()
        val item = HomeItem.Widget(HomeItem.newId(), WidgetType.CALENDAR, WidgetSize.SMALL, appWidgetId, provider, sx, sy)
        if (galleryForToday) {
            storeToday(listOf(item) + today)
            widgetGallery = false
            return
        }
        pages[page] = listOf(item) + pages[page]
        layout = normalize(layout.copy(pages = pages))
        widgetGallery = false
        save()
    }

    /** True when a built-in widget of [type] is on a Home page or in the Today view. */
    fun hasWidget(type: WidgetType) =
        (layout.pages.flatten() + today).any { it is HomeItem.Widget && !it.isAppWidget && it.type == type }

    // ------------------------------------------------------------------ Today view

    private fun defaultToday() = listOf(
        WidgetType.DIGITAL to WidgetSize.MEDIUM,
        WidgetType.CALENDAR to WidgetSize.MEDIUM,
        WidgetType.SUGGESTIONS to WidgetSize.MEDIUM,
        WidgetType.BATTERY to WidgetSize.MEDIUM,
        WidgetType.WORLD_CLOCK to WidgetSize.MEDIUM,
    ).map { (t, sz) -> HomeItem.Widget(HomeItem.newId(), t, sz) }

    private fun storeToday(list: List<HomeItem.Widget>) {
        today = list
        val json = HomeLayout(listOf(list), emptyList()).toJson()
        scope.launch(Dispatchers.IO) { todayFile.writeText(json) }
    }

    fun removeFromToday(id: String) {
        today.firstOrNull { it.id == id }?.let { if (it.isAppWidget) LauncherApp.instance.widgets.delete(it.appWidgetId) }
        storeToday(today.filter { it.id != id })
    }

    fun moveToday(id: String, dir: Int) {
        val i = today.indexOfFirst { it.id == id }
        val j = i + dir
        if (i < 0 || j !in today.indices) return
        val l = today.toMutableList(); l.add(j, l.removeAt(i))
        storeToday(l)
    }

    // ------------------------------------------------------------------ widget sizes

    class SizeOption(val label: String, val sx: Int, val sy: Int)

    /** Sizes a widget can take, in menu order. Fewer than two means it cannot be resized. */
    fun sizeOptions(w: HomeItem.Widget): List<SizeOption> {
        if (!w.isAppWidget) return w.type.sizes.map { SizeOption(sizeName(it.spanX, it.spanY), it.spanX, it.spanY) }
        val mgr = LauncherApp.instance.widgets
        val info = mgr.info(w.appWidgetId) ?: return emptyList()
        val g = gridGeo
        val cw = g?.cellW ?: (80f * density); val ch = g?.cellH ?: (90f * density)
        val cur = w.spanX to w.spanY
        val cands = listOf(1 to 1, 2 to 1, 2 to 2, 4 to 1, 4 to 2, 4 to 3, 4 to 4, cur).distinct()
            .filter { (x, y) -> x <= cols && y <= rows }
        return cands.filter { (x, y) -> (x to y) == cur || mgr.allowsSpan(info, x, y, cw, ch, cur) }
            .sortedWith(compareBy({ it.first * it.second }, { it.first }))
            .map { (x, y) -> SizeOption(sizeName(x, y), x, y) }
    }

    private fun sizeName(x: Int, y: Int): String = when (x to y) {
        1 to 1 -> "Mini"
        2 to 1 -> "Small Wide"
        2 to 2 -> "Small"
        4 to 1 -> "Wide"
        4 to 2 -> "Medium"
        4 to 3 -> "Tall"
        4 to 4 -> "Large"
        else -> "$x × $y"
    } + " ($x×$y)"

    private fun resized(w: HomeItem.Widget, sx: Int, sy: Int): HomeItem.Widget =
        if (w.isAppWidget) w.copy(sx = sx, sy = sy)
        else w.copy(size = WidgetSize.entries.firstOrNull { it.spanX == sx && it.spanY == sy } ?: w.size)

    /** Resizes a widget on the Home Screen or the Today view. */
    fun resizeWidget(id: String, sx: Int, sy: Int) {
        today.firstOrNull { it.id == id }?.let { w ->
            storeToday(today.map { if (it.id == id) resized(w, sx, sy) else it })
            return
        }
        val w = layout.pages.flatten().firstOrNull { it.id == id } as? HomeItem.Widget ?: return
        layout = normalize(replaceItem(layout, id, resized(w, sx, sy)))
        save()
    }

    fun isOnHome(key: String) = key in layout.allAppKeys()

    /** Takes every Home/dock/folder copy of the app off the Home Screen (it stays in the App Library). */
    fun removeAppFromHome(key: String) {
        val l = pinAllIfFree(layout)
        fun keep(i: HomeItem): HomeItem? = when (i) {
            is HomeItem.App -> i.takeIf { it.appKey != key }
            is HomeItem.Folder -> i.copy(apps = i.apps - key)
            else -> i
        }
        layout = normalize(l.copy(pages = l.pages.map { p -> p.mapNotNull(::keep) }, dock = l.dock.mapNotNull(::keep)))
        save()
    }

    // ------------------------------------------------------------------ drag & drop

    fun startDrag(item: HomeItem, touchOffset: Offset, size: androidx.compose.ui.geometry.Size, pos: Offset, fromFolder: String? = null) {
        contextMenu = null
        if (!editMode) { editMode = true }
        layout = pinAllIfFree(layout)
        drag = DragState(item, touchOffset, size, fromFolder)
        dragPos = pos
        hoverFolderTarget = null
        pendingTarget = null
        layout = normalize(layout)
    }

    fun onDragMove(pos: Offset) { if (drag != null) dragPos = pos }

    private sealed class Target {
        data class PageIndex(val page: Int, val index: Int) : Target()
        /** Pin the dragged item at an empty cell; [swapWith] is an occupant that trades cells with it. */
        data class Cell(val page: Int, val x: Int, val y: Int, val swapWith: String? = null) : Target()
        data class DockIndex(val index: Int) : Target()
        data class FolderHover(val id: String) : Target()
        data class FolderIndex(val index: Int) : Target()
        object LeaveFolder : Target()
        data class Edge(val dir: Int) : Target()
    }

    private var pendingTarget: Target? = null
    private var pendingSince = 0L

    private fun dragCenter(d: DragState) = dragPos - d.touchOffset + Offset(d.size.width / 2, d.size.height / 2)

    private fun computeTarget(d: DragState): Target? {
        val c = dragCenter(d)
        val isApp = d.item is HomeItem.App
        if (d.fromFolder != null) {
            val fg = folderGeo ?: return null
            if (!fg.card.contains(dragPos)) return Target.LeaveFolder
            val f = folder(d.fromFolder) ?: return null
            val col = floor((c.x - fg.origin.x) / fg.cellW).toInt().coerceIn(0, fg.cols - 1)
            val row = floor((c.y - fg.origin.y) / fg.cellH).toInt().coerceAtLeast(0)
            return Target.FolderIndex((row * fg.cols + col).coerceIn(0, f.apps.lastIndex))
        }
        val dg = dockGeo
        if (dg != null && d.item !is HomeItem.Widget && c.y > dg.bounds.top - 10 && c.y < dg.bounds.bottom + 40 &&
            c.x > dg.bounds.left - 60 && c.x < dg.bounds.right + 60
        ) {
            val others = dg.slots.filter { it.first != d.item.id }
            if (isApp) {
                others.firstOrNull { (id, r) ->
                    val target = layout.dock.firstOrNull { it.id == id }
                    target !is HomeItem.Widget && hypot(c.x - r.center.x, c.y - r.center.y) < r.width * 0.36f
                }?.let { return Target.FolderHover(it.first) }
            }
            val inDock = layout.dock.any { it.id == d.item.id }
            if (!inDock && layout.dock.size >= dockCapacity) return null
            return Target.DockIndex(others.count { it.second.center.x < c.x })
        }
        if (screenWidth > 0 && (dragPos.x < 28f * density || dragPos.x > screenWidth - 28f * density)) {
            return Target.Edge(if (dragPos.x < screenWidth / 2) -1 else 1)
        }
        val g = gridGeo ?: return null
        val page = currentHomePage
        if (page !in layout.pages.indices) return null
        val col = floor((c.x - g.origin.x) / g.cellW).toInt()
        val row = floor((c.y - g.origin.y) / g.cellH).toInt()
        if (col !in 0 until g.cols || row !in 0 until g.rows) return null
        val items = layout.pages[page]
        val (placed, _) = placeItems(items, cols, rows, layout.pos)
        fun covers(p: Placement, x: Int, y: Int) = x in p.x until p.x + p.item.spanX && y in p.y until p.y + p.item.spanY
        val hit = placed.firstOrNull { covers(it, col, row) }
        if (hit == null) {
            // Empty cell: pin there. A widget's top-left is clamped so its whole span fits and is free.
            val w = d.item.spanX.coerceAtMost(cols); val h = d.item.spanY.coerceAtMost(rows)
            val x = (col - (w - 1) / 2).coerceIn(0, cols - w)
            val y = (row - (h - 1) / 2).coerceIn(0, rows - h)
            for (yy in y until y + h) for (xx in x until x + w)
                if (placed.any { it.item.id != d.item.id && covers(it, xx, yy) }) return null
            return Target.Cell(page, x, y)
        }
        if (hit.item.id == d.item.id) return null
        if (isApp && hit.item !is HomeItem.Widget) {
            val cx = g.origin.x + (hit.x + 0.5f) * g.cellW
            val cy = g.origin.y + (hit.y + 0.5f) * g.cellH
            if (hypot(c.x - cx, c.y - cy) < minOf(g.cellW, g.cellH) * 0.34f) return Target.FolderHover(hit.item.id)
        }
        // Two single-cell items trade places; anything involving a widget reorders the flow instead.
        if (d.item !is HomeItem.Widget && hit.item !is HomeItem.Widget) return Target.Cell(page, hit.x, hit.y, hit.item.id)
        // Free placement never reflows the page; drop on an empty spot instead.
        if (prefs.freePlacement) return null
        return Target.PageIndex(page, items.indexOfFirst { it.id == hit.item.id })
    }

    private val density get() = ctx.resources.displayMetrics.density

    /** Called every ~40ms while dragging; applies a target once the finger has rested on it briefly. */
    fun dragTick() {
        val d = drag ?: return
        val now = SystemClock.uptimeMillis()
        val t = computeTarget(d)
        if (t != pendingTarget) {
            pendingTarget = t; pendingSince = now
            if (t !is Target.FolderHover) hoverFolderTarget = null
            return
        }
        val dwell = now - pendingSince
        when (t) {
            null -> {}
            is Target.FolderHover -> if (dwell > 280) hoverFolderTarget = t.id
            is Target.Edge -> if (dwell > 650) {
                val next = currentHomePage + t.dir
                if (next in layout.pages.indices) pageRequest = next
                pendingSince = now
            }
            is Target.LeaveFolder -> if (dwell > 200) leaveFolder(d)
            is Target.PageIndex -> if (dwell > 260) moveTo(d.item, t)
            // Free placement: nothing moves while the finger passes over the grid; the cell under
            // the finger is applied on release (endDrag), so crossing icons never swaps them.
            is Target.Cell -> if (!prefs.freePlacement && dwell > (if (t.swapWith == null) 120 else 260)) moveTo(d.item, t)
            is Target.DockIndex -> if (dwell > 200) moveTo(d.item, t)
            is Target.FolderIndex -> if (dwell > 110) {
                val f = folder(d.fromFolder) ?: return
                val key = (d.item as HomeItem.App).appKey
                val cur = f.apps.indexOf(key)
                if (cur != t.index) {
                    val list = f.apps.toMutableList(); list.removeAt(cur); list.add(t.index.coerceIn(0, list.size), key)
                    layout = replaceItem(layout, f.id, f.copy(apps = list))
                }
            }
        }
    }

    private fun leaveFolder(d: DragState) {
        val f = folder(d.fromFolder) ?: return
        val key = (d.item as HomeItem.App).appKey
        layout = replaceItem(layout, f.id, f.copy(apps = f.apps - key))
        drag = DragState(d.item, d.touchOffset, d.size, null)
        openFolderId = null
        val page = currentHomePage.coerceIn(0, layout.pages.lastIndex)
        val pages = layout.pages.toMutableList()
        pages[page] = pages[page] + d.item
        layout = normalize(layout.copy(pages = pages))
        pendingTarget = null
    }

    private fun moveTo(item: HomeItem, t: Target) {
        val loc = locate(item.id)
        when (t) {
            is Target.PageIndex -> {
                if (loc == Loc.Page(t.page, t.index)) return
                if (loc is Loc.Page && loc.page == t.page && t.index >= layout.pages[t.page].size && loc.index == layout.pages[t.page].lastIndex) return
                val l = removeItem(layout, item.id)
                val pages = l.pages.toMutableList()
                val p = pages[t.page].toMutableList()
                p.add(t.index.coerceIn(0, p.size), item)
                pages[t.page] = p
                layout = normalize(l.copy(pages = pages, pos = l.pos - item.id))
            }
            is Target.Cell -> {
                val (placedNow, _) = (loc as? Loc.Page)?.let { placeItems(layout.pages[it.page], cols, rows, layout.pos) } ?: (emptyList<Placement>() to emptyList())
                val from = placedNow.firstOrNull { it.item.id == item.id }
                val l = removeItem(layout, item.id)
                val pages = l.pages.toMutableList()
                pages[t.page] = pages[t.page] + item
                val pos = l.pos.toMutableMap()
                pos[item.id] = t.x to t.y
                var dock = l.dock
                t.swapWith?.let { other ->
                    when {
                        loc is Loc.Page && from != null -> {
                            pos[other] = from.x to from.y
                            // From another page: the two trade places across pages, so a full page
                            // doesn't push its icon onto a later page.
                            if (loc.page != t.page) {
                                val o = pages[t.page].firstOrNull { it.id == other }
                                if (o != null) { pages[t.page] = pages[t.page] - o; pages[loc.page] = pages[loc.page] + o }
                            }
                        }
                        // From the dock: the other icon takes its dock slot.
                        loc is Loc.Dock && item !is HomeItem.Widget -> {
                            val o = pages[t.page].firstOrNull { it.id == other }
                            if (o != null && o !is HomeItem.Widget) {
                                pages[t.page] = pages[t.page] - o
                                dock = dock.toMutableList().also { it.add(loc.index.coerceIn(0, it.size), o) }
                                pos.remove(other)
                            } else pos.remove(other)
                        }
                        else -> pos.remove(other)
                    }
                }
                layout = normalize(l.copy(pages = pages, dock = dock, pos = pos))
            }
            is Target.DockIndex -> {
                if (loc == Loc.Dock(t.index)) return
                val l = removeItem(layout, item.id)
                val dock = l.dock.toMutableList()
                dock.add(t.index.coerceIn(0, dock.size), item)
                layout = normalize(l.copy(dock = dock, pos = l.pos - item.id))
            }
            else -> {}
        }
    }

    fun endDrag() {
        val d = drag ?: return
        if (prefs.freePlacement && hoverFolderTarget == null) when (val t = computeTarget(d)) {
            is Target.Cell -> moveTo(d.item, t)
            // Released on an icon without resting (no folder yet): the two trade places.
            is Target.FolderHover -> {
                val page = currentHomePage
                if (d.item !is HomeItem.Widget && page in layout.pages.indices)
                    placeItems(layout.pages[page], cols, rows, layout.pos).first.firstOrNull { it.item.id == t.id }
                        ?.let { moveTo(d.item, Target.Cell(page, it.x, it.y, t.id)) }
            }
            else -> {}
        }
        val target = hoverFolderTarget
        if (target != null && d.item is HomeItem.App && d.fromFolder == null) {
            val withoutDragged = removeItem(layout, d.item.id)
            val tItem = (withoutDragged.pages.flatten() + withoutDragged.dock).firstOrNull { it.id == target }
            when (tItem) {
                is HomeItem.App -> {
                    val name = apps.byKey[tItem.appKey]?.let { LibraryCategory.folderNameFor(it) } ?: "Folder"
                    layout = replaceItem(withoutDragged, target, HomeItem.Folder(HomeItem.newId(), name, listOf(tItem.appKey, d.item.appKey)))
                }
                is HomeItem.Folder -> layout = replaceItem(withoutDragged, target, tItem.copy(apps = tItem.apps + d.item.appKey))
                else -> {}
            }
        }
        drag = null
        hoverFolderTarget = null
        pendingTarget = null
        layout = normalize(layout)
        save()
    }
}
