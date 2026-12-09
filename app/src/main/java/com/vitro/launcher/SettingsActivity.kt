package com.vitro.launcher

import android.app.role.RoleManager
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import com.vitro.launcher.ui.tintColorOf
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.core.view.WindowCompat
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.vitro.launcher.ui.IOS
import com.vitro.launcher.ui.diagonalInches
import com.vitro.launcher.ui.formFactorOf

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        setContent { SettingsScreen() }
    }

    fun isDefaultHome(): Boolean {
        val rm = getSystemService(RoleManager::class.java)
        return rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && rm.isRoleHeld(RoleManager.ROLE_HOME)
    }

    fun requestDefaultHome() {
        val rm = getSystemService(RoleManager::class.java)
        try {
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) {
                @Suppress("DEPRECATION")
                startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), 7)
                return
            }
        } catch (_: Exception) {}
        runCatching { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
    }

    @Composable
    private fun SettingsScreen() {
        val app = application as LauncherApp
        val prefs = app.prefs
        var isDefault by remember { mutableStateOf(isDefaultHome()) }
        var hasBadgeAccess by remember { mutableStateOf(Badges.hasAccess(this)) }
        LifecycleResumeEffect(Unit) {
            isDefault = isDefaultHome()
            hasBadgeAccess = Badges.hasAccess(this@SettingsActivity)
            onPauseOrDispose { }
        }
        var applySystem by remember { mutableStateOf(true) }
        var confirmReset by remember { mutableStateOf(false) }
        var manageApps by remember { mutableStateOf(false) }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) app.wallpapers.chooseCustom(uri, applySystem)
        }
        val insets = WindowInsets.safeDrawing.asPaddingValues()
        val sysDark = isSystemInDarkTheme()
        Pal.dark = when (prefs.appearance) { 1 -> false; 2 -> true; else -> sysDark }
        LaunchedEffect(Pal.dark) {
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !Pal.dark
                isAppearanceLightNavigationBars = !Pal.dark
            }
        }

        if (manageApps) {
            androidx.activity.compose.BackHandler { manageApps = false }
            ManageAppsScreen(insets) { manageApps = false }
            return
        }
        Box(Modifier.fillMaxSize().background(Pal.bg), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(top = insets.calculateTopPadding() + 12.dp, bottom = insets.calculateBottomPadding() + 32.dp, start = 16.dp, end = 16.dp),
            ) {
                Text("Settings", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Pal.text, modifier = Modifier.padding(start = 4.dp, bottom = 12.dp))

                Section {
                    if (isDefault) Cell("Vitro is your Home app", trailing = { Text("✓", color = Pal.blue, fontSize = 18.sp) })
                    else Cell("Set as Default Home App", color = Pal.blue, onClick = { requestDefaultHome() })
                }
                Footer("Make Vitro the screen you see when you press Home.")

                Header("Appearance")
                Section {
                    SegmentedCell("Mode", listOf("Automatic", "Light", "Dark"), prefs.appearance) { prefs.appearance = it }
                    Divider()
                    ToggleCell("Dark Appearance Dims Wallpaper", prefs.dimWallpaper) { prefs.dimWallpaper = it }
                }
                Footer("Automatic follows the system dark mode.")

                Header("Motion")
                Section {
                    SegmentedCell("Animations", listOf("System", "On", "Off"), prefs.animations) { prefs.animations = it }
                }
                val sysAnim = remember { Motion.systemScale(this@SettingsActivity) }
                Footer("System follows Android's animation setting (currently ${if (sysAnim > 0f) "on" else "off"}). Off also removes the zoom when returning home and when opening apps.")

                Header("Gestures")
                Section {
                    SegmentedCell("Swipe Down", listOf("Search", "Notifications", "None"), prefs.swipeDown) { prefs.swipeDown = it }
                    SegmentedCell("Swipe Up", listOf("None", "Search", "Notifications"), prefs.swipeUp) { prefs.swipeUp = it }
                }
                Footer("What a vertical swipe on an empty part of the Home Screen does.")

                Header("Glass & Icons")
                Section {
                    SegmentedCell("Material", listOf("Liquid Glass", "Frosted"), prefs.glassStyle) { prefs.glassStyle = it }
                    Divider()
                    SegmentedCell("Icon Style", listOf("Auto", "Light", "Dark", "Clear", "Tinted"), prefs.iconStyle) { prefs.iconStyle = it }
                    if (prefs.iconStyle == 4) TintPicker(prefs)
                    Divider()
                    val presets = listOf(85, 100, 115)
                    SegmentedCell("Icon Size", listOf("Small", "Default", "Large"), presets.indexOf(prefs.iconScale)) { prefs.iconScale = presets[it] }
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
                        Row { Text("Custom", fontSize = 15.sp, color = Pal.secondary, modifier = Modifier.weight(1f)); Text("${prefs.iconScale}%", color = Pal.secondary, fontSize = 15.sp) }
                        Slider(
                            value = prefs.iconScale.toFloat(), onValueChange = { prefs.iconScale = (it / 5f).roundToInt() * 5 }, valueRange = 70f..130f,
                            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Pal.blue, inactiveTrackColor = Pal.fill),
                        )
                    }
                    Divider()
                    IconPackCell(prefs)
                    Divider()
                    ToggleCell("Dark Dock & Folders", prefs.darkGlass) { prefs.darkGlass = it }
                    Divider()
                    SegmentedCell("Android Widgets", listOf("Own Look", "Match Icons"), prefs.appWidgetStyle) { prefs.appWidgetStyle = it }
                }
                Footer("Liquid Glass bends and reflects the wallpaper like iOS 26 (needs Android 13 or later; older versions use Frosted). Auto icons turn dark with dark appearance; Clear and Tinted icons sit on glass. Tinted uses the wallpaper's colour or one you pick. An icon pack replaces app icons with the pack's own (shown as they are, in every icon style); install packs from Play, then pick one here. Built-in widgets always follow the icon style; Android widgets from other apps keep their own look unless you choose Match Icons (Clear and Tinted only).")

                Header("Wallpaper")
                Section {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        WallpaperStore.PRESETS.forEachIndexed { i, p ->
                            val thumb = remember(i) { WallpaperStore.renderPreset(p, 90, 180).asImageBitmap() }
                            val selected = prefs.wallpaper == "preset:$i"
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Image(
                                    thumb, p.name, contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(70.dp, 140.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .border(if (selected) 3.dp else 0.dp, if (selected) Pal.blue else Color.Transparent, RoundedCornerShape(12.dp))
                                        .clickable { app.wallpapers.choosePreset(i, applySystem) },
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(p.name, fontSize = 12.sp, color = if (selected) Pal.blue else Pal.secondary)
                            }
                        }
                    }
                    Divider()
                    Cell("Choose Photo…", color = Pal.blue, onClick = {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }, trailing = { if (prefs.wallpaper == "custom") Text("✓", color = Pal.blue) })
                    Divider()
                    Cell("Use System Wallpaper", color = Pal.blue, onClick = { app.wallpapers.useSystem() },
                        trailing = { if (prefs.wallpaper == "system") Text("✓", color = Pal.blue) })
                    Divider()
                    ToggleCell("Also Set as System & Lock Screen", applySystem) { applySystem = it }
                }
                Footer("System wallpaper mode shows your current wallpaper; frosted glass works best with Vitro's own wallpapers or a chosen photo.")

                Header("Home Screen")
                Section {
                    val modes = listOf("Auto", "Phone", "8″ Tablet", "11″ Tablet")
                    Cell("Device Layout", onClick = { prefs.layoutMode = (prefs.layoutMode + 1) % modes.size }) {
                        Text(modes[prefs.layoutMode], color = Pal.secondary, fontSize = 17.sp)
                        Text("  ›", color = Color(0xFFC4C4C7), fontSize = 20.sp)
                    }
                    Divider()
                    StepperCell("Columns", prefs.cols, listOf(0, 3, 4, 5, 6, 7)) { prefs.cols = it }
                    Divider()
                    StepperCell("Rows", prefs.rows, listOf(0, 4, 5, 6, 7, 8)) { prefs.rows = it }
                    Divider()
                    ToggleCell("Free Placement", prefs.freePlacement) { prefs.freePlacement = it }
                    Divider()
                    ToggleCell("Show App Names", prefs.showLabels) { prefs.showLabels = it }
                    Divider()
                    ToggleCell("Show Search Button", prefs.searchPill) { prefs.searchPill = it }
                    Divider()
                    ToggleCell("Add New Apps to Home Screen", prefs.newAppsToHome) { prefs.newAppsToHome = it }
                }
                Footer("Rows and columns are for portrait; tablets swap them in landscape. Auto picks the best fit for this screen. With Free Placement, moving or removing an icon leaves the others exactly where they are, with gaps allowed.")

                Header("Apps")
                Section {
                    Cell("Manage Apps", onClick = { manageApps = true }) { Text("›", color = Color(0xFFC4C4C7), fontSize = 20.sp) }
                }
                Footer("Hide apps, put them back on the Home Screen, or uninstall them. Hidden apps don't show on the Home Screen, in the App Library or in Search.")

                Header("Pages")
                Section {
                    ToggleCell("Today View", prefs.todayView) { prefs.todayView = it }
                    Divider()
                    ToggleCell("App Library", prefs.appLibrary) { prefs.appLibrary = it }
                    Divider()
                    if (prefs.appLibrary) {
                        ToggleCell("Show App Library as List", prefs.libraryList) { prefs.libraryList = it }
                        Divider()
                    }
                    ToggleCell("Show Recent Apps in Dock", prefs.dockRecents) { prefs.dockRecents = it }
                }

                Header("Notifications")
                Section {
                    ToggleCell("Badges", prefs.badges) { prefs.badges = it }
                    if (!hasBadgeAccess) {
                        Divider()
                        Cell("Allow Notification Access", color = Pal.blue, onClick = {
                            runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                        })
                    }
                }
                Footer("Badges show the number of unread notifications on app icons.")

                Spacer(Modifier.height(24.dp))
                Section {
                    if (!confirmReset) Cell("Reset Home Screen Layout", color = IOS.Red, onClick = { confirmReset = true })
                    else Cell("Tap again to reset — this can't be undone", color = IOS.Red, onClick = { app.state.resetLayout(); confirmReset = false })
                }

                Header("About")
                Section {
                    Cell("Version", trailing = { Text(BuildConfigVersion, color = Pal.secondary, fontSize = 17.sp) })
                    Divider()
                    val ff = remember { formFactorOf(this@SettingsActivity) }  // detected, ignoring override
                    val inches = remember { diagonalInches(this@SettingsActivity) }
                    Cell("Device Layout", trailing = {
                        Text("${ff.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }} · ${"%.1f".format(inches)}″", color = Pal.secondary, fontSize = 17.sp)
                    })
                }
            }
        }
    }
}

private const val BuildConfigVersion = "1.7.3"

/** iOS grouped-list colours, light or dark. */
private object Pal {
    var dark by mutableStateOf(false)
    val bg get() = if (dark) Color.Black else IOS.GroupedBg
    val cell get() = if (dark) Color(0xFF1C1C1E) else Color.White
    val text get() = if (dark) Color.White else Color.Black
    val secondary get() = if (dark) Color(0xFF8D8D93) else Color(0xFF6D6D72)
    val sep get() = if (dark) Color(0x5C545458) else Color(0x4D3C3C43)
    val fill get() = if (dark) Color(0xFF2C2C2E) else Color(0xFFEEEEF0)
    val blue get() = if (dark) IOS.Blue else IOS.BlueLight
}

/**
 * Tint colour for Tinted icons and widgets: "Wallpaper" (automatic accent), preset swatches,
 * a hue spectrum and a tone strip (white .. pure colour .. dark). Drag or tap either strip.
 */
@Composable
private fun TintPicker(prefs: Prefs) {
    val auto = prefs.tintHue < 0
    val hue = if (auto) 210 else prefs.tintHue
    val current = tintColorOf(hue, prefs.tintTone)
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Tint Color", fontSize = 15.sp, color = Pal.secondary, modifier = Modifier.weight(1f))
            Box(Modifier.size(22.dp).clip(CircleShape).background(if (auto) Pal.fill else current).border(1.dp, Pal.sep, CircleShape))
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.height(30.dp).clip(CircleShape).background(if (auto) Pal.blue else Pal.fill)
                    .clickable { prefs.tintHue = -1 }.padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Wallpaper", fontSize = 14.sp, color = if (auto) Color.White else Pal.text, fontWeight = FontWeight.Medium) }
            for (h in listOf(0, 25, 45, 60, 95, 140, 175, 200, 225, 260, 285, 320)) {
                val on = !auto && prefs.tintHue == h && prefs.tintTone == 50
                Box(
                    Modifier.size(30.dp).clip(CircleShape).background(tintColorOf(h, 50))
                        .border(if (on) 3.dp else 0.dp, if (on) Pal.text else Color.Transparent, CircleShape)
                        .clickable { prefs.tintHue = h; prefs.tintTone = 50 },
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        // Hue spectrum.
        GradientStrip(
            colors = (0..360 step 30).map { Color.hsv((it % 360).toFloat(), 1f, 1f) },
            fraction = hue / 359f,
            onPick = { f -> prefs.tintHue = (f * 359).roundToInt() },
        )
        Spacer(Modifier.height(12.dp))
        // Tone: white -> pure -> dark.
        GradientStrip(
            colors = listOf(tintColorOf(hue, 0), tintColorOf(hue, 50), tintColorOf(hue, 100)),
            fraction = prefs.tintTone / 100f,
            onPick = { f -> prefs.tintTone = (f * 100).roundToInt(); if (auto) prefs.tintHue = hue },
        )
    }
}

@Composable
private fun GradientStrip(colors: List<Color>, fraction: Float, onPick: (Float) -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().height(30.dp)) {
        val w = constraints.maxWidth.toFloat()
        val pick: (Float) -> Unit = { x -> onPick((x / w).coerceIn(0f, 1f)) }
        Box(
            Modifier.fillMaxSize().clip(CircleShape)
                .background(androidx.compose.ui.graphics.Brush.horizontalGradient(colors))
                .border(1.dp, Pal.sep, CircleShape)
                .pointerInput(w) { detectTapGestures { pick(it.x) } }
                .pointerInput(w) {
                    detectHorizontalDragGestures(onDragStart = { pick(it.x) }) { ch, _ -> ch.consume(); pick(ch.position.x) }
                },
        )
        val knob = 26.dp
        Box(
            Modifier.offset(x = (maxWidth - knob) * fraction.coerceIn(0f, 1f), y = 2.dp).size(knob)
                .shadow(3.dp, CircleShape).background(Color.White, CircleShape),
        )
    }
}

/** Icon pack picker: the apps' own icons, installed packs, and a link to find packs on Play. */
@Composable
private fun IconPackCell(prefs: Prefs) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var open by remember { mutableStateOf(false) }
    val packs = remember(open) { IconPacks.installed(ctx) }
    val current = packs.firstOrNull { it.pkg == prefs.iconPack }?.label ?: "None"
    Cell("Icon Pack", onClick = { open = !open }) { Text(current, color = Pal.secondary, fontSize = 17.sp) }
    if (open) {
        val choose: (String) -> Unit = { p -> prefs.iconPack = p; LauncherApp.instance.apps.setIconPack(p) }
        (listOf(IconPacks.Pack("", "None (app icons)")) + packs).forEach { p ->
            Divider()
            Cell("    " + p.label, onClick = { choose(p.pkg) }) {
                if (prefs.iconPack == p.pkg) Text("✓", color = Pal.blue, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Divider()
        Cell("    Get Icon Packs…", color = Pal.blue, onClick = {
            val q = android.net.Uri.encode("icon pack")
            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://search?q=$q&c=apps"))) }
                .onFailure { ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://play.google.com/store/search?q=$q&c=apps"))) }
        })
    }
}

/** A title with an iOS segmented control under it. */
@Composable
private fun SegmentedCell(title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(title, fontSize = 17.sp, color = Pal.text)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().height(32.dp).clip(RoundedCornerShape(9.dp)).background(Pal.fill).padding(2.dp)) {
            options.forEachIndexed { i, o ->
                val on = i == selected
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .then(if (on) Modifier.shadow(1.dp, RoundedCornerShape(7.dp)).background(if (Pal.dark) Color(0xFF636366) else Color.White, RoundedCornerShape(7.dp)) else Modifier)
                        .clickable { onSelect(i) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(o, fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, color = Pal.text, maxLines = 1)
                }
            }
        }
    }
}

/** Settings → Manage Apps: every app with Home Screen, hide and uninstall actions. */
@Composable
private fun ManageAppsScreen(insets: androidx.compose.foundation.layout.PaddingValues, onBack: () -> Unit) {
    val app = LauncherApp.instance
    val repo = app.apps
    val all by repo.allApps.collectAsState()
    val hidden by repo.hidden.collectAsState()
    var q by remember { mutableStateOf("") }
    var open by remember { mutableStateOf<String?>(null) }
    val list = all.filter { q.isBlank() || it.label.contains(q, ignoreCase = true) }
        .sortedWith(compareBy({ it.key !in hidden }, { it.label.lowercase() }))
    Box(Modifier.fillMaxSize().background(Pal.bg), contentAlignment = Alignment.TopCenter) {
        androidx.compose.foundation.lazy.LazyColumn(
            Modifier.widthIn(max = 680.dp).fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                top = insets.calculateTopPadding() + 8.dp, bottom = insets.calculateBottomPadding() + 32.dp, start = 16.dp, end = 16.dp,
            ),
        ) {
            item {
                Text("‹ Settings", color = Pal.blue, fontSize = 17.sp, modifier = Modifier.clickable(onClick = onBack).padding(vertical = 8.dp, horizontal = 4.dp))
                Text("Manage Apps", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Pal.text, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp))
                androidx.compose.foundation.text.BasicTextField(
                    q, { q = it }, singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = Pal.text, fontSize = 17.sp),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(Pal.blue),
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Pal.fill).padding(horizontal = 12.dp, vertical = 10.dp),
                    decorationBox = { inner -> Box { if (q.isEmpty()) Text("Search apps", color = Pal.secondary, fontSize = 17.sp); inner() } },
                )
                Text("${all.size} apps · ${hidden.count { k -> all.any { it.key == k } }} hidden", fontSize = 13.sp, color = Pal.secondary, modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 6.dp))
            }
            items(list, key = { it.key }) { a ->
                val isHidden = a.key in hidden
                val onHome = app.state.isOnHome(a.key)
                Column(Modifier.fillMaxWidth().background(Pal.cell)) {
                    Row(
                        Modifier.fillMaxWidth().clickable { open = if (open == a.key) null else a.key }.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val icon by androidx.compose.runtime.produceState(repo.cachedIcon(a.key), a.key) { value = repo.icon(a.key) }
                        Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp))) {
                            icon?.let { Image(it, null, Modifier.fillMaxSize(), alpha = if (isHidden) 0.45f else 1f) }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.label, fontSize = 17.sp, color = Pal.text, maxLines = 1)
                            Text(
                                when { isHidden -> "Hidden"; onHome -> "On Home Screen"; else -> "App Library only" },
                                fontSize = 13.sp, color = if (isHidden) Color(0xFFFF9F0A) else Pal.secondary,
                            )
                        }
                        Text(if (open == a.key) "⌃" else "⌄", color = Pal.secondary, fontSize = 18.sp)
                    }
                    if (open == a.key) {
                        Row(Modifier.fillMaxWidth().padding(start = 66.dp, end = 12.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!isHidden) {
                                if (onHome) AppAction("Remove from Home") { app.state.removeAppFromHome(a.key) }
                                else AppAction("Add to Home") { app.state.addToHome(a) }
                            }
                            AppAction(if (isHidden) "Unhide" else "Hide") {
                                if (!isHidden) app.state.removeAppFromHome(a.key)
                                repo.setHidden(a.key, !isHidden)
                            }
                            AppAction("Info") { repo.openAppInfo(a) }
                            if (repo.canUninstall(a)) AppAction("Uninstall", Color(0xFFFF3B30)) { repo.uninstall(a) }
                        }
                    }
                    Divider()
                }
            }
        }
    }
}

@Composable
private fun AppAction(text: String, color: Color = Pal.blue, onClick: () -> Unit) {
    Text(
        text, color = color, fontSize = 14.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Pal.fill).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

@Composable
private fun Header(t: String) {
    Text(t.uppercase(), fontSize = 13.sp, color = Pal.secondary, modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 6.dp))
}

@Composable
private fun Footer(t: String) {
    Text(t, fontSize = 13.sp, color = Pal.secondary, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp))
}

@Composable
private fun Section(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Pal.cell)) { content() }
}

@Composable
private fun Divider() {
    Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(0.5.dp).background(Pal.sep))
}

@Composable
private fun Cell(title: String, color: Color = Pal.text, onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 46.dp).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, fontSize = 17.sp, color = color, modifier = Modifier.weight(1f))
        trailing()
    }
}

@Composable
private fun ToggleCell(title: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Cell(title, onClick = { onChange(!value) }) { IOSSwitch(value) }
}

@Composable
fun IOSSwitch(on: Boolean) {
    val track by animateColorAsState(if (on) Color(0xFF34C759) else if (Pal.dark) Color(0xFF39393D) else Color(0xFFE9E9EA), label = "track")
    val x by animateDpAsState(if (on) 22.dp else 2.dp, label = "thumb")
    Box(Modifier.size(51.dp, 31.dp).clip(CircleShape).background(track)) {
        Box(Modifier.offset(x = x, y = 2.dp).size(27.dp).shadow(2.dp, CircleShape).background(Color.White, CircleShape))
    }
}

@Composable
private fun StepperCell(title: String, value: Int, options: List<Int>, onChange: (Int) -> Unit) {
    val i = options.indexOf(value).coerceAtLeast(0)
    Cell(title) {
        Text(if (value == 0) "Auto" else "$value", color = Pal.secondary, fontSize = 17.sp)
        Spacer(Modifier.width(12.dp))
        Row(Modifier.clip(RoundedCornerShape(8.dp)).background(Pal.fill)) {
            Box(Modifier.size(46.dp, 32.dp).clickable(enabled = i > 0) { onChange(options[i - 1]) }, contentAlignment = Alignment.Center) {
                Text("−", fontSize = 20.sp, color = if (i > 0) Pal.text else Pal.secondary.copy(alpha = 0.5f))
            }
            Box(Modifier.width(0.5.dp).height(18.dp).align(Alignment.CenterVertically).background(Pal.sep))
            Box(Modifier.size(46.dp, 32.dp).clickable(enabled = i < options.lastIndex) { onChange(options[i + 1]) }, contentAlignment = Alignment.Center) {
                Text("+", fontSize = 20.sp, color = if (i < options.lastIndex) Pal.text else Pal.secondary.copy(alpha = 0.5f))
            }
        }
    }
}
