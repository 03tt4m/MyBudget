package it.mybudget.core

import it.mybudget.core.db.Account
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.openDatabase
import it.mybudget.core.model.TxnKind
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.txn.Calcolatrice
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.SaveResult
import it.mybudget.core.txn.SuggestionService
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.core.txn.TransactionService
import kotlinx.datetime.LocalDate
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TransactionTest {

    private lateinit var db: MyBudgetDb
    private lateinit var ledgerId: String
    private lateinit var service: TransactionService
    private lateinit var suggerimenti: SuggestionService
    private val now = 1_756_000_000_000L
    private val oggi = LocalDate(2026, 8, 26)

    @BeforeTest
    fun setUp() {
        db = openDatabase(DriverFactory())
        ledgerId = LedgerService(db).currentLedger(now).id
        service = TransactionService(db, ledgerId) { now }
        suggerimenti = SuggestionService(db, ledgerId)
        conto("A_BANCA", "Conto Principale")
        conto("A_CONTANTI", "Contanti")
    }

    // -------------------------------------------------------- salvataggio

    @Test
    fun `una spesa semplice si salva e si ritrova`() {
        val esito = service.save(spesa(3_420, "Spesa Conad", "alimentari-spesa-supermercato"))
        assertTrue(esito is SaveResult.Saved)

        val ricaricata = service.load(esito.id)
        assertNotNull(ricaricata)
        assertEquals(TxnKind.EXPENSE, ricaricata.kind)
        assertEquals("Spesa Conad", ricaricata.note)
        assertEquals(-3_420, ricaricata.lines.single().amount)
        assertEquals(oggi, ricaricata.date)
    }

    @Test
    fun `una spesa con importo positivo viene rifiutata invece di essere corretta in silenzio`() {
        val sbagliata = TransactionDraft(
            kind = TxnKind.EXPENSE, date = oggi, note = "Storta",
            lines = listOf(LineDraft("A_BANCA", null, amount = 1_000)),
        )
        val esito = service.save(sbagliata)

        assertTrue(esito is SaveResult.Invalid)
        assertTrue(esito.problems.any { it.contains("devono uscire") })
        assertEquals(0, contaTransazioni())
    }

    @Test
    fun `una spesa divisa su due conti resta una transazione sola`() {
        val esito = service.save(
            TransactionDraft(
                kind = TxnKind.EXPENSE, date = oggi, note = "Acquisto Amazon",
                lines = listOf(
                    LineDraft("A_BANCA", categoria("tecnologia-informatica"), amount = -5_505),
                    LineDraft("A_CONTANTI", categoria("tecnologia-informatica"), amount = -2_994),
                ),
            )
        )
        assertTrue(esito is SaveResult.Saved)

        val ricaricata = service.load(esito.id)!!
        assertTrue(ricaricata.isSplit)
        assertEquals(-8_499, ricaricata.total)
        assertEquals(1, contaTransazioni())
    }

    @Test
    fun `un giroconto che non torna in euro viene rifiutato`() {
        val squilibrato = TransactionDraft(
            kind = TxnKind.TRANSFER, date = oggi, note = "Sbagliato",
            lines = listOf(
                LineDraft("A_BANCA", null, amount = -10_000),
                LineDraft("A_CONTANTI", null, amount = 9_000),
            ),
        )
        val esito = service.save(squilibrato)

        assertTrue(esito is SaveResult.Invalid)
        assertTrue(esito.problems.any { it.contains("annullarsi") })
    }

    @Test
    fun `un giroconto fra lo stesso conto viene rifiutato`() {
        val esito = service.save(
            TransactionDraft(
                kind = TxnKind.TRANSFER, date = oggi,
                lines = listOf(
                    LineDraft("A_BANCA", null, amount = -1_000),
                    LineDraft("A_BANCA", null, amount = 1_000),
                ),
            )
        )
        assertTrue(esito is SaveResult.Invalid)
        assertTrue(esito.problems.any { it.contains("diversi") })
    }

    @Test
    fun `un giroconto valido sposta il denaro senza crearlo`() {
        val esito = service.save(
            TransactionDraft(
                kind = TxnKind.TRANSFER, date = oggi, note = "Prelievo",
                lines = listOf(
                    LineDraft("A_BANCA", null, amount = -10_000),
                    LineDraft("A_CONTANTI", null, amount = 10_000),
                ),
            )
        )
        assertTrue(esito is SaveResult.Saved)

        val saldi = db.viewsQueries.accountBalance(ledgerId).executeAsList().associate { it.account_id to it.balance }
        assertEquals(-10_000, saldi.getValue("A_BANCA"))
        assertEquals(10_000, saldi.getValue("A_CONTANTI"))
        assertEquals(0, saldi.values.sum())
    }

    @Test
    fun `una rettifica puo' andare in entrambe le direzioni`() {
        val inMeno = service.save(
            TransactionDraft(
                kind = TxnKind.ADJUSTMENT, date = oggi, note = "Contanti mancanti",
                lines = listOf(LineDraft("A_CONTANTI", null, amount = -500)),
            )
        )
        val inPiu = service.save(
            TransactionDraft(
                kind = TxnKind.ADJUSTMENT, date = oggi, note = "Contanti in piu'",
                lines = listOf(LineDraft("A_CONTANTI", null, amount = 300)),
            )
        )
        assertTrue(inMeno is SaveResult.Saved && inPiu is SaveResult.Saved)
        assertEquals(-200, saldoDi("A_CONTANTI"))
    }

    // ---------------------------------------------------------- modifica

    @Test
    fun `modificare una transazione non ne crea una seconda`() {
        val id = (service.save(spesa(3_420, "Spesa Conad", "alimentari-spesa-supermercato")) as SaveResult.Saved).id

        val modificata = service.load(id)!!.copy(
            note = "Spesa Eurospin",
            lines = listOf(LineDraft("A_CONTANTI", categoria("alimentari-spesa-supermercato"), amount = -2_100)),
        )
        service.save(modificata)

        assertEquals(1, contaTransazioni())
        val dopo = service.load(id)!!
        assertEquals("Spesa Eurospin", dopo.note)
        assertEquals(-2_100, dopo.lines.single().amount)
        assertEquals("A_CONTANTI", dopo.lines.single().accountId)
        assertEquals(0, saldoDi("A_BANCA"), "il conto di prima non deve restare toccato")
        assertEquals(-2_100, saldoDi("A_CONTANTI"))
    }

    @Test
    fun `modificare uno split in una riga sola non lascia righe orfane`() {
        val id = (service.save(
            TransactionDraft(
                kind = TxnKind.EXPENSE, date = oggi, note = "Acquisto",
                lines = listOf(
                    LineDraft("A_BANCA", categoria("alimentari"), amount = -5_000),
                    LineDraft("A_CONTANTI", categoria("alimentari"), amount = -3_000),
                ),
            )
        ) as SaveResult.Saved).id

        service.save(
            service.load(id)!!.copy(
                lines = listOf(LineDraft("A_BANCA", categoria("alimentari"), amount = -8_000))
            )
        )

        assertEquals(1, db.txnQueries.selectLinesOfTxn(id).executeAsList().size)
        assertEquals(-8_000, saldoDi("A_BANCA"))
        assertEquals(0, saldoDi("A_CONTANTI"))
    }

    @Test
    fun `una spesa senza categoria viene rifiutata invece di finire in un cassetto`() {
        // Nello storico ci sono sessanta acquisti online in "Da categorizzare"
        // proprio perche' la categoria si poteva lasciare vuota.
        val senza = TransactionDraft(
            kind = TxnKind.EXPENSE, date = oggi, note = "Qualcosa",
            lines = listOf(LineDraft("A_BANCA", null, amount = -1_000)),
        )

        val esito = service.save(senza)

        assertTrue(esito is SaveResult.Invalid)
        assertTrue(esito.problems.any { it.contains("categoria") }, "${esito.problems}")
    }

    @Test
    fun `un giroconto resta senza categoria, perche' non ne ha una`() {
        val esito = service.save(
            TransactionDraft(
                kind = TxnKind.TRANSFER, date = oggi, note = "Prelievo",
                lines = listOf(
                    LineDraft("A_BANCA", null, amount = -10_000),
                    LineDraft("A_CONTANTI", null, amount = 10_000),
                ),
            )
        )

        assertTrue(esito is SaveResult.Saved, "$esito")
    }

    @Test
    fun `cancellare una transazione e' logico e i saldi tornano`() {
        val id = (service.save(spesa(3_420, "Spesa", "alimentari-spesa-supermercato")) as SaveResult.Saved).id
        assertEquals(-3_420, saldoDi("A_BANCA"))

        service.delete(id)

        assertEquals(0, saldoDi("A_BANCA"))
        assertNull(service.load(id), "una transazione cancellata non si ricarica")
        assertNotNull(
            db.txnQueries.selectTxnById(id).executeAsOneOrNull()?.deleted_at,
            "ma il record resta, altrimenti la sync non saprebbe propagarla",
        )
    }

    // ------------------------------------------------------ suggerimenti

    @Test
    fun `le note gia' usate tornano su, le piu' frequenti per prime`() {
        repeat(3) { service.save(spesa(3_420, "Spesa Eurospin", "alimentari-spesa-supermercato")) }
        service.save(spesa(120, "Caffè al bar", "bar-e-ristoranti-caffetteria"))

        val proposte = suggerimenti.notes("", TxnKind.EXPENSE)
        assertEquals("Spesa Eurospin", proposte.first().note)
        assertEquals(3, proposte.first().uses)
    }

    @Test
    fun `scrivendo qualche lettera si trova la nota e con lei categoria e conto`() {
        service.save(spesa(3_420, "Spesa Eurospin", "alimentari-spesa-supermercato"))
        service.save(spesa(120, "Caffè al bar", "bar-e-ristoranti-caffetteria"))

        val proposte = suggerimenti.notes("spesa", TxnKind.EXPENSE)
        assertEquals(1, proposte.size)
        val p = proposte.single()
        assertEquals("Spesa Eurospin", p.note)
        assertEquals(categoria("alimentari-spesa-supermercato"), p.categoryId)
        assertEquals("A_BANCA", p.accountId)
        assertEquals(3_420, p.lastAmount, "anche l'importo dell'ultima volta")
    }

    @Test
    fun `chi comincia con quello che si scrive viene prima di chi lo contiene`() {
        service.save(spesa(100, "Rimborso spesa", "alimentari-spesa-supermercato"))
        service.save(spesa(200, "Spesa Conad", "alimentari-spesa-supermercato"))

        val proposte = suggerimenti.notes("spesa", TxnKind.EXPENSE)
        assertEquals("Spesa Conad", proposte.first().note)
    }

    @Test
    fun `il modulo si apre gia' sul conto e sulla categoria dell'ultima volta`() {
        service.save(spesa(120, "Caffè", "bar-e-ristoranti-caffetteria", conto = "A_CONTANTI"))

        val d = suggerimenti.defaults(TxnKind.EXPENSE)
        assertEquals("A_CONTANTI", d.accountId)
        assertEquals(categoria("bar-e-ristoranti-caffetteria"), d.categoryId)
    }

    @Test
    fun `su un registro vuoto si propone comunque un conto`() {
        val d = suggerimenti.defaults(TxnKind.EXPENSE)
        assertNotNull(d.accountId, "senza storico si parte dal primo conto disponibile")
        assertNull(d.categoryId)
    }

    // ------------------------------------------------------ calcolatrice

    @Test
    fun `il tastierino scrive da destra come i terminali di pagamento`() {
        val c = Calcolatrice()
        assertEquals("0,00", c.display)
        c.digit(1); assertEquals("0,01", c.display)
        c.digit(2); assertEquals("0,12", c.display)
        c.digit(5); assertEquals("1,25", c.display)
        c.digit(0); assertEquals("12,50", c.display)
        assertEquals(1_250, c.value)
    }

    @Test
    fun `si puo' sommare al volo quando la spesa arriva in due pezzi`() {
        val c = Calcolatrice()
        listOf(1, 2, 5, 0).forEach(c::digit)   // 12,50
        c.operation('+')
        listOf(8, 0, 0).forEach(c::digit)      // 8,00
        c.equals()

        assertEquals("20,50", c.display)
        assertEquals(2_050, c.value)
    }

    @Test
    fun `si puo' sottrarre la parte che qualcuno restituisce`() {
        val c = Calcolatrice()
        listOf(2, 3, 8, 0).forEach(c::digit)   // 23,80
        c.operation('-')
        listOf(5, 0, 0).forEach(c::digit)      // 5,00
        c.equals()

        assertEquals("18,80", c.display)
    }

    @Test
    fun `moltiplicare tratta il secondo numero come una quantita'`() {
        val c = Calcolatrice()
        listOf(1, 2, 0).forEach(c::digit)      // 1,20
        c.operation('*')
        listOf(3, 0, 0).forEach(c::digit)      // 3
        c.equals()

        assertEquals("3,60", c.display, "tre caffe' da 1,20")
    }

    @Test
    fun `dividere serve a spartire il conto`() {
        val c = Calcolatrice()
        listOf(4, 5, 0, 0).forEach(c::digit)   // 45,00
        c.operation('/')
        listOf(3, 0, 0).forEach(c::digit)      // 3
        c.equals()

        assertEquals("15,00", c.display)
    }

    @Test
    fun `cancellare una cifra e ricominciare funziona`() {
        val c = Calcolatrice()
        listOf(1, 2, 3, 4).forEach(c::digit)   // 12,34
        c.backspace(); assertEquals("1,23", c.display)
        c.clear(); assertEquals("0,00", c.display)
        assertEquals(0, c.value)
    }

    @Test
    fun `un tocco ripetuto per sbaglio non produce importi assurdi`() {
        val c = Calcolatrice()
        repeat(30) { c.digit(9) }
        assertTrue(c.value <= 9_999_999_99, "oltre i dieci milioni non si va: ${c.value}")
    }

    // ------------------------------------------------------- impalcatura

    // -------------------------------------------------------------- i tag

    @Test
    fun `i tag si attaccano a un movimento e si ritrovano`() {
        val tag = tag("viaggio-usa", "Viaggio USA 2022")

        val esito = service.save(
            spesa(3_000, "Benzina", "trasporti").copy(tagIds = setOf(tag))
        )
        assertTrue(esito is SaveResult.Saved)

        assertEquals(setOf(tag), service.load(esito.id)?.tagIds)
    }

    @Test
    fun `un tag tolto e salvato se ne va davvero`() {
        // Prima non lo faceva nessuno: al salvataggio si scrivevano solo i tag
        // spuntati, e quelli tolti restavano attaccati. Riaprendo il movimento
        // tornavano spuntati, e sembrava che il salvataggio non funzionasse.
        val viaggio = tag("viaggio", "Viaggio")
        val famiglia = tag("famiglia", "Famiglia")
        val id = (service.save(
            spesa(3_000, "Benzina", "trasporti").copy(tagIds = setOf(viaggio, famiglia))
        ) as SaveResult.Saved).id

        val ricaricata = service.load(id)!!
        service.save(ricaricata.copy(tagIds = setOf(famiglia)))

        assertEquals(setOf(famiglia), service.load(id)?.tagIds)
    }

    @Test
    fun `un tag tolto e rimesso torna vivo`() {
        // La cancellazione e' logica: la riga resta con la data di
        // cancellazione, e rimettendo il tag va rimessa a nullo invece di
        // lasciare il tag sepolto sotto una riga che dice che non c'e' piu'.
        val viaggio = tag("viaggio", "Viaggio")
        val id = (service.save(
            spesa(3_000, "Benzina", "trasporti").copy(tagIds = setOf(viaggio))
        ) as SaveResult.Saved).id

        service.save(service.load(id)!!.copy(tagIds = emptySet()))
        assertTrue(service.load(id)!!.tagIds.isEmpty())

        service.save(service.load(id)!!.copy(tagIds = setOf(viaggio)))
        assertEquals(setOf(viaggio), service.load(id)?.tagIds)
    }

    @Test
    fun `un movimento senza tag non ne inventa`() {
        val esito = service.save(spesa(3_000, "Benzina", "trasporti"))
        assertTrue(service.load((esito as SaveResult.Saved).id)!!.tagIds.isEmpty())
    }

    private fun tag(slug: String, nome: String): String {
        val id = Ids.scoped(ledgerId, slug)
        db.categoryQueries.insertTag(
            it.mybudget.core.db.Tag(
                id = id, ledger_id = ledgerId, name = nome, color = null,
                archived = 0, updated_at = now, deleted_at = null, modified_by = null,
            )
        )
        return id
    }

    private fun spesa(
        centesimi: Long, nota: String, categoria: String, conto: String = "A_BANCA",
    ) = TransactionDraft(
        kind = TxnKind.EXPENSE, date = oggi, note = nota,
        lines = listOf(LineDraft(conto, categoria(categoria), amount = -centesimi)),
    )

    private fun categoria(slug: String) = Ids.scoped(ledgerId, slug)

    private fun contaTransazioni() = db.txnQueries
        .selectTxnsBetween(ledgerId, Long.MIN_VALUE, Long.MAX_VALUE).executeAsList().size

    private fun saldoDi(conto: String) = db.viewsQueries.accountBalance(ledgerId)
        .executeAsList().first { it.account_id == conto }.balance

    private fun conto(id: String, nome: String) {
        db.accountQueries.insertAccount(
            Account(
                id = id, ledger_id = ledgerId, name = nome,
                type_id = Ids.scoped(ledgerId, "bank"), currency = "EUR",
                opening_balance = 0, opening_date = 0, needs_opening_balance = 1,
                counts_liquidity = 1, counts_net_worth = 1,
                archived = 0, archived_at = null, closed = 0, closed_at = null,
                low_balance_alert = null, color = null, icon = null, notes = null,
                sort_order = 0, cached_balance = 0, cached_at = null,
                updated_at = now, deleted_at = null, modified_by = null,
            )
        )
    }
}
