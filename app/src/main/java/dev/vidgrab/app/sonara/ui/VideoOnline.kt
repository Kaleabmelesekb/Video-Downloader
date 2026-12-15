package dev.vidgrab.app.sonara.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import dev.vidgrab.app.sonara.VideoActivity

// Casting and online subtitle search are not part of Vidgrab. Subtitles from a file on the phone still work.

@Composable
fun CastOverlay(title: String) {
}

@Composable
fun CastDialog(onClose: () -> Unit) {
    LaunchedEffect(Unit) { onClose() }
}

@Composable
fun SubSearchDialog(activity: VideoActivity, title: String, onClose: () -> Unit) {
    LaunchedEffect(Unit) { onClose() }
}
