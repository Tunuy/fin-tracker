package ua.fin.tracker

import android.graphics.Color

/** Набір кольорів інтерфейсу для світлої або темної теми. */
class Palette(
    val dark: Boolean,
    val bg: Int,
    val surface: Int,
    val ink: Int,
    val sub: Int,
    val line: Int,
    val red: Int,
    val green: Int,
    val orange: Int,
    val accent: Int,
    val accentDark: Int
)

object Themes {
    /** Кольори акценту на вибір. */
    val accents: List<Pair<String, Int>> = listOf(
        "М'ята" to 0xFF1B9E6B.toInt(),
        "Океан" to 0xFF2F6FE4.toInt(),
        "Захід" to 0xFFF07A1A.toInt(),
        "Ягода" to 0xFF8E44D6.toInt(),
        "Графіт" to 0xFF4B5563.toInt()
    )

    fun withAlpha(c: Int, a: Int): Int = (c and 0x00FFFFFF) or (a shl 24)

    fun darken(c: Int, f: Float): Int =
        Color.rgb((Color.red(c) * f).toInt(), (Color.green(c) * f).toInt(), (Color.blue(c) * f).toInt())

    fun lighten(c: Int, f: Float): Int = Color.rgb(
        Color.red(c) + ((255 - Color.red(c)) * f).toInt(),
        Color.green(c) + ((255 - Color.green(c)) * f).toInt(),
        Color.blue(c) + ((255 - Color.blue(c)) * f).toInt()
    )

    fun palette(dark: Boolean, accent: Int): Palette {
        val shade = darken(accent, 0.68f)
        return if (dark) {
            Palette(
                true,
                0xFF0E1311.toInt(), 0xFF1A211E.toInt(), 0xFFF1F4F2.toInt(), 0xFF98A49E.toInt(), 0xFF2A3430.toInt(),
                0xFFFF6B5E.toInt(), 0xFF4CD08B.toInt(), 0xFFFFA047.toInt(),
                lighten(accent, 0.2f), shade
            )
        } else {
            Palette(
                false,
                0xFFF3F5F4.toInt(), 0xFFFFFFFF.toInt(), 0xFF171A19.toInt(), 0xFF68736E.toInt(), 0xFFE4E9E7.toInt(),
                0xFFD93025.toInt(), 0xFF1E8E3E.toInt(), 0xFFC25E00.toInt(),
                accent, shade
            )
        }
    }
}
