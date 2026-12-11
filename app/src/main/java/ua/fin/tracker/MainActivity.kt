package ua.fin.tracker

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
private val INK = Color.parseColor("#1C1B1F")
private val GRAY = Color.parseColor("#6B6B6B")
private val RED = Color.parseColor("#B3261E")
private val GREEN = Color.parseColor("#1B7F3B")
private val ORANGE = Color.parseColor("#C25E00")
private val BG = Color.parseColor("#F2F4F3")

class MainActivity : Activity() {
    private lateinit var store: Store
    private lateinit var root: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var content: LinearLayout
    private lateinit var nav: LinearLayout
    private val navViews = HashMap<String, TextView>()
    private val navItems = listOf(
        "home" to "🏠\nГоловна",
        "reports" to "📊\nЗвіти",
        "cats" to "📁\nКатегорії",
        "more" to "⚙️\nЩе"
    )

    private var tab = "home"
    private var period = "month"
    private var status = ""

    // ---------- життєвий цикл ----------
    private var ready = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Якщо минулого разу застосунок вилетів, показуємо причину замість звичайного екрана
        val crash = CrashLog.read(this)
        if (crash != null) {
            showCrash(crash)
            return
        }
        try {
            store = Store.get(this)
            Notifier.ensureChannel(this)
            build()
            ready = true
            if (connected()) SyncJobService.schedule(this)
            render()
        } catch (e: Throwable) {
            ready = false
            showCrash("Помилка запуску\n" + CrashLog.trace(e))
        }
    }

    override fun onResume() {
        super.onResume()
        if (ready && connected()) refresh(false)
    }

    private fun showCrash(trace: String) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(16), dp(24), dp(16), dp(16))
        box.addView(text("Застосунок вилетів", 22f, true, RED))
        box.addView(text("Зроби скриншот цього екрана й надішли його Claude. Або натисни «Скопіювати» і встав текст у чат.", 14f, false, GRAY))
        val t = text(trace.take(4000), 11f, false, INK)
        t.typeface = Typeface.MONOSPACE
        t.setTextIsSelectable(true)
        t.setPadding(0, dp(12), 0, dp(12))
        box.addView(t)
        box.addView(button("Скопіювати текст") {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("crash", trace))
            toast("Скопійовано")
        })
        box.addView(button("Очистити й спробувати знову") {
            CrashLog.clear(this)
            recreate()
        })
        val sv = ScrollView(this)
        sv.setBackgroundColor(BG)
        sv.addView(box, ViewGroup.LayoutParams(MATCH, WRAP))
        setContentView(sv)
    }

    private fun connected(): Boolean = store.meta("token") != null && store.meta("account") != null

    // ---------- допоміжні елементи інтерфейсу ----------
    private fun dp(x: Int): Int = (x * resources.displayMetrics.density).toInt()

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun text(s: String, size: Float = 15f, bold: Boolean = false, color: Int = INK): TextView {
        val t = TextView(this)
        t.text = s
        t.textSize = size
        t.setTextColor(color)
        if (bold) t.setTypeface(null, Typeface.BOLD)
        return t
    }

    private fun card(): LinearLayout {
        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL
        l.setPadding(dp(14), dp(12), dp(14), dp(12))
        val bg = GradientDrawable()
        bg.setColor(Color.WHITE)
        bg.cornerRadius = dp(14).toFloat()
        l.background = bg
        val lp = LinearLayout.LayoutParams(MATCH, WRAP)
        lp.bottomMargin = dp(10)
        l.layoutParams = lp
        return l
    }

    private fun button(label: String, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = label
        b.isAllCaps = false
        b.setOnClickListener { onClick() }
        return b
    }

    private fun heading(s: String): TextView {
        val t = text(s, 18f, true)
        t.setPadding(0, dp(10), 0, dp(8))
        return t
    }

    private fun add(v: View) {
        content.addView(v)
    }

    private fun build() {
        root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(BG)

        scroll = ScrollView(this)
        content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(dp(16), dp(16), dp(16), dp(16))
        scroll.addView(content, ViewGroup.LayoutParams(MATCH, WRAP))
        root.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))

        nav = LinearLayout(this)
        nav.orientation = LinearLayout.HORIZONTAL
        nav.setBackgroundColor(Color.WHITE)
        for ((key, label) in navItems) {
            val t = text(label, 12f)
            t.gravity = Gravity.CENTER
            t.setPadding(0, dp(8), 0, dp(8))
            t.setOnClickListener {
                tab = key
                render()
            }
            nav.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
            navViews[key] = t
        }
        root.addView(nav, LinearLayout.LayoutParams(MATCH, WRAP))
        setContentView(root)
    }

    private fun render() {
        try {
            renderInner()
        } catch (e: Throwable) {
            content.removeAllViews()
            add(text("Помилка екрана. Зроби скриншот і надішли Claude:", 16f, true, RED))
            val t = text(CrashLog.trace(e).take(3500), 11f, false, INK)
            t.typeface = Typeface.MONOSPACE
            t.setTextIsSelectable(true)
            add(t)
        }
    }

    private fun renderInner() {
        content.removeAllViews()
        val isConnected = connected()
        nav.visibility = if (isConnected) View.VISIBLE else View.GONE
        if (!isConnected) {
            renderSetup()
            return
        }
        for ((k, v) in navViews) v.setTextColor(if (k == tab) GREEN else GRAY)
        when (tab) {
            "home" -> renderHome()
            "reports" -> renderReports()
            "cats" -> renderCats()
            else -> renderMore()
        }
    }

    // ---------- підключення ----------
    private fun renderSetup() {
        add(text("Мої фінанси", 28f, true))
        add(text("Витрати з картки Monobank підтягуються автоматично, готівку додаєш сам. Усе зберігається тільки на цьому телефоні.", 15f, false, GRAY))
        val c = card()
        c.setPadding(dp(14), dp(12), dp(14), dp(12))
        c.addView(text("Як отримати токен", 17f, true))
        c.addView(text("1. Відкрий api.monobank.ua\n2. Увійди через застосунок monobank (QR-код або посилання)\n3. Скопіюй токен і встав його нижче"))
        val top = LinearLayout.LayoutParams(MATCH, WRAP)
        top.topMargin = dp(16)
        c.layoutParams = top
        add(c)
        add(button("Відкрити api.monobank.ua") {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://api.monobank.ua/")))
        })
        val et = EditText(this)
        et.hint = "Встав токен Monobank"
        et.setSingleLine(true)
        et.inputType = InputType.TYPE_CLASS_TEXT
        add(et)
        val st = text("", 13f, false, RED)
        add(st)
        add(button("Підключити") { connect(et.text.toString().trim(), st) })
    }

    private fun connect(token: String, st: TextView) {
        if (token.length < 20) {
            st.setTextColor(RED)
            st.text = "Схоже, токен занадто короткий"
            return
        }
        st.setTextColor(GRAY)
        st.text = "Перевіряю…"
        Thread {
            try {
                val accs = Mono.clientInfo(token)
                runOnUiThread { pickAccount(token, accs) }
            } catch (e: Exception) {
                runOnUiThread {
                    st.setTextColor(RED)
                    st.text = Mono.explain(e)
                }
            }
        }.start()
    }

    private fun pickAccount(token: String, all: List<Mono.Account>) {
        val accs = all.filter { it.currency == 980 }
        if (accs.isEmpty()) {
            toast("Не знайшов гривневих карток у цьому акаунті")
            return
        }
        if (accs.size == 1) {
            saveConnection(token, accs[0])
            return
        }
        val labels = accs.map { it.label() }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Яку картку відстежувати?")
            .setItems(labels) { _, i -> saveConnection(token, accs[i]) }
            .setNegativeButton("Скасувати", null)
            .show()
    }

    private fun saveConnection(token: String, acc: Mono.Account) {
        try {
            store.setMeta("token", Vault.encrypt(token))
        } catch (e: Exception) {
            toast("Не вдалося безпечно зберегти токен: " + (e.message ?: ""))
            return
        }
        store.setMeta("account", acc.id)
        store.setMeta("account_label", acc.label())
        store.setMeta("card_balance", (acc.balance - acc.creditLimit).toString())
        store.setMeta("last_ts", null)
        store.setMeta("last_run", null)
        SyncJobService.schedule(this)
        askNotif(true)
        tab = "home"
        status = "Завантажую виписку за 30 днів…"
        render()
        Thread {
            val r = Sync.run(applicationContext, false, true)
            runOnUiThread {
                status = r.error ?: ""
                render()
            }
        }.start()
    }

    private fun askNotif(quiet: Boolean) {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            } else if (!quiet) {
                toast("Сповіщення вже дозволено")
            }
        } else if (!quiet) {
            toast("Сповіщення вже увімкнені")
        }
    }

    private fun refresh(manual: Boolean) {
        if (manual) {
            status = "Оновлюю…"
            render()
        }
        Thread {
            val r = Sync.run(applicationContext, false)
            val err: String? = r.error
            runOnUiThread {
                status = when {
                    err != null -> err
                    r.skipped && manual -> "Щойно оновлено. Спробуй за хвилину."
                    manual -> "Оновлено. Нових операцій: " + r.added
                    else -> ""
                }
                if (connected()) render()
            }
        }.start()
    }

    // ---------- головна ----------
    private fun renderHome() {
        val cardBal = store.cardBalance()
        val cashBal = store.cashBalance()
        val c = card()
        c.addView(text("Усього", 13f, false, GRAY))
        c.addView(text(Fmt.money(cardBal + cashBal), 32f, true))
        c.addView(text("💳 Картка: " + Fmt.money(cardBal)))
        c.addView(text("💵 Готівка: " + Fmt.money(cashBal)))
        add(c)

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.addView(button("＋ Готівка") { cashDialog() }, LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(button("⟳ Оновити") { refresh(true) }, LinearLayout.LayoutParams(0, WRAP, 1f))
        add(row)
        if (status.isNotEmpty()) add(text(status, 13f, false, GRAY))

        add(heading("Останні операції"))
        val list = store.recent(40)
        if (list.isEmpty()) {
            add(text("Поки що немає операцій. Оплати карткою з'являться тут автоматично, а готівку додай кнопкою вище.", 14f, false, GRAY))
        }
        for (t in list) add(txRow(t))
        if (list.isNotEmpty()) add(text("Натисни на операцію, щоб обрати категорію. Довге натискання на готівковій - видалити.", 12f, false, GRAY))
    }

    private fun txRow(t: Tx): View {
        val c = card()
        val color = if (t.amount < 0) RED else GREEN
        val name = if (t.descr.isEmpty()) "—" else t.descr
        c.addView(text(Fmt.signed(t.amount) + "  ·  " + name, 16f, true, color))
        val cat = if (t.category.isEmpty()) "Без категорії" else Fmt.disp(t.category)
        val src = if (t.source == "card") "💳" else "💵"
        c.addView(
            text(
                Fmt.time(t.ts) + " · " + src + " · 🏷 " + cat,
                13f, false, if (t.category.isEmpty()) ORANGE else GRAY
            )
        )
        c.setOnClickListener { chooseCategory(t) }
        c.setOnLongClickListener {
            if (t.source == "cash") confirmDeleteTx(t) else toast("Операції з картки видалити не можна")
            true
        }
        return c
    }

    private fun chooseCategory(t: Tx) {
        val cats = store.categories()
        val items = ArrayList<String>()
        items.add("— без категорії")
        for (c in cats) items.add(Fmt.disp(c))
        items.add("➕ Нова категорія…")
        val checked = if (t.category.isEmpty()) 0 else cats.indexOf(t.category) + 1
        AlertDialog.Builder(this)
            .setTitle(Fmt.signed(t.amount) + " · " + t.descr)
            .setSingleChoiceItems(items.toTypedArray(), checked) { d, which ->
                d.dismiss()
                when {
                    which == 0 -> {
                        store.setCategory(t.n, "")
                        render()
                    }
                    which == items.size - 1 -> newCategoryDialog { name ->
                        store.setCategory(t.n, name)
                        afterPick(t, name)
                    }
                    else -> {
                        val name = cats[which - 1]
                        store.setCategory(t.n, name)
                        afterPick(t, name)
                    }
                }
            }
            .setNegativeButton("Скасувати", null)
            .show()
    }

    /** Для оплат карткою пропонуємо запам'ятати вибір для цього продавця. */
    private fun afterPick(t: Tx, name: String) {
        if (t.source != "card" || t.descr.trim().isEmpty()) {
            render()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Запам'ятати?")
            .setMessage("Завжди ставити категорію «" + Fmt.disp(name) + "» для «" + t.descr + "»?")
            .setPositiveButton("Так") { _, _ ->
                store.addRule(t.descr, name)
                render()
            }
            .setNegativeButton("Ні") { _, _ -> render() }
            .setOnCancelListener { render() }
            .show()
    }

    private fun confirmDeleteTx(t: Tx) {
        AlertDialog.Builder(this)
            .setTitle("Видалити запис?")
            .setMessage(Fmt.signed(t.amount) + " · " + t.descr)
            .setPositiveButton("Видалити") { _, _ ->
                store.deleteTx(t.n)
                render()
            }
            .setNegativeButton("Скасувати", null)
            .show()
    }

    private fun newCategoryDialog(onName: (String) -> Unit) {
        val et = EditText(this)
        et.hint = "Назва категорії"
        et.setSingleLine(true)
        et.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        val box = LinearLayout(this)
        box.setPadding(dp(20), dp(8), dp(20), 0)
        box.addView(et, LinearLayout.LayoutParams(MATCH, WRAP))
        AlertDialog.Builder(this)
            .setTitle("Нова категорія")
            .setView(box)
            .setPositiveButton("Створити") { _, _ ->
                val name = et.text.toString().trim().lowercase()
                if (name.isEmpty() || name.length > 30) {
                    toast("Назва має бути від 1 до 30 символів")
                } else {
                    store.addCategory(name)
                    onName(name)
                }
            }
            .setNegativeButton("Скасувати", null)
            .show()
    }

    private fun cashDialog() {
        val lay = LinearLayout(this)
        lay.orientation = LinearLayout.VERTICAL
        lay.setPadding(dp(20), dp(8), dp(20), 0)

        val kind = RadioGroup(this)
        kind.orientation = RadioGroup.HORIZONTAL
        val rExp = RadioButton(this)
        rExp.text = "Витрата"
        rExp.id = View.generateViewId()
        val rInc = RadioButton(this)
        rInc.text = "Дохід"
        rInc.id = View.generateViewId()
        kind.addView(rExp)
        kind.addView(rInc)
        rExp.isChecked = true

        val amount = EditText(this)
        amount.hint = "Сума, ₴"
        amount.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        val note = EditText(this)
        note.hint = "Коментар (кава, таксі…)"
        note.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES

        val cats = store.categories()
        val names = ArrayList<String>()
        names.add("Без категорії")
        for (c in cats) names.add(Fmt.disp(c))
        val spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, names)

        lay.addView(kind)
        lay.addView(amount)
        lay.addView(note)
        lay.addView(text("Категорія", 13f, false, GRAY))
        lay.addView(spinner)

        AlertDialog.Builder(this)
            .setTitle("Готівка")
            .setView(lay)
            .setPositiveButton("Додати") { _, _ ->
                val v = amount.text.toString().replace(',', '.').trim().toDoubleOrNull()
                if (v == null || v <= 0.0) {
                    toast("Введи суму")
                } else {
                    var kop = Math.round(v * 100)
                    if (rExp.isChecked) kop = -kop
                    val pos = spinner.selectedItemPosition
                    val cat = if (pos <= 0) "" else cats[pos - 1]
                    val descr = note.text.toString().trim().ifEmpty { "Готівка" }
                    store.addTx("cash-" + System.nanoTime(), System.currentTimeMillis() / 1000, "cash", kop, descr, cat)
                    render()
                }
            }
            .setNegativeButton("Скасувати", null)
            .show()
    }

    private fun setCashDialog() {
        val et = EditText(this)
        et.hint = "Скільки готівки зараз, ₴"
        et.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        val box = LinearLayout(this)
        box.setPadding(dp(20), dp(8), dp(20), 0)
        box.addView(et, LinearLayout.LayoutParams(MATCH, WRAP))
        AlertDialog.Builder(this)
            .setTitle("Сума готівки")
            .setView(box)
            .setPositiveButton("Зберегти") { _, _ ->
                val v = et.text.toString().replace(',', '.').trim().toDoubleOrNull()
                if (v == null || v < 0.0) {
                    toast("Введи суму")
                } else {
                    val diff = Math.round(v * 100) - store.cashBalance()
                    if (diff != 0L) {
                        store.addTx(
                            "cash-" + System.nanoTime(), System.currentTimeMillis() / 1000,
                            "cash", diff, Store.CORRECTION, ""
                        )
                    }
                    render()
                }
            }
            .setNegativeButton("Скасувати", null)
            .show()
    }

    // ---------- звіти ----------
    private fun renderReports() {
        add(text("Звіти", 22f, true))
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        for ((k, label) in listOf("today" to "Сьогодні", "week" to "Тиждень", "month" to "Місяць")) {
            val b = button(label) {
                period = k
                render()
            }
            b.alpha = if (k == period) 1f else 0.5f
            row.addView(b, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        add(row)

        val since = periodStart(period)
        val (expCard, expCash, income) = store.periodTotals(since)
        val c = card()
        c.addView(text("Витрати", 13f, false, GRAY))
        c.addView(text(Fmt.money(expCard + expCash), 28f, true, RED))
        c.addView(text("💳 " + Fmt.money(expCard) + "   💵 " + Fmt.money(expCash)))
        c.addView(text("Доходи: " + Fmt.money(income), 15f, false, GREEN))
        add(c)

        val rows = store.categoryTotals(since)
        if (rows.isEmpty()) {
            add(text("У цьому періоді витрат ще немає.", 14f, false, GRAY))
            return
        }
        var max = 1L
        for (r in rows) if (r.second > max) max = r.second
        val cc = card()
        cc.addView(text("За категоріями", 17f, true))
        for ((cat, sum) in rows) {
            val name = if (cat.isEmpty()) "Без категорії" else Fmt.disp(cat)
            val line = text(name + " — " + Fmt.money(sum), 15f, false, if (cat.isEmpty()) ORANGE else INK)
            line.setPadding(0, dp(8), 0, dp(2))
            cc.addView(line)
            val bar = LinearLayout(this)
            bar.orientation = LinearLayout.HORIZONTAL
            bar.weightSum = 100f
            var pct = (sum * 100 / max).toInt()
            if (pct < 2) pct = 2
            val fill = View(this)
            fill.setBackgroundColor(GREEN)
            bar.addView(fill, LinearLayout.LayoutParams(0, dp(6), pct.toFloat()))
            bar.addView(View(this), LinearLayout.LayoutParams(0, dp(6), (100 - pct).toFloat()))
            cc.addView(bar)
        }
        add(cc)
    }

    // ---------- категорії ----------
    private fun renderCats() {
        add(text("Категорії", 22f, true))
        add(button("➕ Нова категорія") { newCategoryDialog { render() } })
        val totals = store.categoryTotals(periodStart("month")).toMap()
        for (name in store.categories()) {
            val c = card()
            c.addView(text("📁 " + Fmt.disp(name), 17f, true))
            c.addView(text("Цього місяця: " + Fmt.money(totals[name] ?: 0L), 13f, false, GRAY))
            c.setOnClickListener { categoryDialog(name) }
            add(c)
        }
        val rules = store.rules()
        if (rules.isNotEmpty()) {
            add(heading("Автоматичні правила"))
            for ((kw, cat) in rules) {
                val c = card()
                c.addView(text("«" + kw + "» → " + Fmt.disp(cat), 15f))
                c.setOnClickListener {
                    AlertDialog.Builder(this)
                        .setTitle("Видалити правило?")
                        .setMessage("«" + kw + "» → " + Fmt.disp(cat))
                        .setPositiveButton("Видалити") { _, _ ->
                            store.deleteRule(kw)
                            render()
                        }
                        .setNegativeButton("Скасувати", null)
                        .show()
                }
                add(c)
            }
        }
    }

    private fun categoryDialog(name: String) {
        val ops = store.byCategory(name, 10)
        val msg = if (ops.isEmpty()) {
            "Операцій поки немає."
        } else {
            ops.joinToString("\n") { Fmt.time(it.ts) + "  " + Fmt.signed(it.amount) + "  " + it.descr }
        }
        AlertDialog.Builder(this)
            .setTitle("📁 " + Fmt.disp(name))
            .setMessage(msg)
            .setPositiveButton("Закрити", null)
            .setNegativeButton("Видалити категорію") { _, _ ->
                AlertDialog.Builder(this)
                    .setTitle("Видалити «" + Fmt.disp(name) + "»?")
                    .setMessage("Операції залишаться, просто стануть без категорії.")
                    .setPositiveButton("Видалити") { _, _ ->
                        store.deleteCategory(name)
                        render()
                    }
                    .setNegativeButton("Скасувати", null)
                    .show()
            }
            .show()
    }

    // ---------- налаштування ----------
    private fun renderMore() {
        add(text("Налаштування", 22f, true))
        val c = card()
        c.addView(text("Підключена картка", 13f, false, GRAY))
        c.addView(text(store.meta("account_label") ?: "—", 16f, true))
        add(c)
        add(button("Вказати суму готівки") { setCashDialog() })
        add(button("Дозволити сповіщення") { askNotif(false) })
        add(button("Змінити токен / відключитися") { disconnect() })
        val info = card()
        info.addView(text("Про безпеку", 15f, true))
        info.addView(
            text(
                "Токен зберігається тільки на цьому телефоні в зашифрованому вигляді (Android Keystore) і " +
                    "надсилається лише до api.monobank.ua. Він дає тільки читання виписки: гроші ним " +
                    "списати чи переказати неможливо. Новий токен можна будь-коли створити на api.monobank.ua, " +
                    "старий при цьому перестане діяти.\n\nНові оплати перевіряються у фоні приблизно раз на 15 хвилин, " +
                    "а при відкритті застосунку - одразу.",
                13f, false, GRAY
            )
        )
        val lp = LinearLayout.LayoutParams(MATCH, WRAP)
        lp.topMargin = dp(12)
        info.layoutParams = lp
        add(info)
    }

    private fun disconnect() {
        AlertDialog.Builder(this)
            .setTitle("Відключити Monobank?")
            .setMessage("Токен буде видалено з телефона. Збережені операції залишаться.")
            .setPositiveButton("Відключити") { _, _ ->
                for (k in listOf("token", "account", "account_label", "last_ts", "last_run", "card_balance")) {
                    store.setMeta(k, null)
                }
                SyncJobService.cancel(this)
                render()
            }
            .setNegativeButton("Скасувати", null)
            .show()
    }
}
