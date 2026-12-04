package io.github.somnium.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import io.github.somnium.ui.theme.LocalSomniumColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val DISMISS_THRESHOLD = 128.dp
private val DISMISS_VELOCITY = 900.dp

/**
 * Pull-down to dismiss, the way a sheet is expected to behave on Android.
 *
 * Two paths feed the same offset:
 *  - dragging the grabber line on top of the sheet, which works on any sheet,
 *    including the ones whose body does not scroll at all;
 *  - overscrolling the body: while the body sits at its very top, a downward
 *    drag is taken by the sheet itself before the scrollable sees it, so the
 *    sheet follows the finger instead of the list pretending to overscroll.
 *
 * The second path asks the body whether it is at the top (`ScrollState.value`
 * or `!LazyListState.canScrollBackward`), which is why the caller passes an
 * `atTop` probe. Dragging down mid-list is left entirely to the list.
 *
 * Releasing past the threshold (or with enough downward speed) closes the
 * sheet with the same exit animation the close button uses; releasing short of
 * it springs back. The offset lives only as long as the sheet is composed, so
 * every reopening starts flush against the bottom edge again.
 */
@Stable
class PullDownState(
    private val density: Density,
    private val atTop: () -> Boolean,
    private val onDismiss: () -> Unit
) {
    var offset by mutableFloatStateOf(0f)

    private val threshold = with(density) { DISMISS_THRESHOLD.toPx() }
    private val velocityThreshold = with(density) { DISMISS_VELOCITY.toPx() }

    val nestedScroll: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.Drag) return Offset.Zero

            // A finger moving down reaches us as a positive delta, the same
            // sign the grabber's pointer drag uses. Only when the body is at
            // its top may the sheet take that delta; otherwise the list scrolls.
            if (available.y > 0f && atTop()) {
                val room = (threshold * 2.5f - offset).coerceAtLeast(0f)
                val take = available.y.coerceAtMost(room)
                offset += take
                return Offset(0f, take)
            }
            // Pulling back up first undoes the drag instead of scrolling the list.
            if (available.y < 0f && offset > 0f) {
                val take = (-available.y).coerceAtMost(offset)
                offset -= take
                return Offset(0f, -take)
            }
            return Offset.Zero
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            settle(available.y)
            return Velocity.Zero
        }
    }

    /** Direct drag from the grabber; clamped so the sheet cannot run away. */
    fun dragBy(delta: Float) {
        offset = (offset + delta).coerceIn(0f, threshold * 2.5f)
    }

    /** Either close, or ease back into place. */
    suspend fun settle(downwardVelocity: Float = 0f) {
        val flung = downwardVelocity > velocityThreshold && offset > threshold * 0.4f
        if (offset > threshold || flung) {
            onDismiss()
        } else if (offset > 0f) {
            animate(offset, 0f, animationSpec = tween(220)) { value, _ -> offset = value }
        }
    }
}

@Composable
fun rememberPullDownState(
    atTop: () -> Boolean = { true },
    onDismiss: () -> Unit
): PullDownState {
    val density = LocalDensity.current
    val dismiss = rememberUpdatedState(onDismiss)
    val top = rememberUpdatedState(atTop)
    return remember(density) {
        PullDownState(density, { top.value() }) { dismiss.value() }
    }
}

/** Offset + nested scroll in one modifier, applied to a sheet's outer surface. */
@Composable
fun Modifier.sheetPullDown(state: PullDownState): Modifier =
    this.offset { IntOffset(0, state.offset.roundToInt()) }
        .nestedScroll(state.nestedScroll)

/**
 * The short line at the top of a sheet. Dragging it moves the sheet; the body
 * scrolling still works underneath, so it costs no reachable area.
 */
@Composable
fun SheetGrabber(state: PullDownState, modifier: Modifier = Modifier) {
    val colors = LocalSomniumColors.current
    val scope = rememberCoroutineScope()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(22.dp)
            .pointerInput(state) {
                detectVerticalDragGestures(
                    onDragEnd = { scope.launch { state.settle() } },
                    onDragCancel = { scope.launch { state.settle() } }
                ) { change, dragAmount ->
                    change.consume()
                    state.dragBy(dragAmount)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(44.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(colors.textFaint.copy(alpha = 0.55f))
        )
    }
}
