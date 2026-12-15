package dev.vidgrab.app.sonara.player

import kotlinx.coroutines.flow.MutableStateFlow

/** Casting to a TV is not part of Vidgrab, so this only reports that no cast device is available. */
object CastHub {
    class State(val available: Boolean = false)

    val state = MutableStateFlow(State())
}
