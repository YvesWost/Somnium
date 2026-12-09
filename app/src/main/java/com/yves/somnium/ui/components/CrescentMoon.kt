package com.yves.somnium.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * The brand mark, promoted to the home screen's main control.
 *
 * Three concentric C-arcs read as a crescent; sound waves radiate from the
 * moon's heart outwards, appearing just outside the lamp and fading to nothing
 * before the screen edge. Every layer shares one phase: the lamp brightens and
 * swells, the arcs breathe and sway, the bed sine drifts and the waves travel,
 * all on the same five second cycle.
 *
 * `breathPhase` is frame-driven rather than an infinite transition, so a pause
 * holds the current phase instead of snapping back, matching frozen sound.
 */
@Composable
fun CrescentMoon(
    isPlaying: Boolean,
    isPaused: Boolean,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val outer = remember { path(MOON_OUTER) }
    val middle = remember { path(MOON_MIDDLE) }
    val inner = remember { path(MOON_INNER) }

    // Idle is dimmed; running is full strength. The change is slow enough that
    // the transition itself does not read as an animation.
    val mark by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.62f,
        animationSpec = tween(durationMillis = 700),
        label = "crescentStrength"
    )

    var breathPhase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isPlaying, isPaused) {
        if (!isPlaying || isPaused) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            breathPhase = (breathPhase + (now - last) / 1_000_000_000f / BREATH_SECONDS) % 1f
            last = now
        }
    }

    Canvas(modifier) {
        val w = size.width
        val h = size.height
        // Fit the artwork with a margin of a few percent so the waves never
        // touch the screen edge, then pin the arcs' common centre to the
        // canvas centre, which is where the caller stacks the play control.
        val s = min(w / 1060f, h / 660f)
        val ox = w / 2f - ARC_CENTER_X * s
        val oy = h / 2f - ARC_CENTER_Y * s
        val pivot = Offset(w / 2f, h / 2f)

        // One clock for everything on this canvas.
        val theta = breathPhase * 2f * PI.toFloat()
        val pulse = sin(theta)
        val swingSource = cos(theta)

        val live = isPlaying && !isPaused
        val breath = if (isPlaying) 1f + BREATH_DEPTH * pulse else 1f
        val sway = if (live) SWAY_DEGREES * swingSource else 0f
        val dim = when {
            !isPlaying -> 0.35f
            isPaused -> 0.5f
            else -> 1f
        }
        val lamp = if (isPlaying) 0.84f + 0.16f * pulse else 1f

        // The lamp stays on at a low ember when idle, so the accent colour is
        // visible before the first tap. Its radius follows `breath` and its
        // brightness follows the same pulse, so it swells and fades with the arcs.
        run {
            val glowRadius = 270f * s * breath
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.34f * dim * lamp),
                        accent.copy(alpha = 0.10f * dim * lamp),
                        Color.Transparent
                    ),
                    center = pivot,
                    radius = glowRadius
                ),
                radius = glowRadius,
                center = pivot
            )
            val coreRadius = 120f * s * breath
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.28f * dim * lamp),
                        Color.Transparent
                    ),
                    center = pivot,
                    radius = coreRadius
                ),
                radius = coreRadius,
                center = pivot
            )
        }

        // The moon: same breath as the lamp, plus a slow left/right sway.
        withTransform({
            rotate(sway, pivot)
            translate(pivot.x, pivot.y)
            scale(breath, breath)
            translate(-pivot.x, -pivot.y)
        }) {
            withTransform({
                translate(ox, oy)
                scale(s, s, Offset.Zero)
            }) {
                val px = 1f / s
                drawPath(
                    path = outer,
                    color = Color.White.copy(alpha = 0.30f * mark),
                    style = Stroke(width = 1.1f * px, cap = StrokeCap.Round)
                )
                drawPath(
                    path = middle,
                    color = Color.White.copy(alpha = 0.62f * mark),
                    style = Stroke(width = 1.5f * px, cap = StrokeCap.Round)
                )
                drawPath(
                    path = inner,
                    color = Color.White.copy(alpha = 0.96f * mark),
                    style = Stroke(width = 2.4f * px, cap = StrokeCap.Round)
                )
            }
        }

        // The sound: drawn separately from the moon so the two never move as
        // one block. Waves are born at the lamp and run outward, fading to
        // nothing before they reach the screen edge.
        drawSoundField(pivot, w, h, breathPhase, mark)
    }
}

/** Ratio the caller should give the canvas: 1060 wide by 660 high. */
const val CRESCENT_ASPECT = 1060f / 660f

// Common centre of the three concentric arcs in the original 1000 x 1000 art.
private const val ARC_CENTER_X = 490f
private const val ARC_CENTER_Y = 500f

// One breath: five seconds round trip, shared by every animated layer.
private const val BREATH_SECONDS = 5f
private const val BREATH_DEPTH = 0.05f
private const val SWAY_DEGREES = 2.6f

// Both sides carry three intertwined sine lines.
private const val WAVE_LANES = 3

private fun path(data: String): Path = PathParser().parsePathString(data).toPath()

/**
 * Draws the radiating sound field.
 *
 * Each lane is a sine whose baseline drifts on the shared clock and whose
 * amplitude is gated by [waveEnvelope]: silent under the lamp, full just
 * outside it, gone at the screen edge. The phase runs with |u| so crests move
 * outward, away from the moon.
 */
private fun DrawScope.drawSoundField(
    pivot: Offset,
    w: Float,
    h: Float,
    phase: Float,
    alphaScale: Float
) {
    val half = w / 2f
    val stroke = 1.1.dp.toPx()
    for (lane in 0 until WAVE_LANES) {
        val cycles = 3.6f - lane * 0.55f
        val amp = h * (0.072f - lane * 0.014f)
        val lanePhase = phase + lane * 0.33f
        val alpha = (0.34f - lane * 0.08f) * alphaScale
        val path = Path()
        var drawing = false
        var x = 0f
        while (x <= w) {
            val u = (x - pivot.x) / half
            val a = abs(u)
            val env = waveEnvelope(a)
            if (env > 0.004f) {
                // The bed: a slow sine under everything, on the same clock.
                val bed = h * 0.012f * sin(2f * PI.toFloat() * (0.55f * a - lanePhase))
                val y = pivot.y + bed + amp * env * sin(2f * PI.toFloat() * (cycles * a - lanePhase))
                if (drawing) path.lineTo(x, y) else { path.moveTo(x, y); drawing = true }
            } else {
                drawing = false
            }
            x += 2f
        }
        drawPath(
            path = path,
            color = Color.White.copy(alpha = alpha),
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
    }
}

/** Silent inside the lamp, full from 0.66 to 0.84, gone by the screen edge. */
private fun waveEnvelope(a: Float): Float = when {
    a <= 0.50f -> 0f
    a <= 0.66f -> smooth((a - 0.50f) / 0.16f)
    a <= 0.84f -> 1f
    a <= 1.00f -> 1f - smooth((a - 0.84f) / 0.16f)
    else -> 0f
}

private fun smooth(t: Float): Float {
    val v = t.coerceIn(0f, 1f)
    return v * v * (3f - 2f * v)
}

// --- Original artwork, kept verbatim so the mark stays identical to the logo.

private const val MOON_OUTER =
    "M 638.4 262.5 L 625.7 255.1 L 612.7 248.3 L 599.4 242.3 L 585.8 236.9 L 571.9 232.2 " +
        "L 557.7 228.3 L 543.4 225.1 L 529.0 222.7 L 514.4 221.1 L 499.8 220.2 L 485.1 220.0 " +
        "L 470.5 220.7 L 455.9 222.1 L 441.4 224.3 L 427.0 227.2 L 412.8 230.8 L 398.8 235.3 " +
        "L 385.1 240.4 L 371.7 246.2 L 358.5 252.8 L 345.8 260.0 L 333.4 267.9 L 321.5 276.4 " +
        "L 310.0 285.5 L 299.0 295.2 L 288.6 305.5 L 278.7 316.3 L 269.4 327.6 L 260.6 339.4 " +
        "L 252.5 351.6 L 245.1 364.3 L 238.3 377.3 L 232.3 390.6 L 226.9 404.2 L 222.2 418.1 " +
        "L 218.3 432.3 L 215.1 446.6 L 212.7 461.0 L 211.1 475.6 L 210.2 490.2 L 210.0 504.9 " +
        "L 210.7 519.5 L 212.1 534.1 L 214.3 548.6 L 217.2 563.0 L 220.8 577.2 L 225.3 591.2 " +
        "L 230.4 604.9 L 236.2 618.3 L 242.8 631.5 L 250.0 644.2 L 257.9 656.6 L 266.4 668.5 " +
        "L 275.5 680.0 L 285.2 691.0 L 295.5 701.4 L 306.3 711.3 L 317.6 720.6 L 329.4 729.4 " +
        "L 341.6 737.5 L 354.3 744.9 L 367.3 751.7 L 380.6 757.7 L 394.2 763.1 L 408.1 767.8 " +
        "L 422.3 771.7 L 436.6 774.9 L 451.0 777.3 L 465.6 778.9 L 480.2 779.8 L 494.9 780.0 " +
        "L 509.5 779.3 L 524.1 777.9 L 538.6 775.7 L 553.0 772.8 L 567.2 769.2 L 581.2 764.7 " +
        "L 594.9 759.6 L 608.3 753.8 L 621.5 747.2 L 634.2 740.0 L 638.4 737.5"

private const val MOON_MIDDLE =
    "M 664.8 292.7 L 653.8 285.7 L 642.4 279.3 L 630.7 273.4 L 618.7 268.2 L 606.4 263.6 " +
        "L 593.9 259.7 L 581.2 256.4 L 568.4 253.8 L 555.5 251.9 L 542.4 250.6 L 529.4 250.0 " +
        "L 516.3 250.2 L 503.2 251.0 L 490.2 252.4 L 477.3 254.6 L 464.5 257.4 L 451.9 260.9 " +
        "L 439.5 265.1 L 427.3 269.9 L 415.4 275.3 L 403.8 281.3 L 392.5 288.0 L 381.6 295.2 " +
        "L 371.1 303.0 L 361.0 311.3 L 351.3 320.2 L 342.2 329.5 L 333.5 339.3 L 325.3 349.5 " +
        "L 317.7 360.2 L 310.7 371.2 L 304.3 382.6 L 298.4 394.3 L 293.2 406.3 L 288.6 418.6 " +
        "L 284.7 431.1 L 281.4 443.8 L 278.8 456.6 L 276.9 469.5 L 275.6 482.6 L 275.0 495.6 " +
        "L 275.2 508.7 L 276.0 521.8 L 277.4 534.8 L 279.6 547.7 L 282.4 560.5 L 285.9 573.1 " +
        "L 290.1 585.5 L 294.9 597.7 L 300.3 609.6 L 306.3 621.2 L 313.0 632.5 L 320.2 643.4 " +
        "L 328.0 653.9 L 336.3 664.0 L 345.2 673.7 L 354.5 682.8 L 364.3 691.5 L 374.5 699.7 " +
        "L 385.2 707.3 L 396.2 714.3 L 407.6 720.7 L 419.3 726.6 L 431.3 731.8 L 443.6 736.4 " +
        "L 456.1 740.3 L 468.8 743.6 L 481.6 746.2 L 494.5 748.1 L 507.6 749.4 L 520.6 750.0 " +
        "L 533.7 749.8 L 546.8 749.0 L 559.8 747.6 L 572.7 745.4 L 585.5 742.6 L 598.1 739.1 " +
        "L 610.5 734.9 L 622.7 730.1 L 634.6 724.7 L 646.2 718.7 L 657.5 712.0 L 664.8 707.3"

private const val MOON_INNER =
    "M 698.4 330.1 L 689.4 323.9 L 680.0 318.1 L 670.3 312.9 L 660.4 308.2 L 650.3 303.9 " +
        "L 639.9 300.3 L 629.4 297.2 L 618.7 294.6 L 607.9 292.6 L 597.0 291.2 L 586.0 290.3 " +
        "L 575.0 290.0 L 564.0 290.3 L 553.0 291.2 L 542.1 292.6 L 531.3 294.6 L 520.6 297.2 " +
        "L 510.1 300.3 L 499.7 303.9 L 489.6 308.2 L 479.7 312.9 L 470.0 318.1 L 460.6 323.9 " +
        "L 451.6 330.1 L 442.8 336.8 L 434.5 343.9 L 426.5 351.5 L 418.9 359.5 L 411.8 367.8 " +
        "L 405.1 376.6 L 398.9 385.6 L 393.1 395.0 L 387.9 404.7 L 383.2 414.6 L 378.9 424.7 " +
        "L 375.3 435.1 L 372.2 445.6 L 369.6 456.3 L 367.6 467.1 L 366.2 478.0 L 365.3 489.0 " +
        "L 365.0 500.0 L 365.3 511.0 L 366.2 522.0 L 367.6 532.9 L 369.6 543.7 L 372.2 554.4 " +
        "L 375.3 564.9 L 378.9 575.3 L 383.2 585.4 L 387.9 595.3 L 393.1 605.0 L 398.9 614.4 " +
        "L 405.1 623.4 L 411.8 632.2 L 418.9 640.5 L 426.5 648.5 L 434.5 656.1 L 442.8 663.2 " +
        "L 451.6 669.9 L 460.6 676.1 L 470.0 681.9 L 479.7 687.1 L 489.6 691.8 L 499.7 696.1 " +
        "L 510.1 699.7 L 520.6 702.8 L 531.3 705.4 L 542.1 707.4 L 553.0 708.8 L 564.0 709.7 " +
        "L 575.0 710.0 L 586.0 709.7 L 597.0 708.8 L 607.9 707.4 L 618.7 705.4 L 629.4 702.8 " +
        "L 639.9 699.7 L 650.3 696.1 L 660.4 691.8 L 670.3 687.1 L 680.0 681.9 L 689.4 676.1 " +
        "L 698.4 669.9"
