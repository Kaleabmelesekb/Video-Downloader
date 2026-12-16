package dev.vidgrab.app.data

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import dev.vidgrab.app.engine.Engine
import dev.vidgrab.app.engine.Parse
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The download queue. Runs up to the chosen number of downloads at once, keeps them in a file, and lets any of them be
 * paused (the half-downloaded part is kept and carries on later), cancelled, retried or removed.
 */
object Downloads {
    private lateinit var app: Application
    private lateinit var store: TaskStore
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _tasks = MutableStateFlow<List<Task>>(emptyList())
    val tasks: StateFlow<List<Task>> = _tasks

    private val jobs = ConcurrentHashMap<String, Job>()
    /** Downloads the person stopped on purpose, so the stop is not shown as a failure. */
    private val stopping = ConcurrentHashMap<String, Status>()
    private var lastSave = 0L

    fun init(application: Application) {
        app = application
        store = TaskStore(File(app.filesDir, "tasks.json"))
        // Anything that was running when the app was closed is paused, ready to carry on.
        _tasks.value = store.load().map { if (it.status == Status.Running || it.status == Status.Queued) it.copy(status = Status.Paused, speed = "", etaSec = -1) else it }
        watchNetwork()
    }

    private fun dirFor(id: String) = File(app.filesDir, "dl/$id")

    private fun persist(force: Boolean = true) {
        val now = System.currentTimeMillis()
        if (!force && now - lastSave < 4000) return
        lastSave = now
        store.save(_tasks.value)
    }

    private fun change(id: String, force: Boolean = true, f: (Task) -> Task) {
        _tasks.update { list -> list.map { if (it.id == id) f(it) else it } }
        persist(force)
    }

    /** Moves a finished file into the Private tab, or back out of it. */
    fun setHidden(id: String, hidden: Boolean) = change(id) { it.copy(hidden = hidden) }

    fun get(id: String): Task? = _tasks.value.firstOrNull { it.id == id }

    /** Adds one download to the queue. */
    fun enqueue(url: String, title: String, thumbnail: String?, site: String, choice: Choice, durationSec: Int = 0, quality: String = ""): String {
        val cc = choice.kind == Kind.Video && Prefs.embedSubs.v && (Engine.rawJson(url)?.let { Parse.hasSubtitles(it) } ?: false)
        val t = Task(UUID.randomUUID().toString(), url, title.ifBlank { url }, thumbnail, site, choice, durationSec = durationSec, quality = quality, cc = cc)
        _tasks.update { listOf(t) + it }
        persist()
        pump()
        return t.id
    }

    /** The badge text for a finished picture: 1080P HD, 4K HD, 480P; the format for sound. */
    fun qualityFor(choice: Choice, bestHeight: Int): String {
        if (choice.kind == Kind.Audio) return if (choice.audioKbps > 0) "${choice.audioKbps}K" else choice.audioFormat.uppercase()
        val h = if (choice.height > 0) choice.height else bestHeight
        return when {
            h <= 0 -> ""
            h >= 4320 -> "8K HD"
            h >= 2160 -> "4K HD"
            h >= 1440 -> "2K HD"
            h >= 720 -> "${h}P HD"
            else -> "${h}P"
        }
    }

    fun enqueueAll(entries: List<Entry>, site: String, choice: Choice) {
        val fresh = entries.map { Task(UUID.randomUUID().toString(), it.url, it.title, it.thumbnail, site, choice, durationSec = it.durationSec, quality = qualityFor(choice, 0)) }
        _tasks.update { fresh + it }
        persist()
        pump()
    }

    /** Fills in the real title and picture of downloads that were started before the link had been read. */
    fun updateMeta(url: String, stubTitle: String, title: String, thumbnail: String?) {
        if (_tasks.value.none { it.url == url && it.title == stubTitle }) return
        _tasks.update { list -> list.map { if (it.url == url && it.title == stubTitle) it.copy(title = title.ifBlank { it.title }, thumbnail = thumbnail ?: it.thumbnail) else it } }
        persist()
    }

    fun pause(id: String) {
        stopping[id] = Status.Paused
        if (jobs.containsKey(id)) { Engine.cancel(id); jobs[id]?.cancel() } else change(id) { it.copy(status = Status.Paused, speed = "", etaSec = -1) }
    }

    fun resume(id: String) {
        change(id) { it.copy(status = Status.Queued, error = null) }
        pump()
    }

    fun cancel(id: String) {
        stopping[id] = Status.Canceled
        if (jobs.containsKey(id)) { Engine.cancel(id); jobs[id]?.cancel() } else {
            change(id) { it.copy(status = Status.Canceled, speed = "", etaSec = -1) }
            dirFor(id).deleteRecursively()
        }
    }

    fun remove(id: String, deleteFile: Boolean) {
        val t = get(id) ?: return
        if (jobs.containsKey(id)) {
            stopping[id] = Status.Canceled
            Engine.cancel(id)
        }
        if (deleteFile) Saver.delete(app, t.outUri)
        dirFor(id).deleteRecursively()
        _tasks.update { list -> list.filterNot { it.id == id } }
        persist()
    }

    fun clearFinished() {
        _tasks.update { list -> list.filter { it.active || it.hidden } }
        persist()
    }

    private fun networkAllowed(): Boolean {
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        return !Prefs.wifiOnly.v || !cm.isActiveNetworkMetered
    }

    private fun watchNetwork() {
        try {
            val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = pump()
            })
        } catch (_: Throwable) {
        }
    }

    /** Starts waiting downloads while there is room and the network is allowed. */
    @Synchronized
    fun pump() {
        val running = jobs.size
        val room = Prefs.maxParallel.v.coerceIn(1, 3) - running
        val waiting = _tasks.value.filter { it.status == Status.Queued && !jobs.containsKey(it.id) }.reversed()
        if (waiting.isNotEmpty()) startService()
        if (room <= 0) return
        if (!networkAllowed()) {
            waiting.forEach { w -> change(w.id) { it.copy(phase = if (Prefs.wifiOnly.v) "Waiting for Wi-Fi" else "Waiting for a connection") } }
            return
        }
        waiting.take(room).forEach { start(it) }
    }

    private fun startService() {
        try {
            val i = Intent(app, DownloadService::class.java)
            app.startForegroundService(i)
        } catch (_: Throwable) {
            // Started from the background where Android does not allow it; the downloads still run while the app lives.
        }
    }

    private fun start(task: Task) {
        change(task.id) { it.copy(status = Status.Running, phase = "Getting ready", error = null) }
        var lastUi = 0L
        jobs[task.id] = scope.launch {
            try {
                val file = Engine.download(task.url, task.choice, dirFor(task.id), task.id, Prefs.embedSubs.v, Prefs.fastDownloads.v) { p, eta, line ->
                    val phase = Parse.phase(line)
                    val prog = Parse.progress(line)
                    val now = System.currentTimeMillis()
                    if (phase != null) {
                        change(task.id, false) { it.copy(phase = phase, speed = "", etaSec = -1) }
                    } else if (now - lastUi > 400 && (prog != null || p > 0f)) {
                        lastUi = now
                        val pct = if (p >= 0f) p else prog?.percent ?: -1f
                        val left = if (prog != null && prog.etaSec >= 0) prog.etaSec else eta
                        change(task.id, false) {
                            it.copy(
                                progress = if (pct >= 0f) (pct / 100f).coerceIn(0f, 1f) else it.progress, etaSec = left,
                                speed = prog?.speed ?: it.speed, totalText = prog?.total ?: it.totalText, phase = "",
                            )
                        }
                    }
                }
                change(task.id) { it.copy(phase = "Saving to your phone") }
                val saved = Saver.save(app, file, task.choice.kind)
                dirFor(task.id).deleteRecursively()
                change(task.id) {
                    it.copy(status = Status.Done, progress = 1f, speed = "", etaSec = -1, phase = "", outUri = saved.uri.toString(), outName = saved.name, bytes = saved.bytes)
                }
                Notifier.done(app, task.title, saved.uri.toString())
            } catch (t: Throwable) {
                when (stopping.remove(task.id)) {
                    Status.Paused -> change(task.id) { it.copy(status = Status.Paused, speed = "", etaSec = -1, phase = "") }
                    Status.Canceled -> {
                        dirFor(task.id).deleteRecursively()
                        change(task.id) { it.copy(status = Status.Canceled, speed = "", etaSec = -1, phase = "") }
                    }
                    else -> change(task.id) { it.copy(status = Status.Failed, speed = "", etaSec = -1, phase = "", error = Parse.friendlyError(t.message)) }
                }
            } finally {
                jobs.remove(task.id)
                pump()
            }
        }
    }
}
