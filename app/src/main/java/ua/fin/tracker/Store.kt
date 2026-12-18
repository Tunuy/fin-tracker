package ua.fin.tracker

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Додатковий рахунок усередині картки чи готівки (наприклад, «Відкладення»). Сума в копійках. */
class Sub(
    val id: Long,
    val parent: String,
    val name: String,
    val icon: String,
    val amount: Long,
    val cur: String = ""
)

/** Картка чи рахунок Monobank. cur: "" (гривня), "USD", "EUR". bal і credit в копійках/центах. */
class Bank(val id: String, val cur: String, val bal: Long, val credit: Long, val pan: String, val type: String)

/** Банка (накопичення) Monobank. */
class JarInfo(val id: String, val title: String, val cur: String, val bal: Long, val goal: Long)

class Tx(
    val n: Long,
    val id: String,
    val ts: Long,
    val source: String,
    val amount: Long,
    val descr: String,
    val category: String,
    val cur: String = "",
    val orig: Long = 0L
)

/** Уся локальна база: операції, категорії, правила, налаштування. Суми - в копійках. */
class Store(ctx: Context) : SQLiteOpenHelper(ctx, "finance.db", null, 6) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE tx(id TEXT PRIMARY KEY, ts INTEGER NOT NULL, source TEXT NOT NULL, " +
                "amount INTEGER NOT NULL, descr TEXT NOT NULL DEFAULT '', category TEXT NOT NULL DEFAULT '', " +
                "cur TEXT NOT NULL DEFAULT '', orig INTEGER NOT NULL DEFAULT 0)"
        )
        db.execSQL("CREATE TABLE categories(name TEXT PRIMARY KEY, icon TEXT NOT NULL DEFAULT '')")
        db.execSQL("CREATE TABLE rules(kw TEXT PRIMARY KEY, category TEXT NOT NULL)")
        db.execSQL("CREATE TABLE meta(k TEXT PRIMARY KEY, v TEXT)")
        db.execSQL(SUB_TABLE)
        db.execSQL(SUB_CUR)
        db.execSQL(BANK_TABLE)
        db.execSQL(JAR_TABLE)
        for ((name, icon) in DEFAULT_ICONS) {
            db.execSQL("INSERT INTO categories(name, icon) VALUES(?,?)", arrayOf<Any?>(name, icon))
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 3) db.execSQL(SUB_TABLE)
        if (oldVersion < 5) db.execSQL(SUB_CUR)
        if (oldVersion < 6) {
            db.execSQL(BANK_TABLE)
            db.execSQL(JAR_TABLE)
        }
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE tx ADD COLUMN cur TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE tx ADD COLUMN orig INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE categories ADD COLUMN icon TEXT NOT NULL DEFAULT ''")
            for ((name, icon) in DEFAULT_ICONS) {
                db.execSQL("UPDATE categories SET icon=? WHERE name=?", arrayOf<Any?>(icon, name))
            }
        }
    }

    // ---------- додаткові рахунки ----------
    fun subs(parent: String): List<Sub> {
        val out = ArrayList<Sub>()
        readableDatabase.rawQuery(
            "SELECT id, parent, name, icon, amount, cur FROM accounts WHERE parent=? ORDER BY id", arrayOf(parent)
        ).use { c ->
            while (c.moveToNext()) out.add(Sub(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getLong(4), c.getString(5)))
        }
        return out
    }

    fun subTotal(parent: String): Long = subTotalIn(parent, "")

    /** Сума додаткових рахунків в одній валюті ("" - гривня). */
    fun subTotalIn(parent: String, cur: String): Long {
        return readableDatabase.rawQuery(
            "SELECT COALESCE(SUM(amount),0) FROM accounts WHERE parent=? AND cur=?", arrayOf(parent, cur)
        ).use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }
    }

    fun addSub(parent: String, name: String, icon: String, amount: Long, cur: String = "") {
        writableDatabase.execSQL(
            "INSERT INTO accounts(parent, name, icon, amount, cur) VALUES(?,?,?,?,?)",
            arrayOf<Any?>(parent, name, icon, amount, cur)
        )
    }

    fun setSubAmount(id: Long, amount: Long) {
        writableDatabase.execSQL("UPDATE accounts SET amount=? WHERE id=?", arrayOf<Any?>(amount, id))
    }

    fun setSubCur(id: Long, cur: String) {
        writableDatabase.execSQL("UPDATE accounts SET cur=? WHERE id=?", arrayOf<Any?>(cur, id))
    }

    fun deleteSub(id: Long) {
        writableDatabase.execSQL("DELETE FROM accounts WHERE id=?", arrayOf<Any?>(id))
    }

    // ---------- налаштування ----------
    fun meta(k: String): String? {
        return readableDatabase.rawQuery("SELECT v FROM meta WHERE k=?", arrayOf(k)).use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }

    fun setMeta(k: String, v: String?) {
        if (v == null) {
            writableDatabase.execSQL("DELETE FROM meta WHERE k=?", arrayOf<Any?>(k))
        } else {
            writableDatabase.execSQL("INSERT OR REPLACE INTO meta(k,v) VALUES(?,?)", arrayOf<Any?>(k, v))
        }
    }

    fun cardBalance(): Long = if (bankCount() > 0) cardIn("") else (meta("card_balance")?.toLongOrNull() ?: 0L)

    // ---------- картки й банки Monobank ----------
    fun bankCount(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM bank_accounts", null).use { c ->
        if (c.moveToFirst()) c.getInt(0) else 0
    }

    /** Власні кошти на картках у валюті: баланс мінус кредитний ліміт. */
    fun cardIn(cur: String): Long {
        return readableDatabase.rawQuery(
            "SELECT COALESCE(SUM(bal - credit),0) FROM bank_accounts WHERE cur=?", arrayOf(cur)
        ).use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }
    }

    fun banks(): List<Bank> {
        val out = ArrayList<Bank>()
        readableDatabase.rawQuery("SELECT id, cur, bal, credit, pan, type FROM bank_accounts ORDER BY cur, id", null).use { c ->
            while (c.moveToNext()) out.add(Bank(c.getString(0), c.getString(1), c.getLong(2), c.getLong(3), c.getString(4), c.getString(5)))
        }
        return out
    }

    fun jars(): List<JarInfo> {
        val out = ArrayList<JarInfo>()
        readableDatabase.rawQuery("SELECT id, title, cur, bal, goal FROM jars ORDER BY cur, title", null).use { c ->
            while (c.moveToNext()) out.add(JarInfo(c.getString(0), c.getString(1), c.getString(2), c.getLong(3), c.getLong(4)))
        }
        return out
    }

    fun saveBanks(banks: List<Bank>, jars: List<JarInfo>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("DELETE FROM bank_accounts")
            db.execSQL("DELETE FROM jars")
            for (b in banks) {
                db.execSQL(
                    "INSERT INTO bank_accounts(id, cur, bal, credit, pan, type) VALUES(?,?,?,?,?,?)",
                    arrayOf<Any?>(b.id, b.cur, b.bal, b.credit, b.pan, b.type)
                )
            }
            for (j in jars) {
                db.execSQL(
                    "INSERT INTO jars(id, title, cur, bal, goal) VALUES(?,?,?,?,?)",
                    arrayOf<Any?>(j.id, j.title, j.cur, j.bal, j.goal)
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun cashBalance(): Long {
        return readableDatabase.rawQuery("SELECT COALESCE(SUM(amount),0) FROM tx WHERE source='cash'", null).use { c ->
            if (c.moveToFirst()) c.getLong(0) else 0L
        }
    }

    /** Готівка в одній валюті: "" (гривня), "USD", "EUR". Суми в копійках/центах. */
    fun cashIn(cur: String): Long {
        val sql = if (cur.isEmpty()) "SELECT COALESCE(SUM(amount),0) FROM tx WHERE source='cash' AND cur=''"
        else "SELECT COALESCE(SUM(orig),0) FROM tx WHERE source='cash' AND cur=?"
        return readableDatabase.rawQuery(sql, if (cur.isEmpty()) null else arrayOf(cur)).use { c ->
            if (c.moveToFirst()) c.getLong(0) else 0L
        }
    }

    // ---------- категорії ----------
    fun categories(): List<String> {
        val out = ArrayList<String>()
        readableDatabase.rawQuery("SELECT name FROM categories ORDER BY name", null).use { c ->
            while (c.moveToNext()) out.add(c.getString(0))
        }
        return out
    }

    fun addCategory(name: String, icon: String = "") {
        writableDatabase.execSQL("INSERT OR IGNORE INTO categories(name, icon) VALUES(?,?)", arrayOf<Any?>(name, icon))
        if (icon.isNotEmpty()) setCategoryIcon(name, icon)
    }

    fun setCategoryIcon(name: String, icon: String) {
        writableDatabase.execSQL("UPDATE categories SET icon=? WHERE name=?", arrayOf<Any?>(icon, name))
    }

    fun categoryIcons(): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        readableDatabase.rawQuery("SELECT name, icon FROM categories ORDER BY name", null).use { c ->
            while (c.moveToNext()) out[c.getString(0)] = c.getString(1)
        }
        return out
    }

    fun deleteCategory(name: String) {
        val db = writableDatabase
        db.execSQL("DELETE FROM categories WHERE name=?", arrayOf<Any?>(name))
        db.execSQL("UPDATE tx SET category='' WHERE category=?", arrayOf<Any?>(name))
        db.execSQL("DELETE FROM rules WHERE category=?", arrayOf<Any?>(name))
    }

    // ---------- правила (слово в описі -> категорія) ----------
    fun rules(): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        readableDatabase.rawQuery("SELECT kw, category FROM rules ORDER BY category, kw", null).use { c ->
            while (c.moveToNext()) out.add(c.getString(0) to c.getString(1))
        }
        return out
    }

    fun autoCategory(descr: String): String {
        val d = descr.lowercase()
        readableDatabase.rawQuery("SELECT kw, category FROM rules ORDER BY length(kw) DESC", null).use { c ->
            while (c.moveToNext()) {
                if (d.contains(c.getString(0))) return c.getString(1)
            }
        }
        return ""
    }

    /** Додає правило й застосовує його до вже наявних операцій без категорії. */
    fun addRule(kw: String, category: String) {
        val k = kw.trim().lowercase()
        if (k.isEmpty()) return
        addCategory(category)
        writableDatabase.execSQL(
            "INSERT OR REPLACE INTO rules(kw,category) VALUES(?,?)", arrayOf<Any?>(k, category)
        )
        val hit = ArrayList<Long>()
        readableDatabase.rawQuery("SELECT rowid, descr FROM tx WHERE category=''", null).use { c ->
            while (c.moveToNext()) {
                if (c.getString(1).lowercase().contains(k)) hit.add(c.getLong(0))
            }
        }
        for (n in hit) setCategory(n, category)
    }

    fun deleteRule(kw: String) {
        writableDatabase.execSQL("DELETE FROM rules WHERE kw=?", arrayOf<Any?>(kw))
    }

    // ---------- операції ----------
    /** Повертає номер запису або -1, якщо така операція вже є. */
    fun addTx(
        id: String, ts: Long, source: String, amount: Long, descr: String, category: String,
        cur: String = "", orig: Long = 0L
    ): Long {
        var cat = category.trim().lowercase()
        if (cat.isEmpty()) cat = autoCategory(descr)
        if (cat.isNotEmpty()) addCategory(cat)
        val cv = ContentValues()
        cv.put("id", id)
        cv.put("ts", ts)
        cv.put("source", source)
        cv.put("amount", amount)
        cv.put("descr", descr)
        cv.put("category", cat)
        cv.put("cur", cur)
        cv.put("orig", orig)
        return writableDatabase.insertWithOnConflict("tx", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
    }

    fun setCategory(n: Long, category: String) {
        val cat = category.trim().lowercase()
        if (cat.isNotEmpty()) addCategory(cat)
        writableDatabase.execSQL("UPDATE tx SET category=? WHERE rowid=?", arrayOf<Any?>(cat, n))
    }

    fun deleteTx(n: Long) {
        writableDatabase.execSQL("DELETE FROM tx WHERE rowid=?", arrayOf<Any?>(n))
    }

    private fun query(where: String, args: Array<String>, limit: Int): List<Tx> {
        val out = ArrayList<Tx>()
        val sql = "SELECT rowid, id, ts, source, amount, descr, category, cur, orig FROM tx $where " +
            "ORDER BY ts DESC, rowid DESC LIMIT $limit"
        readableDatabase.rawQuery(sql, args).use { c ->
            while (c.moveToNext()) {
                out.add(
                    Tx(
                        c.getLong(0), c.getString(1), c.getLong(2), c.getString(3),
                        c.getLong(4), c.getString(5), c.getString(6), c.getString(7), c.getLong(8)
                    )
                )
            }
        }
        return out
    }

    fun recent(limit: Int): List<Tx> = query("", arrayOf(), limit)

    fun recentBy(source: String, limit: Int): List<Tx> = query("WHERE source=?", arrayOf(source), limit)

    fun byCategory(name: String, limit: Int): List<Tx> = query("WHERE category=?", arrayOf(name), limit)

    fun get(n: Long): Tx? = query("WHERE rowid=?", arrayOf(n.toString()), 1).firstOrNull()

    // ---------- звіти ----------
    /** (витрати карткою, витрати готівкою, доходи) з початку періоду. Службові записи не враховуються. */
    fun periodTotals(since: Long): Triple<Long, Long, Long> {
        val sql = "SELECT " +
            "COALESCE(SUM(CASE WHEN source='card' AND amount<0 THEN -amount END),0), " +
            "COALESCE(SUM(CASE WHEN source='cash' AND amount<0 THEN -amount END),0), " +
            "COALESCE(SUM(CASE WHEN amount>0 THEN amount END),0) " +
            "FROM tx WHERE ts>=? AND cur='' AND descr!=? AND descr NOT LIKE ?"
        return readableDatabase.rawQuery(sql, arrayOf(since.toString(), CORRECTION, "$TRANSFER%")).use { c ->
            if (c.moveToFirst()) Triple(c.getLong(0), c.getLong(1), c.getLong(2)) else Triple(0L, 0L, 0L)
        }
    }

    /** Витрати за категоріями. source = "card" / "cash" залишає лише один рахунок. */
    fun categoryTotals(since: Long, source: String? = null): List<Pair<String, Long>> {
        val out = ArrayList<Pair<String, Long>>()
        val args = ArrayList<String>()
        args.add(since.toString())
        args.add(CORRECTION)
        args.add("$TRANSFER%")
        var src = ""
        if (source != null) {
            src = " AND source=?"
            args.add(source)
        }
        val sql = "SELECT category, SUM(-amount) s FROM tx WHERE ts>=? AND cur='' AND amount<0 AND descr!=? " +
            "AND descr NOT LIKE ?$src GROUP BY category ORDER BY s DESC"
        readableDatabase.rawQuery(sql, args.toTypedArray()).use { c ->
            while (c.moveToNext()) out.add(c.getString(0) to c.getLong(1))
        }
        return out
    }

    /** Скільки витрачено з рахунку (card / cash) від початку періоду. */
    fun spentBy(source: String, since: Long): Long {
        val sql = "SELECT COALESCE(SUM(-amount),0) FROM tx WHERE source=? AND ts>=? AND cur='' AND amount<0 " +
            "AND descr!=? AND descr NOT LIKE ?"
        return readableDatabase.rawQuery(sql, arrayOf(source, since.toString(), CORRECTION, "$TRANSFER%")).use { c ->
            if (c.moveToFirst()) c.getLong(0) else 0L
        }
    }

    /** Витрати й доходи в $ і € окремо: валюта -> (витрати, доходи) в центах. */
    fun foreignTotals(since: Long): Map<String, Pair<Long, Long>> {
        val out = LinkedHashMap<String, Pair<Long, Long>>()
        val sql = "SELECT cur, COALESCE(SUM(CASE WHEN orig<0 THEN -orig END),0), " +
            "COALESCE(SUM(CASE WHEN orig>0 THEN orig END),0) FROM tx " +
            "WHERE ts>=? AND cur!='' AND descr!=? AND descr NOT LIKE ? GROUP BY cur ORDER BY cur DESC"
        readableDatabase.rawQuery(sql, arrayOf(since.toString(), CORRECTION, "$TRANSFER%")).use { c ->
            while (c.moveToNext()) out[c.getString(0)] = c.getLong(1) to c.getLong(2)
        }
        return out
    }

    /** Витрати в одній валюті за категоріями (в центах). */
    fun foreignCategoryTotals(since: Long, cur: String): List<Pair<String, Long>> {
        val out = ArrayList<Pair<String, Long>>()
        val sql = "SELECT category, SUM(-orig) s FROM tx WHERE ts>=? AND cur=? AND orig<0 AND descr!=? " +
            "AND descr NOT LIKE ? GROUP BY category ORDER BY s DESC"
        readableDatabase.rawQuery(sql, arrayOf(since.toString(), cur, CORRECTION, "$TRANSFER%")).use { c ->
            while (c.moveToNext()) out.add(c.getString(0) to c.getLong(1))
        }
        return out
    }

    /** Скільки операцій рахунку ще без категорії. */
    fun uncategorizedCount(source: String): Int {
        val sql = "SELECT COUNT(*) FROM tx WHERE source=? AND category='' AND descr!=? AND descr NOT LIKE ?"
        return readableDatabase.rawQuery(sql, arrayOf(source, CORRECTION, "$TRANSFER%")).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    companion object {
        const val CORRECTION = "Корекція готівки"

        private const val BANK_TABLE = "CREATE TABLE IF NOT EXISTS bank_accounts(id TEXT PRIMARY KEY, " +
            "cur TEXT NOT NULL DEFAULT '', bal INTEGER NOT NULL DEFAULT 0, credit INTEGER NOT NULL DEFAULT 0, " +
            "pan TEXT NOT NULL DEFAULT '', type TEXT NOT NULL DEFAULT '')"

        private const val JAR_TABLE = "CREATE TABLE IF NOT EXISTS jars(id TEXT PRIMARY KEY, title TEXT NOT NULL DEFAULT '', " +
            "cur TEXT NOT NULL DEFAULT '', bal INTEGER NOT NULL DEFAULT 0, goal INTEGER NOT NULL DEFAULT 0)"

        private const val SUB_CUR = "ALTER TABLE accounts ADD COLUMN cur TEXT NOT NULL DEFAULT ''"

        private const val SUB_TABLE = "CREATE TABLE IF NOT EXISTS accounts(id INTEGER PRIMARY KEY AUTOINCREMENT, " +
            "parent TEXT NOT NULL, name TEXT NOT NULL, icon TEXT NOT NULL DEFAULT '', amount INTEGER NOT NULL DEFAULT 0)"

        /** Переказ готівки на картку: зменшує готівку, але не є витратою й не чіпає баланс картки. */
        const val TRANSFER = "Переказ на картку"

        /** Службові записи не потрапляють у витрати, доходи й денні підсумки. */
        fun isInternal(descr: String): Boolean = descr == CORRECTION || descr.startsWith(TRANSFER)

        val DEFAULT_ICONS: List<Pair<String, String>> = listOf(
            "їжа" to "🍔",
            "транспорт" to "🚌",
            "розваги" to "🎮",
            "покупки" to "🛍️",
            "здоров'я" to "💊",
            "інше" to "📦"
        )

        @Volatile
        private var inst: Store? = null

        fun get(ctx: Context): Store {
            return inst ?: synchronized(this) {
                inst ?: Store(ctx.applicationContext).also { inst = it }
            }
        }
    }
}
