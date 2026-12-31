@file:OptIn(ExperimentalSharedTransitionApi::class)

package dev.myapps.store

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

val Page = Color(0xFF111316)
val Card = Color(0xFF1A1D22)
val Ink = Color(0xFFECEDF0)
val Muted = Color(0xFF9AA0A8)
val Blue = Color(0xFF8AB4FF)
val OnBlue = Color(0xFF0B1220)
val Quiet = Color(0xFF2A2F37)
val Field = Color(0xFF22262D)
val Orange = Color(0xFFFF9A3D)
val Pink = Color(0xFFFF3D7F)
val Coral = Color(0xFFFF7A5C)
val Green = Color(0xFF5FD08A)
val Amber = Color(0xFFF0A35E)

val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
val EaseInOut = CubicBezierEasing(0.77f, 0f, 0.175f, 1f)
val Drawer = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

data class Entry(val app: StoreApp, val installed: Installed?)

enum class Link { CHECKING, ONLINE, OFFLINE }

fun megabytes(bytes: Long) = "${(bytes + 500_000) / 1_000_000} MB"

fun action(entry: Entry) = when (entry.installed?.state) {
    null -> "Install"
    Installed.State.OUTDATED -> "Update"
    else -> "Open"
}

fun summary(entry: Entry): String {
    val app = entry.app
    val installed = entry.installed ?: return "${app.versionName} · ${megabytes(app.size)}"
    return when (installed.state) {
        Installed.State.CURRENT -> "${app.versionName} · up to date"
        Installed.State.NEWER -> "${installed.versionName} · newer than the laptop's"
        Installed.State.OUTDATED -> {
            val version = if (installed.versionName == app.versionName) "${app.versionName} · new build"
            else "${installed.versionName} → ${app.versionName}"
            "$version · ${megabytes(app.size)}"
        }
    }
}

/** The two screens an icon travels between. */
val LocalShared = compositionLocalOf<Pair<SharedTransitionScope, AnimatedVisibilityScope>?> { null }

@Composable
fun Modifier.sharedIcon(id: String): Modifier {
    val (transition, visibility) = LocalShared.current ?: return this
    return with(transition) {
        this@sharedIcon.sharedElement(
            rememberSharedContentState("icon-$id"),
            visibility,
            boundsTransform = BoundsTransform { from, to -> tween(if (to.width > from.width) 340 else 280, easing = Drawer) },
        )
    }
}

@Composable
fun rememberIcon(catalog: Catalog, id: String, key: Any?): Bitmap? =
    remember(id, key) { BitmapFactory.decodeFile(catalog.iconFile(id).path) }

@Composable
fun AppIcon(bitmap: Bitmap?, size: Dp, modifier: Modifier = Modifier) {
    val image = remember(bitmap) { bitmap?.asImageBitmap() }
    Box(modifier.size(size).clip(RoundedCornerShape(size * 0.27f)).background(Quiet)) {
        if (image != null) Image(image, null, Modifier.fillMaxSize())
    }
}

/** Clickable, and gives a little under the finger. */
fun Modifier.press(enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, tween(120, easing = EaseOut), label = "press")
    graphicsLayer { scaleX = scale; scaleY = scale }.clickable(source, null, enabled, onClick = onClick)
}

/** Fades up into place, each later item a moment after the one before. */
fun Modifier.arrive(index: Int): Modifier = composed {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(60L + index * 40L)
        shown.animateTo(1f, tween(240, easing = EaseOut))
    }
    graphicsLayer {
        alpha = shown.value
        translationY = (1f - shown.value) * 12.dp.toPx()
    }
}

@Composable
fun Pill(text: String, main: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.press(onClick = onClick).clip(RoundedCornerShape(20.dp)).background(if (main) Blue else Quiet)
            .defaultMinSize(minWidth = 76.dp).padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (main) OnBlue else Ink)
    }
}
