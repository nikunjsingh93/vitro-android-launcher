package com.vitro.launcher

import android.annotation.SuppressLint
import android.content.Context

object Gestures {
    private var lastExpand = 0L

    /**
     * Pulls down the notification shade. There is no public API for this; launchers use the
     * hidden StatusBarManager.expandNotificationsPanel(), which needs EXPAND_STATUS_BAR
     * (a normal permission, declared in the manifest).
     */
    @SuppressLint("WrongConstant")
    fun expandNotifications(ctx: Context) {
        // One gesture must never expand twice; repeated calls restart the shade animation.
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastExpand < 800) return
        lastExpand = now
        runCatching {
            val sb = ctx.getSystemService("statusbar") ?: return
            sb.javaClass.getMethod("expandNotificationsPanel").invoke(sb)
        }
    }
}
