package ua.fin.tracker

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object Fmt {
    fun money(kop: Long): String {
        val abs = Math.abs(kop)
        val whole = String.format(Locale.US, "%,d", abs / 100).replace(',', ' ')
        val frac = String.format(Locale.US, "%02d", abs % 100)
        return (if (kop < 0) "−" else "") + whole + "." + frac + " ₴"
    }

    fun signed(kop: Long): String = (if (kop > 0) "+" else "") + money(kop)

    fun time(ts: Long): String = SimpleDateFormat("dd.MM HH:mm", Locale.US).format(Date(ts * 1000))

    fun disp(s: String): String = if (s.isEmpty()) s else s.substring(0, 1).uppercase() + s.substring(1)
}

/** Початок періоду ("today" / "week" / "month") у секундах Unix, за часом телефона. */
fun periodStart(name: String): Long {
    val c = Calendar.getInstance()
    c.set(Calendar.HOUR_OF_DAY, 0)
    c.set(Calendar.MINUTE, 0)
    c.set(Calendar.SECOND, 0)
    c.set(Calendar.MILLISECOND, 0)
    when (name) {
        "week" -> {
            val dow = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7 // понеділок = 0
            c.add(Calendar.DAY_OF_YEAR, -dow)
        }
        "month" -> c.set(Calendar.DAY_OF_MONTH, 1)
    }
    return c.timeInMillis / 1000
}
