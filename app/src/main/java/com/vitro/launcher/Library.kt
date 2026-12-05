package com.vitro.launcher

import android.content.pm.ApplicationInfo

/** An App Library group: a name and its apps, best first. */
data class LibraryCategory(val name: String, val apps: List<AppInfo>, val allLarge: Boolean = false) {
    companion object {
        private val keywordGroups = listOf(
            "Social" to listOf("whatsapp", "facebook", "instagram", "twitter", "snapchat", "telegram", "messenger", "discord", "reddit", "linkedin", "tiktok", "threads", "signal", "wechat", "line", "viber", "skype", "messaging", "mms", "messages", "bsky", "mastodon"),
            "Entertainment" to listOf("youtube", "netflix", "spotify", "primevideo", "hotstar", "disney", "twitch", "music", "video", "player", "podcast", "audible", "jiosaavn", "gaana", "hulu", "plex", "vlc", "mxtech", "tv"),
            "Productivity & Finance" to listOf("docs", "sheets", "slides", "office", "word", "excel", "powerpoint", "notion", "evernote", "keep", "calendar", "gmail", "outlook", "mail", "email", "drive", "dropbox", "onedrive", "todo", "tasks", "zoom", "teams", "slack", "meet", "bank", "pay", "paisa", "wallet", "upi", "paytm", "phonepe", "finance", "invest", "trading", "notes", "pdf", "scanner"),
            "Creativity" to listOf("photo", "gallery", "camera", "snapseed", "lightroom", "picsart", "canva", "capcut", "editor", "draw", "sketch", "paint", "studio", "lens", "film", "grain"),
            "Shopping & Food" to listOf("amazon", "flipkart", "myntra", "ebay", "shop", "store.app", "swiggy", "zomato", "ubereats", "doordash", "instacart", "meesho", "ajio", "blinkit", "zepto", "bigbasket", "food"),
            "Travel" to listOf("maps", "uber", "ola", "lyft", "airbnb", "booking", "makemytrip", "irctc", "transit", "waze", "trip", "rapido", "flight"),
            "Information & Reading" to listOf("news", "kindle", "books", "weather", "wikipedia", "medium", "quora", "inshorts", "magazines", "feed"),
            "Health & Fitness" to listOf("fit", "health", "strava", "workout", "yoga", "calm", "headspace", "sleep", "step"),
            "Utilities" to listOf("settings", "clock", "calculator", "files", "filemanager", "contacts", "dialer", "phone", "recorder", "compass", "flashlight", "vpn", "security", "cleaner", "launcher", "browser", "chrome", "firefox", "brave", "opera", "edge", "vending", "playstore", "assistant", "googlequicksearchbox", "search", "backup", "remote", "authenticator", "keyboard", "torch", "manager", "tools"),
        )

        fun categoryOf(app: AppInfo): String {
            when (app.category) {
                ApplicationInfo.CATEGORY_GAME -> return "Games"
                ApplicationInfo.CATEGORY_SOCIAL -> return "Social"
                ApplicationInfo.CATEGORY_AUDIO, ApplicationInfo.CATEGORY_VIDEO -> return "Entertainment"
                ApplicationInfo.CATEGORY_IMAGE -> return "Creativity"
                ApplicationInfo.CATEGORY_NEWS -> return "Information & Reading"
                ApplicationInfo.CATEGORY_MAPS -> return "Travel"
                ApplicationInfo.CATEGORY_PRODUCTIVITY -> return "Productivity & Finance"
                ApplicationInfo.CATEGORY_ACCESSIBILITY -> return "Utilities"
            }
            val hay = (app.packageName + " " + app.label).lowercase()
            for ((name, words) in keywordGroups) if (words.any { hay.contains(it) }) return name
            return if (app.isSystem) "Utilities" else "Other"
        }

        fun folderNameFor(app: AppInfo): String = when (val c = categoryOf(app)) {
            "Other" -> "Folder"
            "Productivity & Finance" -> "Productivity"
            "Information & Reading" -> "Reading"
            "Shopping & Food" -> "Shopping"
            else -> c
        }

        fun build(apps: List<AppInfo>, suggestions: List<String>): List<LibraryCategory> {
            val byKey = apps.associateBy { it.key }
            val out = ArrayList<LibraryCategory>()
            val sugg = suggestions.mapNotNull { byKey[it] }.take(4)
                .let { s -> if (s.size < 4) s + apps.filter { it !in s }.sortedBy { if (it.isSystem) 1 else 0 }.take(4 - s.size) else s }
            if (sugg.isNotEmpty()) out += LibraryCategory("Suggestions", sugg, allLarge = true)
            val recent = apps.filter { !it.isSystem }.sortedByDescending { it.installTime }.take(8)
            if (recent.isNotEmpty()) out += LibraryCategory("Recently Added", recent)
            // Single-app categories look empty as boxes; fold them into "Other".
            val raw = apps.groupBy { categoryOf(it) }
            val groups = HashMap<String, List<AppInfo>>()
            raw.forEach { (k, v) -> if (v.size < 2 && k != "Other") groups["Other"] = (groups["Other"] ?: emptyList()) + v else groups[k] = (groups[k] ?: emptyList()) + v }
            val usage = suggestions.withIndex().associate { it.value to it.index }
            val order = listOf("Social", "Entertainment", "Productivity & Finance", "Creativity", "Shopping & Food", "Information & Reading", "Travel", "Health & Fitness", "Games", "Utilities", "Other")
            for (name in order) {
                val list = groups[name] ?: continue
                out += LibraryCategory(name, list.sortedWith(compareBy({ usage[it.key] ?: Int.MAX_VALUE }, { it.label.lowercase() })))
            }
            return out
        }
    }
}
