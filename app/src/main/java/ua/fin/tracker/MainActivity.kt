package ua.fin.tracker

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.util.Calendar
import java.util.Locale

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

private val SLICE: List<Int> = listOf(
    0xFF2F6FE4.toInt(), 0xFF1B9E6B.toInt(), 0xFFF07A1A.toInt(), 0xFF8E44D6.toInt(),
    0xFFE5484D.toInt(), 0xFF14A5B8.toInt(), 0xFFD6A100.toInt(), 0xFFE255A1.toInt()
)
private val GRAY_SLICE: Int = 0xFF9AA5A0.toInt()

private val EMOJIS: List<String> = listOf(
    "🍔", "🍕", "🍟", "🌮", "🍣", "🍜", "🥗", "🍎",
    "🥖", "🍰", "🍫", "🍦", "☕", "🍺", "🍷", "🥤",
    "🛒", "🛍️", "👕", "👟", "👗", "💄", "💇", "💍",
    "🚌", "🚕", "🚗", "⛽", "🚇", "🚲", "🛵", "✈️",
    "🚆", "🚢", "🏨", "🏖️", "🗺️", "🏠", "🛋️", "💡",
    "🔌", "🚿", "🧹", "🔧", "🔨", "📱", "💻", "🎧",
    "📷", "🖥️", "🎮", "🎬", "🎵", "🎤", "🎲", "⚽",
    "🏀", "🎾", "🏋️", "🧘", "🎨", "📚", "🎓", "✏️",
    "🧸", "🎁", "🎂", "🎉", "💐", "💊", "🏥", "🦷",
    "👓", "🩺", "🧴", "🐶", "🐱", "🐟", "🌳", "🌱",
    "🚬", "🧾", "💳", "💰", "💵", "💶", "🏦", "📈",
    "💼", "📦", "📮", "🔒", "⭐", "❤️", "🛡️", "🧰",
    "⚙️", "🌐", "📞", "❓"
)

class MainActivity : Activity() {
    private lateinit var store: Store
    private lateinit var pal: Palette
    private var accentBase: Int = Themes.accents[0].second

    private lateinit var scroll: ScrollView
    private lateinit var content: LinearLayout
    private lateinit var navBox: LinearLayout
    private lateinit var fab: TextView
    private val navIcons = HashMap<String, NavIcon>()
    private val navLabels = HashMap<String, TextView>()
    private val navPills = HashMap<String, LinearLayout>()
    private val navItems = listOf(
        Triple("home", "home", "Головна"),
        Triple("reports", "chart", "Звіти"),
        Triple("cats", "folder", "Категорії"),
        Triple("more", "menu", "Ще")
    )

    private var tab = "home"
    private var period = "month"
    private var status = ""
    private var ready = false

    // ---------- життєвий цикл ----------
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pal = Themes.palette(isNight(), accentBase)
        // Якщо минулого разу застосунок вилетів, показуємо причину замість звичайного екрана
        val crash = CrashLog.read(this)
        if (crash != null) {
            showCrash(crash)
            return
        }
        try {
            store = Store.get(this)
            loadPalette()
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

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (ready && connected() && tab != "home") {
            tab = "home"
            render()
        } else {
            super.onBackPressed()
        }
    }

    private fun connected(): Boolean = store.meta("token") != null && store.meta("account") != null

    // ---------- тема ----------
    private fun isNight(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private fun loadPalette() {
        val mode = store.meta("theme") ?: "auto"
        val dark = when (mode) {
            "dark" -> true
            "light" -> false
            else -> isNight()
        }
        var idx = store.meta("accent")?.toIntOrNull() ?: 0
        if (idx < 0 || idx >= Themes.accents.size) idx = 0
        accentBase = Themes.accents[idx].second
        pal = Themes.palette(dark, accentBase)
    }

    private fun applyTheme() {
        loadPalette()
        build()
        render()
    }

    private fun applyBars() {
        window.setBackgroundDrawable(ColorDrawable(pal.bg))
        window.statusBarColor = pal.bg
        window.navigationBarColor = pal.surface
        var flags = 0
        if (!pal.dark) {
            flags = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        window.decorView.systemUiVisibility = flags
    }

    // ---------- допоміжні елементи інтерфейсу ----------
    private fun dp(x: Int): Int = (x * resources.displayMetrics.density).toInt()

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun dlg(): AlertDialog.Builder = AlertDialog.Builder(
        this,
        if (pal.dark) android.R.style.Theme_Material_Dialog_Alert else android.R.style.Theme_Material_Light_Dialog_Alert
    )

    private fun shape(fill: Int, radiusDp: Int, strokeColor: Int = 0, strokeDp: Int = 0): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(fill)
        g.cornerRadius = dp(radiusDp).toFloat()
        if (strokeDp > 0) g.setStroke(dp(strokeDp), strokeColor)
        return g
    }

    private fun circle(fill: Int): GradientDrawable {
        val g = GradientDrawable()
        g.shape = GradientDrawable.OVAL
        g.setColor(fill)
        return g
    }

    private fun lp(
        w: Int, h: Int, weight: Float = 0f,
        l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0
    ): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(w, h, weight)
        p.setMargins(dp(l), dp(t), dp(r), dp(b))
        return p
    }

    private fun text(s: String, size: Float = 15f, bold: Boolean = false, color: Int = pal.ink): TextView {
        val t = TextView(this)
        t.text = s
        t.textSize = size
        t.setTextColor(color)
        if (bold) t.setTypeface(null, Typeface.BOLD)
        return t
    }

    private fun card(padH: Int = 16, padV: Int = 14): LinearLayout {
        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL
        l.setPadding(dp(padH), dp(padV), dp(padH), dp(padV))
        l.background = shape(pal.surface, 20, pal.line, 1)
        l.layoutParams = lp(MATCH, WRAP, 0f, 0, 0, 0, 12)
        return l
    }

    private fun button(label: String, primary: Boolean = true, onClick: () -> Unit): TextView {
        val b = TextView(this)
        b.text = label
        b.textSize = 15f
        b.setTypeface(null, Typeface.BOLD)
        b.gravity = Gravity.CENTER
        b.setPadding(dp(16), dp(13), dp(16), dp(13))
        if (primary) {
            b.setTextColor(Color.WHITE)
            b.background = shape(accentBase, 14)
        } else {
            b.setTextColor(pal.accent)
            b.background = shape(Themes.withAlpha(pal.accent, 30), 14)
        }
        b.layoutParams = lp(MATCH, WRAP, 0f, 0, 6, 0, 6)
        b.setOnClickListener { onClick() }
        return b
    }

    private fun input(hint: String, type: Int): EditText {
        val e = EditText(this)
        e.hint = hint
        e.inputType = type
        e.setSingleLine(true)
        e.setTextColor(pal.ink)
        e.setHintTextColor(pal.sub)
        e.setPadding(dp(14), dp(12), dp(14), dp(12))
        e.background = shape(pal.surface, 14, pal.line, 1)
        e.layoutParams = lp(MATCH, WRAP, 0f, 0, 6, 0, 6)
        return e
    }

    private fun sectionTitle(s: String): TextView {
        val t = text(s, 18f, true)
        t.setPadding(0, dp(8), 0, dp(8))
        return t
    }

    private fun pageTitle(s: String): TextView {
        val t = text(s, 26f, true)
        t.setPadding(0, dp(4), 0, dp(12))
        return t
    }

    private fun add(v: View) {
        content.addView(v)
    }

    private fun segment(options: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit): LinearLayout {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.HORIZONTAL
        box.background = shape(pal.surface, 14, pal.line, 1)
        box.setPadding(dp(4), dp(4), dp(4), dp(4))
        for ((key, label) in options) {
            val t = TextView(this)
            t.text = label
            t.gravity = Gravity.CENTER
            t.textSize = 14f
            t.setPadding(dp(6), dp(10), dp(6), dp(10))
            if (key == selected) {
                t.setTextColor(Color.WHITE)
                t.setTypeface(null, Typeface.BOLD)
                t.background = shape(accentBase, 11)
            } else {
                t.setTextColor(pal.sub)
            }
            t.setOnClickListener { onPick(key) }
            box.addView(t, lp(0, WRAP, 1f))
        }
        box.layoutParams = lp(MATCH, WRAP, 0f, 0, 4, 0, 12)
        return box
    }

    /** Сітка іконок з прокруткою: тап обирає іконку. */
    private fun emojiPicker(sel: Array<String>): View {
        val sv = ScrollView(this)
        val grid = LinearLayout(this)
        grid.orientation = LinearLayout.VERTICAL
        val views = ArrayList<TextView>()
        fun paint() {
            for (v in views) {
                v.background = if (v.text.toString() == sel[0]) circle(Themes.withAlpha(pal.accent, 80)) else null
            }
        }
        val perRow = 7
        var i = 0
        while (i < EMOJIS.size) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            for (k in i until Math.min(i + perRow, EMOJIS.size)) {
                val e = EMOJIS[k]
                val t = TextView(this)
                t.text = e
                t.textSize = 24f
                t.gravity = Gravity.CENTER
                t.setOnClickListener {
                    sel[0] = e
                    paint()
                }
                views.add(t)
                row.addView(t, lp(0, dp(44), 1f, 1, 1, 1, 1))
            }
            grid.addView(row)
            i += perRow
        }
        paint()
        sv.addView(grid)
        sv.layoutParams = LinearLayout.LayoutParams(MATCH, dp(270))
        return sv
    }

    // ---------- екран помилки ----------
    private fun showCrash(trace: String) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(16), dp(32), dp(16), dp(16))
        box.addView(text("Застосунок вилетів", 22f, true, pal.red))
        box.addView(text("Зроби скриншот цього екрана й надішли його Claude. Або натисни «Скопіювати» і встав текст у чат.", 14f, false, pal.sub))
        val t = text(trace.take(4000), 11f, false, pal.ink)
        t.typeface = Typeface.MONOSPACE
        t.setTextIsSelectable(true)
        t.setPadding(0, dp(12), 0, dp(12))
        box.addView(t)
        box.addView(button("Скопіювати текст") {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("crash", trace))
            toast("Скопійовано")
        })
        box.addView(button("Очистити й спробувати знову", false) {
            CrashLog.clear(this)
            recreate()
        })
        val sv = ScrollView(this)
        sv.setBackgroundColor(pal.bg)
        sv.addView(box, ViewGroup.LayoutParams(MATCH, WRAP))
        setContentView(sv)
    }

    // ---------- каркас: контент, нижнє меню, кнопка ＋ ----------
    private fun build() {
        applyBars()
        navIcons.clear()
        navLabels.clear()
        navPills.clear()

        val outer = FrameLayout(this)
        outer.setBackgroundColor(pal.bg)

        val main = LinearLayout(this)
        main.orientation = LinearLayout.VERTICAL

        scroll = ScrollView(this)
        scroll.isVerticalScrollBarEnabled = false
        content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(dp(16), dp(12), dp(16), dp(24))
        scroll.addView(content, ViewGroup.LayoutParams(MATCH, WRAP))
        main.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))

        navBox = LinearLayout(this)
        navBox.orientation = LinearLayout.VERTICAL
        val line = View(this)
        line.setBackgroundColor(pal.line)
        navBox.addView(line, LinearLayout.LayoutParams(MATCH, 1))
        val nav = LinearLayout(this)
        nav.orientation = LinearLayout.HORIZONTAL
        nav.setBackgroundColor(pal.surface)
        for ((key, kind, label) in navItems) {
            val item = LinearLayout(this)
            item.orientation = LinearLayout.VERTICAL
            item.gravity = Gravity.CENTER_HORIZONTAL
            item.setPadding(0, dp(8), 0, dp(8))
            val pill = LinearLayout(this)
            pill.gravity = Gravity.CENTER
            pill.setPadding(dp(20), dp(5), dp(20), dp(5))
            val icon = NavIcon(this, kind)
            pill.addView(icon, LinearLayout.LayoutParams(dp(24), dp(24)))
            item.addView(pill, LinearLayout.LayoutParams(WRAP, WRAP))
            val lab = text(label, 11f)
            lab.gravity = Gravity.CENTER
            item.addView(lab, lp(WRAP, WRAP, 0f, 0, 2, 0, 0))
            item.setOnClickListener {
                tab = key
                render()
                scroll.post { scroll.scrollTo(0, 0) }
            }
            nav.addView(item, LinearLayout.LayoutParams(0, WRAP, 1f))
            navIcons[key] = icon
            navLabels[key] = lab
            navPills[key] = pill
        }
        navBox.addView(nav, LinearLayout.LayoutParams(MATCH, WRAP))
        main.addView(navBox, LinearLayout.LayoutParams(MATCH, WRAP))

        fab = TextView(this)
        fab.text = "+"
        fab.textSize = 30f
        fab.setTextColor(Color.WHITE)
        fab.gravity = Gravity.CENTER
        fab.background = circle(accentBase)
        fab.elevation = dp(6).toFloat()
        fab.setOnClickListener { cashDialog() }

        outer.addView(main, FrameLayout.LayoutParams(MATCH, MATCH))
        val fp = FrameLayout.LayoutParams(dp(58), dp(58), Gravity.BOTTOM or Gravity.END)
        fp.setMargins(0, 0, dp(18), dp(84))
        outer.addView(fab, fp)
        setContentView(outer)
    }

    private fun updateNav() {
        val navTab = if (tab == "card" || tab == "cash") "home" else tab
        for ((key, _, _) in navItems) {
            val on = key == navTab
            navIcons[key]?.tint = if (on) pal.accent else pal.sub
            navLabels[key]?.setTextColor(if (on) pal.accent else pal.sub)
            navLabels[key]?.setTypeface(null, if (on) Typeface.BOLD else Typeface.NORMAL)
            navPills[key]?.background = if (on) shape(Themes.withAlpha(pal.accent, 40), 16) else null
        }
    }

    private fun render() {
        try {
            renderInner()
        } catch (e: Throwable) {
            content.removeAllViews()
            add(text("Помилка екрана. Зроби скриншот і надішли Claude:", 16f, true, pal.red))
            val t = text(CrashLog.trace(e).take(3500), 11f, false, pal.ink)
            t.typeface = Typeface.MONOSPACE
            t.setTextIsSelectable(true)
            add(t)
        }
    }

    private fun renderInner() {
        content.removeAllViews()
        val isConnected = connected()
        navBox.visibility = if (isConnected) View.VISIBLE else View.GONE
        val showFab = isConnected && (tab == "home" || tab == "cash")
        fab.visibility = if (showFab) View.VISIBLE else View.GONE
        content.setPadding(dp(16), dp(12), dp(16), dp(if (showFab) 100 else 24))
        if (!isConnected) {
            renderSetup()
            return
        }
        updateNav()
        when (tab) {
            "home" -> renderHome()
            "card", "cash" -> renderAccount(tab)
            "reports" -> renderReports()
            "cats" -> renderCats()
            else -> renderMore()
        }
    }

    // ---------- підключення ----------
    private fun renderSetup() {
        val logo = TextView(this)
        logo.text = "💰"
        logo.textSize = 38f
        logo.gravity = Gravity.CENTER
        logo.background = shape(Themes.withAlpha(pal.accent, 40), 24)
        logo.layoutParams = lp(dp(76), dp(76), 0f, 0, 24, 0, 16)
        add(logo)
        add(text("Мої фінанси", 30f, true))
        val sub = text("Оплати карткою Monobank підтягуються самі, готівку додаєш ти. Усе зберігається тільки на цьому телефоні.", 15f, false, pal.sub)
        sub.setPadding(0, dp(6), 0, dp(16))
        add(sub)

        val c = card()
        c.addView(text("Як отримати токен", 17f, true))
        val steps = text("1. Відкрий api.monobank.ua\n2. Увійди через застосунок monobank (QR-код або посилання)\n3. Скопіюй токен і встав його нижче", 14f, false, pal.sub)
        steps.setPadding(0, dp(6), 0, 0)
        c.addView(steps)
        add(c)

        add(button("Відкрити api.monobank.ua", false) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://api.monobank.ua/")))
        })
        val et = input("Встав токен Monobank", InputType.TYPE_CLASS_TEXT)
        add(et)
        val st = text("", 13f, false, pal.red)
        add(st)
        add(button("Підключити") { connect(et.text.toString().trim(), st) })
    }

    private fun connect(token: String, st: TextView) {
        if (token.length < 20) {
            st.setTextColor(pal.red)
            st.text = "Схоже, токен занадто короткий"
            return
        }
        st.setTextColor(pal.sub)
        st.text = "Перевіряю…"
        Thread {
            try {
                val info = Mono.info(token)
                runOnUiThread { saveConnection(token, info) }
            } catch (e: Exception) {
                runOnUiThread {
                    st.setTextColor(pal.red)
                    st.text = Mono.explain(e)
                }
            }
        }.start()
    }

    private fun saveConnection(token: String, info: Mono.Info) {
        try {
            store.setMeta("token", Vault.encrypt(token))
        } catch (e: Exception) {
            toast("Не вдалося безпечно зберегти токен: " + (e.message ?: ""))
            return
        }
        val cnt = Sync.saveInfo(store, info)
        if (cnt == 0) {
            toast("Не знайшов карток у цьому акаунті")
            return
        }
        store.setMeta("account", "all")
        store.setMeta("last_run", null)
        SyncJobService.schedule(this)
        askNotif(true)
        tab = "home"
        status = "Завантажую виписки за 30 днів (картки по черзі, ~1 хв на кожну)…"
        render()
        Thread {
            val r = Sync.run(applicationContext, false, true)
            val err: String? = r.error
            runOnUiThread {
                status = err ?: ""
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
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val titleBox = LinearLayout(this)
        titleBox.orientation = LinearLayout.VERTICAL
        titleBox.addView(text(Fmt.monthTitle(), 13f, false, pal.sub))
        titleBox.addView(text("Мої фінанси", 26f, true))
        head.addView(titleBox, LinearLayout.LayoutParams(0, WRAP, 1f))
        val refreshBtn = TextView(this)
        refreshBtn.text = "⟳"
        refreshBtn.textSize = 22f
        refreshBtn.gravity = Gravity.CENTER
        refreshBtn.setTextColor(pal.accent)
        refreshBtn.background = circle(pal.surface)
        refreshBtn.setOnClickListener { refresh(true) }
        head.addView(refreshBtn, LinearLayout.LayoutParams(dp(44), dp(44)))
        head.layoutParams = lp(MATCH, WRAP, 0f, 0, 0, 0, 12)
        add(head)

        add(heroCard())
        add(safeDayCard())
        if (status.isNotEmpty()) {
            val s = text(status, 13f, false, pal.sub)
            s.setPadding(dp(4), 0, 0, dp(10))
            add(s)
        }

        // Два стовпчики: зліва картка, справа готівка
        val icons = store.categoryIcons()
        val cols = LinearLayout(this)
        cols.orientation = LinearLayout.HORIZONTAL
        cols.isBaselineAligned = false
        cols.addView(opsColumn("card", store.recentBy("card", 30), icons), lp(0, WRAP, 1f, 0, 0, 6, 0))
        cols.addView(opsColumn("cash", store.recentBy("cash", 30), icons), lp(0, WRAP, 1f, 6, 0, 0, 0))
        add(cols)

        val hint = text("Натисни на «Картка» або «Готівка», щоб відкрити рахунки (наприклад, відкладення). Натисни на операцію, щоб обрати категорію. Довге натискання на готівковій видаляє її.", 12f, false, pal.sub)
        hint.setPadding(dp(4), 0, dp(4), 0)
        add(hint)
    }

    /** Шапка стовпчика: назва, баланс, натискання відкриває рахунки. */
    private fun columnHeader(src: String): View {
        val isCard = src == "card"
        val bal = if (isCard) store.cardBalance() else store.cashIn("")
        val n = store.subs(src).size
        val c = card(12, 12)
        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.addView(text(if (isCard) "💳 Картка" else "💵 Готівка", 15f, true), LinearLayout.LayoutParams(0, WRAP, 1f))
        top.addView(text("›", 20f, false, pal.sub))
        c.addView(top)
        c.addView(text(Fmt.money(bal), 17f, true))
        for (f in (if (isCard) foreignCard() else foreignCash())) c.addView(text(f, 15f, true))
        if (n > 0) c.addView(text("Рахунків: $n", 11f, false, pal.sub))
        c.setOnClickListener {
            tab = src
            render()
            scroll.post { scroll.scrollTo(0, 0) }
        }
        return c
    }

    /** Один стовпчик головної: шапка рахунку й операції цього рахунку, згруповані за днями. */
    private fun opsColumn(src: String, list: List<Tx>, icons: Map<String, String>): LinearLayout {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.addView(columnHeader(src))
        if (src == "card") jarsCard(false)?.let { col.addView(it) }
        if (list.isEmpty()) {
            val t = text("Поки порожньо", 12f, false, pal.sub)
            t.setPadding(dp(4), 0, 0, 0)
            col.addView(t)
            return col
        }
        var i = 0
        while (i < list.size) {
            val key = Fmt.dayKey(list[i].ts)
            var j = i
            while (j < list.size && Fmt.dayKey(list[j].ts) == key) j++
            val lab = text(Fmt.dayLabel(list[i].ts), 12f, true, pal.sub)
            lab.setPadding(dp(4), dp(2), 0, dp(4))
            col.addView(lab)
            val c = card(10, 2)
            for (k in i until j) c.addView(txCell(list[k], icons, k > i))
            col.addView(c)
            i = j
        }
        return col
    }

    /** Екран картки чи готівки: баланс і додаткові рахунки (відкладення тощо). */
    private fun renderAccount(src: String) {
        val isCard = src == "card"
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val back = TextView(this)
        back.text = "‹"
        back.textSize = 28f
        back.gravity = Gravity.CENTER
        back.setTextColor(pal.accent)
        back.background = circle(pal.surface)
        back.setOnClickListener {
            tab = "home"
            render()
        }
        head.addView(back, LinearLayout.LayoutParams(dp(44), dp(44)))
        val title = text(if (isCard) "💳 Картка" else "💵 Готівка", 24f, true)
        title.setPadding(dp(12), 0, 0, 0)
        head.addView(title, LinearLayout.LayoutParams(0, WRAP, 1f))
        if (isCard) {
            val rb = TextView(this)
            rb.text = "⟳"
            rb.textSize = 22f
            rb.gravity = Gravity.CENTER
            rb.setTextColor(pal.accent)
            rb.background = circle(pal.surface)
            rb.setOnClickListener { refresh(true) }
            head.addView(rb, LinearLayout.LayoutParams(dp(44), dp(44)))
        }
        head.layoutParams = lp(MATCH, WRAP, 0f, 0, 0, 0, 12)
        add(head)

        val bal = if (isCard) store.cardBalance() else store.cashIn("")
        val subs = store.subs(src)
        val subSum = store.subTotal(src)
        val bc = card(18, 16)
        bc.addView(text("Усього", 13f, false, pal.sub))
        bc.addView(text(Fmt.money(bal), 30f, true))
        for (f in (if (isCard) foreignCard() else foreignCash())) bc.addView(text(f, 22f, true))
        if (isCard) bc.addView(text(store.meta("account_label") ?: "", 13f, false, pal.sub))
        if (!isCard) {
            val br = LinearLayout(this)
            br.orientation = LinearLayout.HORIZONTAL
            val b1 = button("Вказати суму", false) { setCashDialog() }
            b1.layoutParams = lp(0, WRAP, 1f, 0, 8, 6, 0)
            val b2 = button("Переказ на картку", false) { transferDialog() }
            b2.layoutParams = lp(0, WRAP, 1f, 6, 8, 0, 0)
            br.addView(b1)
            br.addView(b2)
            bc.addView(br)
        }
        add(bc)
        if (isCard && status.isNotEmpty()) {
            val s = text(status, 13f, false, pal.sub)
            s.setPadding(dp(4), 0, 0, dp(10))
            add(s)
        }

        if (isCard) {
            val banks = store.banks()
            if (banks.isNotEmpty()) {
                add(sectionTitle("Картки Monobank"))
                for (b in banks) {
                    val tail = if (b.pan.length >= 4) b.pan.takeLast(4) else b.type
                    val cc = card(14, 12)
                    val r = LinearLayout(this)
                    r.orientation = LinearLayout.HORIZONTAL
                    r.addView(text("💳 •••• " + tail + " · " + b.type, 15f, true), LinearLayout.LayoutParams(0, WRAP, 1f))
                    r.addView(text(Fmt.cur(b.cur, b.bal - b.credit), 16f, true))
                    cc.addView(r)
                    if (b.credit > 0L) {
                        val used = Math.max(0L, b.credit - b.bal)
                        cc.addView(text("Кредитний ліміт " + Fmt.cur(b.cur, b.credit) + " · використано " + Fmt.cur(b.cur, used), 12f, false, pal.sub))
                    }
                    add(cc)
                }
            }
            jarsCard(true)?.let { add(it) }
        }
        add(sectionTitle("Рахунки"))
        val mainIcon = if (isCard) "💳" else "💵"
        if (isCard) {
            add(subRow(mainIcon, "Основний", bal - subSum, "", null))
        } else {
            add(subRow(mainIcon, "Основний", store.cashIn("") - subSum, "", null))
            add(subRow("💵", "Долари", store.cashIn("USD") - store.subTotalIn(src, "USD"), "USD", null))
            add(subRow("💶", "Євро", store.cashIn("EUR") - store.subTotalIn(src, "EUR"), "EUR", null))
        }
        for (sub in subs) add(subRow(if (sub.icon.isEmpty()) "📁" else sub.icon, Fmt.disp(sub.name), sub.amount, sub.cur) { subDialog(sub) })
        add(button("＋ Новий рахунок") { newSubDialog(src) })
        val note = text(
            "Суми рахунків входять у баланс " + (if (isCard) "картки" else "готівки") +
                ", тому загальна сума на головній не змінюється.",
            12f, false, pal.sub
        )
        note.setPadding(dp(4), 0, dp(4), 0)
        add(note)
    }

    private fun subRow(icon: String, name: String, amount: Long, cur: String, onClick: (() -> Unit)?): View {
        val c = card(14, 12)
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val iv = TextView(this)
        iv.text = icon
        iv.textSize = 22f
        iv.gravity = Gravity.CENTER
        iv.background = circle(Themes.withAlpha(pal.accent, 40))
        row.addView(iv, lp(dp(46), dp(46), 0f, 0, 0, 12, 0))
        row.addView(text(name, 16f, true), LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(text(Fmt.cur(cur, amount), 16f, true, if (amount < 0) pal.red else pal.ink))
        if (onClick != null) {
            val arrow = text("›", 24f, false, pal.sub)
            arrow.setPadding(dp(8), 0, 0, 0)
            row.addView(arrow)
        }
        c.addView(row)
        if (onClick != null) c.setOnClickListener { onClick() }
        return c
    }

    /** Одне поле суми у фіксованій валюті рахунку (без перерахунку). onMinor - копійки/центи. */
    private fun amountDialog(title: String, hint: String, allowZero: Boolean, cur: String, onMinor: (Long) -> Unit) {
        val et = EditText(this)
        et.hint = hint
        et.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(8), dp(20), 0)
        box.addView(et, LinearLayout.LayoutParams(MATCH, WRAP))
        dlg()
            .setTitle(title)
            .setView(box)
            .setPositiveButton("Готово") { _, _ ->
                val v = et.text.toString().replace(',', '.').trim().toDoubleOrNull()
                if (v == null || v < 0.0 || (v == 0.0 && !allowZero)) {
                    toast("Введи суму")
                } else {
                    onMinor(Math.round(v * 100))
                }
            }
            .setNegativeButton("Скасувати", null)
            .show()
    }

    private fun newSubDialog(parent: String) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(8), dp(20), 0)
        val name = EditText(this)
        name.hint = "Назва (відкладення, подорож…)"
        name.setSingleLine(true)
        name.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        box.addView(name, LinearLayout.LayoutParams(MATCH, WRAP))
        val label = text("Іконка", 13f, false, pal.sub)
        label.setPadding(0, dp(12), 0, dp(4))
        box.addView(label)
        val picked = arrayOf("💰")
        box.addView(emojiPicker(picked))
        val cur = currencyGroup()
        box.addView(cur)
        val amount = EditText(this)
        amount.hint = "Скільки вже тут (можна пусто)"
        amount.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        box.addView(amount, LinearLayout.LayoutParams(MATCH, WRAP))
        dlg()
            .setTitle("Новий рахунок")
            .setView(box)
            .setPositiveButton("Створити") { _, _ ->
                val n = name.text.toString().trim()
                val raw = amount.text.toString().replace(',', '.').trim()
                val v = if (raw.isEmpty()) 0.0 else raw.toDoubleOrNull()
                if (n.isEmpty() || n.length > 30) {
                    toast("Назва має бути від 1 до 30 символів")
                } else if (v == null || v < 0.0) {
                    toast("Некоректна сума")
                } else {
                    val code = currencyOf(cur)
                    store.addSub(parent, n, picked[0], Math.round(v * 100), if (code == "UAH") "" else code)
                    render()
                }
            }
            .setNegativeButton("Скасувати", null)
            .show()
    }

    private fun subDialog(sub: Sub) {
        val items = arrayOf("➕ Додати суму", "➖ Зняти суму", "✏️ Задати суму", "💱 Змінити валюту рахунку", "🗑 Видалити рахунок")
        dlg()
            .setTitle(sub.icon + " " + Fmt.disp(sub.name) + " · " + Fmt.cur(sub.cur, sub.amount))
            .setItems(items) { _, which ->
                when (which) {
                    0 -> amountDialog("Додати до «" + Fmt.disp(sub.name) + "»", "Сума", false, sub.cur) { kop ->
                        store.setSubAmount(sub.id, sub.amount + kop)
                        render()
                    }
                    1 -> amountDialog("Зняти з «" + Fmt.disp(sub.name) + "»", "Сума", false, sub.cur) { kop ->
                        if (kop > sub.amount) {
                            toast("На рахунку лише " + Fmt.cur(sub.cur, sub.amount))
                        } else {
                            store.setSubAmount(sub.id, sub.amount - kop)
                            render()
                        }
                    }
                    2 -> amountDialog("Сума на «" + Fmt.disp(sub.name) + "»", "Скільки зараз", true, sub.cur) { kop ->
                        store.setSubAmount(sub.id, kop)
                        render()
                    }
                    3 -> dlg()
                        .setTitle("Валюта рахунку (суму не перераховую)")
                        .setItems(arrayOf("₴ гривня", "$ долар", "€ євро")) { _, w ->
                            store.setSubCur(sub.id, when (w) { 1 -> "USD"; 2 -> "EUR"; else -> "" })
                            render()
                        }
                        .setNegativeButton("Скасувати", null)
                        .show()
                    else -> dlg()
                        .setTitle("Видалити «" + Fmt.disp(sub.name) + "»?")
                        .setMessage("Гроші повернуться в основний рахунок.")
                        .setPositiveButton("Видалити") { _, _ ->
                            store.deleteSub(sub.id)
                            render()
                        }
                        .setNegativeButton("Скасувати", null)
                        .show()
                }
            }
            .setNegativeButton("Закрити", null)
            .show()
    }

    private fun heroCard(): View {
        val cardBal = store.cardBalance()
        val cashBal = store.cashIn("")
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.setPadding(dp(20), dp(18), dp(20), dp(18))
        val g = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(accentBase, Themes.darken(accentBase, 0.55f))
        )
        g.cornerRadius = dp(24).toFloat()
        c.background = g
        c.layoutParams = lp(MATCH, WRAP, 0f, 0, 0, 0, 12)

        // Загальна сума: усі рахунки, незалежно від категорій
        val (cardM, cashM, incomeM) = store.periodTotals(periodStart("month"))
        c.addView(text("Загальний баланс", 13f, false, Themes.withAlpha(Color.WHITE, 200)))
        val big = text(Fmt.money(cardBal + cashBal), 34f, true, Color.WHITE)
        big.setPadding(0, dp(2), 0, dp(8))
        c.addView(big)
        for (cur in listOf("USD", "EUR")) {
            val v = store.cardIn(cur)
            if (v != 0L) c.addView(text(Fmt.cur(cur, v), 18f, true, Color.WHITE))
        }
        val jars = store.jars()
        if (jars.isNotEmpty()) {
            val parts = ArrayList<String>()
            for (cur in listOf("", "USD", "EUR")) {
                val sum = jars.filter { it.cur == cur }.sumOf { it.bal }
                if (jars.any { it.cur == cur }) parts.add(Fmt.cur(cur, sum))
            }
            c.addView(text("🏺 Накопичення в банках: " + parts.joinToString(" · "), 13f, false, Themes.withAlpha(Color.WHITE, 220)))
        }
        val subAll = store.subTotal("card") + store.subTotal("cash")
        if (subAll > 0L) {
            c.addView(text("З них на додаткових рахунках: " + Fmt.money(subAll), 13f, false, Themes.withAlpha(Color.WHITE, 220)))
        }
        val fc = foreignCash()
        if (fc.isNotEmpty()) {
            c.addView(text("Ще готівкою: " + fc.joinToString(" · "), 13f, false, Themes.withAlpha(Color.WHITE, 220)))
        }
        c.addView(text("Витрати за місяць: " + Fmt.money(cardM + cashM), 13f, false, Themes.withAlpha(Color.WHITE, 220)))
        c.addView(text("Доходи за місяць: " + Fmt.money(incomeM), 13f, false, Themes.withAlpha(Color.WHITE, 220)))
        for ((fcur, pair) in store.foreignTotals(periodStart("month"))) {
            c.addView(
                text(
                    "У " + (if (fcur == "USD") "доларах" else "євро") + " за місяць: −" + Fmt.cur(fcur, pair.first) +
                        " / +" + Fmt.cur(fcur, pair.second),
                    13f, false, Themes.withAlpha(Color.WHITE, 220)
                )
            )
        }
        return c
    }

    /** «Безпечний день»: скільки ще можна витратити сьогодні, щоб вкластися в бюджет місяця. */
    private fun safeDayCard(): View {
        val c = card()
        val budget = store.meta("budget")?.toLongOrNull() ?: 0L
        if (budget <= 0L) {
            c.addView(text("🛡 Безпечний день", 16f, true))
            val t = text("Задай бюджет на місяць, і я щодня показуватиму, скільки можна витратити, не вилізаючи за межі.", 13f, false, pal.sub)
            t.setPadding(0, dp(4), 0, dp(4))
            c.addView(t)
            c.addView(button("Задати бюджет", false) { budgetDialog() })
            return c
        }

        val (cardM, cashM, _) = store.periodTotals(periodStart("month"))
        val (cardT, cashT, _) = store.periodTotals(periodStart("today"))
        val spentMonth = cardM + cashM
        val today = cardT + cashT
        val before = spentMonth - today
        val cal = Calendar.getInstance()
        val daysLeft = cal.getActualMaximum(Calendar.DAY_OF_MONTH) - cal.get(Calendar.DAY_OF_MONTH) + 1
        val monthLeft = budget - before
        val allowance = if (monthLeft > 0) monthLeft / daysLeft else 0L
        val left = allowance - today

        val exhausted = monthLeft <= 0L
        val over = !exhausted && left < 0L
        val progress = when {
            exhausted -> 1f
            allowance <= 0L -> 1f
            else -> today.toFloat() / allowance.toFloat()
        }
        val pct = Math.min(999, Math.round(progress * 100f))

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL

        val ringBox = FrameLayout(this)
        val ring = RingView(this)
        ring.ringColor = if (exhausted || over) pal.red else pal.accent
        ring.trackColor = pal.line
        ring.progress = progress
        ringBox.addView(ring, FrameLayout.LayoutParams(MATCH, MATCH))
        val pctText = text("$pct%", 15f, true, if (exhausted || over) pal.red else pal.ink)
        ringBox.addView(pctText, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER))
        row.addView(ringBox, lp(dp(84), dp(84), 0f, 0, 0, 14, 0))

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.addView(text("🛡 Безпечний день", 14f, true, pal.sub))
        when {
            exhausted -> {
                col.addView(text("Бюджет вичерпано", 20f, true, pal.red))
                col.addView(text("Понад бюджет: " + Fmt.money(-monthLeft), 13f, false, pal.sub))
            }
            over -> {
                col.addView(text("Перевитрата " + Fmt.money(-left), 20f, true, pal.red))
                col.addView(text("Денна норма: " + Fmt.money(allowance), 13f, false, pal.sub))
            }
            else -> {
                col.addView(text("Ще можна " + Fmt.money(left), 20f, true, pal.green))
                col.addView(text("Денна норма: " + Fmt.money(allowance), 13f, false, pal.sub))
            }
        }
        row.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
        c.addView(row)

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.weightSum = 100f
        bar.background = shape(pal.line, 4)
        var mp = if (budget > 0) Math.round(spentMonth.toFloat() * 100f / budget.toFloat()) else 0
        if (mp > 100) mp = 100
        if (mp < 0) mp = 0
        if (mp > 0) {
            val fill = View(this)
            fill.background = shape(if (spentMonth > budget) pal.red else pal.accent, 4)
            bar.addView(fill, LinearLayout.LayoutParams(0, dp(8), mp.toFloat()))
        }
        bar.addView(View(this), LinearLayout.LayoutParams(0, dp(8), (100 - mp).toFloat()))
        bar.layoutParams = lp(MATCH, WRAP, 0f, 0, 12, 0, 4)
        c.addView(bar)
        c.addView(
            text(
                "Витрачено " + Fmt.money(spentMonth) + " з " + Fmt.money(budget) + " · днів залишилось: " + daysLeft,
                12f, false, pal.sub
            )
        )
        c.setOnClickListener { budgetDialog() }
        return c
    }

    /** Компактна операція для вузького стовпчика. */
    private fun txCell(t: Tx, icons: Map<String, String>, divider: Boolean): View {
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        if (divider) {
            val line = View(this)
            line.setBackgroundColor(pal.line)
            wrap.addView(line, LinearLayout.LayoutParams(MATCH, 1))
        }
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(0, dp(8), 0, dp(8))

        val isSvc = Store.isInternal(t.descr)
        val ic = icons[t.category] ?: ""
        val emoji = when {
            isSvc -> "🔁 "
            t.category.isNotEmpty() -> (if (ic.isNotEmpty()) ic else "🏷") + " "
            else -> ""
        }
        val title = text(emoji + (if (t.descr.isEmpty()) "—" else t.descr), 13f, true)
        title.maxLines = 2
        title.ellipsize = TextUtils.TruncateAt.END
        box.addView(title)
        val amt = text(Fmt.tx(t), 14f, true, if (t.amount > 0) pal.green else pal.ink)
        amt.maxLines = 1
        box.addView(amt)
        val catLabel = when {
            isSvc -> "не витрата"
            t.category.isEmpty() -> "Без категорії"
            else -> Fmt.disp(t.category)
        }
        val sub = text(
            Fmt.hhmm(t.ts) + " · " + catLabel, 11f, false,
            if (t.category.isEmpty() && !isSvc) pal.orange else pal.sub
        )
        sub.maxLines = 1
        sub.ellipsize = TextUtils.TruncateAt.END
        box.addView(sub)
        wrap.addView(box)

        wrap.setOnClickListener {
            if (isSvc) toast("Цей запис не є витратою, категорія не потрібна") else chooseCategory(t)
        }
        wrap.setOnLongClickListener {
            if (t.source == "cash") confirmDeleteTx(t) else toast("Операції з картки видалити не можна")
            true
        }
        return wrap
    }

    private fun chooseCategory(t: Tx) {
        val icons = store.categoryIcons()
        val cats = store.categories()
        val items = ArrayList<String>()
        items.add("— без категорії")
        for (c in cats) items.add((icons[c] ?: "") + " " + Fmt.disp(c))
        items.add("➕ Нова категорія…")
        val checked = if (t.category.isEmpty()) 0 else cats.indexOf(t.category) + 1
        dlg()
            .setTitle(Fmt.tx(t) + " · " + t.descr)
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
        dlg()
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
        dlg()
            .setTitle("Видалити запис?")
            .setMessage(Fmt.tx(t) + " · " + t.descr)
            .setPositiveButton("Видалити") { _, _ ->
                store.deleteTx(t.n)
                render()
            }
            .setNegativeButton("Скасувати", null)
            .show()
    }

    private fun newCategoryDialog(onDone: (String) -> Unit) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(8), dp(20), 0)
        val et = EditText(this)
        et.hint = "Назва категорії"
        et.setSingleLine(true)
        et.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        box.addView(et, LinearLayout.LayoutParams(MATCH, WRAP))
        val label = text("Іконка", 13f, false, pal.sub)
        label.setPadding(0, dp(12), 0, dp(4))
        box.addView(label)
        val picked = arrayOf(EMOJIS[0])
        box.addView(emojiPicker(picked))
        dlg()
            .setTitle("Нова категорія")
            .setView(box)
            .setPositiveButton("Створити") { _, _ ->
                val name = et.text.toString().trim().lowercase()
                if (name.isEmpty() || name.length > 30) {
                    toast("Назва має бути від 1 до 30 символів")
                } else {
                    store.addCategory(name, picked[0])
                    store.setCategoryIcon(name, picked[0])
                    onDone(name)
                }
            }
            .setNegativeButton("Скасувати", null)
            .show()
    }

    private fun iconDialog(name: String) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(12), dp(20), 0)
        val picked = arrayOf(store.categoryIcons()[name] ?: EMOJIS[0])
        box.addView(emojiPicker(picked))
        dlg()
            .setTitle("Іконка для «" + Fmt.disp(name) + "»")
            .setView(box)
            .setPositiveButton("Зберегти") { _, _ ->
                store.setCategoryIcon(name, picked[0])
                render()
            }
            .setNegativeButton("Скасувати", null)
            .show()
    }

    /** Вибір валюти суми: гривня, долар, євро. */
    private fun currencyGroup(): RadioGroup {
        val g = RadioGroup(this)
        g.orientation = RadioGroup.HORIZONTAL
        for ((code, label) in listOf("UAH" to "₴ грн", "USD" to "$ дол", "EUR" to "€ євро")) {
            val r = RadioButton(this)
            r.text = label
            r.tag = code
            r.id = View.generateViewId()
            r.textSize = 14f
            r.setTextColor(pal.ink)
            g.addView(r)
            if (code == "UAH") r.isChecked = true
        }
        return g
    }

    private fun currencyOf(g: RadioGroup): String =
        (g.findViewById<RadioButton>(g.checkedRadioButtonId)?.tag as? String) ?: "UAH"

    /** Залишки на картках у $ і € (лише ненульові), як текст. */
    private fun foreignCard(): List<String> {
        val out = ArrayList<String>()
        for (cur in listOf("USD", "EUR")) {
            val v = store.cardIn(cur)
            if (v != 0L) out.add(Fmt.cur(cur, v))
        }
        return out
    }

    /** Накопичення (банки Monobank): блок під карткою. big = докладніше, з ціллю. */
    private fun jarsCard(big: Boolean): View? {
        val jars = store.jars()
        if (jars.isEmpty()) return null
        val c = card(12, 10)
        c.addView(text("🏺 Накопичення", if (big) 15f else 13f, true, pal.sub))
        for (j in jars) {
            val r = LinearLayout(this)
            r.orientation = LinearLayout.VERTICAL
            r.setPadding(0, dp(4), 0, dp(2))
            r.addView(text(j.title, 13f, false))
            r.addView(text(Fmt.cur(j.cur, j.bal), 15f, true))
            if (j.goal > 0L) {
                val pct = Math.min(100L, j.bal * 100 / j.goal)
                r.addView(text("Ціль " + Fmt.cur(j.cur, j.goal) + " · " + pct + "%", 11f, false, pal.sub))
            }
            c.addView(r)
        }
        return c
    }

    /** Залишки готівки в $ і € (лише ненульові), як текст. */
    private fun foreignCash(): List<String> {
        val out = ArrayList<String>()
        for (cur in listOf("USD", "EUR")) {
            val v = store.cashIn(cur)
            if (v != 0L) out.add(Fmt.cur(cur, v))
        }
        return out
    }

    /**
     * Переводить суму в копійки. Для $ і € бере курс Monobank (у фоні), потім викликає onDone на UI-потоці.
     * note - пояснення для опису операції, напр. " (5 $ × 41.50)"; для гривні порожнє.
     */
    private fun convert(v: Double, cur: String, onDone: (Long, String) -> Unit) {
        if (cur == "UAH") {
            onDone(Math.round(v * 100), "")
            return
        }
        toast("Отримую курс…")
        Thread {
            val rate = Rates.get(store, cur)
            runOnUiThread {
                if (rate == null) {
                    toast("Не вдалося отримати курс. Перевір інтернет і спробуй ще раз")
                } else {
                    val sym = if (cur == "USD") "$" else "€"
                    val num = if (v % 1.0 == 0.0) v.toLong().toString() else String.format(Locale.US, "%.2f", v)
                    val note = " (" + num + " " + sym + " × " + String.format(Locale.US, "%.2f", rate) + ")"
                    onDone(Math.round(v * rate * 100), note)
                }
            }
        }.start()
    }

    /**
     * Для готівки: сума лишається у своїй валюті. onDone(cur, orig, kop):
     * cur = "" для гривні або USD/EUR; orig - центи/копійки у цій валюті; kop - гривневий еквівалент для статистики.
     */
    private fun convertKeep(v: Double, curCode: String, onDone: (String, Long, Long) -> Unit) {
        val orig = Math.round(v * 100)
        if (curCode == "UAH") {
            onDone("", orig, orig)
            return
        }
        // Валюта лишається валютою: курс не потрібен, мережа не використовується.
        onDone(curCode, orig, 0L)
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

        val cur = currencyGroup()
        val amount = EditText(this)
        amount.hint = "Сума"
        amount.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        val note = EditText(this)
        note.hint = "Коментар (кава, таксі…)"
        note.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES

        val icons = store.categoryIcons()
        val cats = store.categories()
        val names = ArrayList<String>()
        names.add("Без категорії")
        for (c in cats) names.add((icons[c] ?: "") + " " + Fmt.disp(c))
        val spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, names)

        lay.addView(kind)
        lay.addView(cur)
        lay.addView(amount)
        lay.addView(note)
        lay.addView(text("Категорія", 13f, false, pal.sub))
        lay.addView(spinner)

        dlg()
            .setTitle("Готівка")
            .setView(lay)
            .setPositiveButton("Додати") { _, _ ->
                val v = amount.text.toString().replace(',', '.').trim().toDoubleOrNull()
                if (v == null || v <= 0.0) {
                    toast("Введи суму")
                } else {
                    val expense = rExp.isChecked
                    val pos = spinner.selectedItemPosition
                    val cat = if (pos <= 0) "" else cats[pos - 1]
                    val base = note.text.toString().trim().ifEmpty { "Готівка" }
                    convertKeep(v, currencyOf(cur)) { c, orig0, kop0 ->
                        val sg = if (expense) -1L else 1L
                        store.addTx(
                            "cash-" + System.nanoTime(), System.currentTimeMillis() / 1000, "cash",
                            sg * kop0, base, cat, c, sg * orig0
                        )
                        render()
                    }
                }
            }
            .setNegativeButton("Скасувати", null)
            .show()
    }

    private fun setCashDialog() {
        val et = EditText(this)
        et.hint = "Скільки готівки зараз"
        et.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        val cur = currencyGroup()
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(8), dp(20), 0)
        box.addView(cur)
        box.addView(et, LinearLayout.LayoutParams(MATCH, WRAP))
        dlg()
            .setTitle("Сума готівки")
            .setView(box)
            .setPositiveButton("Зберегти") { _, _ ->
                val v = et.text.toString().replace(',', '.').trim().toDoubleOrNull()
                if (v == null || v < 0.0) {
                    toast("Введи суму")
                } else {
                    convertKeep(v, currencyOf(cur)) { c, orig, kop ->
                        val diffOrig = orig - store.cashIn(c)
                        if (diffOrig != 0L) {
                            // гривневий еквівалент різниці - пропорційно до введеної суми
                            val diffKop = if (c.isEmpty() || orig == 0L) diffOrig else Math.round(diffOrig.toDouble() * kop / orig)
                            store.addTx(
                                "cash-" + System.nanoTime(), System.currentTimeMillis() / 1000,
                                "cash", diffKop, Store.CORRECTION, "", c, diffOrig
                            )
                        }
                        render()
                    }
                }
            }
            .setNegativeButton("Скасувати", null)
            .show()
    }

    /**
     * Переказ готівки на картку: віднімає суму від готівки.
     * Баланс картки не змінюється (його підтягує Monobank), а сам запис не рахується витратою.
     */
    private fun transferDialog() {
        val et = EditText(this)
        et.hint = "Сума переказу"
        et.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        val cur = currencyGroup()
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(8), dp(20), 0)
        box.addView(cur)
        box.addView(et, LinearLayout.LayoutParams(MATCH, WRAP))
        val hint = text("Готівка зменшиться на цю суму. Баланс картки застосунок не чіпає, а запис не вважається витратою.", 12f, false, pal.sub)
        hint.setPadding(0, dp(6), 0, 0)
        box.addView(hint)
        dlg()
            .setTitle("Переказ готівки на картку")
            .setView(box)
            .setPositiveButton("Переказати") { _, _ ->
                val v = et.text.toString().replace(',', '.').trim().toDoubleOrNull()
                if (v == null || v <= 0.0) {
                    toast("Введи суму")
                } else {
                    convertKeep(v, currencyOf(cur)) { c, orig, kop ->
                        if (orig > store.cashIn(c)) {
                            toast("Недостатньо готівки: є " + Fmt.cur(c, store.cashIn(c)))
                        } else {
                            store.addTx(
                                "cash-" + System.nanoTime(), System.currentTimeMillis() / 1000,
                                "cash", -kop, Store.TRANSFER, "", c, -orig
                            )
                            toast("Переказано " + Fmt.cur(c, orig))
                            render()
                        }
                    }
                }
            }
            .setNegativeButton("Скасувати", null)
            .show()
    }

    private fun budgetDialog() {
        val et = EditText(this)
        et.hint = "Бюджет на місяць, ₴"
        et.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        val cur = store.meta("budget")?.toLongOrNull() ?: 0L
        if (cur > 0L) et.setText((cur / 100).toString())
        val box = LinearLayout(this)
        box.setPadding(dp(20), dp(8), dp(20), 0)
        box.addView(et, LinearLayout.LayoutParams(MATCH, WRAP))
        dlg()
            .setTitle("Бюджет на місяць")
            .setMessage("Скільки ти готовий витратити за місяць. З цього я рахую «Безпечний день».")
            .setView(box)
            .setPositiveButton("Зберегти") { _, _ ->
                val v = et.text.toString().replace(',', '.').trim().toDoubleOrNull()
                if (v == null || v <= 0.0) {
                    toast("Введи суму")
                } else {
                    store.setMeta("budget", Math.round(v * 100).toString())
                    render()
                }
            }
            .setNeutralButton("Прибрати") { _, _ ->
                store.setMeta("budget", null)
                render()
            }
            .setNegativeButton("Скасувати", null)
            .show()
    }

    // ---------- звіти ----------
    private fun renderReports() {
        add(pageTitle("Звіти"))
        add(
            segment(
                listOf("today" to "Сьогодні", "week" to "Тиждень", "month" to "Місяць"),
                period
            ) {
                period = it
                render()
            }
        )

        val since = periodStart(period)
        val (expCard, expCash, income) = store.periodTotals(since)
        val total = expCard + expCash
        val rows = store.categoryTotals(since)
        val allCats = store.categories()
        val icons = store.categoryIcons()

        val c = card()
        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL

        val donut = DonutView(this)
        val slices = ArrayList<Pair<Int, Long>>()
        for ((cat, sum) in rows) {
            val idx = allCats.indexOf(cat)
            val col = if (cat.isEmpty() || idx < 0) GRAY_SLICE else SLICE[idx % SLICE.size]
            slices.add(col to sum)
        }
        donut.slices = slices
        if (rows.isEmpty()) {
            val empty = text("🌱", 34f)
            empty.gravity = Gravity.CENTER
            top.addView(empty, lp(dp(110), dp(110), 0f, 0, 0, 14, 0))
        } else {
            top.addView(donut, lp(dp(110), dp(110), 0f, 0, 0, 14, 0))
        }

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.addView(text("Витрати", 13f, false, pal.sub))
        col.addView(text(Fmt.money(total), 26f, true))
        col.addView(text("💳 " + Fmt.money(expCard), 13f, false, pal.sub))
        col.addView(text("💵 " + Fmt.money(expCash), 13f, false, pal.sub))
        col.addView(text("Доходи: " + Fmt.money(income), 13f, true, pal.green))
        top.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
        c.addView(top)
        add(c)

        // Валютні витрати окремо, без перерахунку в гривні
        for ((fcur, pair) in store.foreignTotals(since)) {
            val fc = card()
            fc.addView(text(if (fcur == "USD") "💵 У доларах" else "💶 У євро", 14f, true))
            fc.addView(text("Витрати: " + Fmt.cur(fcur, pair.first) + " · Доходи: " + Fmt.cur(fcur, pair.second), 13f, false, pal.sub))
            for ((cat, sum) in store.foreignCategoryTotals(since, fcur)) {
                val nm = if (cat.isEmpty()) "Без категорії" else (icons[cat] ?: "") + " " + Fmt.disp(cat)
                val ln = LinearLayout(this)
                ln.orientation = LinearLayout.HORIZONTAL
                ln.setPadding(0, dp(6), 0, 0)
                ln.addView(text(nm.trim(), 14f, false), LinearLayout.LayoutParams(0, WRAP, 1f))
                ln.addView(text(Fmt.cur(fcur, sum), 14f, true))
                fc.addView(ln)
            }
            add(fc)
        }

        if (rows.isEmpty()) {
            add(text("У цьому періоді витрат у гривнях ще немає.", 14f, false, pal.sub))
            return
        }
        add(sectionTitle("За категоріями"))
        var max = 1L
        for (r in rows) if (r.second > max) max = r.second
        val cc = card()
        var n = 0
        for ((cat, sum) in rows) {
            val idx = allCats.indexOf(cat)
            val color = if (cat.isEmpty() || idx < 0) GRAY_SLICE else SLICE[idx % SLICE.size]
            val name = if (cat.isEmpty()) "Без категорії" else (icons[cat] ?: "") + " " + Fmt.disp(cat)
            val line = LinearLayout(this)
            line.orientation = LinearLayout.HORIZONTAL
            line.setPadding(0, dp(if (n == 0) 2 else 10), 0, dp(4))
            line.addView(
                text(name.trim(), 15f, false, if (cat.isEmpty()) pal.orange else pal.ink),
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            val share = if (total > 0) Math.round(sum.toFloat() * 100f / total.toFloat()) else 0
            line.addView(text(Fmt.money(sum) + "  " + share + "%", 14f, true))
            cc.addView(line)

            val bar = LinearLayout(this)
            bar.orientation = LinearLayout.HORIZONTAL
            bar.weightSum = 100f
            bar.background = shape(pal.line, 4)
            var pct = (sum * 100 / max).toInt()
            if (pct < 3) pct = 3
            val fill = View(this)
            fill.background = shape(color, 4)
            bar.addView(fill, LinearLayout.LayoutParams(0, dp(6), pct.toFloat()))
            bar.addView(View(this), LinearLayout.LayoutParams(0, dp(6), (100 - pct).toFloat()))
            cc.addView(bar)
            n++
        }
        add(cc)
    }

    // ---------- категорії ----------
    private fun renderCats() {
        add(pageTitle("Категорії"))
        add(button("＋ Нова категорія") { newCategoryDialog { render() } })
        val totals = store.categoryTotals(periodStart("month")).toMap()
        val icons = store.categoryIcons()
        for (name in store.categories()) {
            val c = card(14, 12)
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            val iv = TextView(this)
            val ic = icons[name] ?: ""
            iv.text = if (ic.isEmpty()) "📁" else ic
            iv.textSize = 22f
            iv.gravity = Gravity.CENTER
            iv.background = circle(Themes.withAlpha(pal.accent, 40))
            iv.setOnClickListener { iconDialog(name) }
            row.addView(iv, lp(dp(46), dp(46), 0f, 0, 0, 12, 0))
            val col = LinearLayout(this)
            col.orientation = LinearLayout.VERTICAL
            col.addView(text(Fmt.disp(name), 16f, true))
            col.addView(text("Цього місяця: " + Fmt.money(totals[name] ?: 0L), 13f, false, pal.sub))
            row.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
            row.addView(text("›", 24f, false, pal.sub))
            c.addView(row)
            c.setOnClickListener { categoryDialog(name) }
            add(c)
        }
        val rules = store.rules()
        if (rules.isNotEmpty()) {
            add(sectionTitle("Автоматичні правила"))
            for ((kw, cat) in rules) {
                val c = card(14, 12)
                c.addView(text("«" + kw + "» → " + Fmt.disp(cat), 15f))
                c.setOnClickListener {
                    dlg()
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
            ops.joinToString("\n") { Fmt.time(it.ts) + "  " + Fmt.tx(it) + "  " + it.descr }
        }
        val ic = store.categoryIcons()[name] ?: ""
        dlg()
            .setTitle(ic + " " + Fmt.disp(name))
            .setMessage(msg)
            .setPositiveButton("Закрити", null)
            .setNeutralButton("Іконка") { _, _ -> iconDialog(name) }
            .setNegativeButton("Видалити") { _, _ ->
                dlg()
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
        add(pageTitle("Налаштування"))

        add(sectionTitle("Вигляд"))
        val look = card()
        look.addView(text("Тема", 13f, false, pal.sub))
        val cur = store.meta("theme") ?: "auto"
        look.addView(
            segment(listOf("auto" to "Авто", "light" to "Світла", "dark" to "Темна"), cur) {
                store.setMeta("theme", it)
                applyTheme()
            }
        )
        look.addView(text("Колір акценту", 13f, false, pal.sub))
        val colors = LinearLayout(this)
        colors.orientation = LinearLayout.HORIZONTAL
        colors.setPadding(0, dp(10), 0, dp(2))
        val curIdx = store.meta("accent")?.toIntOrNull() ?: 0
        for ((i, pair) in Themes.accents.withIndex()) {
            val dot = TextView(this)
            dot.gravity = Gravity.CENTER
            dot.textSize = 16f
            dot.setTextColor(Color.WHITE)
            val g = circle(pair.second)
            if (i == curIdx) {
                g.setStroke(dp(3), pal.ink)
                dot.text = "✓"
            }
            dot.background = g
            dot.setOnClickListener {
                store.setMeta("accent", i.toString())
                applyTheme()
            }
            colors.addView(dot, lp(dp(40), dp(40), 0f, 0, 0, 12, 0))
        }
        look.addView(colors)
        add(look)

        add(sectionTitle("Бюджет"))
        val b = card()
        val budget = store.meta("budget")?.toLongOrNull() ?: 0L
        b.addView(
            text(
                if (budget > 0L) "На місяць: " + Fmt.money(budget) else "Бюджет не задано",
                16f, true
            )
        )
        b.addView(text("Від нього залежить «Безпечний день» на головній.", 13f, false, pal.sub))
        b.addView(button(if (budget > 0L) "Змінити бюджет" else "Задати бюджет", false) { budgetDialog() })
        add(b)

        add(sectionTitle("Рахунки"))
        val c = card()
        c.addView(text("Підключена картка", 13f, false, pal.sub))
        c.addView(text(store.meta("account_label") ?: "—", 16f, true))
        c.addView(button("Вказати суму готівки", false) { setCashDialog() })
        c.addView(button("Дозволити сповіщення", false) { askNotif(false) })
        c.addView(button("Змінити токен / відключитися", false) { disconnect() })
        add(c)

        val info = card()
        info.addView(text("Про безпеку", 15f, true))
        val t = text(
            "Токен зберігається тільки на цьому телефоні в зашифрованому вигляді (Android Keystore) і " +
                "надсилається лише до api.monobank.ua. Він дає тільки читання виписки: гроші ним " +
                "списати чи переказати неможливо. Новий токен можна будь-коли створити на api.monobank.ua, " +
                "старий при цьому перестане діяти.\n\nНові оплати перевіряються у фоні приблизно раз на 15 хвилин, " +
                "а при відкритті застосунку - одразу.",
            13f, false, pal.sub
        )
        t.setPadding(0, dp(6), 0, 0)
        info.addView(t)
        add(info)
    }

    private fun disconnect() {
        dlg()
            .setTitle("Відключити Monobank?")
            .setMessage("Токен буде видалено з телефона. Збережені операції залишаться.")
            .setPositiveButton("Відключити") { _, _ ->
                for (k in listOf("token", "account", "account_label", "last_ts", "last_run", "card_balance")) {
                    store.setMeta(k, null)
                }
                store.saveBanks(emptyList(), emptyList())
                SyncJobService.cancel(this)
                render()
            }
            .setNegativeButton("Скасувати", null)
            .show()
    }
}
