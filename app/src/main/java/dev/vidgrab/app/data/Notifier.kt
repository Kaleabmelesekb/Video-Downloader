package dev.vidgrab.app.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import dev.vidgrab.app.MainActivity
import dev.vidgrab.app.R

object Notifier {
    const val PROGRESS = "progress"
    const val FINISHED = "finished"

    fun channels(ctx: Context) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(PROGRESS, "Downloading", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(FINISHED, "Finished downloads", NotificationManager.IMPORTANCE_DEFAULT))
    }

    fun progress(ctx: Context, active: List<Task>): Notification {
        channels(ctx)
        val running = active.filter { it.status == Status.Running }
        val text = when {
            running.isEmpty() -> "${active.size} waiting"
            running.size == 1 -> running[0].title
            else -> "${running.size} downloads"
        }
        val pct = if (running.isNotEmpty()) (running.map { it.progress }.average() * 100).toInt() else 0
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java).putExtra("tab", 2), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(ctx, PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle("Vidgrab")
            .setContentText(text)
            .setProgress(100, pct, running.isEmpty())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .build()
    }

    fun done(ctx: Context, title: String, uri: String) {
        channels(ctx)
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(uri), Saver.mimeOf(title)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val pi = PendingIntent.getActivity(ctx, uri.hashCode(), Intent(ctx, MainActivity::class.java).putExtra("tab", 2), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, FINISHED)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle("Download finished")
            .setContentText(title)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        try {
            (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(uri.hashCode(), n)
        } catch (_: Throwable) {
        }
        @Suppress("UNUSED_VARIABLE") val unused = view
    }
}
