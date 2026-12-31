package dev.myapps.store

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Keeps a download running after Hatch leaves the screen. */
class TransferService : Service() {
    companion object {
        const val START = "start"
        const val CANCEL = "cancel"
        const val APP_ID = "app"

        fun start(context: Context, id: String) {
            context.startForegroundService(Intent(context, TransferService::class.java).setAction(START).putExtra(APP_ID, id))
        }
    }

    private val scope: CoroutineScope = MainScope()
    private var work: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == CANCEL) {
            Transfers.cancelled = true
            if (work?.isActive != true) stopSelf()
            return START_NOT_STICKY
        }
        val catalog = Catalog(applicationContext)
        val app = catalog.remembered().firstOrNull { it.id == intent?.getStringExtra(APP_ID) }
        // Android requires the notification promptly, even if there turns out to be nothing to do.
        foreground(app?.name ?: "app")
        if (work?.isActive == true) return START_NOT_STICKY
        if (app == null) {
            stop()
            return START_NOT_STICKY
        }

        Transfers.cancelled = false
        Transfers.finished = null
        Transfers.failed = null
        Transfers.dropped = null
        val wasInstalled = runCatching { packageManager.getPackageInfo(app.packageName, 0) }.isSuccess
        Transfers.current = Transfer(app.id, total = app.size, wasInstalled = wasInstalled)
        Notices.answered(this, app.id)

        work = scope.launch {
            // Without this the processor may sleep once the screen is off.
            val awake = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "hatch:download")
            awake.acquire(60 * 60 * 1000L)
            val ticker = launch {
                val manager = getSystemService(NotificationManager::class.java)
                while (isActive) {
                    delay(500)
                    Transfers.current?.let { manager.notify(Notices.DOWNLOAD, Notices.downloading(this@TransferService, app.name, it)) }
                }
            }
            try {
                withContext(Dispatchers.IO) { downloadAndInstall(applicationContext, catalog, app) }
            } catch (e: CancellationException) {
                Transfers.dropped = app.id
                Transfers.current = null
            } catch (e: Exception) {
                val unreachable = e is SocketException || e is SocketTimeoutException || e is UnknownHostException
                val reason = if (unreachable) "Can't reach the laptop." else e.message ?: "Something went wrong."
                Transfers.fail(if (unreachable) "Lost the laptop" else "Download failed")
                Notices.failed(applicationContext, app.id, app.name, reason)
            } finally {
                ticker.cancel()
                if (awake.isHeld) awake.release()
                stop()
            }
        }
        return START_NOT_STICKY
    }

    private fun foreground(name: String) {
        val notice = Notices.downloading(this, name, Transfers.current)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(Notices.DOWNLOAD, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(Notices.DOWNLOAD, notice)
        }
    }

    private fun stop() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** Android 15 limits how long this kind of service may run each day. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        Transfers.cancelled = true
        stop()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
