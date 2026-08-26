package it.mybudget.core

import it.mybudget.core.auth.AuthSession
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.openDatabase
import it.mybudget.core.model.MemberRole
import it.mybudget.core.setup.LedgerService
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class LedgerServiceTest {

    private lateinit var db: MyBudgetDb
    private lateinit var service: LedgerService
    private val now = 1_756_000_000_000L

    private val matteo = AuthSession(
        uid = "uid-matteo", email = "matteo.pinna.02@gmail.com", displayName = "Matteo",
        idToken = "t", refreshToken = "r", expiresAt = now + 3_600_000,
    )

    @BeforeTest
    fun setUp() {
        db = openDatabase(DriverFactory())
        service = LedgerService(db)
    }

    @Test
    fun `al primo avvio nasce un registro utilizzabile senza aver fatto l'accesso`() {
        val ledger = service.currentLedger(now)

        assertEquals(LedgerService.UNCLAIMED, ledger.owner_uid, "nessun proprietario ancora")
        assertTrue(ledger.id.isNotBlank())
        assertTrue(
            db.categoryQueries.selectAllCategories(ledger.id).executeAsList().isNotEmpty(),
            "le categorie ci sono gia': l'app si puo' usare subito",
        )
    }

    @Test
    fun `l'identificatore del registro non e' un nome fisso`() {
        val primo = service.currentLedger(now).id

        // Un secondo dispositivo, database separato.
        val altroDb = openDatabase(DriverFactory())
        val secondo = LedgerService(altroDb).currentLedger(now).id

        assertNotEquals(primo, secondo, "due registri con lo stesso id collidebbero in cloud")
    }

    @Test
    fun `accedere intesta il registro esistente senza spostare i dati`() {
        val prima = service.currentLedger(now)
        val categoriePrima = db.categoryQueries.selectAllCategories(prima.id).executeAsList().size

        val esito = service.claim(matteo, now)

        assertTrue(esito is LedgerService.ClaimOutcome.Claimed)
        assertEquals(prima.id, esito.ledgerId, "stesso registro, non uno nuovo")

        val dopo = db.ledgerQueries.selectLedgers().executeAsList().single()
        assertEquals("uid-matteo", dopo.owner_uid)
        assertEquals(
            categoriePrima,
            db.categoryQueries.selectAllCategories(prima.id).executeAsList().size,
            "i dati sono rimasti dove erano",
        )
    }

    @Test
    fun `accedendo si diventa membro proprietario, altrimenti Firestore direbbe di no`() {
        service.claim(matteo, now)
        val ledgerId = service.currentLedger(now).id

        val membro = db.ledgerQueries.selectMember(ledgerId, "uid-matteo").executeAsOne()
        assertEquals(MemberRole.OWNER.code, membro.role)
        assertEquals("matteo.pinna.02@gmail.com", membro.email)
    }

    @Test
    fun `un secondo accesso con lo stesso account non duplica niente`() {
        service.claim(matteo, now)
        val esito = service.claim(matteo, now + 1000)

        assertTrue(esito is LedgerService.ClaimOutcome.AlreadyOwned)
        assertEquals(1, db.ledgerQueries.selectLedgers().executeAsList().size)
        assertEquals(1, db.ledgerQueries.selectMembers(esito.ledgerId).executeAsList().size)
    }

    @Test
    fun `un account diverso non si prende il registro di un altro`() {
        service.claim(matteo, now)

        val altra = matteo.copy(uid = "uid-sabrina", email = "sabrina@example.com")
        val esito = service.claim(altra, now + 1000)

        assertTrue(
            esito is LedgerService.ClaimOutcome.OwnedBySomeoneElse,
            "sovrascrivere i dati di qualcun altro sarebbe il modo peggiore di gestirlo",
        )
        assertEquals("uid-matteo", db.ledgerQueries.selectLedgers().executeAsList().single().owner_uid)
    }

    @Test
    fun `due registri possono convivere con le stesse categorie predefinite`() {
        // Serve quando arrivera' il conto condiviso: gli identificatori dei
        // dati predefiniti sono prefissati col registro proprio per questo.
        val primo = service.currentLedger(now)
        val secondoId = Ids.new()
        it.mybudget.core.setup.Bootstrap(db)
            .createLedgerIfMissing(secondoId, "Condiviso", "uid-matteo", now = now)

        assertEquals(2, db.ledgerQueries.selectLedgers().executeAsList().size)
        val a = db.categoryQueries.selectAllCategories(primo.id).executeAsList()
        val b = db.categoryQueries.selectAllCategories(secondoId).executeAsList()
        assertEquals(a.size, b.size)
        assertTrue(a.map { it.id }.intersect(b.map { it.id }.toSet()).isEmpty())
    }
}
