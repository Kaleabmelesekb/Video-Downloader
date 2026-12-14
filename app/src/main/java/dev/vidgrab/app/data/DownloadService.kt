package dev.vidgrab.app.data

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Keeps the app alive, with a notification, while downloads are waiting or running. Stops itself when there are none. */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watcher: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val first = Notifier.progress(this, Downloads.tasks.value.filter { it.status == Status.Queued || it.status == Status.Running })
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, first, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(1, first)
        if (watcher == null) {
            watcher = scope.launch {
                Downloads.tasks.collect { all ->
                    val active = all.filter { it.status == Status.Queued || it.status == Status.Running }
                    if (active.isEmpty()) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else {
                        (getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager).notify(1, Notifier.progress(this@DownloadService, active))
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        watcher = null
        super.onDestroy()
    }
}
