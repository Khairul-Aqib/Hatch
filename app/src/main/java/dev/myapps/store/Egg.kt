package dev.myapps.store

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The hatching egg, drawn from its layers.
 *
 * [peek] is how far the tile is out of the shell (0 to 1), [rock] the shell's tilt in degrees and
 * [rays] how strongly the three rays show. All are read while drawing, so animating them is cheap.
 */
@Composable
fun Egg(
    size: Dp,
    modifier: Modifier = Modifier,
    peek: () -> Float = { 1f },
    rock: () -> Float = { 0f },
    rays: () -> Float = { 1f },
) {
    val shell = ImageBitmap.imageResource(R.drawable.egg_shell)
    val tile = ImageBitmap.imageResource(R.drawable.egg_tile)
    val front = ImageBitmap.imageResource(R.drawable.egg_front)
    val light = ImageBitmap.imageResource(R.drawable.egg_rays)
    Canvas(modifier.size(size)) {
        // The art has a margin, which is cropped away here.
        val width = this.size.width * 1254f / 1130f
        val left = (this.size.width - width) / 2f
        val top = -62f / 1254f * width
        fun DrawScope.layer(image: ImageBitmap, alpha: Float = 1f) = drawImage(
            image,
            dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
            dstSize = IntSize(width.roundToInt(), width.roundToInt()),
            alpha = alpha.coerceIn(0f, 1f),
        )
        layer(light, rays())
        rotate(rock(), Offset(this.size.width / 2f, this.size.height * 0.95f)) {
            layer(shell)
            val out = peek().coerceIn(0f, 1f)
            translate(top = (1f - out) * width * 0.24f) {
                scale(0.72f + 0.28f * out, Offset(left + width * 0.5f, top + width * 0.49f)) {
                    layer(tile, out * 8f)
                }
            }
            layer(front)
        }
    }
}

/** A repeating 0 to 1 clock. */
@Composable
fun rememberCycle(millis: Int): State<Float> =
    rememberInfiniteTransition(label = "cycle").animateFloat(
        0f, 1f, infiniteRepeatable(tween(millis, easing = LinearEasing)), label = "phase",
    )

/** An egg working on something: the tile bobs and the shell rattles. */
@Composable
fun BusyEgg(size: Dp, modifier: Modifier = Modifier) {
    val phase by rememberCycle(900)
    Egg(
        size, modifier,
        peek = { 0.25f + 0.55f * sin(PI.toFloat() * phase) },
        rock = { 6f * sin(phase * 4f * PI.toFloat()) * (1f - phase) },
        rays = { 0f },
    )
}

/** An egg with nothing to hatch: closed, and rocking slowly. */
@Composable
fun SleepingEgg(size: Dp, modifier: Modifier = Modifier) {
    val phase by rememberCycle(2600)
    Egg(size, modifier, peek = { 0f }, rock = { 2f * sin(phase * 2f * PI.toFloat()) }, rays = { 0f })
}

/** The egg beside the name, which rocks while Hatch is checking. */
@Composable
fun HeaderEgg(checking: Boolean) {
    if (!checking) {
        Egg(46.dp)
        return
    }
    val phase by rememberCycle(700)
    Egg(
        46.dp,
        Modifier.graphicsLayer {
            rotationZ = 9f * sin(phase * 2f * PI.toFloat())
            transformOrigin = TransformOrigin(0.5f, 0.95f)
        },
    )
}
