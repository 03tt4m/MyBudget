package it.mybudget.core

import it.mybudget.core.account.AccountDraft
import it.mybudget.core.account.AccountService
import it.mybudget.core.account.OpeningBalance
import it.mybudget.core.auth.AuthSession
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.openDatabase
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.setup.LedgerService
import kotlinx.datetime.LocalDate
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Mettersi d'accordo su quale registro sia "il" registro.
 *
 * Il registro nasce prima dell'accesso, perche' l'app e' utilizzabile subito:
 * telefono e computer se ne creano ognuno uno con un identificatore casuale.
 * Senza questo passaggio ognuno spedirebbe nella propria cartella e vedrebbe
 * sincronizzazioni perfettamente riuscite che non portano niente - il modo
 * peggiore di non funzionare, perche' non sembra affatto un guasto.
 */
class LedgerAdoptionTest {

    private lateinit var db: MyBudgetDb
    private lateinit var ledgers: LedgerService
    private val now = 1_756_000_000_000L
    private val oggi = LocalDate(2026, 8, 26)

    private val sessione = AuthSession(
        uid = "uid-matteo",
        email = "matteo@example.com",
        displayName = "Matteo",
        photoUrl = "",
        idToken = "token",
        refreshToken = "refresh",
        expiresAt = now + 3_600_000,
    )

    @BeforeTest
    fun setUp() {
        db = openDatabase(DriverFactory())
        ledgers = LedgerService(db)
    }

    @Test
    fun `un registro vuoto adotta quello che l'account usa gia'`() {
        val vecchio = ledgers.currentLedger(now).id

        val esito = ledgers.adotta("registro-del-computer", sessione, now)

        assertTrue(esito is LedgerService.AdoptOutcome.Adottato, "$esito")
        assertEquals("registro-del-computer", ledgers.currentLedger(now).id)
        assertEquals(
            1,
            db.ledgerQueries.selectLedgers().executeAsList().size,
            "quello di prima ($vecchio) non deve restare in giro",
        )
    }

    @Test
    fun `dopo l'adozione il nuovo registro e' pulito per ricevere dal cloud senza sporcare`() {
        ledgers.adotta("registro-del-computer", sessione, now)
        val nuovo = ledgers.currentLedger(now).id

        val tutte = db.categoryQueries.selectAllCategories(nuovo).executeAsList()
        assertTrue(tutte.isEmpty(), "non deve seminare categorie di default prima di scaricare dal cloud")
    }

    @Test
    fun `un registro di un altro utente con dei dati dentro non si adotta di nascosto`() {
        // Se il registro appartiene a un altro utente identificato, non si sovrascrive
        val id = ledgers.currentLedger(now).id
        db.ledgerQueries.setOwner("uid-altro-utente", now, "uid-altro-utente", id)
        AccountService(db, id, { now }, { oggi }).create(
            AccountDraft(name = "Intesa", typeId = Ids.scoped(id, "bank")),
            OpeningBalance.Declared(100_000, LocalDate(2020, 1, 1)),
        )

        val esito = ledgers.adotta("registro-del-computer", sessione, now)

        assertTrue(esito is LedgerService.AdoptOutcome.NonVuoto, "$esito")
        assertEquals(1, esito.conti)
        assertEquals(id, ledgers.currentLedger(now).id, "niente si deve essere mosso")
    }

    @Test
    fun `un nuovo dispositivo con dati temporanei adotta e ripulisce per il registro online`() {
        val id = ledgers.currentLedger(now).id
        AccountService(db, id, { now }, { oggi }).create(
            AccountDraft(name = "TempConto", typeId = Ids.scoped(id, "bank")),
            OpeningBalance.Declared(50_000, LocalDate(2020, 1, 1)),
        )

        val esito = ledgers.adotta("registro-cloud-online", sessione, now)

        assertTrue(esito is LedgerService.AdoptOutcome.Adottato, "$esito")
        assertEquals("registro-cloud-online", ledgers.currentLedger(now).id)
    }

    @Test
    fun `adottare quello che si ha gia' non fa niente`() {
        val id = ledgers.currentLedger(now).id

        assertTrue(ledgers.adotta(id, sessione, now) is LedgerService.AdoptOutcome.GiaQuello)
        assertEquals(id, ledgers.currentLedger(now).id)
    }

    @Test
    fun `dopo l'adozione il registro risulta intestato all'account`() {
        ledgers.adotta("registro-del-computer", sessione, now)

        val registro = ledgers.currentLedger(now)
        assertEquals(sessione.uid, registro.owner_uid)
        assertTrue(
            db.ledgerQueries.selectMember(registro.id, sessione.uid).executeAsOneOrNull() != null,
            "senza la riga di appartenenza le regole Firestore negherebbero tutto",
        )
    }
}
