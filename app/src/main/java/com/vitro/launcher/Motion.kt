package com.vitro.launcher

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.MotionDurationScale

/**
 * Animation speed for the whole launcher. Follows the system "Animator duration scale"
 * (Developer options / Remove animations) unless the user forces animations on or off in
 * Settings. The home screen's Recomposer runs with [durationScale], so every Compose animation
 * honours it; window transitions are handled separately in MainActivity.
 */
object Motion {
    var scale by mutableFloatStateOf(1f)
        private set

    val enabled get() = scale > 0f

    val durationScale = object : MotionDurationScale {
        override val scaleFactor: Float get() = scale
    }

    fun systemScale(ctx: Context): Float =
        runCatching { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f)

    /** pref: 0 = follow system, 1 = always on, 2 = off. */
    fun refresh(ctx: Context, pref: Int) {
        scale = when (pref) {
            1 -> 1f
            2 -> 0f
            else -> systemScale(ctx)
        }
    }
}
