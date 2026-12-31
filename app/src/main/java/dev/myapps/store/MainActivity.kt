@file:OptIn(ExperimentalSharedTransitionApi::class)

package dev.myapps.store

import android.content.Intent
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val catalog by lazy { Catalog(applicationContext) }
    private var apps = emptyList<StoreApp>()
    private var entries by mutableStateOf(emptyList<Entry>())
    private var link by mutableStateOf(Link.CHECKING)
    private var selected by mutableStateOf<String?>(null)
    private var offline by mutableStateOf(false)
    private var pulled by mutableStateOf(false)
    private var filter by mutableStateOf(Filter.ALL)
    private var query by mutableStateOf<String?>(null)
    private var refreshing: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        super.onCreate(savedInstanceState)
        apps = catalog.remembered()
        setContent {
            MaterialTheme(darkColorScheme(primary = Blue, onPrimary = OnBlue, background = Page, surface = Page)) {
                Surface(Modifier.fillMaxSize(), color = Page, contentColor = Ink) { Screen() }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        Notices.visible = true
    }

    override fun onStop() {
        super.onStop()
        Notices.visible = false
        Notices.postReady(applicationContext)
    }

    override fun onResume() {
        super.onResume()
        refresh()
        // A dialog opened just now is still waiting for its answer.
        if (Notices.showPending(applicationContext)) return
        // If Android never answers, for instance after leaving its dialog, don't stay on "Installing".
        val waiting = Transfers.current?.takeIf { it.installing } ?: return
        lifecycleScope.launch {
            delay(20_000)
            if (Transfers.current == waiting) {
                Transfers.current = null
                Notices.answered(applicationContext, waiting.id)
            }
        }
    }

    private fun refresh() {
        refreshing?.cancel()
        refreshing = lifecycleScope.launch {
            link = Link.CHECKING
            compare()
            val fetched = withContext(Dispatchers.IO) { runCatching { catalog.fetch() } }
            fetched.onSuccess { apps = it }
            compare()
            link = if (fetched.isSuccess) Link.ONLINE else Link.OFFLINE
            // Kept through the next check, so that retrying stays on the offline screen.
            offline = fetched.isFailure
        }
    }

    private suspend fun compare() {
        entries = withContext(Dispatchers.IO) { apps.map { Entry(it, catalog.installed(it)) } }
    }

    private fun install(app: StoreApp) {
        if (Transfers.current != null) return
        if (!packageManager.canRequestPackageInstalls()) {
            Toast.makeText(this, "Allow Hatch to install apps, then tap again", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            return
        }
        // Asked once; the download goes ahead either way.
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        }
        TransferService.start(this, app.id)
    }

    private fun launch(app: StoreApp) {
        packageManager.getLaunchIntentForPackage(app.packageName)?.let(::startActivity)
    }

    @Composable
    private fun Screen() {
        // Re-read what is installed once an install finishes.
        LaunchedEffect(Transfers.finished) { compare() }
        val list = rememberLazyListState()
        val entry = entries.firstOrNull { it.app.id == selected }
        BackHandler(enabled = entry == null && query != null) { query = null }
        BackHandler(enabled = entry != null) { selected = null }
        SharedTransitionLayout(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            AnimatedContent(
                targetState = entry?.app?.id,
                transitionSpec = { fadeIn(tween(220, easing = EaseOut)) togetherWith fadeOut(tween(150)) },
                label = "screen",
            ) { id ->
                CompositionLocalProvider(LocalShared provides (this@SharedTransitionLayout to this@AnimatedContent)) {
                    val shown = entries.firstOrNull { it.app.id == id }
                    if (shown != null) {
                        Detail(catalog, shown, link, onBack = { selected = null }, onAct = ::act)
                    } else {
                        Home(
                            HomeState(
                                catalog, entries, link, offline, filter, query, pulled, list,
                                onFilter = { filter = it },
                                onQuery = { query = it },
                                onPull = { pulled = true; refresh() },
                                onRetry = ::refresh,
                                onSelect = { selected = it.app.id },
                                onAct = ::act,
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun act(entry: Entry) = if (action(entry) == "Open") launch(entry.app) else install(entry.app)
}
