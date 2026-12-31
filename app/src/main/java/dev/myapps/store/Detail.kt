package dev.myapps.store

import android.graphics.Bitmap
import android.text.format.DateFormat
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Date
import kotlin.math.PI
import kotlin.math.sin

/** The average of the icon's colourful pixels, for the light behind it. */
private fun tint(bitmap: Bitmap?): Color {
    if (bitmap == null) return Color.Transparent
    var r = 0L
    var g = 0L
    var b = 0L
    var n = 0
    val hsv = FloatArray(3)
    for (x in 0 until bitmap.width step (bitmap.width / 24).coerceAtLeast(1)) {
        for (y in 0 until bitmap.height step (bitmap.height / 24).coerceAtLeast(1)) {
            val pixel = bitmap.getPixel(x, y)
            android.graphics.Color.colorToHSV(pixel, hsv)
            if (android.graphics.Color.alpha(pixel) < 200 || hsv[1] < 0.3f || hsv[2] < 0.3f) continue
            r += android.graphics.Color.red(pixel)
            g += android.graphics.Color.green(pixel)
            b += android.graphics.Color.blue(pixel)
            n++
        }
    }
    return if (n == 0) Muted else Color((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
}

@Composable
fun Detail(catalog: Catalog, entry: Entry, link: Link, onBack: () -> Unit, onAct: (Entry) -> Unit) {
    val app = entry.app
    val context = LocalContext.current
    val transfer = Transfers.current?.takeIf { it.id == app.id }
    val failure = Transfers.failed?.takeIf { it.id == app.id }
    val icon = rememberIcon(catalog, app.id, link)
    val glow = remember(icon) { tint(icon) }

    // Only an install that finishes while this page is open is celebrated.
    val before = remember { Transfers.finished }
    val finished = Transfers.finished
    val burst = remember { Animatable(0f) }
    LaunchedEffect(finished) {
        if (finished != before && finished?.first == app.id) {
            burst.snapTo(0f)
            burst.animateTo(1f, tween(520, easing = EaseOut))
        }
    }

    Box(Modifier.fillMaxSize()) {
        val light = remember { Animatable(0f) }
        LaunchedEffect(Unit) { light.animateTo(1f, tween(600, easing = EaseOut)) }
        Box(
            Modifier.fillMaxWidth().height(280.dp).drawBehind {
                drawRect(
                    Brush.radialGradient(listOf(glow.copy(alpha = 0.35f * light.value), Color.Transparent), Offset(size.width * 0.25f, size.height * 0.35f), size.width * 0.55f),
                )
            },
        )
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Text("←", Modifier.press(onClick = onBack).padding(vertical = 10.dp).arrive(0), fontSize = 22.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(90.dp), contentAlignment = Alignment.Center) {
                    // Sparks like the three rays on the Hatch icon.
                    Canvas(Modifier.fillMaxSize()) {
                        val at = burst.value
                        if (at <= 0f || at >= 1f) return@Canvas
                        for (angle in listOf(-150f, -90f, -30f, 30f, 90f, 150f)) {
                            rotate(angle + 90f) {
                                val y = center.y - (46.dp.toPx() + 32.dp.toPx() * at)
                                drawLine(Color(0xFFFFB27A).copy(alpha = 1f - at), Offset(center.x, y), Offset(center.x, y - 12.dp.toPx()), 4.dp.toPx(), StrokeCap.Round)
                            }
                        }
                    }
                    val wobble = if (transfer?.installing == true) rememberCycle(560).value else 0f
                    AppIcon(
                        icon, 90.dp,
                        Modifier.graphicsLayer {
                            rotationZ = 5f * sin(wobble * 2f * PI.toFloat())
                            val pop = 1f + 0.14f * sin(PI.toFloat() * burst.value)
                            scaleX = pop; scaleY = pop
                        }.sharedIcon(app.id),
                    )
                }
                Column(Modifier.padding(start = 18.dp).arrive(1)) {
                    Text(app.name, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Text(app.packageName, fontSize = 12.sp, color = Muted)
                }
            }
            Row(Modifier.padding(vertical = 18.dp).arrive(2)) {
                listOf("Installed" to (entry.installed?.versionName ?: "—"), "Size" to megabytes(app.size), "Built" to DateFormat.format("d MMM", Date(app.built)).toString())
                    .forEach { (title, value) ->
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(value, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text(title, fontSize = 12.sp, color = Muted)
                        }
                    }
            }
            ActionButton(entry, transfer, failure, Modifier.arrive(3)) { onAct(entry) }
            if (app.notes.isNotEmpty()) {
                Column(Modifier.fillMaxWidth().padding(top = 18.dp).arrive(4).clip(RoundedCornerShape(20.dp)).background(Card).padding(14.dp)) {
                    Text("What’s new", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(app.notes, Modifier.padding(top = 6.dp), fontSize = 14.sp, lineHeight = 22.sp)
                }
            }
            val (status, colour) = when {
                failure != null -> failure.words to Amber
                entry.installed == null -> "Not installed" to Muted
                entry.installed.state == Installed.State.CURRENT -> "Up to date ✓" to Green
                entry.installed.state == Installed.State.NEWER -> "Newer than the laptop's" to Muted
                entry.installed.versionName == app.versionName -> "New build available" to Color(0xFFFFB27A)
                else -> "${app.versionName} available" to Color(0xFFFFB27A)
            }
            val shade by animateColorAsState(colour, tween(220), label = "status")
            Column(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 24.dp).arrive(5).clip(RoundedCornerShape(20.dp)).background(Card).padding(horizontal = 14.dp, vertical = 6.dp)) {
                Fact("Status", status, shade)
                Fact("Built", "${DateFormat.format("d MMM", Date(app.built))}, ${DateFormat.getTimeFormat(context).format(Date(app.built))}")
                Fact("Package", app.packageName)
            }
        }
    }
}

@Composable
private fun Fact(title: String, value: String, colour: Color = Ink) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, fontSize = 13.sp, color = Muted)
        Text(value, Modifier.padding(start = 12.dp), fontSize = 13.sp, color = colour)
    }
}

/** The main button, which fills as the download arrives and turns to moving stripes while Android installs. */
@Composable
private fun ActionButton(entry: Entry, transfer: Transfer?, failure: Failure?, modifier: Modifier, onClick: () -> Unit) {
    val installing = transfer?.installing == true
    val fraction by animateFloatAsState(
        transfer?.let { it.done.toFloat() / it.total.coerceAtLeast(1) } ?: 0f,
        tween(220, easing = LinearEasing), label = "fill",
    )
    val back by animateColorAsState(
        if (transfer != null) Quiet else if (failure != null && action(entry) != "Open") Amber else Blue,
        tween(220), label = "button",
    )
    val shift = if (installing) rememberCycle(700).value else 0f
    // Fades with the button, or the dark label would sit on the dark track.
    val ink by animateColorAsState(if (transfer != null) Color.White else OnBlue, tween(220), label = "label")
    Box(
        modifier.fillMaxWidth().height(52.dp).press(enabled = !installing) { if (transfer != null) Transfers.cancelled = true else onClick() }
            .clip(CircleShape).background(back),
        contentAlignment = Alignment.Center,
    ) {
        if (transfer != null) {
            Canvas(Modifier.fillMaxSize()) {
                if (installing) {
                    val step = 28.dp.toPx()
                    drawRect(
                        Brush.linearGradient(
                            0f to Orange, 0.5f to Orange, 0.5f to Pink, 1f to Pink,
                            start = Offset(shift * step, 0f), end = Offset(shift * step + step * 0.8f, step * 0.4f),
                            tileMode = TileMode.Repeated,
                        ),
                    )
                } else {
                    drawRect(Brush.horizontalGradient(listOf(Orange, Pink)), size = Size(size.width * fraction.coerceIn(0f, 1f), size.height))
                }
            }
        }
        val words = when {
            installing -> "Installing…"
            transfer != null -> "Downloading ${(transfer.done * 100 / transfer.total.coerceAtLeast(1))}%   ·   ✕"
            failure != null && action(entry) != "Open" -> "Retry"
            else -> action(entry)
        }
        Text(words, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = ink)
    }
}
