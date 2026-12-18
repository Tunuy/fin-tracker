package ua.fin.tracker

import android.content.Context

object Sync {
    class Result(val error: String?, val added: Int, val skipped: Boolean)

    /** Скільки максимум часу витрачаємо за один запуск (Monobank: 1 виписка на хвилину). */
    private const val TIME_BOX = 8 * 60L

    /**
     * Підтягує баланси, банки (накопичення) й нові операції з усіх карток Monobank.
     * Виписку можна просити не частіше ніж раз на хвилину для кожного запиту, тому картки
     * обходяться по черзі; ті, що не встигли, добираються наступним запуском.
     * skipInfo = true: баланси вже збережені (щойно підключили).
     */
    fun run(ctx: Context, notify: Boolean, skipInfo: Boolean = false): Result {
        return try {
            runInner(ctx, notify, skipInfo)
        } catch (e: Throwable) {
            Result("Збій синхронізації: " + CrashLog.trace(e).take(500), 0, false)
        }
    }

    @Synchronized
    private fun runInner(ctx: Context, notify: Boolean, skipInfo: Boolean): Result {
        val store = Store.get(ctx)
        val enc = store.meta("token") ?: return Result(null, 0, true)
        val token = Vault.decrypt(enc)
            ?: return Result("Не вдалося прочитати токен. Підключи його знову в розділі «Ще».", 0, false)

        val started = System.currentTimeMillis() / 1000
        val lastRun = store.meta("last_run")?.toLongOrNull() ?: 0L
        if (!skipInfo && started - lastRun < 65) return Result(null, 0, true)
        store.setMeta("last_run", started.toString())

        return try {
            if (!skipInfo || store.bankCount() == 0) {
                saveInfo(store, Mono.info(token))
                Thread.sleep(3000)
            }

            val legacyId = store.meta("account")
            val banks = store.banks().sortedBy { store.meta("synced:" + it.id)?.toLongOrNull() ?: 0L }
            val added = ArrayList<Tx>()
            var firstCall = true
            for (b in banks) {
                val elapsed = System.currentTimeMillis() / 1000 - started
                if (!firstCall && elapsed + 62 > TIME_BOX) break
                if (!firstCall) Thread.sleep(61_000)
                firstCall = false

                val now = System.currentTimeMillis() / 1000
                var last = store.meta("last_ts:" + b.id)?.toLongOrNull()
                if (last == null && b.id == legacyId) last = store.meta("last_ts")?.toLongOrNull()
                val first = last == null
                val from = maxOf((last ?: (now - 30 * 86400L)) + 1, now - 31 * 86400L)
                val list = Mono.statement(token, b.id, from, now).sortedBy { it.time }

                var newest = last ?: now
                for (t in list) {
                    if (t.time > newest) newest = t.time
                    // гривня - в копійках, $ і € - у своїй валюті без перерахунку
                    val n = if (b.cur.isEmpty()) {
                        store.addTx(t.id, t.time, "card", t.amount, t.description, "")
                    } else {
                        store.addTx(t.id, t.time, "card", 0L, t.description, "", b.cur, t.amount)
                    }
                    if (n > 0 && !first) {
                        val tx = store.get(n)
                        if (tx != null) added.add(tx)
                    }
                }
                store.setMeta("last_ts:" + b.id, newest.toString())
                store.setMeta("synced:" + b.id, now.toString())
            }
            if (notify) Notifier.show(ctx, added)
            Result(null, added.size, false)
        } catch (e: Exception) {
            Result(Mono.explain(e), 0, false)
        }
    }

    /** Зберігає картки (усі валюти) й банки; повертає кількість карток. */
    fun saveInfo(store: Store, info: Mono.Info): Int {
        val banks = ArrayList<Bank>()
        for (a in info.accounts) {
            val cur = Mono.curOf(a.currency) ?: continue
            banks.add(Bank(a.id, cur, a.balance, a.creditLimit, a.masked, a.type))
        }
        val jars = ArrayList<JarInfo>()
        for (j in info.jars) {
            jars.add(JarInfo(j.id, j.title, Mono.curOf(j.currency) ?: "", j.balance, j.goal))
        }
        store.saveBanks(banks, jars)
        store.setMeta("account_label", "Усі картки: " + banks.size)
        val uah = banks.firstOrNull { it.cur.isEmpty() }
        if (uah != null) store.setMeta("card_balance", store.cardIn("").toString())
        return banks.size
    }
}
