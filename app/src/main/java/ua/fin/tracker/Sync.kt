package ua.fin.tracker

import android.content.Context

object Sync {
    class Result(val error: String?, val added: Int, val skipped: Boolean)

    /**
     * Підтягує баланс і нові операції з Monobank.
     * Monobank дозволяє не частіше ніж 1 запит на хвилину, тому між запусками є пауза.
     * skipInfo = true: баланс уже відомий (щойно підключили), одразу беремо виписку.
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
        val accId = store.meta("account") ?: return Result(null, 0, true)

        val now = System.currentTimeMillis() / 1000
        val lastRun = store.meta("last_run")?.toLongOrNull() ?: 0L
        if (!skipInfo && now - lastRun < 65) return Result(null, 0, true)
        store.setMeta("last_run", now.toString())

        return try {
            if (!skipInfo) {
                val acc = Mono.clientInfo(token).firstOrNull { it.id == accId }
                    ?: return Result("Картку не знайдено в твоєму акаунті Monobank", 0, false)
                store.setMeta("card_balance", (acc.balance - acc.creditLimit).toString())
                Thread.sleep(3000)
            }

            val last = store.meta("last_ts")?.toLongOrNull()
            val first = last == null
            val from = maxOf((last ?: (now - 30 * 86400L)) + 1, now - 31 * 86400L)
            val list = Mono.statement(token, accId, from, now).sortedBy { it.time }

            var newest = last ?: now
            val added = ArrayList<Tx>()
            for (t in list) {
                if (t.time > newest) newest = t.time
                val n = store.addTx(t.id, t.time, "card", t.amount, t.description, "")
                if (n > 0 && !first) {
                    val tx = store.get(n)
                    if (tx != null) added.add(tx)
                }
            }
            store.setMeta("last_ts", newest.toString())
            if (notify) Notifier.show(ctx, added)
            Result(null, added.size, false)
        } catch (e: Exception) {
            Result(Mono.explain(e), 0, false)
        }
    }
}
