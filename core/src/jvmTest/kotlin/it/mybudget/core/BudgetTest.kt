package it.mybudget.core

import it.mybudget.core.account.AccountService
import it.mybudget.core.budget.BudgetDraft
import it.mybudget.core.budget.BudgetPeriod
import it.mybudget.core.budget.BudgetResult
import it.mybudget.core.budget.BudgetService
import it.mybudget.core.budget.GoalDraft
import it.mybudget.core.budget.StatoBudget
import it.mybudget.core.db.Account
import it.mybudget.core.db.Category
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.Txn
import it.mybudget.core.db.Txn_line
import it.mybudget.core.db.openDatabase
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.model.LineDirection
import it.mybudget.core.model.TxnKind
import it.mybudget.core.notify.NotificationKind
import it.mybudget.core.notify.NotificationService
import it.mybudget.core.setup.LedgerService
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

/**
 * I budget e gli obiettivi.
 *
 * Le prove interessanti non sono "il tetto e' trecento": sono quelle in cui il
 * budget puo' mentire senza che si veda - una sottocategoria non contata, un
 * giroconto contato, un residuo riportato due volte, un periodo che comincia
 * prima del budget stesso.
 */
class BudgetTest {

    private lateinit var db: MyBudgetDb
    private lateinit var ledgerId: String
    private lateinit var budget: BudgetService
    private val now = 1_756_000_000_000L

    /** Un mercoledi' di meta' agosto: quindici giorni su trentuno. */
    private val oggi = LocalDate(2026, 8, 15)

    @BeforeTest
    fun setUp() {
        db = openDatabase(DriverFactory())
        ledgerId = LedgerService(db).currentLedger(now).id
        budget = BudgetService(db, ledgerId) { now }
        conto("A_BANCA", "Conto Principale", "bank")
        conto("A_RISPARMI", "Risparmi", "savings")
    }

    private fun salva(draft: BudgetDraft): String {
        val esito = budget.save(draft)
        assertTrue(esito is BudgetResult.Saved, "doveva salvare: $esito")
        return esito.id
    }

    private fun mensile(
        tetto: Long,
        categoria: String? = null,
        rollover: Boolean = false,
        dal: LocalDate = LocalDate(2026, 1, 1),
    ) = salva(
        BudgetDraft(
            name = "Prova", categoryId = categoria?.let { Ids.scoped(ledgerId, it) },
            amount = tetto, period = BudgetPeriod.MONTH, startDate = dal, rollover = rollover,
        )
    )

    // ------------------------------------------------------- cosa entra nel conto

    @Test
    fun `un budget su una famiglia comprende le sue sottocategorie`() {
        val figlia = sottocategoria("alimentari", "Supermercato")
        spesa("2026-08-03", 4_000, "alimentari")
        spesaSu("2026-08-05", 6_000, figlia)

        val vista = budget.budget(mensile(30_000, "alimentari"), oggi)!!
        assertEquals(10_000, vista.speso)
        assertEquals(2, vista.movimenti)
    }

    @Test
    fun `i giroconti non sono spese e non toccano nessun budget`() {
        spesa("2026-08-03", 4_000, "alimentari")
        giroconto("2026-08-04", 50_000)

        // Il tetto complessivo e' quello che sbaglierebbe per primo: senza il
        // filtro conterebbe il giroconto, e direbbe di aver speso cinquecento
        // euro nel mese in cui si e' messo da parte lo stipendio.
        val complessivo = budget.budget(mensile(30_000), oggi)!!
        assertEquals(4_000, complessivo.speso)
    }

    @Test
    fun `le entrate non abbassano il budget`() {
        spesa("2026-08-03", 10_000, "alimentari")
        entrata("2026-08-04", 100_000)

        assertEquals(10_000, budget.budget(mensile(30_000), oggi)!!.speso)
    }

    @Test
    fun `una spesa divisa in due voci e' un movimento solo`() {
        val id = Ids.new()
        db.txnQueries.insertTxn(
            Txn(
                id, ledgerId, TxnKind.EXPENSE.code,
                LocalDate.parse("2026-08-06").toEpochDays().toLong(), null,
                "Spesa divisa", null, null, null, now, now, null, null,
            )
        )
        riga(id, -3_000, "alimentari", "A_BANCA")
        riga(id, -2_000, "alimentari", "A_RISPARMI")

        val vista = budget.budget(mensile(30_000, "alimentari"), oggi)!!
        assertEquals(5_000, vista.speso)
        assertEquals(1, vista.movimenti, "due voci della stessa spesa sono un movimento")
    }

    // ------------------------------------------------------------- il periodo

    @Test
    fun `il mese e' quello di calendario e si ferma all'inizio del budget`() {
        // Il budget nasce il 10 agosto: la finestra parte da li', non dal
        // primo, perche' altrimenti mostrerebbe uno sforamento fatto quando la
        // regola non esisteva ancora.
        spesa("2026-08-03", 20_000, "alimentari")
        spesa("2026-08-12", 5_000, "alimentari")

        val vista = budget.budget(
            mensile(30_000, "alimentari", dal = LocalDate(2026, 8, 10)), oggi,
        )!!
        assertEquals(LocalDate(2026, 8, 10), vista.periodo.from)
        assertEquals(LocalDate(2026, 8, 31), vista.periodo.to)
        assertEquals(5_000, vista.speso)
    }

    @Test
    fun `un budget fra due date non e' un periodo di calendario`() {
        val id = salva(
            BudgetDraft(
                name = "Vacanze", amount = 100_000, period = BudgetPeriod.CUSTOM,
                startDate = LocalDate(2026, 7, 20), endDate = LocalDate(2026, 8, 10),
            )
        )
        spesa("2026-07-25", 30_000, "alimentari")
        spesa("2026-08-20", 40_000, "alimentari")

        val vista = budget.budget(id, oggi)!!
        assertEquals(LocalDate(2026, 7, 20), vista.periodo.from)
        assertEquals(LocalDate(2026, 8, 10), vista.periodo.to)
        assertEquals(30_000, vista.speso, "la spesa del 20 agosto è fuori dalle due date")
    }

    // ------------------------------------------------------------- il rollover

    @Test
    fun `senza rollover ogni mese riparte dal suo tetto`() {
        spesa("2026-07-05", 10_000, "alimentari")
        val vista = budget.budget(mensile(30_000, "alimentari"), oggi)!!

        assertEquals(0, vista.riportato)
        assertEquals(30_000, vista.disponibile)
    }

    @Test
    fun `col rollover quello che avanza a luglio si trova ad agosto`() {
        // Luglio: tetto trecento, spesi cento. Ne avanzano duecento.
        spesa("2026-07-05", 10_000, "alimentari")
        val vista = budget.budget(
            mensile(30_000, "alimentari", rollover = true, dal = LocalDate(2026, 7, 1)),
            oggi,
        )!!

        assertEquals(20_000, vista.riportato)
        assertEquals(50_000, vista.disponibile)
    }

    @Test
    fun `col rollover si porta dietro anche il rosso`() {
        // Sforare e ricominciare da capo il primo del mese vorrebbe dire un
        // budget che assolve ogni errore appena il calendario gira pagina.
        spesa("2026-07-05", 40_000, "alimentari")
        val vista = budget.budget(
            mensile(30_000, "alimentari", rollover = true, dal = LocalDate(2026, 7, 1)),
            oggi,
        )!!

        assertEquals(-10_000, vista.riportato)
        assertEquals(20_000, vista.disponibile)
    }

    @Test
    fun `il rollover non guarda prima di quando il budget e' nato`() {
        spesa("2026-05-05", 1_000, "alimentari")
        val vista = budget.budget(
            mensile(30_000, "alimentari", rollover = true, dal = LocalDate(2026, 7, 1)),
            oggi,
        )!!

        // Solo luglio, in cui non si e' speso niente: trecento riportati e non
        // seicento. Maggio e giugno non contano perche' il budget non c'era.
        assertEquals(30_000, vista.riportato)
    }

    // ------------------------------------------------------- come sta andando

    @Test
    fun `lo stato dice la differenza fra vicino, finito e sforato`() {
        val id = mensile(10_000, "alimentari")

        assertEquals(StatoBudget.TRANQUILLO, budget.budget(id, oggi)!!.stato(80))

        spesa("2026-08-02", 8_500, "alimentari")
        assertEquals(StatoBudget.VICINO, budget.budget(id, oggi)!!.stato(80))

        spesa("2026-08-03", 1_500, "alimentari")
        assertEquals(StatoBudget.ESAURITO, budget.budget(id, oggi)!!.stato(80))

        spesa("2026-08-04", 1, "alimentari")
        assertEquals(StatoBudget.SFORATO, budget.budget(id, oggi)!!.stato(80))
    }

    @Test
    fun `la previsione proietta il ritmo sui giorni che restano`() {
        // Quindici giorni su trentuno, centocinquanta spesi: a fine mese
        // fanno trecentodieci.
        spesa("2026-08-01", 15_000, "alimentari")

        val vista = budget.budget(mensile(30_000, "alimentari"), oggi)!!
        assertEquals(15, vista.giorniTrascorsi)
        assertEquals(31, vista.giorniTotali)
        assertEquals(31_000, vista.previsione)
    }

    @Test
    fun `il primo giorno non si prevede niente`() {
        spesa("2026-08-01", 15_000, "alimentari")
        val vista = budget.budget(mensile(30_000, "alimentari"), LocalDate(2026, 8, 1))!!

        // Moltiplicare per trentuno la spesa di un giorno solo produce un
        // numero che spaventa e non vuol dire niente.
        assertNull(vista.previsione)
    }

    @Test
    fun `quanto si puo' spendere al giorno da qui alla fine`() {
        spesa("2026-08-01", 15_000, "alimentari")
        val vista = budget.budget(mensile(30_000, "alimentari"), oggi)!!

        // Centocinquanta rimasti su sedici giorni che restano.
        assertEquals(15_000 / 16, vista.alGiorno)
    }

    @Test
    fun `sforato non si dice quanto si puo' spendere al giorno`() {
        spesa("2026-08-01", 40_000, "alimentari")
        assertNull(budget.budget(mensile(30_000, "alimentari"), oggi)!!.alGiorno)
    }

    // --------------------------------------------------------- gli obiettivi

    @Test
    fun `un obiettivo su un conto segue il saldo di quel conto`() {
        entrataSu("2026-08-01", 250_000, "A_RISPARMI")
        budget.save(
            GoalDraft(name = "Fondo emergenze", targetAmount = 500_000, accountId = "A_RISPARMI")
        )

        val obiettivo = budget.goals().single()
        assertEquals(250_000, obiettivo.accumulato)
        assertEquals(250_000, obiettivo.mancante)
        assertEquals(0.5f, obiettivo.quota)
        assertTrue(!obiettivo.raggiunto)
    }

    @Test
    fun `senza un conto l'obiettivo segue la liquidita' di tutti`() {
        entrataSu("2026-08-01", 100_000, "A_BANCA")
        entrataSu("2026-08-01", 100_000, "A_RISPARMI")
        budget.save(GoalDraft(name = "Diecimila", targetAmount = 1_000_000))

        assertEquals(200_000, budget.goals().single().accumulato)
    }

    @Test
    fun `un obiettivo raggiunto resta raggiunto anche se poi quei soldi si spendono`() {
        entrataSu("2026-08-01", 500_000, "A_RISPARMI")
        budget.save(GoalDraft(name = "Auto", targetAmount = 500_000, accountId = "A_RISPARMI"))

        assertEquals(1, budget.segnaRaggiunti(oggi))
        assertEquals(oggi, budget.goals().single().achievedAt)

        // I soldi si spendono: e' esattamente il motivo per cui li si metteva
        // da parte, e la data non si toglie.
        spesaSuConto("2026-08-20", 400_000, "A_RISPARMI")
        assertEquals(0, budget.segnaRaggiunti(oggi), "non si segna due volte")
        assertEquals(oggi, budget.goals().single().achievedAt)
        assertTrue(!budget.goals().single().raggiunto)
    }

    @Test
    fun `quanto mettere via ogni mese per arrivarci in tempo`() {
        entrataSu("2026-08-01", 100_000, "A_RISPARMI")
        budget.save(
            GoalDraft(
                name = "Viaggio", targetAmount = 400_000, accountId = "A_RISPARMI",
                targetDate = LocalDate(2027, 2, 15),
            )
        )

        val alMese = budget.goals().single().alMese(oggi)
        assertNotNull(alMese)
        // Tremila da mettere via in sei mesi: cinquecento al mese, piu' o meno.
        assertTrue(alMese in 45_000..55_000, "cinquecento al mese circa, non $alMese")
    }

    // -------------------------------------------------------------- l'avviso

    @Test
    fun `l'avviso parla solo quando un budget e' davvero in tensione`() {
        val avvisi = NotificationService(db, ledgerId) { now }
        val impostazione = avvisi.settings().first { it.kind == NotificationKind.BUDGET_ALERT }
        avvisi.update(impostazione.copy(enabled = true, timeOfDay = 0, threshold = 80))

        mensile(10_000, "alimentari")
        assertTrue(
            avvisi.due(oggi, 12 * 60).none { it.kind == NotificationKind.BUDGET_ALERT },
            "con zero spese non c'è niente da dire",
        )

        spesa("2026-08-02", 9_000, "alimentari")
        val avviso = avvisi.due(oggi, 12 * 60).firstOrNull { it.kind == NotificationKind.BUDGET_ALERT }
        assertNotNull(avviso, "al novanta per cento del tetto l'avviso doveva uscire")
        assertTrue(avviso.title.contains("Prova"))
    }

    @Test
    fun `un budget spento non fa parlare l'avviso`() {
        val avvisi = NotificationService(db, ledgerId) { now }
        val impostazione = avvisi.settings().first { it.kind == NotificationKind.BUDGET_ALERT }
        avvisi.update(impostazione.copy(enabled = true, timeOfDay = 0, threshold = 80))

        val id = mensile(10_000, "alimentari")
        spesa("2026-08-02", 9_000, "alimentari")
        budget.setActive(id, false)

        assertTrue(avvisi.due(oggi, 12 * 60).none { it.kind == NotificationKind.BUDGET_ALERT })
    }

    // ------------------------------------------------------------ i controlli

    @Test
    fun `un tetto a zero o un nome vuoto non si salvano`() {
        val senzaNome = budget.save(
            BudgetDraft(name = "  ", amount = 10_000, startDate = oggi)
        )
        assertTrue(senzaNome is BudgetResult.Invalid && senzaNome.problems.size == 1)

        val senzaTetto = budget.save(
            BudgetDraft(name = "Prova", amount = 0, startDate = oggi)
        )
        assertTrue(senzaTetto is BudgetResult.Invalid)
    }

    @Test
    fun `un budget fra due date senza la fine non si salva`() {
        val esito = budget.save(
            BudgetDraft(
                name = "Vacanze", amount = 10_000,
                period = BudgetPeriod.CUSTOM, startDate = oggi,
            )
        )
        assertTrue(esito is BudgetResult.Invalid, "senza data di fine non ha una finestra")
    }

    @Test
    fun `cancellare un budget non tocca i movimenti`() {
        val id = mensile(30_000, "alimentari")
        spesa("2026-08-02", 5_000, "alimentari")
        budget.delete(id)

        assertTrue(budget.budgets(oggi).isEmpty())
        assertEquals(1, AccountService(db, ledgerId).view("A_BANCA")!!.movements)
    }

    // ----------------------------------------------------------- l'apparecchio

    private fun conto(id: String, nome: String, tipo: String) {
        db.accountQueries.insertAccount(
            Account(
                id = id, ledger_id = ledgerId, name = nome,
                type_id = Ids.scoped(ledgerId, tipo), currency = "EUR",
                opening_balance = 0, opening_date = 0, needs_opening_balance = 0,
                counts_liquidity = 1, counts_net_worth = 1,
                archived = 0, archived_at = null, closed = 0, closed_at = null,
                low_balance_alert = null, color = null, icon = null, notes = null,
                sort_order = 0, cached_balance = 0, cached_at = null,
                updated_at = now, deleted_at = null, modified_by = null,
            )
        )
    }

    private fun sottocategoria(padre: String, nome: String): String {
        val id = Ids.new()
        db.categoryQueries.insertCategory(
            Category(
                id = id, ledger_id = ledgerId, parent_id = Ids.scoped(ledgerId, padre),
                name = nome, kind = CategoryKind.EXPENSE.code,
                icon = null, color = null, archived = 0, sort_order = 0,
                updated_at = now, deleted_at = null, modified_by = null,
            )
        )
        return id
    }

    private fun spesa(data: String, centesimi: Long, categoria: String) =
        spesaSu(data, centesimi, Ids.scoped(ledgerId, categoria))

    private fun spesaSu(data: String, centesimi: Long, categoriaId: String) =
        movimento(TxnKind.EXPENSE, data, -centesimi, categoriaId, "A_BANCA")

    private fun spesaSuConto(data: String, centesimi: Long, conto: String) =
        movimento(TxnKind.EXPENSE, data, -centesimi, Ids.scoped(ledgerId, "alimentari"), conto)

    private fun entrata(data: String, centesimi: Long) = entrataSu(data, centesimi, "A_BANCA")

    private fun entrataSu(data: String, centesimi: Long, conto: String) =
        movimento(TxnKind.INCOME, data, centesimi, Ids.scoped(ledgerId, "in-redditi-stipendio"), conto)

    private fun movimento(
        kind: TxnKind, data: String, centesimi: Long, categoriaId: String, conto: String,
    ) {
        val id = Ids.new()
        db.txnQueries.insertTxn(
            Txn(
                id, ledgerId, kind.code, LocalDate.parse(data).toEpochDays().toLong(), null,
                "prova", null, null, null, now, now, null, null,
            )
        )
        riga(id, centesimi, null, conto, categoriaId)
    }

    private fun giroconto(data: String, centesimi: Long) {
        val id = Ids.new()
        db.txnQueries.insertTxn(
            Txn(
                id, ledgerId, TxnKind.TRANSFER.code,
                LocalDate.parse(data).toEpochDays().toLong(), null,
                "giroconto", null, null, null, now, now, null, null,
            )
        )
        riga(id, -centesimi, null, "A_BANCA", null)
        riga(id, centesimi, null, "A_RISPARMI", null)
    }

    private fun riga(
        txnId: String,
        centesimi: Long,
        categoria: String?,
        conto: String,
        categoriaId: String? = null,
    ) {
        db.txnQueries.insertTxnLine(
            Txn_line(
                id = Ids.new(), txn_id = txnId, ledger_id = ledgerId, account_id = conto,
                category_id = categoriaId ?: categoria?.let { Ids.scoped(ledgerId, it) },
                amount = centesimi, currency = "EUR",
                amount_base = centesimi, base_currency = "EUR",
                applied_rate = null, reference_rate = null,
                entered_amount = null, entered_currency = null,
                direction = if (centesimi < 0) LineDirection.OUT.code else LineDirection.IN.code,
                line_note = null, sort_order = 0,
                updated_at = now, deleted_at = null, modified_by = null,
            )
        )
    }
}
