package it.mybudget.core

import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.Txn
import it.mybudget.core.db.Txn_line
import it.mybudget.core.db.openDatabase
import it.mybudget.core.home.HomeRepository
import it.mybudget.core.home.Period
import it.mybudget.core.model.LineDirection
import it.mybudget.core.model.TxnKind
import it.mybudget.core.setup.LedgerService
import kotlinx.datetime.LocalDate
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HomeTest {

    private lateinit var db: MyBudgetDb
    private lateinit var ledgerId: String
    private lateinit var home: HomeRepository
    private val now = 1_756_000_000_000L

    private val oggi = LocalDate(2026, 8, 26)

    @BeforeTest
    fun setUp() {
        db = openDatabase(DriverFactory())
        ledgerId = LedgerService(db).currentLedger(now).id
        home = HomeRepository(db, ledgerId)
        creaConti()
    }

    // ------------------------------------------------------------- i periodi

    @Test
    fun `il mese e' il mese di calendario, non gli ultimi trenta giorni`() {
        val r = Period.MONTH.range(oggi)
        assertEquals(LocalDate(2026, 8, 1), r.from)
        assertEquals(LocalDate(2026, 8, 31), r.to)
        assertEquals("Agosto 2026", Period.MONTH.describe(r))
    }

    @Test
    fun `i trimestri partono da gennaio, non da tre mesi fa`() {
        val r = Period.QUARTER.range(oggi)
        assertEquals(LocalDate(2026, 7, 1), r.from)
        assertEquals(LocalDate(2026, 9, 30), r.to)
        assertEquals("3° trimestre 2026", Period.QUARTER.describe(r))
    }

    @Test
    fun `quadrimestre e semestre si allineano anche loro all'anno`() {
        val q = Period.FOUR_MONTHS.range(oggi)
        assertEquals(LocalDate(2026, 5, 1), q.from)
        assertEquals(LocalDate(2026, 8, 31), q.to)
        assertEquals("2° quadrimestre 2026", Period.FOUR_MONTHS.describe(q))

        val s = Period.HALF_YEAR.range(oggi)
        assertEquals(LocalDate(2026, 7, 1), s.from)
        assertEquals(LocalDate(2026, 12, 31), s.to)
        assertEquals("2° semestre 2026", Period.HALF_YEAR.describe(s))
    }

    @Test
    fun `la settimana comincia di lunedi`() {
        // Il 26 agosto 2026 e' un mercoledi.
        val r = Period.WEEK.range(oggi)
        assertEquals(LocalDate(2026, 8, 24), r.from, "lunedi")
        assertEquals(LocalDate(2026, 8, 30), r.to, "domenica")
    }

    @Test
    fun `si puo' tornare indietro di un periodo`() {
        assertEquals(LocalDate(2026, 7, 1), Period.MONTH.range(oggi, offset = -1).from)
        assertEquals(LocalDate(2025, 1, 1), Period.YEAR.range(oggi, offset = -1).from)
        assertEquals(LocalDate(2026, 8, 25), Period.DAY.range(oggi, offset = -1).from)

        // Anche a cavallo dell'anno.
        val gennaio = LocalDate(2026, 1, 15)
        assertEquals(LocalDate(2025, 12, 1), Period.MONTH.range(gennaio, offset = -1).from)
        assertEquals(LocalDate(2025, 10, 1), Period.QUARTER.range(gennaio, offset = -1).from)
    }

    @Test
    fun `tutti i tempi copre qualunque storico`() {
        val r = Period.ALL.range(oggi)
        assertTrue(LocalDate(2021, 8, 15) in r, "il primo movimento del 2021 deve starci")
        assertTrue(oggi in r)
    }

    // ----------------------------------------------------------- il riepilogo

    @Test
    fun `entrate e uscite restano nettamente separate`() {
        spesa("2026-08-05", "Spesa Conad", 3_420, "alimentari-spesa-supermercato")
        spesa("2026-08-06", "Caffè", 120, "bar-e-ristoranti-caffetteria")
        entrata("2026-08-01", "Fondi mensili", 30_000, "in-contributi-famiglia")

        val s = home.summary(Period.MONTH.range(oggi))

        assertEquals(30_000, s.income)
        assertEquals(3_540, s.expense)
        assertEquals(26_460, s.balance)
        assertEquals(3, s.movements)
    }

    @Test
    fun `le sottocategorie risalgono alla loro famiglia`() {
        spesa("2026-08-05", "Spesa Conad", 3_420, "alimentari-spesa-supermercato")
        spesa("2026-08-07", "Frutta secca", 800, "alimentari-altro-cibo")
        spesa("2026-08-08", "Caffè", 120, "bar-e-ristoranti-caffetteria")

        val s = home.summary(Period.MONTH.range(oggi))
        val perNome = s.expenseByCategory.associateBy { it.name }

        assertEquals(2, s.expenseByCategory.size, "due famiglie, non tre sottocategorie")
        assertEquals(4_220, perNome.getValue("Alimentari").amount)
        assertEquals(2, perNome.getValue("Alimentari").movements)
        assertEquals(120, perNome.getValue("Bar e ristoranti").amount)
    }

    @Test
    fun `le categorie sono ordinate per importo, non per nome`() {
        spesa("2026-08-05", "Caffè", 120, "bar-e-ristoranti-caffetteria")
        spesa("2026-08-06", "Spesa", 8_000, "alimentari-spesa-supermercato")
        spesa("2026-08-07", "Benzina", 6_200, "mezzi-di-trasporto-carburante")

        val s = home.summary(Period.MONTH.range(oggi))
        assertEquals(
            listOf("Alimentari", "Mezzi di trasporto", "Bar e ristoranti"),
            s.expenseByCategory.map { it.name },
        )
    }

    @Test
    fun `i giroconti non gonfiano ne' le entrate ne' le uscite`() {
        spesa("2026-08-05", "Spesa", 3_420, "alimentari-spesa-supermercato")
        giroconto("2026-08-10", "Prelievo", 20_000)

        val s = home.summary(Period.MONTH.range(oggi))

        assertEquals(0, s.income, "spostare soldi fra conti propri non e' un'entrata")
        assertEquals(3_420, s.expense, "e nemmeno una spesa")
    }

    @Test
    fun `una rettifica di cassa conta come uscita, perche' quei soldi non ci sono piu'`() {
        rettifica("2026-08-12", "Riconteggio contanti", 500)

        val s = home.summary(Period.MONTH.range(oggi))
        assertEquals(500, s.expense)
    }

    @Test
    fun `il filtro per conto risponde a quanto ho speso con questa carta`() {
        spesa("2026-08-05", "Spesa", 3_420, "alimentari-spesa-supermercato", conto = "A_BANCA")
        spesa("2026-08-06", "Caffè", 120, "bar-e-ristoranti-caffetteria", conto = "A_CONTANTI")
        spesa("2026-08-07", "Pizza", 1_500, "bar-e-ristoranti-pizzeria", conto = "A_CONTANTI")

        val soloContanti = home.summary(Period.MONTH.range(oggi), accountIds = setOf("A_CONTANTI"))
        assertEquals(1_620, soloContanti.expense)
        assertEquals(1, soloContanti.expenseByCategory.size, "solo Bar e ristoranti")

        val tutto = home.summary(Period.MONTH.range(oggi))
        assertEquals(5_040, tutto.expense)
    }

    @Test
    fun `il periodo esclude quello che sta fuori`() {
        spesa("2026-07-30", "Mese scorso", 5_000, "alimentari-spesa-supermercato")
        spesa("2026-08-05", "Questo mese", 3_000, "alimentari-spesa-supermercato")

        assertEquals(3_000, home.summary(Period.MONTH.range(oggi)).expense)
        assertEquals(5_000, home.summary(Period.MONTH.range(oggi, -1)).expense)
        assertEquals(8_000, home.summary(Period.ALL.range(oggi)).expense)
    }

    // ------------------------------------------------------- il drill-down

    @Test
    fun `toccare una categoria mostra i suoi movimenti dal piu' recente`() {
        spesa("2026-08-05", "Spesa Conad", 3_420, "alimentari-spesa-supermercato")
        spesa("2026-08-20", "Spesa Eurospin", 2_100, "alimentari-spesa-supermercato")
        spesa("2026-08-12", "Frutta secca", 800, "alimentari-altro-cibo")
        spesa("2026-08-14", "Caffè", 120, "bar-e-ristoranti-caffetteria")

        val righe = home.transactions(
            Period.MONTH.range(oggi),
            categoryId = Ids.scoped(ledgerId, "alimentari"),
        )

        assertEquals(
            listOf("Spesa Eurospin", "Frutta secca", "Spesa Conad"),
            righe.map { it.note },
            "dal piu' recente al piu' vecchio, sottocategorie comprese",
        )
    }

    @Test
    fun `i movimenti si possono avere gia' divisi per famiglia`() {
        spesa("2026-08-03", "Spesa Conad", 3_420, "alimentari-spesa-supermercato")
        spesa("2026-08-12", "Frutta secca", 800, "alimentari-altro-cibo")
        spesa("2026-08-14", "Caffè", 120, "bar-e-ristoranti-caffetteria")

        val perFamiglia = home.transactionsByFamily(Period.MONTH.range(oggi))

        assertEquals(
            listOf("Frutta secca", "Spesa Conad"),
            perFamiglia[Ids.scoped(ledgerId, "alimentari")]!!.map { it.note },
            "sottocategorie dentro la loro famiglia, dal piu' recente",
        )
        assertEquals(
            listOf("Caffè"),
            perFamiglia[Ids.scoped(ledgerId, "bar-e-ristoranti")]!!.map { it.note },
        )
    }

    @Test
    fun `le righe portano con se' il nome del conto e della categoria`() {
        spesa("2026-08-05", "Spesa Conad", 3_420, "alimentari-spesa-supermercato", conto = "A_BANCA")

        val riga = home.transactions(Period.MONTH.range(oggi)).single()
        assertEquals("Conto Principale", riga.accountName)
        assertEquals("Spesa supermercato", riga.categoryName)
        assertEquals(-3_420, riga.amountBase)
        assertEquals(TxnKind.EXPENSE, riga.kind)
    }

    @Test
    fun `i giroconti si vedono solo se si chiedono`() {
        giroconto("2026-08-10", "Prelievo", 20_000)

        assertTrue(home.transactions(Period.MONTH.range(oggi)).isEmpty())
        // Una riga sola: a database il giroconto ne ha due, una che esce e una
        // che entra, ma e' una cosa sola che e' successa una volta.
        val visto = home.transactions(Period.MONTH.range(oggi), includeTransfers = true).single()
        assertEquals(2, visto.voci)
        // A database le due righe si annullano - e' proprio la regola del
        // giroconto - ma l'importo del movimento e' quanto si e' spostato, non
        // zero. Con zero, cercando "da 100 a 200 euro" nessun giroconto
        // salterebbe fuori, e in elenco direbbe di non aver mosso niente.
        assertEquals(-20_000, visto.amountBase, "quanto e' uscito dal conto di partenza")
        assertEquals(
            0,
            home.transfers(Period.MONTH.range(oggi)).size +
                home.transactions(Period.MONTH.range(oggi)).size - 1,
            "resta comunque fuori dagli elenchi che non lo chiedono",
        )
    }

    // ------------------------------------------------------------ impalcatura

    // ------------------------------------------------------------ i giroconti

    @Test
    fun `i giroconti si guardano a parte, uno per movimento e non due righe`() {
        giroconto("2026-08-10", "Prelievo", 20_000)
        giroconto("2026-08-20", "Ricarica", 5_000)
        spesa("2026-08-15", "Spesa", 3_000, "alimentari")

        val elenco = home.transfers(Period.MONTH.range(oggi))

        assertEquals(2, elenco.size, "due giroconti, non quattro righe")
        assertEquals("Ricarica", elenco.first().note, "dal piu' recente")
        val prelievo = elenco.first { it.note == "Prelievo" }
        assertEquals("Conto Principale", prelievo.fromAccount)
        assertEquals("Contanti", prelievo.toAccount)
        assertEquals(20_000, prelievo.amount, "positivo: la direzione la dicono i conti")
    }

    @Test
    fun `i giroconti restano fuori dai totali di entrate e uscite`() {
        giroconto("2026-08-10", "Prelievo", 20_000)
        spesa("2026-08-15", "Spesa", 3_000, "alimentari")

        val riepilogo = home.summary(Period.MONTH.range(oggi))

        assertEquals(3_000, riepilogo.expense, "spostare soldi fra conti propri non e' una spesa")
        assertEquals(0, riepilogo.income)
        assertEquals(1, home.transfers(Period.MONTH.range(oggi)).size, "ma il giroconto c'e'")
    }

    @Test
    fun `filtrando per conto il giroconto compare da tutti e due i lati`() {
        giroconto("2026-08-10", "Prelievo", 20_000)

        val intervallo = Period.MONTH.range(oggi)
        assertEquals(
            1, home.transfers(intervallo, setOf("A_BANCA")).size,
            "il conto da cui escono",
        )
        assertEquals(
            1, home.transfers(intervallo, setOf("A_CONTANTI")).size,
            "e quello in cui entrano: e' lo stesso movimento",
        )
    }

    @Test
    fun `senza giroconti l'elenco e' vuoto e non salta`() {
        spesa("2026-08-15", "Spesa", 3_000, "alimentari")

        assertTrue(home.transfers(Period.MONTH.range(oggi)).isEmpty())
    }

    private fun creaConti() {
        conto("A_BANCA", "Conto Principale", "bank")
        conto("A_CONTANTI", "Contanti", "cash")
    }

    private fun conto(id: String, nome: String, tipo: String) {
        db.accountQueries.insertAccount(
            it.mybudget.core.db.Account(
                id = id, ledger_id = ledgerId, name = nome,
                type_id = Ids.scoped(ledgerId, tipo), currency = "EUR",
                opening_balance = 0, opening_date = 0, needs_opening_balance = 1,
                counts_liquidity = 1, counts_net_worth = 1,
                archived = 0, archived_at = null, closed = 0, closed_at = null,
                low_balance_alert = null, color = null, icon = null, notes = null,
                sort_order = 0, cached_balance = 0, cached_at = null,
                updated_at = now, deleted_at = null, modified_by = null,
            )
        )
    }

    private fun spesa(
        data: String, nota: String, centesimi: Long, categoria: String,
        conto: String = "A_BANCA",
    ) = movimento(TxnKind.EXPENSE, data, nota, -centesimi, categoria, conto)

    private fun entrata(data: String, nota: String, centesimi: Long, categoria: String) =
        movimento(TxnKind.INCOME, data, nota, centesimi, categoria, "A_BANCA")

    private fun rettifica(data: String, nota: String, centesimi: Long) =
        movimento(
            TxnKind.ADJUSTMENT, data, nota, -centesimi,
            "altro-rettifiche-di-cassa", "A_CONTANTI",
        )

    private fun movimento(
        kind: TxnKind, data: String, nota: String, centesimi: Long,
        categoria: String, conto: String,
    ) {
        val id = Ids.new()
        db.txnQueries.insertTxn(
            Txn(
                id, ledgerId, kind.code, LocalDate.parse(data).toEpochDays().toLong(), null,
                nota, null, null, null, now, now, null, null,
            )
        )
        db.txnQueries.insertTxnLine(
            Txn_line(
                id = Ids.new(), txn_id = id, ledger_id = ledgerId, account_id = conto,
                category_id = Ids.scoped(ledgerId, categoria),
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

    private fun giroconto(data: String, nota: String, centesimi: Long) {
        val id = Ids.new()
        db.txnQueries.insertTxn(
            Txn(
                id, ledgerId, TxnKind.TRANSFER.code, LocalDate.parse(data).toEpochDays().toLong(),
                null, nota, null, null, null, now, now, null, null,
            )
        )
        listOf("A_BANCA" to -centesimi, "A_CONTANTI" to centesimi).forEachIndexed { i, (conto, importo) ->
            db.txnQueries.insertTxnLine(
                Txn_line(
                    id = Ids.new(), txn_id = id, ledger_id = ledgerId, account_id = conto,
                    category_id = null, amount = importo, currency = "EUR",
                    amount_base = importo, base_currency = "EUR",
                    applied_rate = null, reference_rate = null,
                    entered_amount = null, entered_currency = null,
                    direction = if (importo < 0) LineDirection.OUT.code else LineDirection.IN.code,
                    line_note = null, sort_order = i.toLong(),
                    updated_at = now, deleted_at = null, modified_by = null,
                )
            )
        }
    }
}
