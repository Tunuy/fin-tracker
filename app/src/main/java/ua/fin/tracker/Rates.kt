package ua.fin.tracker

import org.json.JSONArray
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Курси $ і € до гривні з публічного API Monobank (токен не потрібен).
 * Курс кешується на годину; якщо інтернету немає, береться останній збережений.
 * Викликати не з UI-потоку.
 */
object Rates {
    private const val TTL = 3600L

    /** Скільки гривень коштує одна одиниця валюти ("USD" або "EUR"); null, якщо курсу немає взагалі. */
    fun get(store: Store, cur: String): Double? {
        val now = System.currentTimeMillis() / 1000
        val parts = store.meta("rates")?.split(";")
        var usd = parts?.getOrNull(0)?.toDoubleOrNull()
        var eur = parts?.getOrNull(1)?.toDoubleOrNull()
        val ts = parts?.getOrNull(2)?.toLongOrNull() ?: 0L
        if (usd == null || eur == null || now - ts > TTL) {
            try {
                val fresh = fetch()
                usd = fresh.first
                eur = fresh.second
                store.setMeta("rates", "$usd;$eur;$now")
            } catch (e: Exception) {
                // лишаємо старий курс, якщо він є
            }
        }
        return if (cur == "USD") usd else eur
    }

    private fun fetch(): Pair<Double, Double> {
        val conn = URL("https://api.monobank.ua/bank/currency").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "GET"
            conn.connectTimeout = 10000
            conn.readTimeout = 15000
            if (conn.responseCode !in 200..299) throw IOException("HTTP " + conn.responseCode)
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val arr = JSONArray(body)
            var usd = 0.0
            var eur = 0.0
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o.optInt("currencyCodeB") != 980) continue
                val cross = o.optDouble("rateCross", 0.0)
                val rate = if (cross > 0.0) cross else (o.optDouble("rateBuy", 0.0) + o.optDouble("rateSell", 0.0)) / 2.0
                when (o.optInt("currencyCodeA")) {
                    840 -> usd = rate
                    978 -> eur = rate
                }
            }
            if (usd <= 0.0 || eur <= 0.0) throw IOException("no rates")
            return usd to eur
        } finally {
            conn.disconnect()
        }
    }
}
