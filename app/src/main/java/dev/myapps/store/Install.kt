package dev.myapps.store

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import kotlin.coroutines.cancellation.CancellationException

data class Transfer(
    val id: String,
    val done: Long = 0,
    val total: Long,
    val bytesPerSecond: Long = 0,
    val installing: Boolean = false,
    val wasInstalled: Boolean,
)

/** A download or install that did not finish, kept so that the app can offer it again. */
data class Failure(val id: String, val fraction: Float, val words: String)

/** The one download or install in progress. Shared so that Android's answer can reach the screen. */
object Transfers {
    var current by mutableStateOf<Transfer?>(null)
    /** The app that has just finished, and what to say about it. */
    var finished by mutableStateOf<Pair<String, String>?>(null)
    var failed by mutableStateOf<Failure?>(null)
    /** The app whose download was last cancelled. */
    var dropped by mutableStateOf<String?>(null)
    @Volatile var cancelled = false

    /** Ends the current transfer, remembering how far it got. */
    fun fail(words: String) {
        current?.let { failed = Failure(it.id, it.done.toFloat() / it.total.coerceAtLeast(1), words) }
        current = null
    }

    fun succeeded() {
        val done = current ?: return
        finished = done.id to if (done.wasInstalled) "Updated just now" else "Installed just now"
        current = null
    }
}

fun progressText(transfer: Transfer): String {
    if (transfer.installing) return "Installing…"
    val speed = if (transfer.bytesPerSecond > 0) " · %.1f MB/s".format(transfer.bytesPerSecond / 1e6) else ""
    return "${(transfer.done + 500_000) / 1_000_000} of ${(transfer.total + 500_000) / 1_000_000} MB$speed"
}

/** Downloads an APK, checks it arrived intact, and hands it to Android to install. */
fun downloadAndInstall(context: Context, catalog: Catalog, app: StoreApp) {
    val file = File(context.cacheDir, "${app.id}.apk")
    try {
        catalog.open("/apk/${app.id}").inputStream.use { input ->
            file.outputStream().use { output ->
                val buffer = ByteArray(1 shl 16)
                var done = 0L
                val started = SystemClock.elapsedRealtime()
                var shown = started
                while (true) {
                    if (Transfers.cancelled) throw CancellationException()
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    done += read
                    val now = SystemClock.elapsedRealtime()
                    if (now - shown >= 200) {
                        shown = now
                        Transfers.current = Transfers.current?.copy(done = done, bytesPerSecond = done * 1000 / (now - started))
                    }
                }
            }
        }
        check(sha256(file.inputStream()) == app.sha256) { "The download didn't match. Refresh and try again." }
        if (Transfers.cancelled) throw CancellationException()
        Transfers.current = Transfers.current?.copy(done = app.size, installing = true)

        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(app.packageName)
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("apk", 0, file.length()).use { output ->
                file.inputStream().use { it.copyTo(output) }
                session.fsync(output)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val answer = Intent(context, InstallReceiver::class.java).putExtra("app", app.id).putExtra("name", app.name)
            val result = PendingIntent.getBroadcast(context, id, answer, flags)
            session.commit(result.intentSender)
        }
    } finally {
        file.delete()
    }
}

class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("app") ?: return
        val name = intent.getStringExtra("name") ?: id
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
            Notices.askToInstall(context, id, name, confirm)
            return
        }
        Notices.answered(context, id)
        when (status) {
            PackageInstaller.STATUS_SUCCESS -> Transfers.succeeded()
            PackageInstaller.STATUS_FAILURE_ABORTED -> Transfers.current = null
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> {
                Transfers.fail("Android refused this update")
                Notices.failed(
                    context, id, name,
                    "Android refused this update. The copy on your phone may be signed with another key. " +
                        "Uninstalling it deletes its data, so back up first.",
                    canRetry = false,
                )
            }
            else -> {
                Transfers.fail("Install failed")
                Notices.failed(context, id, name, "Install failed: " + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
            }
        }
    }
}
