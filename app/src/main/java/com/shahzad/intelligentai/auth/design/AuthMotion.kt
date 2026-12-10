package com.shahzad.intelligentai.auth.design

import android.animation.ValueAnimator
import android.provider.Settings
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** Respects Android's system animator setting and provides a reduced-motion spec. */
data class AuthMotionSettings(
    val reducedMotion: Boolean,
    val springStiffness: Float = 420f,
    val springDampingRatio: Float = 0.84f
) {
    fun <T> spec(): FiniteAnimationSpec<T> =
        if (reducedMotion) snap()
        else spring(stiffness = springStiffness, dampingRatio = springDampingRatio)
}

@Composable
fun rememberAuthMotionSettings(): AuthMotionSettings {
    val context = LocalContext.current
    return remember(context) {
        val animatorScale = runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        }.getOrDefault(1f)
        AuthMotionSettings(
            reducedMotion = animatorScale <= 0f || !ValueAnimator.areAnimatorsEnabled()
        )
    }
}
