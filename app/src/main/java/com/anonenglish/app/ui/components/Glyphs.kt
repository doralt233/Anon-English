package com.anonenglish.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Custom Chihaya Anon (MyGO!!!!!) inspired vector glyph system.
 * Incorporates Anon's signature motifs: ESP ULTRATONE electric guitar, guitar pick,
 * crisscross hairpins, ribbon bow, stage headphones, and starlight sparkles.
 */
object Glyphs {
    private fun icon(name: String, data: String, solid: Boolean = false) = ImageVector.Builder(
        name, 24.dp, 24.dp, 24f, 24f
    ).apply {
        val ink = SolidColor(Color.Black)
        addPath(
            pathData = PathParser().parsePathString(data).toNodes(),
            stroke = ink, fill = if (solid) ink else null,
            strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
        )
    }.build()

    val Pause = icon("Pause", "M8 5 V19 M16 5 V19")
    val Play = icon("Play", "M7 4 L20 12 L7 20 Z", true)
    val Stop = icon("Stop", "M6 6 H18 V18 H6 Z", true)
    val Next = icon("Next", "M6 5 L15 12 L6 19 Z M19 5 V19", true)
    val Prev = icon("Previous", "M18 5 L9 12 L18 19 Z M5 5 V19", true)
    val Repeat = icon("Repeat", "M16 2 L19 5 L16 8 M19 5 H7 Q3 5 3 9 V12 M8 22 L5 19 L8 16 M5 19 H17 Q21 19 21 15 V12")
    // Anon's signature guitar pick with inner starlight spark
    val Pick = icon("Guitar pick", "M5 6.5 C8.5 2 15.5 2 19 6.5 C21.5 9.8 16.5 20.5 12 21.5 C7.5 20.5 2.5 9.8 5 6.5 Z M12 8.2 V14.6 M8.8 11.4 H15.2")
    // London clock-house silhouette with pick-star window
    val Home = icon("Home", "M3 10.5 L12 3 L21 10.5 M5.5 9.5 V19 Q5.5 21 7.5 21 H16.5 Q18.5 21 18.5 19 V9.5 M12 11.5 L13.2 14 L15.5 14.5 L13.2 15.2 L12 17.5 L10.8 15.2 L8.5 14.5 L10.8 14 Z")
    // Open vocabulary book clipped with Anon's signature crisscross hairpins
    val Book = icon("Book", "M12 6.5 Q8 3.8 2.5 4.8 V19.2 Q8 18.2 12 20.8 Q16 18.2 21.5 19.2 V4.8 Q16 3.8 12 6.5 V20.8 M15.2 2.2 L19.2 6.2 M19.2 2.2 L15.2 6.2")
    // Stage monitor headphones with Anon's ribbon bow accent
    val Audio = icon("Audio", "M3.5 12.5 V11.5 C3.5 4.2 20.5 4.2 20.5 11.5 V16.5 Q20.5 20 17 20 H16 V13 H20.5 M3.5 13 H8 V20 H7 Q3.5 20 3.5 16.5 Z M9.5 4.5 L12 6 L14.5 4.5 M9.5 7.5 L12 6 L14.5 7.5")
    // Anon stylized profile silhouette with side bangs & crisscross hairpin
    val Person = icon("Person", "M16.5 9.2 A4.5 4.5 0 1 1 7.5 9.2 A4.5 4.5 0 1 1 16.5 9.2 M7.2 8.5 Q9.5 6 12 7 Q14.5 6 16.8 8.5 M15.2 4.2 L18.4 7.2 M18.4 4.2 L15.2 7.2 M4.5 21 V19.2 C4.5 15 19.5 15 19.5 19.2 V21")
    val CountdownCalendar = icon("CountdownCalendar", "M5 5 H19 Q21 5 21 7 V19 Q21 21 19 21 H5 Q3 21 3 19 V7 Q3 5 5 5 Z M7.5 3 V7 M16.5 3 V7 M3 10 H21 M7.5 14 H9 M13 14 H15 M7.5 17 H9")
    val CountdownPencil = icon("CountdownPencil", "M4 15 L16 3 Q17 2 18 3 L21 6 Q22 7 21 8 L9 20 L3 21 Z M14 5 L19 10")

    // Live schedule calendar with music note
    val Calendar = icon("Calendar", "M5 5 H19 Q21 5 21 7 V19 Q21 21 19 21 H5 Q3 21 3 19 V7 Q3 5 5 5 Z M7.5 3 V6.5 M16.5 3 V6.5 M3 9.8 H21 M13 17.2 A1.3 1.3 0 1 1 10.4 17.2 A1.3 1.3 0 1 1 13 17.2 M13 17.2 V12.5 L16 11.8")
    // Styling pen topped with tiny Anon bow
    val Pencil = icon("Pencil", "M4 15.5 L15.5 4 Q16.8 2.8 18 4 L20 6 Q21.2 7.2 20 8.5 L8.5 20 L3.5 20.8 Z M13.5 6 L18 10.5 M17.5 2.5 L19.5 4.5 M21.5 4.5 L19.5 6.5")
    // Mini guitar amp speaker with sound waves
    val Sound = icon("Sound", "M3 9.5 H7.2 L12 5.2 V18.8 L7.2 14.5 H3 Z M15.8 8.8 Q18.8 12 15.8 15.2 M18.8 5.8 Q23.2 12 18.8 18.2")
    // Guitar pick flame for streak counter
    val Flame = icon("Flame", "M12 2.2 C16.8 6.2 19.5 10 18.2 15.4 C17.1 19.8 14.2 21.8 12 21.8 C9.8 21.8 6.9 19.8 5.8 15.4 C4.5 10 7.2 6.2 12 2.2 Z M12 10.2 L13.1 13 L15.8 13.6 L13.1 14.4 L12 17 L10.9 14.4 L8.2 13.6 L10.9 13 Z")
    val Arrow = icon("Arrow", "M4 12 H20 M13 5 L20 12 L13 19")
    val Close = icon("Close", "M6 6 L18 18 M18 6 L6 18")
    val Check = icon("Check", "M4 12 L9 17 L20 6")
    // Eighth-note twin quotes
    val Quote = icon("Quote", "M4 14.5 A2.5 2.5 0 1 0 9 14.5 A2.5 2.5 0 1 0 4 14.5 M9 14.5 V6.5 L19 4.5 V12.5 M14 12.5 A2.5 2.5 0 1 0 19 12.5 A2.5 2.5 0 1 0 14 12.5")
    // Anon's signature ESP ULTRATONE offset electric guitar
    val Guitar = icon("Anon Guitar", "M17.5 3 L21 6.5 L18.8 8.5 L15.5 5.2 Z M16.4 7.6 L11.6 12.4 M10.2 10.2 C12.2 10.2 14.5 12 14.2 14.8 C13.9 17.5 11.4 20.8 8.2 21 C5.2 21.2 3 19 3.2 16 C3.4 12.8 6.8 10.2 10.2 10.2 Z M7.5 16.5 L10 14")
    // Anon's signature pink ribbon bow
    val Ribbon = icon("Anon Ribbon", "M12 12 C9 8.2 4 6.5 3.5 10.5 C3 14.5 8 15 12 12 Z M12 12 C15 8.2 20 6.5 20.5 10.5 C21 14.5 16 15 12 12 Z M10.5 13.5 L8 20.5 M13.5 13.5 L16 20.5")
    // Four-point starlight inside guitar pick badge (replaces raw ✦)
    val SparkPick = icon("Spark Pick", "M12 2.5 L14.4 9.6 L21.5 12 L14.4 14.4 L12 21.5 L9.6 14.4 L2.5 12 L9.6 9.6 Z")
    // Anon's crisscross hairpins
    val Hairpin = icon("Hairpin", "M4 8.5 L20 15.5 M4 15.5 L20 8.5 M18.5 7.5 L20.5 8.5 M18.5 16.5 L20.5 15.5")
    // Starlight dice for random vocab quiz
    val Dice = icon("Star Dice", "M5 5 H19 Q21 5 21 7 V17 Q21 19 19 19 H5 Q3 19 3 17 V7 Q3 5 5 5 Z M8 9 H8.1 M16 9 H16.1 M12 12 H12.1 M8 15 H8.1 M16 15 H16.1")
    // Settings & utility icons (unified 1.85 stroke language)
    val Download = icon("Download", "M12 4 V15 M7.5 11 L12 15.5 L16.5 11 M4.5 19 H19.5")
    val Trash = icon("Trash", "M4.5 6.5 H19.5 M9 6.5 V4.5 H15 V6.5 M7 6.5 L8 19.5 H16 L17 6.5 M10.5 10.5 V15.5 M13.5 10.5 V15.5")
    val Sliders = icon("Sliders", "M4 7 H10 M14 7 H20 M12 5 A2 2 0 1 0 12 9 A2 2 0 1 0 12 5 M4 17 H14 M18 17 H20 M16 15 A2 2 0 1 0 16 19 A2 2 0 1 0 16 15")
    val Backup = icon("Backup", "M5 8 H19 V18 Q19 20 17 20 H7 Q5 20 5 18 Z M3.5 4.5 H20.5 V8 H3.5 Z M9.5 12.5 H14.5")
    val Info = icon("Info", "M12 3 A9 9 0 1 0 12 21 A9 9 0 1 0 12 3 M12 11 V16 M12 8 H12.05")
    val ChevronRight = icon("ChevronRight", "M9.5 6 L15.5 12 L9.5 18")
    val Plus = icon("Plus", "M12 5 V19 M5 12 H19")
}
