package dev.vidgrab.app.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import dev.vidgrab.app.data.Prefs
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class Status(val uri: Uri, val name: String, val mime: String, val modified: Long) {
    val video get() = mime.startsWith("video/")
}

private const val DOCS = "com.android.externalstorage.documents"

private fun initialFolder(business: Boolean): Uri {
    val path = if (Build.VERSION.SDK_INT >= 30) {
        if (business) "primary:Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses" else "primary:Android/media/com.whatsapp/WhatsApp/Media/.Statuses"
    } else {
        if (business) "primary:WhatsApp Business/Media/.Statuses" else "primary:WhatsApp/Media/.Statuses"
    }
    return DocumentsContract.buildDocumentUri(DOCS, path)
}

/** The pictures and videos in the folder the person allowed. If they chose a folder above ".Statuses", it is found inside. */
private fun listStatuses(ctx: Context, tree: Uri): List<Status> {
    val out = ArrayList<Status>()
    val cols = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_LAST_MODIFIED)
    fun children(docId: String, depth: Int) {
        val kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
        ctx.contentResolver.query(kids, cols, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                val name = c.getString(1).orEmpty()
                val mime = c.getString(2).orEmpty()
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    if (depth < 3 && (name == ".Statuses" || name == "Media" || name == "WhatsApp" || name == "WhatsApp Business")) children(id, depth + 1)
                } else if (mime.startsWith("image/") || mime.startsWith("video/")) {
                    out.add(Status(DocumentsContract.buildDocumentUriUsingTree(tree, id), name, mime, c.getLong(3)))
                }
            }
        }
    }
    children(DocumentsContract.getTreeDocumentId(tree), 0)
    return out.sortedByDescending { it.modified }
}

/** Copies a status into Pictures/Vidgrab or Movies/Vidgrab, where the gallery shows it. */
private fun saveStatus(ctx: Context, s: Status): Boolean = try {
    val video = s.video
    if (Build.VERSION.SDK_INT >= 29) {
        val collection = if (video) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) else MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "Status_" + s.name)
            put(MediaStore.MediaColumns.MIME_TYPE, s.mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, (if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES) + "/Vidgrab")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val out = ctx.contentResolver.insert(collection, values) ?: throw IllegalStateException("no file")
        ctx.contentResolver.openOutputStream(out)?.use { o -> ctx.contentResolver.openInputStream(s.uri)?.use { it.copyTo(o) } }
        ctx.contentResolver.update(out, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    } else {
        val dir = File(Environment.getExternalStoragePublicDirectory(if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES), "Vidgrab").apply { mkdirs() }
        val f = File(dir, "Status_" + s.name)
        ctx.contentResolver.openInputStream(s.uri)?.use { i -> f.outputStream().use { i.copyTo(it) } }
        android.media.MediaScannerConnection.scanFile(ctx, arrayOf(f.absolutePath), arrayOf(s.mime), null)
    }
    true
} catch (_: Throwable) {
    false
}

/** WhatsApp statuses you have seen, ready to keep. Needs the person to allow the folder once. */
@Composable
fun WhatsAppScreen(vm: AppVm) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tree by remember { mutableStateOf(Prefs.waTree.v) }
    var items by remember { mutableStateOf<List<Status>?>(null) }
    var reload by remember { mutableStateOf(0) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Throwable) { }
            Prefs.waTree.v = uri.toString()
            tree = uri.toString()
        }
    }
    LaunchedEffect(tree, reload) {
        items = null
        if (tree.isNotEmpty()) items = withContext(Dispatchers.IO) { try { listStatuses(ctx, Uri.parse(tree)) } catch (_: Throwable) { emptyList() } }
    }

    if (tree.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text("Save WhatsApp statuses", style = MaterialTheme.typography.titleLarge)
            Text(
                "Open the status in WhatsApp first so it is on the phone. Then choose your WhatsApp below, and on the next screen press “Use this folder” (and “Allow”).",
                Modifier.padding(vertical = 12.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = { picker.launch(initialFolder(false)) }) { Text("WhatsApp") }
            FilledTonalButton(onClick = { picker.launch(initialFolder(true)) }, Modifier.padding(top = 8.dp)) { Text("WhatsApp Business") }
        }
        return
    }
    val list = items
    if (list == null) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return }
    LazyVerticalGrid(
        GridCells.Adaptive(120.dp), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 110.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (list.isEmpty()) "No statuses found" else "${list.size} statuses", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = { reload++ }) { Text("Refresh") }
                TextButton(onClick = { Prefs.waTree.v = ""; tree = "" }) { Text("Change folder") }
            }
        }
        items(list, key = { it.uri.toString() }) { s ->
            Box(Modifier.aspectRatio(0.8f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable {
                try {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(s.uri, s.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Throwable) { vm.message = "No app can open this" }
            }) {
                if (s.video) {
                    val frame by produceState<android.graphics.Bitmap?>(null, s.uri) {
                        value = withContext(Dispatchers.IO) {
                            try { android.media.MediaMetadataRetriever().apply { setDataSource(ctx, s.uri) }.let { r -> r.getFrameAtTime(0).also { r.release() } } } catch (_: Throwable) { null }
                        }
                    }
                    frame?.let { androidx.compose.foundation.Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    Icon(Icons.Rounded.PlayArrow, null, Modifier.align(Alignment.Center).size(40.dp), tint = Color.White)
                } else AsyncImage(s.uri, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(
                    Modifier.align(Alignment.BottomEnd).padding(6.dp).size(38.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).clickable {
                        scope.launch { vm.message = if (withContext(Dispatchers.IO) { saveStatus(ctx, s) }) "Saved to ${if (s.video) "Movies" else "Pictures"}/Vidgrab" else "Couldn't save this one" }
                    },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.FileDownload, "Save", Modifier.size(22.dp), tint = Color.White) }
            }
        }
    }
}
