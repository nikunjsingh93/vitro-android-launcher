package com.vitro.launcher

import android.app.Application
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow

class LauncherApp : Application() {
    lateinit var prefs: Prefs
    lateinit var apps: AppRepository
    lateinit var wallpapers: WallpaperStore
    lateinit var state: LauncherState
    lateinit var widgets: WidgetHostManager

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = Prefs(this)
        widgets = WidgetHostManager(this)
        apps = AppRepository(this)
        apps.setIconPack(prefs.iconPack)
        wallpapers = WallpaperStore(this, prefs)
        state = LauncherState(this, prefs, apps)
    }

    companion object {
        lateinit var instance: LauncherApp
            private set
    }
}

/** Notification counts per package, for the red badges on icons. */
object Badges {
    val counts = MutableStateFlow<Map<String, Int>>(emptyMap())

    fun hasAccess(ctx: Context): Boolean {
        val flat = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
        val me = ComponentName(ctx, BadgeService::class.java)
        return flat.split(':').any { ComponentName.unflattenFromString(it) == me }
    }
}

class BadgeService : NotificationListenerService() {
    override fun onListenerConnected() = refresh()
    override fun onNotificationPosted(sbn: StatusBarNotification?) = refresh()
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = refresh()
    override fun onListenerDisconnected() { Badges.counts.value = emptyMap() }

    private fun refresh() {
        val list = runCatching { activeNotifications }.getOrNull() ?: return
        val map = HashMap<String, Int>()
        for (n in list) {
            val notif = n.notification
            if (n.isOngoing || (notif.flags and Notification.FLAG_GROUP_SUMMARY) != 0) continue
            if (notif.flags and Notification.FLAG_FOREGROUND_SERVICE != 0) continue
            val num = if (notif.number > 0) notif.number else 1
            map[n.packageName] = (map[n.packageName] ?: 0) + num
        }
        Badges.counts.value = map
    }
}
