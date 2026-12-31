@file:OptIn(ExperimentalMaterial3Api::class)

package dev.myapps.store

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Date
import kotlinx.coroutines.delay

enum class Filter(val label: String) { ALL("All"), UPDATES("Updates"), INSTALLED("Installed"), MISSING("Not installed") }

/** What the home screen shows and what it can do. */
class HomeState(
    val catalog: Catalog,
    val entries: List<Entry>,
    val link: Link,
    /** The laptop could not be reached the last time it was tried. */
    val offline: Boolean,
    val filter: Filter,
    /** What is typed in the search field, or null when not searching. */
    val query: String?,
    val pulled: Boolean,
    val list: LazyListState,
    val onFilter: (Filter) -> Unit,
    val onQuery: (String?) -> Unit,
    val onPull: () -> Unit,
    val onRetry: () -> Unit,
    val onSelect: (Entry) -> Unit,
    val onAct: (Entry) -> Unit,
)

private enum class Part { ONLY, FIRST, MIDDLE, LAST }

@Composable
fun Home(state: HomeState) {
    val searching = state.query != null
    Column(Modifier.fillMaxSize()) {
        AnimatedVisibility(!searching, enter = fadeIn(tween(220)) + expandVertically(tween(300, easing = Drawer)), exit = fadeOut(tween(120)) + shrinkVertically(tween(300, easing = Drawer))) {
            Header(state.link)
        }
        // Stays in place while the first load or the offline screen is up: there is nothing to search then.
        if (state.entries.isNotEmpty() && !state.offline) {
            SearchField(state.query, state.onQuery)
            AnimatedVisibility(!searching, enter = fadeIn() + expandVertically(), exit = fadeOut(tween(120)) + shrinkVertically()) {
                Chips(state)
            }
        }
        var hatched by remember { mutableStateOf(state.entries.isNotEmpty()) }
        LaunchedEffect(state.entries.isNotEmpty()) {
            if (state.entries.isNotEmpty() && !hatched) {
                delay(260)
                hatched = true
            }
        }
        when {
            state.offline -> Offline(state)
            !hatched && (state.link == Link.CHECKING || state.entries.isNotEmpty()) -> Loading(state.entries.isNotEmpty())
            else -> Apps(state)
        }
    }
}

@Composable
private fun Header(link: Link) {
    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 16.dp, top = 12.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        HeaderEgg(link == Link.CHECKING)
        Text(
            "Hatch", Modifier.padding(start = 10.dp).weight(1f),
            style = TextStyle(brush = Brush.horizontalGradient(listOf(Orange, Pink)), fontSize = 29.sp, fontWeight = FontWeight.ExtraBold),
        )
        val (back, ink, words) = when (link) {
            Link.CHECKING -> Triple(Field, Color(0xFFB4B8C2), "Checking")
            Link.ONLINE -> Triple(Color(0xFF173227), Color(0xFF7EE2A8), "Connected")
            Link.OFFLINE -> Triple(Color(0xFF33261A), Amber, "Offline")
        }
        Row(Modifier.clip(CircleShape).background(back).padding(horizontal = 11.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(ink))
            Text(words, Modifier.padding(start = 6.dp), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ink)
        }
    }
}

@Composable
private fun SearchField(query: String?, onQuery: (String?) -> Unit) {
    val focus = remember { FocusRequester() }
    val searching = query != null
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(CircleShape).background(Field)
            .border(1.dp, if (searching) Blue else Color.Transparent, CircleShape)
            .press(enabled = !searching) { onQuery("") }
            .padding(horizontal = 18.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (searching) {
            Text("←", Modifier.press { onQuery(null) }.padding(end = 12.dp), fontSize = 16.sp, color = Muted)
            BasicTextField(
                query.orEmpty(), { onQuery(it) },
                Modifier.weight(1f).focusRequester(focus),
                singleLine = true,
                textStyle = TextStyle(color = Ink, fontSize = 15.sp),
                cursorBrush = SolidColor(Blue),
            )
            if (!query.isNullOrEmpty()) Text("✕", Modifier.press { onQuery("") }.padding(start = 12.dp), fontSize = 14.sp, color = Muted)
            LaunchedEffect(Unit) { focus.requestFocus() }
        } else {
            Text("⌕   Search apps", fontSize = 14.sp, color = Muted)
        }
    }
}

@Composable
private fun Chips(state: HomeState) {
    val updates = state.entries.count { it.installed?.state == Installed.State.OUTDATED }
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Filter.entries.forEach {
            val on = it == state.filter
            val words = if (it == Filter.UPDATES && updates > 0) "${it.label} $updates" else it.label
            Text(
                words,
                Modifier.press { state.onFilter(it) }.clip(RoundedCornerShape(9.dp)).background(if (on) Ink else Page)
                    .border(1.dp, if (on) Ink else Color(0xFF343A44), RoundedCornerShape(9.dp))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                fontSize = 12.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, color = if (on) Page else Ink,
            )
        }
    }
}

private fun matches(app: StoreApp, query: String) =
    app.name.contains(query, ignoreCase = true) || app.notes.contains(query, ignoreCase = true)

@Composable
private fun Apps(state: HomeState) {
    val query = state.query.orEmpty().trim()
    val pool = if (query.isEmpty()) state.entries else state.entries.filter { matches(it.app, query) }
    val filter = if (state.query == null) state.filter else Filter.ALL
    val updates = pool.filter { it.installed?.state == Installed.State.OUTDATED }.takeIf { filter == Filter.ALL || filter == Filter.UPDATES }.orEmpty()
    val current = pool.filter { it.installed != null && (filter == Filter.INSTALLED || it.installed.state != Installed.State.OUTDATED) }
        .takeIf { filter == Filter.ALL || filter == Filter.INSTALLED }.orEmpty()
    val missing = pool.filter { it.installed == null }.takeIf { filter == Filter.ALL || filter == Filter.MISSING }.orEmpty()

    val pull = rememberPullToRefreshState()
    val refreshing = state.pulled && state.link == Link.CHECKING
    // The egg hatches for a moment once the list has arrived.
    val landed = remember { Animatable(0f) }
    var was by remember { mutableStateOf(false) }
    LaunchedEffect(refreshing) {
        if (was && !refreshing) {
            landed.animateTo(1f, tween(200, easing = EaseOut))
            delay(200)
            landed.animateTo(0f, tween(200))
        }
        was = refreshing
    }
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = state.onPull,
        state = pull,
        // The list slides down with the pull, and must not spill past the screen.
        modifier = Modifier.fillMaxSize().clipToBounds(),
        indicator = {
            Box(Modifier.align(Alignment.TopCenter).padding(top = 6.dp).graphicsLayer { alpha = (pull.distanceFraction * 1.6f).coerceIn(0f, 1f) }) {
                if (refreshing) BusyEgg(58.dp)
                else Egg(58.dp, peek = { maxOf(pull.distanceFraction * 0.6f, landed.value) }, rays = { landed.value })
            }
        },
    ) {
        LazyColumn(
            Modifier.fillMaxSize().graphicsLayer { translationY = pull.distanceFraction.coerceIn(0f, 1.2f) * 70.dp.toPx() },
            state = state.list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 24.dp),
        ) {
            fun section(key: String, title: String, apps: List<Entry>, card: Boolean) {
                if (apps.isEmpty()) return
                item(key) { SectionTitle(title, if (card) Part.FIRST else null, Modifier.animateItem()) }
                apps.forEachIndexed { i, entry ->
                    item(entry.app.id) {
                        val part = if (!card) null else if (i == apps.lastIndex) Part.LAST else Part.MIDDLE
                        AppRow(state, entry, query, Modifier.animateItem().inCard(part))
                    }
                }
            }
            if (state.query != null) {
                val found = updates.size + current.size + missing.size
                item("found") {
                    if (query.isNotEmpty() && found == 0) NothingFound(query) { state.onQuery("") }
                    else if (query.isNotEmpty()) SectionTitle(if (found == 1) "1 result" else "$found results", null, Modifier.animateItem())
                }
            }
            section("updates", if (updates.size == 1) "1 update" else "${updates.size} updates", updates, card = state.query == null)
            section("installed", "Installed", current, card = false)
            section("missing", "Not installed", missing, card = false)
            if (state.query == null && updates.isEmpty() && current.isEmpty() && missing.isEmpty() && state.entries.isNotEmpty()) {
                item("none") {
                    Text(
                        if (filter == Filter.UPDATES) "Everything is up to date." else "No apps here.",
                        Modifier.fillMaxWidth().padding(top = 40.dp).animateItem(), color = Muted, fontSize = 14.sp, textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

private fun Modifier.inCard(part: Part?): Modifier {
    if (part == null) return this
    val top = if (part == Part.FIRST || part == Part.ONLY) 20.dp else 0.dp
    val bottom = if (part == Part.LAST || part == Part.ONLY) 20.dp else 0.dp
    return clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)).background(Card).padding(horizontal = 10.dp)
}

@Composable
private fun SectionTitle(text: String, part: Part?, modifier: Modifier) {
    Box(modifier.fillMaxWidth().padding(top = 8.dp).inCard(part)) {
        Text(
            text, Modifier.padding(top = if (part != null) 14.dp else 6.dp, bottom = 4.dp, start = if (part != null) 4.dp else 0.dp),
            fontSize = if (part != null) 15.sp else 13.sp, color = if (part != null) Ink else Muted, fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun NothingFound(query: String, onClear: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 40.dp).arrive(0), horizontalAlignment = Alignment.CenterHorizontally) {
        SleepingEgg(96.dp)
        Text("No app matches “$query”", Modifier.padding(top = 18.dp), fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        Text("Only apps your laptop serves show up here.", Modifier.padding(top = 6.dp, bottom = 16.dp), color = Muted, fontSize = 12.sp)
        Pill("Clear search", main = false, onClick = onClear)
    }
}

@Composable
private fun AppRow(state: HomeState, entry: Entry, query: String, modifier: Modifier, offline: Boolean = false) {
    val app = entry.app
    val transfer = Transfers.current?.takeIf { it.id == app.id }
    val failure = Transfers.failed?.takeIf { it.id == app.id }
    val done = Transfers.finished?.takeIf { it.first == app.id }?.second
    val shake = remember { Animatable(0f) }
    LaunchedEffect(failure) {
        if (failure != null) shake.animateTo(0f, keyframes {
            durationMillis = 360
            -6f at 50; 6f at 130; -4f at 210; 3f at 290
        })
    }
    Box(modifier) {
        Row(
            Modifier.fillMaxWidth().graphicsLayer { translationX = shake.value.dp.toPx() }
                .press(enabled = !offline) { state.onSelect(entry) }.padding(vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RingedIcon(state, app, transfer, failure, done != null)
            Column(Modifier.weight(1f).padding(start = 9.dp, end = 10.dp)) {
                Text(highlight(app.name, query), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                val inNotes = query.isNotEmpty() && !app.name.contains(query, ignoreCase = true)
                val words = when {
                    transfer != null -> progressText(transfer)
                    failure != null -> failure.words
                    Transfers.dropped == app.id -> "Cancelled"
                    offline -> "${entry.installed?.versionName} installed"
                    done != null -> done
                    inNotes -> highlight("What's new: " + app.notes.substring(app.notes.indexOf(query, ignoreCase = true).coerceAtLeast(0)), query)
                    else -> summary(entry)
                }
                if (words is androidx.compose.ui.text.AnnotatedString) Text(words, fontSize = 12.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                else Text(words.toString(), fontSize = 12.sp, color = Muted)
            }
            val button = Modifier.width(78.dp)
            when {
                transfer != null -> Pill(if (transfer.installing) "…" else "✕", main = false, button) { if (!transfer.installing) Transfers.cancelled = true }
                offline -> Pill("Open", main = false, button) { state.onAct(entry) }
                failure != null && action(entry) != "Open" -> Pill("Retry", main = true, button) { state.onAct(entry) }
                else -> Pill(action(entry), main = action(entry) != "Open", button) { state.onAct(entry) }
            }
        }
    }
}

private fun highlight(text: String, query: String) = buildAnnotatedString {
    val at = if (query.isEmpty()) -1 else text.indexOf(query, ignoreCase = true)
    if (at < 0) {
        append(text)
        return@buildAnnotatedString
    }
    append(text.substring(0, at))
    withStyle(SpanStyle(color = Blue)) { append(text.substring(at, at + query.length)) }
    append(text.substring(at + query.length))
}

/** The icon with the download ring around it, and a tick once it is done. */
@Composable
private fun RingedIcon(state: HomeState, app: StoreApp, transfer: Transfer?, failure: Failure?, done: Boolean) {
    val active = transfer != null || failure != null
    val installing = transfer?.installing == true
    val show by animateFloatAsState(if (active) 1f else 0f, tween(if (active) 200 else 260, easing = EaseOut), label = "ring")
    // Falling back to zero makes a cancelled download run backwards as the ring fades.
    val fraction by animateFloatAsState(
        transfer?.let { it.done.toFloat() / it.total.coerceAtLeast(1) } ?: failure?.fraction ?: 0f,
        tween(220, easing = LinearEasing), label = "fraction",
    )
    Box(Modifier.size(62.dp), contentAlignment = Alignment.Center) {
        if (show > 0f) {
            val turn = if (installing) rememberCycle(900).value * 360f else 0f
            Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = show }) {
                val width = 3.dp.toPx()
                val inset = Offset(width, width)
                val arc = Size(size.width - width * 2, size.height - width * 2)
                drawArc(Quiet, 0f, 360f, false, inset, arc, style = Stroke(width))
                drawArc(
                    if (failure != null) Amber else Coral, -90f + turn, if (installing) 108f else 360f * fraction.coerceIn(0f, 1f),
                    false, inset, arc, style = Stroke(width, cap = StrokeCap.Round),
                )
            }
        }
        val shrink = 1f - 0.18f * show
        AppIcon(
            rememberIcon(state.catalog, app.id, state.link), 52.dp,
            Modifier.graphicsLayer { scaleX = shrink; scaleY = shrink }.sharedIcon(app.id),
        )
        if (done && !active) Tick(Modifier.align(Alignment.BottomEnd))
    }
}

@Composable
private fun Tick(modifier: Modifier) {
    val drawn = remember { Animatable(0f) }
    LaunchedEffect(Unit) { drawn.animateTo(1f, tween(450, easing = EaseOut)) }
    Canvas(
        modifier.size(22.dp).graphicsLayer {
            val scale = 0.9f + 0.1f * (drawn.value * 3f).coerceAtMost(1f)
            scaleX = scale; scaleY = scale
        },
    ) {
        val unit = size.width / 22f
        drawCircle(Page, 11f * unit)
        drawCircle(Green, 9.5f * unit)
        val path = Path().apply { moveTo(6f * unit, 11f * unit); lineTo(9.5f * unit, 14.5f * unit); lineTo(16f * unit, 8f * unit) }
        val part = Path()
        PathMeasure().apply { setPath(path, false); getSegment(0f, length * drawn.value, part) }
        drawPath(part, Color(0xFF07210F), style = Stroke(2.5f * unit, cap = StrokeCap.Round))
    }
}

/** The first ever load, before there is a saved list to show. */
@Composable
private fun Loading(arrived: Boolean) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Column(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (arrived) {
                val pop = remember { Animatable(0f) }
                LaunchedEffect(Unit) { pop.animateTo(1f, tween(240, easing = EaseOut)) }
                Egg(120.dp, Modifier.graphicsLayer { val s = 1f + 0.12f * kotlin.math.sin(pop.value * 3.14159f); scaleX = s; scaleY = s }, rays = { pop.value })
            } else {
                BusyEgg(120.dp)
            }
            Text("Looking for your laptop…", Modifier.padding(top = 12.dp, bottom = 16.dp), fontSize = 12.sp, color = Muted)
        }
        val sweep by rememberCycle(1400)
        repeat(4) {
            Row(Modifier.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                @Composable
                fun bone(width: Int, height: Int, round: Int) = Canvas(Modifier.size(width.dp, height.dp).clip(RoundedCornerShape(round.dp))) {
                    val x = -size.width + sweep * size.width * 3f
                    drawRect(Brush.linearGradient(listOf(Card, Color(0xFF2C313A), Card), Offset(x - 60f, 0f), Offset(x + 60f, size.height)))
                }
                bone(50, 50, 14)
                Column(Modifier.padding(start = 13.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    bone(120, 12, 6)
                    bone(170, 10, 5)
                }
                bone(76, 36, 18)
            }
        }
    }
}

@Composable
private fun Offline(state: HomeState) {
    val trying = state.link == Link.CHECKING
    val present = state.entries.filter { it.installed != null }
    val context = LocalContext.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
        item("notice") {
            Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (trying) BusyEgg(150.dp) else SleepingEgg(150.dp)
                Text(if (trying) "Looking again…" else "Can’t reach your laptop", Modifier.padding(top = 18.dp, bottom = 14.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                listOf("Tailscale is on for this phone", "The laptop is awake").forEachIndexed { i, words ->
                    Text(words, Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp).arrive(i).clip(RoundedCornerShape(14.dp)).background(Card).padding(14.dp), fontSize = 14.sp)
                }
                Spacer(Modifier.height(12.dp))
                Pill("Try again", main = true, Modifier.width(130.dp).graphicsLayer { alpha = if (trying) 0.4f else 1f }) { if (!trying) state.onRetry() }
            }
        }
        if (present.isNotEmpty()) {
            item("seen") {
                SectionTitle("Last seen ${DateFormat.getTimeFormat(context).format(Date(state.catalog.lastSeen))}", null, Modifier.padding(top = 8.dp))
            }
            present.forEach { entry -> item(entry.app.id) { AppRow(state, entry, "", Modifier, offline = true) } }
        }
    }
}
