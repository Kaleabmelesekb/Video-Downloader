package dev.vidgrab.app.sonara.ui

import android.graphics.Typeface
import androidx.compose.ui.text.font.FontFamily

/** The typefaces that come with every Android phone, offered for subtitles and lyrics. */
object SubFonts {
    private class Face(val label: String, val system: String, val style: Int = Typeface.NORMAL)

    private val faces = listOf(
        Face("Default", "sans-serif"),
        Face("Light", "sans-serif-light"),
        Face("Thin", "sans-serif-thin"),
        Face("Medium", "sans-serif-medium"),
        Face("Bold", "sans-serif", Typeface.BOLD),
        Face("Black", "sans-serif-black"),
        Face("Condensed", "sans-serif-condensed"),
        Face("Small caps", "sans-serif-smallcaps"),
        Face("Serif", "serif"),
        Face("Serif bold", "serif", Typeface.BOLD),
        Face("Monospace", "monospace"),
        Face("Typewriter", "serif-monospace"),
        Face("Casual", "casual"),
        Face("Cursive", "cursive"),
    )

    val names: List<String> get() = faces.map { it.label }

    fun typeface(index: Int): Typeface {
        val f = faces[index.coerceIn(0, faces.lastIndex)]
        return Typeface.create(f.system, f.style)
    }

    fun family(index: Int): FontFamily = FontFamily(typeface(index))
}
