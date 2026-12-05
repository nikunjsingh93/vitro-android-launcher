package com.vitro.launcher

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.UserManager
import android.util.SizeF
import android.view.ViewGroup
import kotlin.math.ceil

/** Hosts real Android (AppWidget) widgets for the home screen. */
class WidgetHostManager(private val ctx: Context) {
    val manager: AppWidgetManager = AppWidgetManager.getInstance(ctx)
    val host = AppWidgetHost(ctx, HOST_ID)
    private val views = HashMap<Int, AppWidgetHostView>()

    /** Every widget provider installed for the user's profiles, grouped by app label. */
    fun providers(): List<AppWidgetProviderInfo> {
        val um = ctx.getSystemService(UserManager::class.java)
        return um.userProfiles.flatMap { runCatching { manager.getInstalledProvidersForProfile(it) }.getOrDefault(emptyList()) }
            .filter { it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 }
    }

    fun info(id: Int): AppWidgetProviderInfo? = runCatching { manager.getAppWidgetInfo(id) }.getOrNull()

    /** One view per widget id, detached from any old parent so it can be shown again. */
    fun viewFor(context: Context, id: Int, info: AppWidgetProviderInfo): AppWidgetHostView {
        val v = views.getOrPut(id) { host.createView(context.applicationContext, id, info) }
        (v.parent as? ViewGroup)?.removeView(v)
        return v
    }

    fun updateSize(v: AppWidgetHostView, wDp: Float, hDp: Float) {
        if (Build.VERSION.SDK_INT >= 31) {
            v.updateAppWidgetSize(Bundle(), listOf(SizeF(wDp, hDp)))
        } else {
            @Suppress("DEPRECATION")
            v.updateAppWidgetSize(null, wDp.toInt(), hDp.toInt(), wDp.toInt(), hDp.toInt())
        }
    }

    fun delete(id: Int) {
        views.remove(id)
        runCatching { host.deleteAppWidgetId(id) }
    }

    fun startListening() = runCatching { host.startListening() }
    fun stopListening() = runCatching { host.stopListening() }

    /** Default cell span for a provider on a grid whose cells are [cellWdp]×[cellHdp]. */
    fun spanFor(info: AppWidgetProviderInfo, cellWdp: Float, cellHdp: Float, cols: Int, rows: Int): Pair<Int, Int> {
        val d = ctx.resources.displayMetrics.density
        var sx = 0; var sy = 0
        if (Build.VERSION.SDK_INT >= 31) { sx = info.targetCellWidth; sy = info.targetCellHeight }
        if (sx <= 0) sx = ceil((info.minWidth / d) / cellWdp).toInt()
        if (sy <= 0) sy = ceil((info.minHeight / d) / cellHdp).toInt()
        return sx.coerceIn(1, cols) to sy.coerceIn(1, rows)
    }

    /**
     * Whether a provider allows a [sx]×[sy] cell size, from its resize mode and min/max resize
     * dimensions. [cellWpx]/[cellHpx] are the home grid's cell size in pixels.
     */
    fun allowsSpan(info: AppWidgetProviderInfo, sx: Int, sy: Int, cellWpx: Float, cellHpx: Float, cur: Pair<Int, Int>): Boolean {
        val h = info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0
        val v = info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL != 0
        if (!h && sx != cur.first) return false
        if (!v && sy != cur.second) return false
        // A little slack: widget minimums are often a few dp over a whole number of cells.
        val minW = ceil(info.minResizeWidth.coerceAtLeast(1) / cellWpx - 0.15f).toInt().coerceAtLeast(1)
        val minH = ceil(info.minResizeHeight.coerceAtLeast(1) / cellHpx - 0.15f).toInt().coerceAtLeast(1)
        if (h && sx < minW) return false
        if (v && sy < minH) return false
        if (Build.VERSION.SDK_INT >= 31) {
            if (h && info.maxResizeWidth > 0 && sx > ceil(info.maxResizeWidth / cellWpx + 0.15f).toInt()) return false
            if (v && info.maxResizeHeight > 0 && sy > ceil(info.maxResizeHeight / cellHpx + 0.15f).toInt()) return false
        }
        return true
    }

    companion object { const val HOST_ID = 0x4856 }
}

/** A widget being added while the bind / configure screens are up. */
class PendingWidget(val id: Int, val info: AppWidgetProviderInfo, val sx: Int, val sy: Int)
