package io.github.somnium.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Open motion for AlertDialog-based popups. Those dialogs live in their own
 * window, so an AnimatedVisibility around the call site cannot animate them;
 * the scale/fade has to ride on the dialog surface itself.
 */
@Composable
fun dialogAppearModifier(): Modifier {
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(220)) }
    return Modifier.graphicsLayer {
        alpha = appear.value
        val s = 0.92f + 0.08f * appear.value
        scaleX = s
        scaleY = s
    }
}