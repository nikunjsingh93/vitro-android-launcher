package com.vitro.launcher

import android.annotation.SuppressLint
import android.content.Context

object Gestures {
    /**
     * Pulls down the notification shade. There is no public API for this; launchers use the
     * hidden StatusBarManager.expandNotificationsPanel(), which needs EXPAND_STATUS_BAR
     * (a normal permission, declared in the manifest).
     */
    @SuppressLint("WrongConstant")
    fun expandNotifications(ctx: Context) {
        runCatching {
            val sb = ctx.getSystemService("statusbar") ?: return
            sb.javaClass.getMethod("expandNotificationsPanel").invoke(sb)
        }
    }
}
