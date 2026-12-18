package ua.fin.tracker

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Клієнт публічного API Monobank (https://api.monobank.ua). Токен дає лише читання. */
object Mono {
    class ApiError(val code: Int, message: String) : Exception(message)

    class Account(
        val id: String,
        val type: String,
        val currency: Int,
        val balance: Long,
        val creditLimit: Long,
        val masked: String
    ) {
        fun label(): String = "💳 •••• " + masked.takeLast(4) + " · " + type
    }

    class Jar(val id: String, val title: String, val currency: Int, val balance: Long, val goal: Long)

    class Info(val accounts: List<Account>, val jars: List<Jar>)

    /** "" - гривня, "USD", "EUR"; null - інша валюта, її не відстежуємо. */
    fun curOf(code: Int): String? = when (code) {
        980 -> ""
        840 -> "USD"
        978 -> "EUR"
        else -> null
    }

    class RawTx(val id: String, val time: Long, val amount: Long, val description: String)

    private fun get(path: String, token: String): String {
        val conn = URL("https://api.monobank.ua$path").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "GET"
            conn.setRequestProperty("X-Token", token)
            conn.connectTimeout = 15000
            conn.readTimeout = 30000
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw ApiError(code, body)
            return body
        } finally {
            conn.disconnect()
        }
    }

    fun clientInfo(token: String): List<Account> = info(token).accounts

    fun info(token: String): Info {
        val root = JSONObject(get("/personal/client-info", token))
        val arr = root.optJSONArray("accounts") ?: JSONArray()
        val jarArr = root.optJSONArray("jars") ?: JSONArray()
        val jars = ArrayList<Jar>()
        for (i in 0 until jarArr.length()) {
            val j = jarArr.getJSONObject(i)
            jars.add(Jar(j.getString("id"), j.optString("title", "Банка"), j.optInt("currencyCode", 980), j.optLong("balance", 0L), j.optLong("goal", 0L)))
        }
        val out = ArrayList<Account>()
        for (i in 0 until arr.length()) {
            val a = arr.getJSONObject(i)
            val pans = a.optJSONArray("maskedPan")
            val masked = if (pans != null && pans.length() > 0) pans.optString(0, "") else ""
            out.add(
                Account(
                    a.getString("id"),
                    a.optString("type", ""),
                    a.optInt("currencyCode", 0),
                    a.optLong("balance", 0L),
                    a.optLong("creditLimit", 0L),
                    masked
                )
            )
        }
        return Info(out, jars)
    }

    fun statement(token: String, account: String, from: Long, to: Long): List<RawTx> {
        val arr = JSONArray(get("/personal/statement/$account/$from/$to", token))
        val out = ArrayList<RawTx>()
        for (i in 0 until arr.length()) {
            val t = arr.getJSONObject(i)
            out.add(RawTx(t.getString("id"), t.getLong("time"), t.getLong("amount"), t.optString("description", "")))
        }
        return out
    }

    fun explain(e: Exception): String = when {
        e is ApiError && (e.code == 401 || e.code == 403) ->
            "Токен недійсний або застарів. Згенеруй новий на api.monobank.ua"
        e is ApiError && e.code == 429 -> "Забагато запитів до Monobank. Спробуй за хвилину"
        e is IOException -> "Немає зв'язку з інтернетом або Monobank недоступний"
        else -> "Помилка: " + (e.message ?: e.javaClass.simpleName)
    }
}
