package com.vitro.launcher

import android.content.pm.LauncherApps
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vitro.launcher.ui.IOS

/**
 * Answers "add this to the Home Screen" requests from other apps (Hermit, browsers, …).
 * Android reports pinning as unsupported unless the Home app has an activity for
 * CONFIRM_PIN_SHORTCUT, so this screen is what makes those apps' buttons work.
 */
class PinShortcutActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val request = runCatching { getSystemService(LauncherApps::class.java).getPinItemRequest(intent) }.getOrNull()
        val info = request?.takeIf { it.isValid && it.requestType == LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT }?.shortcutInfo
        if (request == null || info == null) { finish(); return }

        val app = application as LauncherApp
        val label = app.apps.shortcutLabel(info)
        val icon = app.apps.pinPreview(info)
        setContent {
            PinDialog(label, icon, app.prefs.appearance, onCancel = { finish() }) {
                val ok = request.isValid && runCatching { request.accept() }.getOrDefault(false)
                if (ok) app.state.addPinned(app.apps.onPinned(info))
                Toast.makeText(this, if (ok) "Added to Home Screen" else "Couldn't add “$label”", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }
}

@Composable
private fun PinDialog(label: String, icon: ImageBitmap?, appearance: Int, onCancel: () -> Unit, onAdd: () -> Unit) {
    val sys = isSystemInDarkTheme()
    val dark = when (appearance) { 1 -> false; 2 -> true; else -> sys }
    val ink = if (dark) Color.White else Color.Black
    val sep = if (dark) Color(0x5C545458) else Color(0x4D3C3C43)
    val blue = if (dark) IOS.Blue else IOS.BlueLight
    val quiet = remember { MutableInteractionSource() }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).clickable(quiet, null, onClick = onCancel),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.width(270.dp).clip(RoundedCornerShape(26.dp)).background(if (dark) Color(0xFF2C2C2E) else Color(0xFFF2F2F7))
                .clickable(remember { MutableInteractionSource() }, null) { },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Add to Home Screen?", color = ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(14.dp))
                if (icon != null) Image(icon, null, Modifier.size(64.dp))
                Spacer(Modifier.height(8.dp))
                Text(label, color = ink, fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 2)
            }
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(sep))
            Row(Modifier.fillMaxWidth().height(44.dp)) {
                Box(Modifier.weight(1f).fillMaxHeight().clickable(onClick = onCancel), contentAlignment = Alignment.Center) { Text("Cancel", color = blue, fontSize = 17.sp) }
                Box(Modifier.width(0.5.dp).fillMaxHeight().background(sep))
                Box(Modifier.weight(1f).fillMaxHeight().clickable(onClick = onAdd), contentAlignment = Alignment.Center) { Text("Add", color = blue, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}
