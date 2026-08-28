package it.mybudget.core

import it.mybudget.core.account.AccountDraft
import it.mybudget.core.account.AccountResult
import it.mybudget.core.account.AccountService
import it.mybudget.core.account.OpeningBalance
import it.mybudget.core.claim.ClaimResult
import it.mybudget.core.claim.ClaimService
import it.mybudget.core.claim.PersonDraft
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.Tag
import it.mybudget.core.db.openDatabase
import it.mybudget.core.model.TxnKind
import it.mybudget.core.search.SearchFilters
import it.mybudget.core.search.SearchService
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.SaveResult
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.core.txn.TransactionService
import kotlinx.datetime.LocalDate
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Cercare fra i movimenti.
 *
 * E' la parte che sta nel core apposta: "questo movimento risponde a quello che
 * ho chiesto?" e' una domanda sui dati, mentre un elenco che si e' riempito
 * male sullo schermo non lo nota nessuno.
 */
class SearchTest {

    private lateinit var db: MyBudgetDb
    private lateinit var ledgerId: String
    private lateinit var ricerca: SearchService
    private lateinit var movimenti: TransactionService
    private lateinit var conti: AccountService
    private lateinit var crediti: ClaimService

    private val now = 1_756_000_000_000L
    private val oggi = LocalDate(2026, 8, 26)

    private lateinit var banca: String
    private lateinit var contanti: String

    @BeforeTest
    fun setUp() {
        db = openDatabase(DriverFactory())
        ledgerId = LedgerService(db).currentLedger(now).id
        ricerca = SearchService(db, ledgerId)
        movimenti = TransactionService(db, ledgerId) { now }
        conti = AccountService(db, ledgerId, { now }, { oggi })
        crediti = ClaimService(db, ledgerId) { now }

        banca = conto("Conto Intesa")
        contanti = conto("Contanti")
    }

    // ------------------------------------------------------------- il testo

    @Test
    fun `senza niente chiesto non si risponde con tutto lo storico`() {
        spesa(2_000, "Benzina", "trasporti")

        // Un elenco che parte pieno non e' un risultato, e fa scorrere cinque
        // anni di storico per sbaglio.
        assertEquals(0, cerca(SearchFilters()).quanti)
    }

    @Test
    fun `il testo si cerca nella nota`() {
        spesa(2_000, "Benzina Q8", "trasporti")
        spesa(3_000, "Spesa Conad", "alimentari")

        val esito = cerca(SearchFilters(text = "benzina"))

        assertEquals(1, esito.quanti)
        assertEquals("Benzina Q8", esito.rows.single().note)
    }

    @Test
    fun `il testo si cerca anche nella categoria e nel conto`() {
        // Cercando "farmacia" si vogliono anche le spese che stanno in quella
        // categoria e che come nota hanno il nome del negozio.
        spesa(1_500, "Dr. Max", "salute")

        assertEquals(1, cerca(SearchFilters(text = "salute")).quanti)
        assertEquals(1, cerca(SearchFilters(text = "intesa")).quanti)
    }

    @Test
    fun `il testo non guarda accenti ne' maiuscole`() {
        spesa(1_000, "Attività sportiva", "attivita-sportiva")

        assertEquals(1, cerca(SearchFilters(text = "ATTIVITA")).quanti)
    }

    @Test
    fun `il testo si cerca anche fra i tag`() {
        val viaggio = tag("viaggio", "Viaggio USA")
        spesa(9_000, "Hotel", "casa", tagIds = setOf(viaggio))
        spesa(1_000, "Pane", "alimentari")

        val esito = cerca(SearchFilters(text = "usa"))

        assertEquals(1, esito.quanti)
        assertEquals("Hotel", esito.rows.single().note)
    }

    // ------------------------------------------------------------- i filtri

    @Test
    fun `l'intervallo di importo guarda la cifra, non il segno`() {
        spesa(2_000, "Piccola", "alimentari")
        spesa(7_500, "Media", "alimentari")
        spesa(20_000, "Grande", "alimentari")

        val esito = cerca(SearchFilters(minAmount = 5_000, maxAmount = 10_000))

        assertEquals(1, esito.quanti)
        assertEquals("Media", esito.rows.single().note)
    }

    @Test
    fun `il solo minimo o il solo massimo bastano`() {
        spesa(2_000, "Piccola", "alimentari")
        spesa(20_000, "Grande", "alimentari")

        assertEquals(1, cerca(SearchFilters(minAmount = 10_000)).quanti)
        assertEquals(1, cerca(SearchFilters(maxAmount = 10_000)).quanti)
    }

    @Test
    fun `due tag scelti vogliono dire uno qualsiasi dei due`() {
        // Chi ne spunta due sta allargando la ricerca, non stringendola:
        // pretenderli entrambi renderebbe la seconda spunta un modo di
        // svuotare l'elenco.
        val viaggio = tag("viaggio", "Viaggio")
        val famiglia = tag("famiglia", "Famiglia")
        spesa(1_000, "Hotel", "casa", tagIds = setOf(viaggio))
        spesa(2_000, "Regalo", "casa", tagIds = setOf(famiglia))
        spesa(3_000, "Pane", "alimentari")

        assertEquals(2, cerca(SearchFilters(tagIds = setOf(viaggio, famiglia))).quanti)
    }

    @Test
    fun `il filtro per persona segue il credito, non il movimento`() {
        // Di una cena divisa e' marcata solo la parte degli altri, ed e' quella
        // che risponde a "cosa ho anticipato per Sabrina".
        val sabrina = (crediti.createPerson(PersonDraft(name = "Sabrina")) as ClaimResult.Saved).id
        val id = spesa(6_000, "Cena", "bar-e-ristoranti")
        spesa(4_000, "Pane", "alimentari")

        val riga = db.txnQueries.selectLinesOfTxn(id).executeAsList().single().id
        crediti.setClaimOnLine(riga, sabrina, 3_000, oggi)

        val esito = cerca(SearchFilters(personIds = setOf(sabrina)))

        assertEquals(1, esito.quanti)
        assertEquals("Cena", esito.rows.single().note)
    }

    @Test
    fun `il filtro per conto tiene solo quel conto`() {
        spesa(1_000, "In banca", "alimentari", conto = banca)
        spesa(2_000, "In contanti", "alimentari", conto = contanti)

        val esito = cerca(SearchFilters(accountIds = setOf(contanti)))

        assertEquals(1, esito.quanti)
        assertEquals("In contanti", esito.rows.single().note)
    }

    @Test
    fun `i filtri diversi valgono insieme`() {
        val viaggio = tag("viaggio", "Viaggio")
        spesa(9_000, "Hotel Roma", "casa", tagIds = setOf(viaggio))
        spesa(1_000, "Hotel Bari", "casa", tagIds = setOf(viaggio))

        val esito = cerca(SearchFilters(text = "hotel", minAmount = 5_000))

        assertEquals(1, esito.quanti)
        assertEquals("Hotel Roma", esito.rows.single().note)
    }

    @Test
    fun `i giroconti si trovano, e per quanto hanno spostato`() {
        // Le due righe si annullano: se l'importo fosse la loro somma,
        // nessun giroconto rientrerebbe mai in un intervallo.
        movimenti.save(
            TransactionDraft(
                kind = TxnKind.TRANSFER, date = oggi, note = "Prelievo",
                lines = listOf(
                    LineDraft(banca, null, amount = -10_000),
                    LineDraft(contanti, null, amount = 10_000),
                ),
            )
        )

        assertEquals(1, cerca(SearchFilters(text = "prelievo")).quanti)
        assertEquals(
            1, cerca(SearchFilters(minAmount = 9_000, maxAmount = 11_000)).quanti,
            "un giroconto vale quanto ha spostato",
        )
    }

    @Test
    fun `il tipo restringe a spese, entrate o giroconti`() {
        spesa(1_000, "Pane", "alimentari")
        movimenti.save(
            TransactionDraft(
                kind = TxnKind.INCOME, date = oggi, note = "Stipendio",
                lines = listOf(LineDraft(banca, slug("in-redditi"), amount = 200_000)),
            )
        )

        val esito = cerca(SearchFilters(text = "", kinds = setOf(TxnKind.INCOME)))

        assertEquals(1, esito.quanti)
        assertEquals("Stipendio", esito.rows.single().note)
    }

    // ------------------------------------------------------------- i totali

    @Test
    fun `i totali dicono quanto pesa quello che si e' trovato`() {
        // "Quanto ho speso in farmacia in cinque anni" e' la domanda vera
        // dietro meta' delle ricerche.
        spesa(2_000, "Dr. Max", "salute")
        spesa(3_500, "Farmacia Comunale", "salute")

        val esito = cerca(SearchFilters(text = "salute"))

        assertEquals(2, esito.quanti)
        assertEquals(5_500, esito.uscite)
        assertEquals(0, esito.entrate)
    }

    @Test
    fun `oltre il limite si dice che sono stati troncati`() {
        repeat(12) { spesa(1_000, "Caffè $it", "bar-e-ristoranti") }

        val esito = cerca(SearchFilters(text = "caffè"), limite = 5)

        assertEquals(12, esito.quanti, "trovati tutti")
        assertEquals(5, esito.rows.size, "disegnati solo i primi")
        assertTrue(esito.troncato)
    }

    @Test
    fun `un movimento diviso si conta una volta sola`() {
        // Due voci in due categorie sono una cosa sola che e' successa una
        // volta: contarla due volte falserebbe sia l'elenco sia il totale.
        movimenti.save(
            TransactionDraft(
                kind = TxnKind.EXPENSE, date = oggi, note = "Spesa mista",
                lines = listOf(
                    LineDraft(banca, slug("alimentari"), amount = -3_000),
                    LineDraft(banca, slug("casa"), amount = -2_000),
                ),
            )
        )

        val esito = cerca(SearchFilters(text = "mista"))

        assertEquals(1, esito.quanti)
        assertEquals(5_000, esito.uscite)
    }

    // ------------------------------------------------------------- aiutanti

    private fun cerca(filtri: SearchFilters, limite: Int = 300) =
        ricerca.search(filtri, oggi, limite)

    private fun slug(s: String) = Ids.scoped(ledgerId, s)

    private fun conto(nome: String): String {
        val esito = conti.create(
            AccountDraft(name = nome, typeId = slug("bank")),
            OpeningBalance.Declared(0, LocalDate(2020, 1, 1)),
        )
        assertTrue(esito is AccountResult.Saved, "$esito")
        return esito.id
    }

    private fun spesa(
        centesimi: Long,
        nota: String,
        categoria: String,
        conto: String = banca,
        tagIds: Set<String> = emptySet(),
    ): String {
        val esito = movimenti.save(
            TransactionDraft(
                kind = TxnKind.EXPENSE, date = oggi, note = nota,
                lines = listOf(LineDraft(conto, slug(categoria), amount = -centesimi)),
                tagIds = tagIds,
            )
        )
        assertTrue(esito is SaveResult.Saved, "$esito")
        return esito.id
    }

    private fun tag(slug: String, nome: String): String {
        val id = Ids.scoped(ledgerId, slug)
        db.categoryQueries.insertTag(
            Tag(
                id = id, ledger_id = ledgerId, name = nome, color = null,
                archived = 0, updated_at = now, deleted_at = null, modified_by = null,
            )
        )
        return id
    }
}
