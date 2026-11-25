package it.mybudget.next

import it.mybudget.ui.*

import it.mybudget.core.Ids
import it.mybudget.core.account.AccountService
import it.mybudget.core.category.CategoryService
import it.mybudget.core.claim.ClaimService
import it.mybudget.core.claim.PersonDraft
import it.mybudget.core.claim.ClaimResult
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.openDatabase
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.model.TxnKind
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.txn.TransactionService
import it.mybudget.next.editor.ContoQuota
import it.mybudget.next.editor.DatiEditor
import it.mybudget.next.editor.DebitoreVoce
import it.mybudget.next.editor.EditorStato
import it.mybudget.next.editor.ModalitaRipartizione
import it.mybudget.next.editor.Rimborso
import it.mybudget.next.editor.calcolaQuoteRimborsi
import it.mybudget.next.editor.quoteSuPiuConti
import it.mybudget.next.editor.scrivi
import it.mybudget.next.griglia.ComandoGriglia
import it.mybudget.next.griglia.DatiGriglia
import it.mybudget.next.griglia.OperazioniGriglia
import it.mybudget.next.griglia.RigaGriglia
import it.mybudget.next.griglia.analizzaIncollato
import kotlinx.datetime.LocalDate
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Le regole dell'editor e della griglia, provate su un database in memoria e senza finestra. */
class EditorGrigliaTest {
    private lateinit var db: MyBudgetDb
    private lateinit var ledgerId: String
    private lateinit var transazioni: TransactionService
    private lateinit var claims: ClaimService
    private lateinit var categorie: CategoryService
    private lateinit var conti: AccountService
    private val now = 1_756_000_000_000L
    private val oggi = LocalDate(2026, 8, 26)

    private val alimentari get() = Ids.scoped(ledgerId, "alimentari-spesa-supermercato")

    @BeforeTest
    fun setUp() {
        db = openDatabase(DriverFactory())
        ledgerId = LedgerService(db).currentLedger(now).id
        transazioni = TransactionService(db, ledgerId)
        claims = ClaimService(db, ledgerId)
        categorie = CategoryService(db, ledgerId)
        conti = AccountService(db, ledgerId)
        conto("A_BANCA", "Conto Principale", "bank")
        conto("A_CONTANTI", "Contanti", "cash")
    }

    private fun datiEditor() = DatiEditor(
        esistente = null,
        gruppiConti = conti.activeAccountGroups(),
        categorieSpesa = categorie.tree(CategoryKind.EXPENSE, includeArchived = false),
        categorieEntrata = categorie.tree(CategoryKind.INCOME, includeArchived = false),
        tag = emptyList(),
        persone = claims.people(includeArchived = false),
        creditiAperti = emptyList(),
        valute = conti.currencies(),
        valutaBase = "EUR",
        decimaliPerValuta = conti.currencies().associate { it.code to it.decimals.toInt() },
        ultimaData = null,
        rimborsate = emptyList(),
        creditiEsistenti = emptyList(),
    )

    private fun nuovoEditor(tipo: TxnKind = TxnKind.EXPENSE) = EditorStato(datiEditor(), null, tipo, oggi)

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

    private fun persona(nome: String): String =
        (claims.createPerson(PersonDraft(name = nome)) as ClaimResult.Saved).id

    // ------------------------------------------------------- quote e ripartizioni

    @Test
    fun `una spesa su due conti, il secondo prende il residuo`() {
        // Totale 10, il primo conto ne paga 7: il secondo e' 3, senza digitarlo.
        assertEquals(listOf(700L, 300L), quoteSuPiuConti(1_000, listOf(ContoQuota("A", 700), ContoQuota("B", null))))
        // Tre conti: i primi due manuali, l'ultimo il resto.
        assertEquals(listOf(400L, 300L, 300L), quoteSuPiuConti(1_000, listOf(ContoQuota("A", 400), ContoQuota("B", 300), ContoQuota("C", null))))
        // Se i manuali superano il totale il residuo non diventa negativo.
        assertEquals(listOf(1_200L, 0L), quoteSuPiuConti(1_000, listOf(ContoQuota("A", 1_200), ContoQuota("B", null))))
    }

    @Test
    fun `il rimborso si divide per importo, quote o percentuale`() {
        val due = listOf(DebitoreVoce("a", "6"), DebitoreVoce("b", "4"))
        assertEquals(mapOf("a" to 600L, "b" to 400L), calcolaQuoteRimborsi(1_000, due, ModalitaRipartizione.IMPORTO))

        // Un debitore solo senza importo scritto: gli spetta tutto.
        assertEquals(mapOf("a" to 1_000L), calcolaQuoteRimborsi(1_000, listOf(DebitoreVoce("a")), ModalitaRipartizione.IMPORTO))

        // Quote 1 e 2 su 10 euro: l'ultimo prende il resto, la somma torna al centesimo.
        val quote = calcolaQuoteRimborsi(1_000, listOf(DebitoreVoce("a", "1"), DebitoreVoce("b", "2")), ModalitaRipartizione.QUOTE)
        assertEquals(1_000L, quote.values.sum())
        assertEquals(333L, quote["a"])

        // Percentuali diverse.
        assertEquals(
            mapOf("a" to 700L, "b" to 300L),
            calcolaQuoteRimborsi(1_000, listOf(DebitoreVoce("a", "70"), DebitoreVoce("b", "30")), ModalitaRipartizione.PERCENTUALE),
        )
    }

    // ----------------------------------------------------------------- editor

    @Test
    fun `una spesa semplice diventa una riga negativa`() {
        val e = nuovoEditor()
        e.contoId = "A_BANCA"
        e.categoriaId = alimentari
        e.importoTesto = "12,50+8"
        e.nota = "Spesa"

        val draft = e.costruisci()
        assertEquals(TxnKind.EXPENSE, draft.kind)
        assertEquals(-2_050L, draft.lines.single().amount, "l'espressione si valuta da sinistra")
        assertTrue(scrivi(transazioni, claims, db, e.richiesta()).isEmpty())
    }

    @Test
    fun `una spesa su piu conti scrive una riga per conto con il residuo calcolato`() {
        val e = nuovoEditor()
        e.categoriaId = alimentari
        e.importoTesto = "10"
        e.ripartizioneConti = listOf(ContoQuota("A_BANCA", 700), ContoQuota("A_CONTANTI", null))

        val righe = e.costruisci().lines
        assertEquals(listOf("A_BANCA", "A_CONTANTI"), righe.map { it.accountId })
        assertEquals(listOf(-700L, -300L), righe.map { it.amount })
        assertTrue(scrivi(transazioni, claims, db, e.richiesta()).isEmpty())
    }

    @Test
    fun `una spesa rimborsata da piu persone crea un credito per ognuna`() {
        val anna = persona("Anna")
        val luca = persona("Luca")
        val e = nuovoEditor()
        e.contoId = "A_BANCA"
        e.categoriaId = alimentari
        e.importoTesto = "100"
        e.persone = claims.people(includeArchived = false)
        e.rimborso = Rimborso(
            attivo = true, modalita = ModalitaRipartizione.PERCENTUALE,
            debitori = listOf(DebitoreVoce(anna, "60"), DebitoreVoce(luca, "25")),
        )

        assertTrue(scrivi(transazioni, claims, db, e.richiesta()).isEmpty())
        val crediti = claims.claims().associate { it.personId to it.expected }
        assertEquals(mapOf(anna to 6_000L, luca to 2_500L), crediti, "percentuali diverse: 60% e 25%, il resto resta a te")
    }

    @Test
    fun `da farsi rimborsare senza dire da chi non si scrive il credito e lo dice`() {
        val e = nuovoEditor()
        e.contoId = "A_BANCA"
        e.categoriaId = alimentari
        e.importoTesto = "20"
        // Attivato, ma nessuna persona scelta: niente preselezione.
        e.rimborso = Rimborso(attivo = true)

        val guai = scrivi(transazioni, claims, db, e.richiesta())
        assertEquals(listOf("Hai segnato la spesa da farsi rimborsare ma non hai specificato chi."), guai)
        assertTrue(claims.claims().isEmpty())
    }

    @Test
    fun `senza conto o importo non si salva e i messaggi sono quelli del core`() {
        val e = nuovoEditor()
        val guai = scrivi(transazioni, claims, db, e.richiesta())
        assertTrue(guai.isNotEmpty())
    }

    @Test
    fun `un giroconto ha una riga che esce e una che entra`() {
        val e = nuovoEditor(TxnKind.TRANSFER)
        e.contoId = "A_BANCA"
        e.contoDestinazione = "A_CONTANTI"
        e.importoTesto = "200"

        val righe = e.costruisci().lines
        assertEquals(listOf(-20_000L, 20_000L), righe.map { it.amount })
        assertEquals(listOf("A_BANCA", "A_CONTANTI"), righe.map { it.accountId })
    }

    @Test
    fun `modificato dice se c'e' qualcosa da perdere`() {
        val e = nuovoEditor()
        assertTrue(!e.modificato)
        e.nota = "x"
        assertTrue(e.modificato)
    }

    // ----------------------------------------------------------------- griglia

    private fun datiGriglia() = DatiGriglia(
        gruppiConti = conti.activeAccountGroups(),
        categorieSpesa = categorie.tree(CategoryKind.EXPENSE, includeArchived = false),
        categorieEntrata = categorie.tree(CategoryKind.INCOME, includeArchived = false),
        tag = emptyList(), persone = claims.people(includeArchived = false),
        valute = conti.currencies(), valutaBase = "EUR",
    )

    private fun operazioni() = OperazioniGriglia(transazioni, claims, categorie, db, null)

    private fun rigaNuova(importo: String = "12,50", persona: String? = null) = RigaGriglia(
        chiave = "nuova", id = null, data = oggi, dataTesto = "26/08/2026", tipo = TxnKind.EXPENSE,
        contoId = "A_BANCA", contoArrivoId = null, categoriaId = alimentari, valuta = "EUR",
        importoTesto = importo, nota = "Spesa", tagIds = emptySet(), voci = 0,
        rimborsoPersonaId = persona, rimborsoTesto = if (persona != null) "x (atteso)" else "",
    )

    @Test
    fun `una riga incompleta non e' pronta, una completa si`() {
        val dati = datiGriglia()
        assertTrue(rigaNuova().pronta(2))
        assertTrue(!rigaNuova(importo = "").pronta(2))
        assertTrue(!rigaNuova().copy(contoId = null).pronta(2))
        assertTrue(!rigaNuova().copy(categoriaId = null).pronta(2))
        assertTrue(!rigaNuova().copy(dataTesto = "31/02/2026").pronta(2), "una data che non esiste")
        assertEquals("EUR", dati.valutaBase)
    }

    @Test
    fun `salvare una riga nuova crea il movimento e si annulla`() {
        val dati = datiGriglia()
        val ops = operazioni()

        val (comando, problemi) = ops.salva(rigaNuova("12,50"), dati)
        assertTrue(problemi.isEmpty())
        val creato = assertNotNull(comando) as ComandoGriglia.Creato
        assertEquals(-1_250L, transazioni.load(creato.txnId)!!.lines.single().amount)

        ops.annulla(creato)
        assertNull(transazioni.load(creato.txnId), "annullare toglie quello che si era appena scritto")
    }

    @Test
    fun `la griglia scrive anche il rimborso di una persona`() {
        val dati = datiGriglia()
        val anna = persona("Anna")
        val (comando, problemi) = operazioni().salva(rigaNuova("40", persona = anna), dati)
        assertTrue(problemi.isEmpty())
        assertNotNull(comando)
        val credito = claims.claims().single()
        assertEquals(anna, credito.personId)
        assertEquals(4_000L, credito.expected)
    }

    @Test
    fun `eliminare in blocco si annulla`() {
        val dati = datiGriglia()
        val ops = operazioni()
        val a = (ops.salva(rigaNuova("5"), dati).first as ComandoGriglia.Creato).txnId
        val b = (ops.salva(rigaNuova("7"), dati).first as ComandoGriglia.Creato).txnId

        val comando = assertNotNull(ops.elimina(setOf(a, b)))
        assertNull(transazioni.load(a))
        assertNull(transazioni.load(b))

        ops.annulla(comando)
        // Tornano due movimenti, con id nuovi: stessa regola della vecchia griglia.
        assertEquals(2, db.txnQueries.allLines(ledgerId).executeAsList().size)
    }

    @Test
    fun `l'incolla da Excel riconosce conti e categorie e lascia fuori il resto`() {
        val dati = datiGriglia()
        val testo = "Data\tTipo\tConto\tCategoria\tImporto\tNota\r\n" +
            "03/08/2026\tU\tconto principale\tSpesa supermercato\t34,20\tConad\r\n" +
            "04/08/2026\tU\tConto che non esiste\tSpesa supermercato\t10\tBoh\r\n" +
            "05/08/2026\tG\tConto Principale\t\t100\tPrelievo\r\n"

        val righe = analizzaIncollato(testo, dati.conti, dati.categorieSpesa + dati.categorieEntrata, "EUR", oggi)
        assertEquals(3, righe.size, "l'intestazione non conta")
        assertEquals(listOf(true, false, false), righe.map { it.prontaPerIncolla(2) })

        val comando = assertNotNull(operazioni().incolla(righe, dati))
        assertEquals(1, comando.ids.size, "si scrive solo la riga pronta")
    }
}
