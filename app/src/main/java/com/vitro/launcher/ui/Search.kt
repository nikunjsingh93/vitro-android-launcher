package com.vitro.launcher.ui

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shop
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vitro.launcher.AppInfo
import kotlinx.coroutines.delay

/** Ranks apps by how well their label matches [q]: prefix, word prefix, substring, then initials. */
fun searchApps(apps: List<AppInfo>, q: String): List<AppInfo> {
    val query = q.trim().lowercase()
    if (query.isEmpty()) return emptyList()
    return apps.mapNotNull { a ->
        val l = a.label.lowercase()
        val words = l.split(' ', '-', '.', '_').filter { it.isNotEmpty() }
        val score = when {
            l == query -> 0
            l.startsWith(query) -> 1
            words.any { it.startsWith(query) } -> 2
            l.contains(query) -> 3
            words.joinToString("") { it.take(1) }.startsWith(query) -> 4
            else -> null
        }
        score?.let { it to a }
    }.sortedWith(compareBy({ it.first }, { it.second.label.length })).map { it.second }
}

/** Tiny calculator for Spotlight: + - * / % ^ and parentheses. */
fun evalMath(s: String): Double? {
    val src = s.replace('×', '*').replace('÷', '/').replace(" ", "").replace(",", "")
    if (src.isEmpty() || src.none { it in "+-*/^%" } || src.any { !(it.isDigit() || it in "+-*/^%().") }) return null
    var i = 0
    fun peek() = if (i < src.length) src[i] else '\u0000'
    lateinit var expr: () -> Double
    fun atom(): Double {
        if (peek() == '(') { i++; val v = expr(); if (peek() == ')') i++ else throw IllegalArgumentException(); return v }
        if (peek() == '-') { i++; return -atom() }
        val st = i
        while (peek().isDigit() || peek() == '.') i++
        if (st == i) throw IllegalArgumentException()
        var v = src.substring(st, i).toDouble()
        if (peek() == '%') { i++; v /= 100 }
        return v
    }
    fun pow(): Double { val b = atom(); return if (peek() == '^') { i++; Math.pow(b, pow()) } else b }
    fun term(): Double {
        var v = pow()
        while (peek() == '*' || peek() == '/') { val op = src[i++]; val r = pow(); v = if (op == '*') v * r else v / r }
        return v
    }
    expr = {
        var v = term()
        while (peek() == '+' || peek() == '-') { val op = src[i++]; val r = term(); v = if (op == '+') v + r else v - r }
        v
    }
    return runCatching { val v = expr(); if (i != src.length || v.isNaN() || v.isInfinite()) null else v }.getOrNull()
}

fun formatNumber(v: Double): String =
    if (v == Math.rint(v) && kotlin.math.abs(v) < 1e15) "%,d".format(v.toLong()) else "%,.6f".format(v).trimEnd('0').trimEnd('.')

fun webSearch(ctx: Context, q: String) {
    val i = Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try { ctx.startActivity(i) } catch (_: Exception) {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

@Composable
fun SearchField(
    value: String,
    onValue: (String) -> Unit,
    placeholder: String,
    focus: FocusRequester?,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.height(40.dp).glass(RoundedCornerShape(12.dp), tint = Color.White.copy(alpha = 0.22f)).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Search, null, tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(6.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, color = Color.White.copy(alpha = 0.6f), fontSize = 17.sp)
            BasicTextField(
                value, onValue, singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 17.sp),
                cursorBrush = SolidColor(IOS.Blue),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                modifier = Modifier.fillMaxWidth().then(if (focus != null) Modifier.focusRequester(focus) else Modifier),
            )
        }
        if (value.isNotEmpty()) Icon(
            Icons.Default.Cancel, null, tint = Color.White.copy(alpha = 0.6f),
            modifier = Modifier.size(18.dp).clickableNoRipple { onValue("") },
        )
    }
}

@Composable
fun SpotlightOverlay(m: HomeMetrics) {
    val state = LocalState.current
    AnimatedVisibility(
        state.spotlight,
        enter = fadeIn(tween(220)) + slideInVertically(tween(260)) { -it / 12 },
        exit = fadeOut(tween(180)) + slideOutVertically(tween(200)) { -it / 12 },
    ) { SpotlightContent(m) }
}

@Composable
private fun SpotlightContent(m: HomeMetrics) {
    val state = LocalState.current
    val prefs = LocalPrefs.current
    val ctx = LocalContext.current
    val apps by state.apps.apps.collectAsState()
    var q by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val kb = LocalSoftwareKeyboardController.current
    val fm = LocalFocusManager.current
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    LaunchedEffect(Unit) { delay(80); runCatching { focus.requestFocus() }; kb?.show() }

    fun close() { fm.clearFocus(); kb?.hide(); state.spotlight = false }
    fun open(a: AppInfo) { close(); state.launch(a, null) }

    val results = remember(q, apps) { searchApps(apps, q) }
    val math = remember(q) { evalMath(q) }
    val perRow = if (m.profile.isTablet) 6 else 4
    val iconSize = (m.icon * 0.92f)

    Box(
        Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { close() } },
    ) {
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 680.dp)
                .fillMaxWidth()
                .padding(top = top + 10.dp, start = 16.dp, end = 16.dp)
                .imePadding(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SearchField(q, { q = it }, "Search", focus, onSubmit = {
                    when {
                        results.isNotEmpty() -> open(results.first())
                        q.isNotBlank() -> { close(); webSearch(ctx, q) }
                    }
                }, Modifier.weight(1f))
                Spacer(Modifier.width(12.dp))
                Text("Cancel", color = Color.White, fontSize = 17.sp, modifier = Modifier.clickableNoRipple { close() })
            }
            Spacer(Modifier.height(16.dp))
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier.pointerInput(Unit) { detectTapGestures { close() } },
            ) {
                if (q.isBlank()) {
                    item {
                        val sugg = (prefs.suggestions().mapNotNull { k -> apps.firstOrNull { it.key == k } } + apps.filter { !it.isSystem })
                            .distinct().take(perRow * 2)
                        SectionCard("Suggestions") {
                            sugg.chunked(perRow).forEach { row ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                    row.forEach { a -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { LibraryAppCell(a, iconSize, m.profile.labelSize) { close() } } }
                                    repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                } else {
                    if (math != null) item {
                        SectionCard("Calculator") {
                            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(44.dp).background(Color(0xFFFF9500), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Calculate, null, tint = Color.White)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text("= ${formatNumber(math)}", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Medium)
                                    Text(q, color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
                                }
                            }
                        }
                    }
                    results.firstOrNull()?.let { top1 ->
                        item {
                            SectionCard("Top Hit") {
                                Row(
                                    Modifier.fillMaxWidth().clickable { open(top1) }.padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    IconImage(top1.key, 52.dp)
                                    Spacer(Modifier.width(14.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(top1.label, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("Application", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
                                    }
                                }
                            }
                        }
                    }
                    if (results.size > 1) item {
                        SectionCard("Apps") {
                            results.drop(1).take(perRow * 3).chunked(perRow).forEach { row ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                    row.forEach { a -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { LibraryAppCell(a, iconSize, m.profile.labelSize) { close() } } }
                                    repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                    item {
                        SectionCard("Search") {
                            ActionRow(Icons.Default.Language, "Search Web", "“$q”") { close(); webSearch(ctx, q) }
                            ActionRow(Icons.Default.Shop, "Search Play Store", "“$q”") {
                                close()
                                runCatching {
                                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(q))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }
                            }
                            ActionRow(Icons.Default.Settings, "Search Settings", "“$q”") {
                                close()
                                runCatching {
                                    ctx.startActivity(Intent(android.provider.Settings.ACTION_APP_SEARCH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }.onFailure { runCatching { ctx.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SectionCard(title: String, content: @Composable () -> Unit) {
    Column {
        Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp, bottom = 6.dp))
        Column(
            Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp)).pointerInput(Unit) { detectTapGestures { } }.padding(12.dp),
        ) { content() }
    }
}

@Composable
private fun ActionRow(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).background(Color(0x33FFFFFF), CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(title, color = Color.White, fontSize = 16.sp)
        Spacer(Modifier.width(6.dp))
        Text(sub, color = Color.White.copy(alpha = 0.6f), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
