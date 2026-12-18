package ua.fin.tracker

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Перевіряє головне правило: гривня в гривні, долар у доларі, євро в євро, без перерахунку. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CurrencyTest {
    private lateinit var store: Store
    private var seq = 0

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.deleteDatabase("finance.db")
        store = Store(ctx)
    }

    @After
    fun tearDown() {
        store.close()
    }

    private fun cash(amountKop: Long, descr: String, cur: String = "", orig: Long = 0L): Long =
        store.addTx("t" + (seq++), System.currentTimeMillis() / 1000, "cash", amountKop, descr, "", cur, orig)

    private val since get() = System.currentTimeMillis() / 1000 - 3600

    @Test
    fun balancesAreKeptPerCurrency() {
        cash(50_000, "Гривні")                       // 500 ₴
        cash(0, "Долари", "USD", 10_000)             // 100 $
        cash(0, "Долари ще", "USD", 2_550)           // 25.50 $
        cash(0, "Євро", "EUR", 5_000)                // 50 €
        cash(0, "Витрата в доларах", "USD", -3_000)  // -30 $
        assertEquals(50_000L, store.cashIn(""))
        assertEquals(9_550L, store.cashIn("USD"))
        assertEquals(5_000L, store.cashIn("EUR"))
    }

    @Test
    fun foreignAmountIsShownInItsOwnCurrency() {
        val n = cash(0, "Долари", "USD", 10_000)
        val t = store.get(n)!!
        assertEquals("USD", t.cur)
        assertEquals("+100 $", Fmt.tx(t))
        val e = store.get(cash(0, "Євро", "EUR", -2_550))!!
        assertEquals("−25.50 €", Fmt.tx(e))
        val u = store.get(cash(-12_345, "Гривні"))!!
        assertEquals("−123.45 ₴", Fmt.tx(u))
    }

    @Test
    fun hryvniaStatisticsIgnoreForeignMoney() {
        cash(-10_000, "Кава")                        // -100 ₴
        cash(0, "Таксі в доларах", "USD", -2_000)    // -20 $
        val (_, expCash, income) = store.periodTotals(since)
        assertEquals(10_000L, expCash)
        assertEquals(0L, income)
        assertEquals(10_000L, store.categoryTotals(since).sumOf { it.second })
        assertEquals(10_000L, store.spentBy("cash", since))
    }

    @Test
    fun foreignStatisticsAreSeparate() {
        cash(0, "Таксі", "USD", -2_000)
        cash(0, "Подарунок", "USD", 5_000)
        cash(0, "Кава", "EUR", -400)
        val f = store.foreignTotals(since)
        assertEquals(2_000L to 5_000L, f["USD"])
        assertEquals(400L to 0L, f["EUR"])
        assertEquals(listOf("" to 2_000L), store.foreignCategoryTotals(since, "USD"))
    }

    @Test
    fun serviceRecordsAreNotExpenses() {
        cash(0, Store.CORRECTION, "USD", 7_000)
        cash(0, Store.TRANSFER, "USD", -1_000)
        assertEquals(6_000L, store.cashIn("USD"))
        assertTrue(store.foreignTotals(since).isEmpty())
    }

    @Test
    fun subAccountKeepsItsCurrency() {
        store.addSub("cash", "Відкладення", "💰", 453_601, "USD")
        store.addSub("cash", "Гривневий", "💰", 10_000)
        val subs = store.subs("cash")
        assertEquals("USD", subs[0].cur)
        assertEquals(453_601L, subs[0].amount)
        assertEquals("", subs[1].cur)
        assertEquals(10_000L, store.subTotal("cash"))
        assertEquals(453_601L, store.subTotalIn("cash", "USD"))
        assertEquals("4 536.01 $", Fmt.cur("USD", subs[0].amount))
        store.setSubCur(subs[1].id, "EUR")
        assertEquals(0L, store.subTotal("cash"))
        assertEquals(10_000L, store.subTotalIn("cash", "EUR"))
    }

    @Test
    fun allCardsAndJarsAreTracked() {
        store.saveBanks(
            listOf(
                Bank("a1", "", 1_000_000, 0, "5375411234", "black"),
                Bank("a2", "", 200_000, 500_000, "4441119999", "platinum"), // кредитка: власних -3000 ₴
                Bank("a3", "USD", 30_000, 0, "4441110001", "white")
            ),
            listOf(JarInfo("j1", "На відпустку", "", 500_000, 2_000_000), JarInfo("j2", "Подушка", "USD", 100_000, 0))
        )
        assertEquals(3, store.bankCount())
        assertEquals(1_000_000L + 200_000L - 500_000L, store.cardIn(""))
        assertEquals(store.cardIn(""), store.cardBalance())
        assertEquals(30_000L, store.cardIn("USD"))
        assertEquals(0L, store.cardIn("EUR"))
        assertEquals(2, store.jars().size)
        assertEquals(100_000L, store.jars().first { it.cur == "USD" }.bal)
        store.saveBanks(emptyList(), emptyList())
        assertEquals(0, store.bankCount())
    }

    @Test
    fun foreignCardOperationStaysInItsCurrency() {
        val n = store.addTx("m1", System.currentTimeMillis() / 1000, "card", 0L, "Netflix", "", "USD", -1_500)
        assertEquals("−15 $", Fmt.tx(store.get(n)!!))
        assertEquals(0L, store.spentBy("card", since))
    }
}
