package it.mybudget.core

import it.mybudget.core.claim.ClaimResult
import it.mybudget.core.claim.ClaimService
import it.mybudget.core.claim.PersonDraft
import it.mybudget.core.db.Account
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.openDatabase
import it.mybudget.core.home.DateRange
import it.mybudget.core.home.HomeRepository
import it.mybudget.core.model.ClaimStatus
import it.mybudget.core.model.TxnKind
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.SaveResult
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.core.txn.TransactionService
import kotlinx.datetime.LocalDate
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ClaimServiceTest {

    private lateinit var db: MyBudgetDb
    private lateinit var ledgerId: String
    private lateinit var crediti: ClaimService
    private lateinit var movimenti: TransactionService
    private lateinit var home: HomeRepository
    private val now = 1_756_000_000_000L
    private val oggi = LocalDate(2026, 8, 26)

    private lateinit var sabrina: String

    @BeforeTest
    fun setUp() {
        db = openDatabase(DriverFactory())
        ledgerId = LedgerService(db).currentLedger(now).id
        crediti = ClaimService(db, ledgerId) { now }
        movimenti = TransactionService(db, ledgerId) { now }
        home = HomeRepository(db, ledgerId)
        conto("A_BANCA", "Conto")
        sabrina = (crediti.createPerson(PersonDraft(name = "Sabrina")) as ClaimResult.Saved).id
    }

    private fun slug(s: String) = Ids.scoped(ledgerId, s)

    /** Una spesa a una riga sola: restituisce l'id della riga. */
    private fun spesa(centesimi: Long, nota: String = "Cena", quando: LocalDate = oggi): String {
        val esito = movimenti.save(
            TransactionDraft(
                kind = TxnKind.EXPENSE, date = quando, note = nota,
                lines = listOf(LineDraft("A_BANCA", slug("bar-e-ristoranti"), amount = -centesimi)),
            )
        )
        assertTrue(esito is SaveResult.Saved, "$esito")
        return rigaDi(esito.id)
    }

    private fun rigaDi(txnId: String, indice: Int = 0) =
        db.txnQueries.selectLinesOfTxn(txnId).executeAsList()[indice].id

    private fun righeDi(txnId: String) = db.txnQueries.selectLinesOfTxn(txnId).executeAsList()

    /** Da una riga alla transazione che la contiene. */
    private fun txnDi(lineId: String) =
        crediti.claims().first { it.lineId == lineId }.txnId

    /** Quanto c'e' su un conto: la somma delle sue righe, come la legge l'app. */
    private fun saldoDi(accountId: String) =
        db.accountQueries.sumLinesOfAccount(accountId).executeAsOne().total

    // ------------------------------------------------------------ le persone

    @Test
    fun `si crea una persona e si ritrova senza crediti`() {
        val elenco = crediti.people()

        assertEquals(1, elenco.size)
        assertEquals("Sabrina", elenco.single().name)
        assertEquals(0, elenco.single().outstanding)
        assertEquals(0, elenco.single().openClaims)
    }

    @Test
    fun `due persone con lo stesso nome non servono a niente`() {
        val doppione = crediti.createPerson(PersonDraft(name = "  sabrina "))

        assertTrue(doppione is ClaimResult.Invalid)
        assertTrue(doppione.problems.single().contains("già"), doppione.problems.single())
    }

    @Test
    fun `una persona senza nome viene rifiutata`() {
        val esito = crediti.createPerson(PersonDraft(name = "   "))

        assertTrue(esito is ClaimResult.Invalid)
        assertTrue(esito.problems.any { it.contains("nome") })
    }

    // ------------------------------------------------- marcare da rimborsare

    @Test
    fun `si marca una riga come da farsi rimborsare`() {
        val riga = spesa(6_000, "Cena di gruppo")

        val esito = crediti.setClaimOnLine(riga, sabrina, expected = 2_000, date = oggi)
        assertTrue(esito is ClaimResult.Saved, "$esito")

        val credito = crediti.claimOfLine(riga)
        assertNotNull(credito)
        assertEquals(2_000, credito.expected, "di sessanta pagati, venti ne tornano")
        assertEquals(0, credito.settled)
        assertEquals(2_000, credito.remaining)
        assertEquals(ClaimStatus.OPEN, credito.status)
        assertEquals("Cena di gruppo", credito.note, "la nota del movimento fa riconoscere di cosa si tratta")
        assertEquals(2_000, crediti.totalOutstanding())
    }

    @Test
    fun `il credito e' della riga e non della transazione`() {
        // Una spesa mista: la parte di Sabrina si fa rimborsare, il resto no.
        val id = (movimenti.save(
            TransactionDraft(
                kind = TxnKind.EXPENSE, date = oggi, note = "Spesa mista",
                lines = listOf(
                    LineDraft("A_BANCA", slug("alimentari"), amount = -3_000),
                    LineDraft("A_BANCA", slug("bar-e-ristoranti"), amount = -2_000),
                ),
            )
        ) as SaveResult.Saved).id

        crediti.setClaimOnLine(rigaDi(id, 1), sabrina, expected = 2_000, date = oggi)

        assertNull(crediti.claimOfLine(rigaDi(id, 0)), "la parte tua resta una spesa normale")
        assertEquals(2_000, crediti.claimOfLine(rigaDi(id, 1))!!.expected)
        assertEquals(2_000, crediti.totalOutstanding())
    }

    @Test
    fun `un importo atteso a zero o negativo viene rifiutato`() {
        val riga = spesa(6_000)

        assertTrue(crediti.setClaimOnLine(riga, sabrina, 0, oggi) is ClaimResult.Invalid)
        assertTrue(crediti.setClaimOnLine(riga, sabrina, -500, oggi) is ClaimResult.Invalid)
        assertNull(crediti.claimOfLine(riga))
    }

    @Test
    fun `rimarcare la stessa riga aggiorna invece di creare un secondo credito`() {
        val riga = spesa(6_000)
        crediti.setClaimOnLine(riga, sabrina, 2_000, oggi)

        crediti.setClaimOnLine(riga, sabrina, 2_500, oggi)

        assertEquals(1, crediti.claims().size)
        assertEquals(2_500, crediti.claimOfLine(riga)!!.expected)
    }

    @Test
    fun `togliere la marcatura riporta la spesa a essere una spesa`() {
        val riga = spesa(6_000)
        crediti.setClaimOnLine(riga, sabrina, 2_000, oggi)

        crediti.removeClaimFromLine(riga)

        assertNull(crediti.claimOfLine(riga))
        assertEquals(0, crediti.totalOutstanding())
    }

    // ------------------------------------------------------------ saldature

    @Test
    fun `un rimborso parziale lascia il credito aperto per il resto`() {
        val riga = spesa(6_000)
        val credito = (crediti.setClaimOnLine(riga, sabrina, 2_000, oggi) as ClaimResult.Saved).id

        crediti.settle(credito, amount = 800, date = oggi)

        val dopo = crediti.claimOfLine(riga)!!
        assertEquals(ClaimStatus.PARTIAL, dopo.status)
        assertEquals(800, dopo.settled)
        assertEquals(1_200, dopo.remaining)
        assertEquals(1_200, crediti.totalOutstanding(), "il totale segue quello che manca")
    }

    @Test
    fun `saldando tutto il credito si chiude`() {
        val riga = spesa(6_000)
        val credito = (crediti.setClaimOnLine(riga, sabrina, 2_000, oggi) as ClaimResult.Saved).id

        crediti.settle(credito, 800, oggi)
        crediti.settle(credito, 1_200, oggi)

        val dopo = crediti.claimOfLine(riga)!!
        assertEquals(ClaimStatus.SETTLED, dopo.status)
        assertFalse(dopo.isOpen)
        assertEquals(0, crediti.totalOutstanding())
        assertEquals(0, crediti.people().single().outstanding)
    }

    @Test
    fun `rientrare piu' del previsto va bene`() {
        // Ne aspetti 11,99 e te ne danno 12: nessuno si mette a contare i
        // centesimi, e rifiutarlo costringerebbe a truccare il numero.
        val riga = spesa(6_000)
        val credito = (crediti.setClaimOnLine(riga, sabrina, 1_199, oggi) as ClaimResult.Saved).id

        val esito = crediti.settle(credito, 1_200, oggi)

        assertTrue(esito is ClaimResult.Saved, "$esito")
        val dopo = crediti.claimOfLine(riga)!!
        assertEquals(ClaimStatus.SETTLED, dopo.status)
        assertEquals(1_200, dopo.settled, "si registra quello che e' arrivato davvero")
        assertEquals(1, dopo.overpaid, "un centesimo in piu'")
        assertEquals(0, dopo.remaining, "e non resta niente da farsi rimborsare")
        assertEquals(0, crediti.totalOutstanding())
    }

    // --------------------------------------------- piu' crediti in una volta

    @Test
    fun `si saldano piu' crediti con un rimborso solo`() {
        val a = (crediti.setClaimOnLine(
            spesa(6_000, "Cena", LocalDate(2026, 3, 1)), sabrina, 2_000, LocalDate(2026, 3, 1)
        ) as ClaimResult.Saved).id
        val b = (crediti.setClaimOnLine(
            spesa(9_000, "Biglietti", LocalDate(2026, 4, 1)), sabrina, 3_000, LocalDate(2026, 4, 1)
        ) as ClaimResult.Saved).id

        val esito = crediti.settleMany(listOf(a, b), 5_000, oggi, accountId = "A_BANCA")

        assertTrue(esito is ClaimResult.Saved, "$esito")
        assertEquals(0, crediti.totalOutstanding())
        assertTrue(crediti.claims().all { it.status == ClaimStatus.SETTLED })
    }

    @Test
    fun `un rimborso che non copre tutto chiude prima il debito piu' vecchio`() {
        val vecchio = (crediti.setClaimOnLine(
            spesa(6_000, "Cena", LocalDate(2026, 1, 10)), sabrina, 2_000, LocalDate(2026, 1, 10)
        ) as ClaimResult.Saved).id
        val recente = (crediti.setClaimOnLine(
            spesa(9_000, "Biglietti", LocalDate(2026, 6, 20)), sabrina, 3_000, LocalDate(2026, 6, 20)
        ) as ClaimResult.Saved).id

        crediti.settleMany(listOf(recente, vecchio), 2_500, oggi, accountId = "A_BANCA")

        val perCredito = crediti.claims().associateBy { it.id }
        assertEquals(
            ClaimStatus.SETTLED, perCredito[vecchio]!!.status,
            "aspetta da piu' tempo, si chiude per primo",
        )
        assertEquals(ClaimStatus.PARTIAL, perCredito[recente]!!.status)
        assertEquals(500, perCredito[recente]!!.settled)
        assertEquals(2_500, crediti.totalOutstanding())
    }

    @Test
    fun `quello che avanza non passa per l'ultimo credito ma per l'entrata`() {
        val a = (crediti.setClaimOnLine(
            spesa(6_000, "Una", LocalDate(2026, 3, 1)), sabrina, 599, LocalDate(2026, 3, 1)
        ) as ClaimResult.Saved).id
        val b = (crediti.setClaimOnLine(
            spesa(9_000, "Due", LocalDate(2026, 4, 1)), sabrina, 599, LocalDate(2026, 4, 1)
        ) as ClaimResult.Saved).id

        // Due debiti da 5,99 e arrivano 12 euro tondi.
        val esito = crediti.settleMany(listOf(a, b), 1_200, oggi, accountId = "A_BANCA")

        val perCredito = crediti.claims().associateBy { it.id }
        assertEquals(599, perCredito[a]!!.settled)
        assertEquals(599, perCredito[b]!!.settled, "nessuno dei due ha reso piu' del suo")
        assertEquals(0, crediti.totalOutstanding())

        // I due centesimi non sono spariti: stanno nell'entrata, su una riga
        // che dice cosa sono.
        val righe = righeDi((esito as ClaimResult.Saved).id)
        assertEquals(1_200, righe.sumOf { it.amount }, "sul conto sono arrivati 12 euro")
        val extra = righe.single { it.line_note == "In più del dovuto" }
        assertEquals(2, extra.amount)
    }

    @Test
    fun `senza un conto su cui registrarla l'eccedenza resta sull'ultimo credito`() {
        // Contanti passati di mano: non c'e' un'entrata su cui appoggiare i
        // centesimi in piu', e farli sparire sarebbe peggio.
        val a = (crediti.setClaimOnLine(
            spesa(6_000, "Una", LocalDate(2026, 3, 1)), sabrina, 599, LocalDate(2026, 3, 1)
        ) as ClaimResult.Saved).id
        val b = (crediti.setClaimOnLine(
            spesa(9_000, "Due", LocalDate(2026, 4, 1)), sabrina, 599, LocalDate(2026, 4, 1)
        ) as ClaimResult.Saved).id

        crediti.settleMany(listOf(a, b), 1_200, oggi)

        val perCredito = crediti.claims().associateBy { it.id }
        assertEquals(599, perCredito[a]!!.settled)
        assertEquals(601, perCredito[b]!!.settled)
        assertEquals(0, crediti.totalOutstanding())
    }

    @Test
    fun `saldare piu' crediti di persone diverse funziona lo stesso`() {
        val marco = (crediti.createPerson(PersonDraft(name = "Marco")) as ClaimResult.Saved).id
        val suo = (crediti.setClaimOnLine(spesa(6_000, "Cena"), sabrina, 2_000, oggi)
            as ClaimResult.Saved).id
        val altro = (crediti.setClaimOnLine(spesa(9_000, "Biglietti"), marco, 3_000, oggi)
            as ClaimResult.Saved).id

        val esito = crediti.settleMany(listOf(suo, altro), 5_000, oggi, accountId = "A_BANCA")

        assertEquals(0, crediti.totalOutstanding())
        assertTrue(crediti.people().all { it.outstanding == 0L })
        val entrata = db.txnQueries.selectTxnById((esito as ClaimResult.Saved).id).executeAsOne()
        assertEquals("Rimborso", entrata.note, "di due persone insieme non e' di nessuna")
        assertNull(entrata.person_id)
    }

    @Test
    fun `saldare senza scegliere niente viene rifiutato`() {
        assertTrue(crediti.settleMany(emptyList(), 1_000, oggi) is ClaimResult.Invalid)
    }

    @Test
    fun `saldare con un importo a zero viene rifiutato`() {
        val credito = (crediti.setClaimOnLine(spesa(6_000), sabrina, 2_000, oggi)
            as ClaimResult.Saved).id

        assertTrue(crediti.settleMany(listOf(credito), 0, oggi) is ClaimResult.Invalid)
        assertEquals(2_000, crediti.totalOutstanding(), "niente e' cambiato")
    }

    // ------------------------------------- il rimborso e' un'entrata, non un flag

    @Test
    fun `il rimborso di un credito diventa un'entrata sul conto`() {
        val credito = (crediti.setClaimOnLine(spesa(6_000, "Cena"), sabrina, 2_000, oggi)
            as ClaimResult.Saved).id
        val prima = saldoDi("A_BANCA")

        val esito = crediti.settleMany(listOf(credito), 2_000, oggi, accountId = "A_BANCA")

        assertTrue(esito is ClaimResult.Saved, "$esito")
        val entrata = db.txnQueries.selectTxnById(esito.id).executeAsOne()
        assertEquals(TxnKind.INCOME.code, entrata.kind, "sono soldi che entrano")
        assertEquals("Rimborso da Sabrina", entrata.note)
        assertEquals(sabrina, entrata.person_id)
        assertEquals(prima + 2_000, saldoDi("A_BANCA"), "il conto e' cresciuto di quanto e' rientrato")
    }

    @Test
    fun `l'entrata del rimborso elenca le spese che sta rimborsando`() {
        val cena = (crediti.setClaimOnLine(
            spesa(6_000, "Cena", LocalDate(2026, 3, 1)), sabrina, 2_000, LocalDate(2026, 3, 1)
        ) as ClaimResult.Saved).id
        val biglietti = (crediti.setClaimOnLine(
            spesa(9_000, "Biglietti", LocalDate(2026, 4, 12)), sabrina, 3_000, LocalDate(2026, 4, 12)
        ) as ClaimResult.Saved).id

        val esito = crediti.settleMany(listOf(cena, biglietti), 5_000, oggi, accountId = "A_BANCA")

        val righe = righeDi((esito as ClaimResult.Saved).id)
        assertEquals(
            listOf("Cena del 1 marzo 2026", "Biglietti del 12 aprile 2026"),
            righe.map { it.line_note },
            "aprendola si legge per cosa erano quei soldi",
        )
        assertEquals(listOf(2_000L, 3_000L), righe.map { it.amount })
    }

    @Test
    fun `dall'entrata si risale alle spese che ha rimborsato`() {
        val cena = (crediti.setClaimOnLine(
            spesa(6_000, "Cena", LocalDate(2026, 3, 1)), sabrina, 2_000, LocalDate(2026, 3, 1)
        ) as ClaimResult.Saved).id
        val biglietti = (crediti.setClaimOnLine(
            spesa(9_000, "Biglietti", LocalDate(2026, 4, 12)), sabrina, 3_000, LocalDate(2026, 4, 12)
        ) as ClaimResult.Saved).id

        // 50 di dovuto, ne arrivano 51: l'euro in piu' non rimborsa niente.
        val entrata = (crediti.settleMany(
            listOf(cena, biglietti), 5_100, oggi, accountId = "A_BANCA"
        ) as ClaimResult.Saved).id

        val rimborsate = crediti.reimbursedBy(entrata)
        assertEquals(listOf(cena, biglietti), rimborsate.map { it.claim.id }, "dalla piu' vecchia")
        assertEquals(listOf("Cena", "Biglietti"), rimborsate.map { it.claim.note })
        assertEquals(listOf(2_000L, 3_000L), rimborsate.map { it.amount })
        assertEquals(
            100, righeDi(entrata).sumOf { it.amount } - rimborsate.sumOf { it.amount },
            "quello che avanza non e' il rimborso di niente",
        )
    }

    @Test
    fun `un'entrata che non salda niente non ha spese rimborsate`() {
        val esito = movimenti.save(
            TransactionDraft(
                kind = TxnKind.INCOME, date = oggi, note = "Stipendio",
                lines = listOf(LineDraft("A_BANCA", slug("in-redditi"), amount = 150_000)),
            )
        )

        assertTrue(crediti.reimbursedBy((esito as SaveResult.Saved).id).isEmpty())
    }

    @Test
    fun `l'entrata di un rimborso si ricarica con tutte le sue voci`() {
        // L'editor legge da qui: se `load` non restituisse tutte le righe,
        // nessuna interfaccia potrebbe mostrarle, e chi salva le perderebbe.
        val cena = (crediti.setClaimOnLine(
            spesa(6_000, "Cena", LocalDate(2026, 3, 1)), sabrina, 2_000, LocalDate(2026, 3, 1)
        ) as ClaimResult.Saved).id
        val biglietti = (crediti.setClaimOnLine(
            spesa(9_000, "Biglietti", LocalDate(2026, 4, 12)), sabrina, 3_000, LocalDate(2026, 4, 12)
        ) as ClaimResult.Saved).id
        val entrata = (crediti.settleMany(
            listOf(cena, biglietti), 5_100, oggi, accountId = "A_BANCA"
        ) as ClaimResult.Saved).id

        val modulo = movimenti.load(entrata)!!

        assertEquals(3, modulo.lines.size, "due spese piu' l'euro in piu'")
        assertEquals(listOf(2_000L, 3_000L, 100L), modulo.lines.map { it.amount })
        assertEquals(
            listOf("Cena del 1 marzo 2026", "Biglietti del 12 aprile 2026", "In più del dovuto"),
            modulo.lines.map { it.note },
        )
    }

    @Test
    fun `risalvare l'entrata di un rimborso senza toccarla non perde niente`() {
        val cena = (crediti.setClaimOnLine(
            spesa(6_000, "Cena", LocalDate(2026, 3, 1)), sabrina, 2_000, LocalDate(2026, 3, 1)
        ) as ClaimResult.Saved).id
        val biglietti = (crediti.setClaimOnLine(
            spesa(9_000, "Biglietti", LocalDate(2026, 4, 12)), sabrina, 3_000, LocalDate(2026, 4, 12)
        ) as ClaimResult.Saved).id
        val entrata = (crediti.settleMany(
            listOf(cena, biglietti), 5_100, oggi, accountId = "A_BANCA"
        ) as ClaimResult.Saved).id
        val saldoPrima = saldoDi("A_BANCA")

        movimenti.save(movimenti.load(entrata)!!)

        assertEquals(3, righeDi(entrata).size, "le voci sono ancora tutte e tre")
        assertEquals(5_100, righeDi(entrata).sumOf { it.amount })
        assertEquals(saldoPrima, saldoDi("A_BANCA"), "e sul conto non e' cambiato niente")
        assertEquals(0, crediti.totalOutstanding(), "i crediti restano chiusi")
        assertEquals(2, crediti.reimbursedBy(entrata).size)
    }

    @Test
    fun `nella categoria Rimborsi un rimborso multiplo si vede una volta sola`() {
        // Il caso raccontato: entrano 160 per tre spese. Nella categoria non si
        // devono vedere 100 + 50 + 10, ma un movimento da 160.
        val cento = (crediti.setClaimOnLine(
            spesa(20_000, "Volo", LocalDate(2026, 8, 1)), sabrina, 10_000, LocalDate(2026, 8, 1)
        ) as ClaimResult.Saved).id
        val cinquanta = (crediti.setClaimOnLine(
            spesa(9_000, "Hotel", LocalDate(2026, 8, 2)), sabrina, 5_000, LocalDate(2026, 8, 2)
        ) as ClaimResult.Saved).id

        val entrata = (crediti.settleMany(
            listOf(cento, cinquanta), 16_000, oggi, accountId = "A_BANCA"
        ) as ClaimResult.Saved).id

        val nellaCategoria = home.transactions(
            DateRange(LocalDate(2026, 8, 1), oggi),
            categoryId = slug("in-rimborsi"),
        )

        assertEquals(1, nellaCategoria.size, "una transazione, non tre voci sciolte")
        val riga = nellaCategoria.single()
        assertEquals(entrata, riga.txnId)
        assertEquals(16_000, riga.amountBase, "l'importo e' quello che e' entrato")
        assertEquals(3, riga.voci, "e dentro ci sono le tre voci")

        // E anche il riepilogo in cima dice un movimento, non tre: contarne
        // tre farebbe pure una media da 53,33 che non e' successa mai.
        val fetta = home.summary(DateRange(LocalDate(2026, 8, 1), oggi))
            .incomeByCategory.single { it.categoryId == slug("in-rimborsi") }
        assertEquals(1, fetta.movements)
        assertEquals(16_000, fetta.amount)
        assertEquals(16_000, fetta.averagePerMovement)
    }

    @Test
    fun `dal credito saldato si risale all'entrata che l'ha chiuso`() {
        val credito = (crediti.setClaimOnLine(spesa(6_000, "Cena"), sabrina, 2_000, oggi)
            as ClaimResult.Saved).id

        val esito = crediti.settleMany(listOf(credito), 2_000, oggi, accountId = "A_BANCA")

        val dopo = crediti.claims().single { it.id == credito }
        assertEquals((esito as ClaimResult.Saved).id, dopo.settledByTxnId)
    }

    @Test
    fun `i crediti chiusi dallo stesso rimborso stanno insieme`() {
        val cena = (crediti.setClaimOnLine(
            spesa(6_000, "Cena", LocalDate(2026, 3, 1)), sabrina, 2_000, LocalDate(2026, 3, 1)
        ) as ClaimResult.Saved).id
        val biglietti = (crediti.setClaimOnLine(
            spesa(9_000, "Biglietti", LocalDate(2026, 4, 12)), sabrina, 3_000, LocalDate(2026, 4, 12)
        ) as ClaimResult.Saved).id
        val taxi = (crediti.setClaimOnLine(
            spesa(3_000, "Taxi", LocalDate(2026, 5, 2)), sabrina, 1_000, LocalDate(2026, 5, 2)
        ) as ClaimResult.Saved).id

        val insieme = crediti.settleMany(
            listOf(cena, biglietti), 5_000, LocalDate(2026, 6, 1), accountId = "A_BANCA",
        )
        crediti.settleMany(listOf(taxi), 1_000, LocalDate(2026, 7, 1), accountId = "A_BANCA")

        val gruppi = crediti.overview().single { it.person.id == sabrina }.groups
        assertEquals(2, gruppi.size, "due rimborsi, due gruppi")
        assertEquals(LocalDate(2026, 7, 1), gruppi.first().date, "il piu' recente per primo")
        assertEquals(listOf(taxi), gruppi.first().claims.map { it.id })

        val gruppone = gruppi.last()
        assertEquals((insieme as ClaimResult.Saved).id, gruppone.txnId)
        assertEquals(setOf(cena, biglietti), gruppone.claims.map { it.id }.toSet())
        assertEquals(5_000, gruppone.total)
    }

    @Test
    fun `i chiusi senza entrata stanno in fondo anche se hanno una data recente`() {
        // Chiuso senza movimento oggi, rimborsato davvero mesi fa: il primo
        // ha una data piu' recente, ma non e' una cosa che si puo' andare ad
        // aprire, e in cima nasconderebbe il rimborso vero.
        val aMano = (crediti.setClaimOnLine(
            spesa(6_000, "Cena", LocalDate(2026, 3, 1)), sabrina, 2_000, LocalDate(2026, 3, 1)
        ) as ClaimResult.Saved).id
        val conEntrata = (crediti.setClaimOnLine(
            spesa(9_000, "Biglietti", LocalDate(2026, 4, 1)), sabrina, 3_000, LocalDate(2026, 4, 1)
        ) as ClaimResult.Saved).id

        crediti.settleMany(listOf(conEntrata), 3_000, LocalDate(2026, 5, 1), accountId = "A_BANCA")
        crediti.settleMany(listOf(aMano), 2_000, LocalDate(2026, 8, 1))

        val gruppi = crediti.overview().single { it.person.id == sabrina }.groups
        assertEquals(2, gruppi.size)
        assertEquals(listOf(conEntrata), gruppi.first().claims.map { it.id })
        assertNull(gruppi.last().txnId, "in coda quello senza movimento, benche' piu' recente")
    }

    @Test
    fun `i rinunciati stanno in fondo, sotto i rimborsi veri`() {
        val rinunciato = (crediti.setClaimOnLine(
            spesa(6_000, "Cena", LocalDate(2026, 3, 1)), sabrina, 2_000, LocalDate(2026, 3, 1)
        ) as ClaimResult.Saved).id
        val rimborsato = (crediti.setClaimOnLine(
            spesa(9_000, "Biglietti", LocalDate(2026, 4, 1)), sabrina, 3_000, LocalDate(2026, 4, 1)
        ) as ClaimResult.Saved).id

        crediti.waive(rinunciato)
        crediti.settleMany(listOf(rimborsato), 3_000, LocalDate(2026, 5, 1), accountId = "A_BANCA")

        val gruppi = crediti.overview().single { it.person.id == sabrina }.groups
        assertEquals(2, gruppi.size)
        assertEquals(
            listOf(rimborsato), gruppi.first().claims.map { it.id },
            "i rimborsi veri per primi, i rinunciati in coda",
        )
        assertNull(gruppi.last().txnId)
    }

    @Test
    fun `un credito a cui si e' rinunciato non finisce nel gruppo di un'entrata`() {
        val credito = (crediti.setClaimOnLine(spesa(6_000, "Cena"), sabrina, 2_000, oggi)
            as ClaimResult.Saved).id
        crediti.waive(credito)

        val gruppi = crediti.overview().single { it.person.id == sabrina }.groups

        assertEquals(1, gruppi.size)
        assertNull(gruppi.single().txnId, "non c'e' nessuna entrata dietro")
        assertEquals(0, gruppi.single().total)
    }

    @Test
    fun `correggere l'importo dell'entrata riallinea il credito`() {
        // "Erano 40 e non 50": si corregge il movimento, e il credito non puo'
        // continuare a dirsi saldato per 50.
        val credito = (crediti.setClaimOnLine(spesa(6_000, "Cena"), sabrina, 5_000, oggi)
            as ClaimResult.Saved).id
        val entrata = (crediti.settleMany(listOf(credito), 5_000, oggi, accountId = "A_BANCA")
            as ClaimResult.Saved).id

        val modulo = movimenti.load(entrata)!!
        movimenti.save(
            modulo.copy(lines = modulo.lines.map { it.copy(amount = 4_000) })
        )

        val dopo = crediti.claims().single { it.id == credito }
        assertEquals(4_000, dopo.settled, "il credito dice quello che dice il movimento")
        assertEquals(1_000, dopo.remaining)
        assertEquals(ClaimStatus.PARTIAL, dopo.status)
        assertEquals(1_000, crediti.totalOutstanding())
    }

    @Test
    fun `alzando l'importo dell'entrata il credito non si fa rimborsare piu' del suo`() {
        val credito = (crediti.setClaimOnLine(spesa(6_000, "Cena"), sabrina, 2_000, oggi)
            as ClaimResult.Saved).id
        val entrata = (crediti.settleMany(listOf(credito), 2_000, oggi, accountId = "A_BANCA")
            as ClaimResult.Saved).id

        val modulo = movimenti.load(entrata)!!
        movimenti.save(modulo.copy(lines = modulo.lines.map { it.copy(amount = 3_000) }))

        val dopo = crediti.claims().single { it.id == credito }
        assertEquals(2_000, dopo.settled, "il resto e' entrato ma non rimborsa niente")
        assertEquals(
            3_000, righeDi(entrata).sumOf { it.amount },
            "sul conto invece sono arrivati tutti e trenta gli euro",
        )
    }

    @Test
    fun `correggere la spesa da cui nasce il credito non tocca le saldature`() {
        val riga = spesa(6_000, "Cena")
        val credito = (crediti.setClaimOnLine(riga, sabrina, 2_000, oggi) as ClaimResult.Saved).id
        crediti.settleMany(listOf(credito), 2_000, oggi, accountId = "A_BANCA")

        val laSpesa = movimenti.load(txnDi(riga))!!
        movimenti.save(laSpesa.copy(note = "Cena di gruppo"))

        val dopo = crediti.claims().single { it.id == credito }
        assertEquals(2_000, dopo.settled, "e' cambiata la spesa, non il rimborso")
        assertEquals("Cena di gruppo", dopo.note)
        assertEquals(0, crediti.totalOutstanding())
    }

    @Test
    fun `cancellare l'entrata del rimborso riapre i crediti e disfa il gruppo`() {
        val credito = (crediti.setClaimOnLine(spesa(6_000, "Cena"), sabrina, 2_000, oggi)
            as ClaimResult.Saved).id
        val entrata = (crediti.settleMany(listOf(credito), 2_000, oggi, accountId = "A_BANCA")
            as ClaimResult.Saved).id
        val saldoConIlRimborso = saldoDi("A_BANCA")

        movimenti.delete(entrata)

        assertEquals(2_000, crediti.totalOutstanding(), "quei soldi non sono piu' rientrati")
        assertEquals(
            saldoConIlRimborso - 2_000, saldoDi("A_BANCA"),
            "e nemmeno sul conto",
        )
        assertTrue(crediti.overview().single { it.person.id == sabrina }.groups.isEmpty())
    }

    @Test
    fun `rinunciare a un credito lo toglie dall'attesa ma non dallo storico`() {
        val riga = spesa(6_000)
        val credito = (crediti.setClaimOnLine(riga, sabrina, 2_000, oggi) as ClaimResult.Saved).id

        crediti.waive(credito)

        val dopo = crediti.claimOfLine(riga)!!
        assertEquals(ClaimStatus.WAIVED, dopo.status)
        assertFalse(dopo.isOpen)
        assertEquals(0, crediti.totalOutstanding())
        assertEquals(1, crediti.claims().size, "resta nello storico, smette solo di essere atteso")

        crediti.reopen(credito)
        assertEquals(ClaimStatus.OPEN, crediti.claimOfLine(riga)!!.status)
    }

    @Test
    fun `una saldatura non riapre da sola un credito a cui si e' rinunciato`() {
        val riga = spesa(6_000)
        val credito = (crediti.setClaimOnLine(riga, sabrina, 2_000, oggi) as ClaimResult.Saved).id
        crediti.waive(credito)

        crediti.settle(credito, 500, oggi)

        assertEquals(
            ClaimStatus.WAIVED, crediti.claimOfLine(riga)!!.status,
            "rinunciare e' una decisione, non la si annulla per caso",
        )
    }

    // --------------------------------------- l'elenco per la schermata Crediti

    @Test
    fun `l'elenco mette davanti chi deve di piu'`() {
        val marco = (crediti.createPerson(PersonDraft(name = "Marco")) as ClaimResult.Saved).id
        crediti.setClaimOnLine(spesa(6_000, "Cena"), sabrina, 2_000, oggi)
        crediti.setClaimOnLine(spesa(9_000, "Biglietti"), marco, 5_000, oggi)

        val elenco = crediti.overview()

        assertEquals("Marco", elenco.first().person.name)
        assertEquals(5_000, elenco.first().person.outstanding)
        assertEquals("Sabrina", elenco[1].person.name)
    }

    @Test
    fun `chi non deve piu' niente resta in elenco con i suoi crediti chiusi`() {
        val riga = spesa(6_000)
        val credito = (crediti.setClaimOnLine(riga, sabrina, 2_000, oggi) as ClaimResult.Saved).id
        crediti.settle(credito, 2_000, oggi)

        val sua = crediti.overview().single()
        assertEquals(0, sua.person.outstanding)
        assertTrue(sua.open.isEmpty())
        assertEquals(1, sua.closed.size, "serve a ritrovare quello che e' gia' stato rimborsato")
    }

    @Test
    fun `non si archivia chi ti deve ancora dei soldi`() {
        crediti.setClaimOnLine(spesa(6_000), sabrina, 2_000, oggi)

        val esito = crediti.setPersonArchived(sabrina, true)

        assertTrue(esito is ClaimResult.Invalid)
        assertTrue(esito.problems.single().contains("deve ancora"), esito.problems.single())
    }

    @Test
    fun `chi ha saldato tutto si puo' archiviare`() {
        val credito = (crediti.setClaimOnLine(spesa(6_000), sabrina, 2_000, oggi) as ClaimResult.Saved).id
        crediti.settle(credito, 2_000, oggi)

        assertTrue(crediti.setPersonArchived(sabrina, true) is ClaimResult.Saved)
        assertTrue(crediti.people(includeArchived = false).isEmpty())
    }

    // ------------------------------- cosa succede toccando le transazioni

    @Test
    fun `modificare la spesa non stacca il credito dalla sua riga`() {
        // Le righe si riscrivono da capo a ogni salvataggio: se l'id cambiasse,
        // il credito resterebbe attaccato a una riga che non esiste piu'.
        val esito = movimenti.save(
            TransactionDraft(
                kind = TxnKind.EXPENSE, date = oggi, note = "Cena",
                lines = listOf(LineDraft("A_BANCA", slug("bar-e-ristoranti"), amount = -6_000)),
            )
        ) as SaveResult.Saved
        val riga = rigaDi(esito.id)
        crediti.setClaimOnLine(riga, sabrina, 2_000, oggi)

        movimenti.save(movimenti.load(esito.id)!!.copy(note = "Cena da Luigi"))

        val dopo = crediti.claimOfLine(riga)
        assertNotNull(dopo, "il credito e' ancora attaccato alla sua riga")
        assertEquals("Cena da Luigi", dopo.note, "e segue il movimento modificato")
        assertEquals(2_000, crediti.totalOutstanding())
    }

    @Test
    fun `una riga che sparisce si porta via il suo credito`() {
        val id = (movimenti.save(
            TransactionDraft(
                kind = TxnKind.EXPENSE, date = oggi, note = "Spesa mista",
                lines = listOf(
                    LineDraft("A_BANCA", slug("alimentari"), amount = -3_000),
                    LineDraft("A_BANCA", slug("bar-e-ristoranti"), amount = -2_000),
                ),
            )
        ) as SaveResult.Saved).id
        crediti.setClaimOnLine(rigaDi(id, 1), sabrina, 2_000, oggi)
        assertEquals(2_000, crediti.totalOutstanding())

        // Torna una spesa a una riga sola: la seconda riga non c'e' piu'.
        movimenti.save(
            movimenti.load(id)!!.copy(
                lines = listOf(LineDraft("A_BANCA", slug("alimentari"), amount = -5_000))
            )
        )

        assertEquals(
            0, crediti.totalOutstanding(),
            "un credito attaccato a una riga che non c'e' piu' continuerebbe a contare senza vedersi",
        )
        assertTrue(crediti.claims().isEmpty())
    }

    @Test
    fun `cancellare la spesa cancella il credito`() {
        val esito = movimenti.save(
            TransactionDraft(
                kind = TxnKind.EXPENSE, date = oggi, note = "Cena",
                lines = listOf(LineDraft("A_BANCA", slug("bar-e-ristoranti"), amount = -6_000)),
            )
        ) as SaveResult.Saved
        crediti.setClaimOnLine(rigaDi(esito.id), sabrina, 2_000, oggi)

        movimenti.delete(esito.id)

        assertEquals(0, crediti.totalOutstanding())
        assertTrue(crediti.claims().isEmpty())
    }

    @Test
    fun `cancellare l'entrata che aveva saldato riapre il credito`() {
        val riga = spesa(6_000)
        val credito = (crediti.setClaimOnLine(riga, sabrina, 2_000, oggi) as ClaimResult.Saved).id

        val rimborso = (movimenti.save(
            TransactionDraft(
                kind = TxnKind.INCOME, date = oggi, note = "Rimborso Sabrina",
                lines = listOf(LineDraft("A_BANCA", slug("in-rimborsi"), amount = 2_000)),
            )
        ) as SaveResult.Saved).id
        crediti.settle(credito, 2_000, oggi, txnId = rimborso)
        assertEquals(ClaimStatus.SETTLED, crediti.claimOfLine(riga)!!.status)

        movimenti.delete(rimborso)

        val dopo = crediti.claimOfLine(riga)!!
        assertEquals(ClaimStatus.OPEN, dopo.status, "quei soldi non sono piu' rientrati")
        assertEquals(0, dopo.settled)
        assertEquals(2_000, crediti.totalOutstanding())
    }

    // ------------------------------------------------------------------ pezzi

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
