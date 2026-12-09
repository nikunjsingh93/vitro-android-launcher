package com.vitro.launcher.ui

import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vitro.launcher.LauncherState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Game controller support. Things you can act on register as targets (with their on-screen
 * bounds); the D-pad and left stick move a focus ring between the targets of the topmost layer,
 * A/X open, Y (or Start/Menu) shows the item's menu, B goes back, L1/R1 change page and L2/R2
 * jump to the first/last page. Touching the screen hides the ring, as Android's touch mode does.
 */
object Pad {
    enum class Layer { HOME, LIBRARY, FOLDER, CATEGORY, MENU, ALERT, NONE }
    enum class Dir { LEFT, RIGHT, UP, DOWN }

    class Target(val id: String) {
        var layer = Layer.HOME
        var rect by mutableStateOf(Rect.Zero)
        var corner = 0f
        var onActivate: () -> Unit = {}
        var onMenu: (() -> Unit)? = null
        var bring: (suspend () -> Unit)? = null
    }

    private val targets = LinkedHashMap<String, Target>()
    var focused by mutableStateOf<String?>(null); private set
    /** True after controller input; false again on touch (hides the ring). */
    var active by mutableStateOf(false)

    // Set by LauncherRoot.
    lateinit var state: LauncherState
    var scope: CoroutineScope? = null
    var screen = Size.Zero
    /** Scroll the pager; false when there is no page that way. */
    var pageBy: (Int) -> Boolean = { false }
    var pageEnd: (Boolean) -> Boolean = { false }
    var onLibraryPage: () -> Boolean = { false }
    /** Scrolls the topmost scrollable list by a fraction of the screen (App Library, folder). */
    val scrollers = HashMap<Layer, suspend (Float) -> Unit>()
    /** Text is being typed (library search, folder rename): leave the controller to the keyboard. */
    var textInput = false
    /** After a page change, where to land: from the left edge (true) or right edge, at this height. */
    private var entry: Pair<Boolean, Float>? = null
    private val lastFocus = HashMap<Layer, String>()

    fun register(t: Target) { targets[t.id] = t }
    fun unregister(t: Target) { if (targets[t.id] === t) targets.remove(t.id) }

    fun layer(): Layer {
        if (!::state.isInitialized) return Layer.NONE
        val s = state
        return when {
            s.alert != null -> Layer.ALERT
            s.contextMenu != null -> Layer.MENU
            s.spotlight || s.widgetGallery || s.folderRenaming || textInput -> Layer.NONE
            s.openFolderId != null -> Layer.FOLDER
            s.openCategory != null -> Layer.CATEGORY
            onLibraryPage() -> Layer.LIBRARY
            else -> Layer.HOME
        }
    }

    private fun visible(t: Target): Boolean {
        val r = t.rect
        return r.width > 1f && r.height > 1f && r.right > 0f && r.left < screen.width && r.bottom > 0f && r.top < screen.height
    }

    private fun candidates(l: Layer) = targets.values.filter { it.layer == l && visible(it) }

    fun current(): Target? {
        val t = targets[focused ?: return null] ?: return null
        return if (t.layer == layer() && visible(t)) t else null
    }

    private fun focus(t: Target?) {
        focused = t?.id
        if (t != null) {
            lastFocus[t.layer] = t.id
            // Only lists scroll to the item: on Home, bring-into-view would make the pager jump pages.
            if (t.layer == Layer.LIBRARY || t.layer == Layer.FOLDER || t.layer == Layer.CATEGORY)
                t.bring?.let { b -> scope?.launch { runCatching { b() } } }
        }
    }

    /** First target in reading order (top row, then left to right). */
    private fun first(list: List<Target>): Target? =
        list.minWithOrNull(compareBy<Target>({ (it.rect.center.y / 40f).toInt() }, { it.rect.center.x }))

    /** Puts the ring somewhere sensible in the current layer: last focus there, an entry edge, or the first item. */
    fun settle() {
        val l = layer()
        if (current() != null) return
        val list = candidates(l)
        if (list.isEmpty()) { focused = null; return }
        val e = entry
        entry = null
        val pick = when {
            e != null -> list.minByOrNull { t ->
                val c = t.rect.center
                abs(c.y - e.second) * 2f + if (e.first) c.x else screen.width - c.x
            }
            else -> lastFocus[l]?.let { id -> list.firstOrNull { it.id == id } } ?: first(list)
        }
        focus(pick)
    }

    fun move(d: Dir, retry: Boolean = true) {
        val l = layer()
        if (l == Layer.NONE) return
        val cur = current()
        if (cur == null) {
            // An empty page (e.g. Today view) still lets you move sideways.
            if (candidates(l).isEmpty() && (d == Dir.LEFT || d == Dir.RIGHT) && (l == Layer.HOME || l == Layer.LIBRARY)) {
                entry = (d == Dir.RIGHT) to screen.height / 2
                pageBy(if (d == Dir.RIGHT) 1 else -1)
            } else settle()
            return
        }
        val c = cur.rect.center
        val best = candidates(l).filter { it !== cur }.mapNotNull { t ->
            val o = t.rect.center
            val dx = o.x - c.x
            val dy = o.y - c.y
            val (main, side) = when (d) {
                Dir.RIGHT -> dx to dy
                Dir.LEFT -> -dx to dy
                Dir.DOWN -> dy to dx
                Dir.UP -> -dy to dx
            }
            if (main < 8f) null else t to (main + abs(side) * 3f)
        }.minByOrNull { it.second }?.first
        if (best != null) { focus(best); return }
        // Nothing further that way: change page sideways on Home/App Library, or scroll a list.
        when {
            (d == Dir.LEFT || d == Dir.RIGHT) && (l == Layer.HOME || l == Layer.LIBRARY) -> {
                if (pageBy(if (d == Dir.RIGHT) 1 else -1)) { entry = (d == Dir.RIGHT) to c.y; focused = null }
            }
            (d == Dir.UP || d == Dir.DOWN) && retry -> {
                val sc = scrollers[l] ?: return
                scope?.launch {
                    sc(if (d == Dir.DOWN) 0.4f else -0.4f)
                    delay(60)
                    move(d, retry = false)
                }
            }
        }
    }

    fun activate() { if (layer() == Layer.NONE) return; current()?.onActivate?.invoke() ?: settle() }
    fun menu() { if (layer() == Layer.NONE) return; current()?.onMenu?.invoke() }

    // ------------------------------------------------------------------ input

    private fun fromController(e: android.view.InputEvent): Boolean {
        val s = e.source
        fun has(src: Int) = (s and src) == src
        val devSources = e.device?.sources ?: 0
        return has(InputDevice.SOURCE_GAMEPAD) || has(InputDevice.SOURCE_JOYSTICK) || has(InputDevice.SOURCE_DPAD) ||
            (devSources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
    }

    /** Returns true when the key was a controller key the launcher handled. [back] runs the normal Back. */
    fun onKey(e: KeyEvent, back: () -> Unit): Boolean {
        if (!::state.isInitialized || !fromController(e)) return false
        val code = e.keyCode
        val handled = when (code) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_X,
            KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BUTTON_B,
            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2 -> true
            else -> false
        }
        if (!handled) return false
        // While typing, the keyboard owns the D-pad and A; B still goes back.
        if (layer() == Layer.NONE && code != KeyEvent.KEYCODE_BUTTON_B) return false
        if (e.action != KeyEvent.ACTION_DOWN) return true
        val firstPress = !active
        active = true
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> step(firstPress, Dir.UP)
            KeyEvent.KEYCODE_DPAD_DOWN -> step(firstPress, Dir.DOWN)
            KeyEvent.KEYCODE_DPAD_LEFT -> step(firstPress, Dir.LEFT)
            KeyEvent.KEYCODE_DPAD_RIGHT -> step(firstPress, Dir.RIGHT)
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_X ->
                if (e.repeatCount == 0) activate()
            KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_MENU -> if (e.repeatCount == 0) menu()
            KeyEvent.KEYCODE_BUTTON_B -> if (e.repeatCount == 0) back()
            KeyEvent.KEYCODE_BUTTON_L1 -> if (e.repeatCount == 0) page(-1)
            KeyEvent.KEYCODE_BUTTON_R1 -> if (e.repeatCount == 0) page(1)
            KeyEvent.KEYCODE_BUTTON_L2 -> if (e.repeatCount == 0) pageEndOf(false)
            KeyEvent.KEYCODE_BUTTON_R2 -> if (e.repeatCount == 0) pageEndOf(true)
        }
        return true
    }

    /** The first controller press only shows the ring; later presses move it. */
    private fun step(firstPress: Boolean, d: Dir) {
        if (firstPress && current() != null) return
        move(d)
    }

    private fun page(delta: Int) {
        if (layer() != Layer.HOME && layer() != Layer.LIBRARY) return
        if (pageBy(delta)) { focused = null; entry = null }
    }

    private fun pageEndOf(last: Boolean) {
        if (layer() != Layer.HOME && layer() != Layer.LIBRARY) return
        if (pageEnd(last)) { focused = null; entry = null }
    }

    // ---- left stick / hat / analog triggers, with key-like auto repeat
    private val handler = Handler(Looper.getMainLooper())
    private var stickDir: Dir? = null
    private val repeat = object : Runnable {
        override fun run() { stickDir?.let { move(it); handler.postDelayed(this, 130) } }
    }
    private var lDown = false
    private var rDown = false

    fun onMotion(e: MotionEvent): Boolean {
        if (!::state.isInitialized || !fromController(e) || e.action != MotionEvent.ACTION_MOVE) return false
        if (layer() == Layer.NONE) return false
        val x = e.getAxisValue(MotionEvent.AXIS_X).let { if (abs(it) > abs(e.getAxisValue(MotionEvent.AXIS_HAT_X))) it else e.getAxisValue(MotionEvent.AXIS_HAT_X) }
        val y = e.getAxisValue(MotionEvent.AXIS_Y).let { if (abs(it) > abs(e.getAxisValue(MotionEvent.AXIS_HAT_Y))) it else e.getAxisValue(MotionEvent.AXIS_HAT_Y) }
        // Hysteresis: a direction starts past 0.5 and lets go under 0.35.
        val hold = if (stickDir != null) 0.35f else 0.5f
        val d = when {
            abs(x) < hold && abs(y) < hold -> null
            abs(x) >= abs(y) -> if (x > 0) Dir.RIGHT else Dir.LEFT
            else -> if (y > 0) Dir.DOWN else Dir.UP
        }
        if (d != stickDir) {
            handler.removeCallbacks(repeat)
            stickDir = d
            if (d != null) {
                val firstPress = !active
                active = true
                step(firstPress, d)
                handler.postDelayed(repeat, 380)
            }
        }
        val lt = maxOf(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE))
        val rt = maxOf(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS))
        if (lt > 0.6f && !lDown) { lDown = true; active = true; pageEndOf(false) } else if (lt < 0.3f) lDown = false
        if (rt > 0.6f && !rDown) { rDown = true; active = true; pageEndOf(true) } else if (rt < 0.3f) rDown = false
        return true
    }

    fun onTouch() {
        if (active) active = false
        handler.removeCallbacks(repeat); stickDir = null
    }
}

/** Makes this element reachable with a game controller. [id] must be unique on screen. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun Modifier.padTarget(
    id: String,
    layer: Pad.Layer,
    corner: Dp = 0.dp,
    growTo: Float = 1.1f,
    onMenu: (() -> Unit)? = null,
    onActivate: () -> Unit,
): Modifier {
    val t = remember(id) { Pad.Target(id) }
    val density = LocalDensity.current
    t.layer = layer
    t.corner = with(density) { corner.toPx() }
    t.onActivate = onActivate
    t.onMenu = onMenu
    val bring = remember { BringIntoViewRequester() }
    t.bring = { bring.bringIntoView() }
    DisposableEffect(t) { Pad.register(t); onDispose { Pad.unregister(t) } }
    // The selected item grows a little inside its ring, like a TV launcher.
    val on = Pad.active && Pad.focused == id
    val grow by animateFloatAsState(if (on) growTo else 1f, spring(0.6f, 600f), label = "padgrow")
    return this.bringIntoViewRequester(bring).onGloballyPositioned {
        // Unclipped bounds: some home cells sit in zero-size wrappers, which clipping would empty.
        val p = it.positionInRoot()
        t.rect = Rect(p, Size(it.size.width.toFloat(), it.size.height.toFloat()))
    }.graphicsLayer { scaleX = grow; scaleY = grow }
}

/** Draws the controller focus ring; keeps the focus valid when overlays open/close or pages change. */
@Composable
fun PadFocusRing() {
    if (!Pad.active) return
    val layer = Pad.layer()
    LaunchedEffect(layer) { delay(120); Pad.settle() }
    val t = Pad.current()
    val r = t?.rect ?: return
    val spec = spring<Float>(Spring.DampingRatioNoBouncy, 1400f)
    val l by animateFloatAsState(r.left, spec, label = "pl")
    val tp by animateFloatAsState(r.top, spec, label = "pt")
    val w by animateFloatAsState(r.width, spec, label = "pw")
    val h by animateFloatAsState(r.height, spec, label = "ph")
    val corner = t.corner
    Canvas(Modifier.fillMaxSize()) {
        // Clear of the 10% growth on small items; rows (wide) only get the fixed gap.
        val g = 5.dp.toPx() + if (w < 400f) maxOf(w, h) * 0.05f else 0f
        val rr = CornerRadius(corner + g)
        drawRoundRect(Color.Black.copy(alpha = 0.25f), Offset(l - g - 1.5f, tp - g - 1.5f), Size(w + g * 2 + 3f, h + g * 2 + 3f), rr, style = Stroke(6.dp.toPx()))
        drawRoundRect(Color.White, Offset(l - g, tp - g), Size(w + g * 2, h + g * 2), rr, style = Stroke(3.dp.toPx()))
    }
}
