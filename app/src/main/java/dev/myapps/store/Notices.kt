package dev.myapps.store

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.widget.Toast

/** What Hatch says in the notification shade, and the install dialog it is holding on to. */
object Notices {
    const val DOWNLOAD = 1
    private const val RESULT = 2
    private const val PROGRESS_CHANNEL = "downloads"
    private const val RESULT_CHANNEL = "results"

    /** Android only lets Hatch open a dialog while its screen is showing. */
    var visible = false

    /** Android's install dialog, kept until it is answered. */
    private var confirm: Intent? = null
    private var confirmApp: Pair<String, String>? = null
    private var shown = false

    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

    private fun builder(context: Context, channel: String): Notification.Builder {
        manager(context).createNotificationChannels(
            listOf(
                NotificationChannel(PROGRESS_CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(RESULT_CHANNEL, "Ready to install and failures", NotificationManager.IMPORTANCE_HIGH),
            ),
        )
        return Notification.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setColor(0xFF8AB4FF.toInt())
    }

    private fun openHatch(context: Context) = PendingIntent.getActivity(
        context, 0,
        context.packageManager.getLaunchIntentForPackage(context.packageName),
        PendingIntent.FLAG_IMMUTABLE,
    )

    fun downloading(context: Context, name: String, transfer: Transfer?): Notification {
        val cancel = PendingIntent.getService(
            context, 0,
            Intent(context, TransferService::class.java).setAction(TransferService.CANCEL),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val installing = transfer?.installing == true
        return builder(context, PROGRESS_CHANNEL)
            .setContentTitle(if (installing) "Installing $name" else "Downloading $name")
            .setContentText(transfer?.takeUnless { installing }?.let(::progressText))
            .setProgress(1000, transfer?.let { (it.done * 1000 / it.total.coerceAtLeast(1)).toInt() } ?: 0, installing)
            .setContentIntent(openHatch(context))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .apply { if (!installing) addAction(Notification.Action.Builder(null, "Cancel", cancel).build()) }
            .build()
    }

    /** Opens Android's dialog now if Hatch is showing, and otherwise asks for a tap. */
    fun askToInstall(context: Context, id: String, name: String, dialog: Intent) {
        confirm = dialog.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        confirmApp = id to name
        shown = false
        if (visible) showPending(context) else postReady(context)
    }

    /** Called when Hatch comes to the screen: opens a dialog that has not been seen yet. */
    fun showPending(context: Context): Boolean {
        val dialog = confirm ?: return false
        if (shown) return false
        shown = true
        confirmApp?.let { clearResult(context, it.first) }
        context.startActivity(dialog)
        return true
    }

    /** Called when Hatch leaves the screen with the dialog still unanswered. */
    fun postReady(context: Context) {
        val dialog = confirm ?: return
        val (id, name) = confirmApp ?: return
        val tap = PendingIntent.getActivity(
            context, id.hashCode(), dialog,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        post(
            context, id,
            builder(context, RESULT_CHANNEL).setContentTitle("$name is ready to install")
                .setContentText("Tap to install.").setContentIntent(tap).setAutoCancel(true),
        )
    }

    /** Android has answered, or Hatch has given up waiting. */
    fun answered(context: Context, id: String) {
        if (confirmApp?.first == id) {
            confirm = null
            confirmApp = null
        }
        clearResult(context, id)
    }

    /** A toast while Hatch is showing, a notification when it is not. */
    fun failed(context: Context, id: String, name: String, reason: String, canRetry: Boolean = true) {
        if (visible) {
            Toast.makeText(context, reason, Toast.LENGTH_LONG).show()
            return
        }
        val notice = builder(context, RESULT_CHANNEL).setContentTitle("Could not install $name")
            .setContentText(reason).setStyle(Notification.BigTextStyle().bigText(reason))
            .setContentIntent(openHatch(context)).setAutoCancel(true)
        if (canRetry) {
            val retry = PendingIntent.getForegroundService(
                context, id.hashCode(),
                Intent(context, TransferService::class.java).setAction(TransferService.START)
                    .putExtra(TransferService.APP_ID, id),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            notice.addAction(Notification.Action.Builder(null, "Try again", retry).build())
        }
        post(context, id, notice)
    }

    fun clearResult(context: Context, id: String) = manager(context).cancel(id, RESULT)

    private fun post(context: Context, id: String, notice: Notification.Builder) =
        manager(context).notify(id, RESULT, notice.build())
}
