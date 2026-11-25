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
import it.mybudget.core.db.openDatabase
import it.mybudget.core.model.TxnKind
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.sync.AdattatoreCategorie
import it.mybudget.core.sync.AdattatoreCrediti
import it.mybudget.core.sync.AdattatoreSaldature
import it.mybudget.core.sync.SeMancaRiferimento
import it.mybudget.core.sync.SyncEntity
import it.mybudget.core.sync.SyncRecord
import it.mybudget.core.sync.SyncValue
import it.mybudget.core.sync.TransactionAdapter
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.SaveResult
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.core.txn.TransactionService
import kotlinx.datetime.LocalDate
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * I due adattatori con un prerequisito obbligatorio: un credito senza la riga
 * o la persona a cui punta, e una saldatura senza il credito che salda.
 *
 * E' la prova diretta del difetto segnalato: prima di questa correzione
 * `scrivi()` non scriveva niente e non lo diceva a nessuno - il chiamante
 * credeva che fosse andata, e il credito spariva per sempre dal dispositivo
 * che lo riceveva prima della riga. Qui si controlla che `scrivi()` dica di
 * no quando manca il prerequisito, e di si' - scrivendo davvero - quando c'e'.
 */
class AdattatoriTest {

    private lateinit var db: MyBudgetDb
    private lateinit var ledgerId: String
    private val now = 1_756_000_000_000L
    private val oggi = LocalDate(2026, 8, 31)

    @BeforeTest
    fun setUp() {
        db = openDatabase(DriverFactory())
        ledgerId = LedgerService(db).currentLedger(now).id
    }

    private fun creditoRecord(id: String, lineId: String, personId: String) = SyncRecord(
        entity = SyncEntity.CLAIM,
        id = id,
        updatedAt = now,
        deleted = false,
        fields = mapOf(
            "txn_line_id" to SyncValue.Testo(lineId),
            "person_id" to SyncValue.Testo(personId),
            "expected_amount" to SyncValue.Numero(1_000),
            "currency" to SyncValue.Testo("EUR"),
            "status" to SyncValue.Testo("open"),
            "opened_date" to SyncValue.Numero(oggi.toEpochDays().toLong()),
        ),
    )

    @Test
    fun `un credito senza la riga o la persona in locale non si scrive, e lo dice`() {
        val adattatore = AdattatoreCrediti(db, ledgerId)
        val record = creditoRecord("credito-1", lineId = "riga-inesistente", personId = "persona-inesistente")

        val scritto = adattatore.scrivi(record)

        assertFalse(scritto, "manca sia la riga che la persona: non deve scrivere")
        assertEquals(null, db.claimQueries.selectClaimById("credito-1").executeAsOneOrNull())
    }

    @Test
    fun `un credito con riga e persona gia' in locale si scrive`() {
        val conti = AccountService(db, ledgerId, { now }, { oggi })
        val movimenti = TransactionService(db, ledgerId) { now }
        val crediti = ClaimService(db, ledgerId) { now }

        val esitoConto = conti.create(
            AccountDraft(name = "Conto", typeId = Ids.scoped(ledgerId, "bank")),
            OpeningBalance.Declared(100_000, oggi),
        )
        assertTrue(esitoConto is AccountResult.Saved, "$esitoConto")
        val contoId = esitoConto.id

        val esitoTxn = movimenti.save(
            TransactionDraft(
                date = oggi, kind = TxnKind.EXPENSE, note = "Cena",
                lines = listOf(
                    LineDraft(
                        accountId = contoId,
                        categoryId = Ids.scoped(ledgerId, "bar-e-ristoranti-ristorante"),
                        amount = -6_000,
                    )
                ),
            )
        )
        assertTrue(esitoTxn is SaveResult.Saved, "$esitoTxn")
        val txnId = esitoTxn.id
        val lineId = db.txnQueries.selectLinesOfTxn(txnId).executeAsList().single().id

        val personId = (crediti.createPerson(PersonDraft(name = "Sabrina")) as ClaimResult.Saved).id

        val adattatore = AdattatoreCrediti(db, ledgerId)
        val scritto = adattatore.scrivi(creditoRecord("credito-2", lineId, personId))

        assertTrue(scritto)
        val salvato = db.claimQueries.selectClaimById("credito-2").executeAsOneOrNull()
        assertEquals(lineId, salvato?.txn_line_id)
        assertEquals(personId, salvato?.person_id)
    }

    @Test
    fun `una saldatura senza il credito in locale non si scrive, e lo dice`() {
        val adattatore = AdattatoreSaldature(db, ledgerId)
        val record = SyncRecord(
            entity = SyncEntity.CLAIM_SETTLEMENT,
            id = "saldatura-1",
            updatedAt = now,
            deleted = false,
            fields = mapOf(
                "claim_id" to SyncValue.Testo("credito-inesistente"),
                "amount" to SyncValue.Numero(1_000),
                "settled_date" to SyncValue.Numero(oggi.toEpochDays().toLong()),
            ),
        )

        val scritto = adattatore.scrivi(record)

        assertFalse(scritto, "manca il credito che dovrebbe saldare: non deve scrivere")
        assertEquals(null, db.syncQueries.syncClaimSettlementById("saldatura-1").executeAsOneOrNull())
    }

    // ------------------------------------------------------- il movimento

    private fun movimentoRecord(
        id: String,
        accountId: String,
        categoryId: String? = null,
        tagIds: List<String> = emptyList(),
    ) = SyncRecord(
        entity = SyncEntity.TRANSACTION,
        id = id,
        updatedAt = now,
        deleted = false,
        fields = mapOf(
            "kind" to SyncValue.Testo("expense"),
            "txn_date" to SyncValue.Numero(oggi.toEpochDays().toLong()),
            "note" to SyncValue.Testo("Dall'altro dispositivo"),
            "lines" to SyncValue.Elenco(
                listOf(
                    mapOf(
                        "id" to SyncValue.Testo("$id-riga"),
                        "account_id" to SyncValue.Testo(accountId),
                        "amount" to SyncValue.Numero(-1_000),
                        "currency" to SyncValue.Testo("EUR"),
                        "amount_base" to SyncValue.Numero(-1_000),
                        "base_currency" to SyncValue.Testo("EUR"),
                        "direction" to SyncValue.Testo("out"),
                        "category_id" to SyncValue.di(categoryId),
                        "updated_at" to SyncValue.Numero(now),
                    )
                )
            ),
            "tags" to SyncValue.Elenco(tagIds.map { mapOf("tag_id" to SyncValue.Testo(it)) }),
        ),
    )

    @Test
    fun `un movimento la cui riga punta a un conto che non esiste ancora non si scrive, e lo dice`() {
        val adattatore = TransactionAdapter(db, ledgerId)

        val scritto = adattatore.scrivi(movimentoRecord("txn-1", accountId = "conto-inesistente"))

        assertFalse(scritto, "il conto della riga non esiste in locale: non deve scrivere ne' riassegnare")
        assertEquals(null, db.syncQueries.syncTxnById("txn-1").executeAsOneOrNull(), "niente testa,")
        assertEquals(0, db.txnQueries.selectLinesOfTxn("txn-1").executeAsList().size, "niente riga")
    }

    @Test
    fun `un movimento non riassegna la sua riga a un conto qualunque quando quello giusto manca`() {
        // La prova diretta del difetto: prima di questa correzione la riga
        // veniva scritta comunque, spostando silenziosamente i soldi sul primo
        // conto del registro invece di aspettare quello vero.
        val conti = AccountService(db, ledgerId, { now }, { oggi })
        val altroConto = conti.create(
            AccountDraft(name = "Conto che c'e' gia'", typeId = Ids.scoped(ledgerId, "bank")),
            OpeningBalance.Declared(500_000, oggi),
        )
        assertTrue(altroConto is AccountResult.Saved, "$altroConto")

        val adattatore = TransactionAdapter(db, ledgerId)
        adattatore.scrivi(movimentoRecord("txn-2", accountId = "conto-inesistente"))

        assertEquals(
            0,
            db.accountQueries.linesByAccount(ledgerId).executeAsList()
                .firstOrNull { it.accountId == altroConto.id }?.movements ?: 0,
            "il conto che esisteva gia' non deve aver ricevuto niente",
        )
    }

    @Test
    fun `un movimento la cui riga punta a un conto gia' in locale si scrive`() {
        val conti = AccountService(db, ledgerId, { now }, { oggi })
        val esitoConto = conti.create(
            AccountDraft(name = "Conto", typeId = Ids.scoped(ledgerId, "bank")),
            OpeningBalance.Declared(100_000, oggi),
        )
        assertTrue(esitoConto is AccountResult.Saved, "$esitoConto")

        val adattatore = TransactionAdapter(db, ledgerId)
        val scritto = adattatore.scrivi(movimentoRecord("txn-3", accountId = esitoConto.id))

        assertTrue(scritto)
        val riga = db.txnQueries.selectLinesOfTxn("txn-3").executeAsList().singleOrNull()
        assertEquals(esitoConto.id, riga?.account_id)
    }

    private fun categoriaRecord(id: String, parentId: String?) = SyncRecord(
        entity = SyncEntity.CATEGORY,
        id = id,
        updatedAt = now,
        deleted = false,
        fields = mapOf(
            "parent_id" to SyncValue.di(parentId),
            "name" to SyncValue.Testo(id),
            "kind" to SyncValue.Testo("expense"),
            "archived" to SyncValue.Numero(0),
            "sort_order" to SyncValue.Numero(0),
        ),
    )

    /**
     * Una sottocategoria che arriva prima della madre - succede quando la madre
     * e' stata modificata dopo: il server le ordina per ultimo aggiornamento.
     * Prima di questa correzione il `parent_id` veniva azzerato in silenzio.
     */
    @Test
    fun sottocategoriaPrimaDellaMadreAspettaInveceDiPerdereLaMadre() {
        val adattatore = AdattatoreCategorie(db, ledgerId)

        assertFalse(adattatore.scrivi(categoriaRecord("figlia-test", "madre-test")))
        assertTrue(adattatore.scrivi(categoriaRecord("madre-test", null)))
        assertTrue(adattatore.scrivi(categoriaRecord("figlia-test", "madre-test")))

        val letta = adattatore.leggi("figlia-test")
        assertEquals(SyncValue.Testo("madre-test"), letta?.fields?.get("parent_id"))
    }

    private fun contoDiProva(): String {
        val esito = AccountService(db, ledgerId, { now }, { oggi }).create(
            AccountDraft(name = "Conto", typeId = Ids.scoped(ledgerId, "bank")),
            OpeningBalance.Declared(0, oggi),
        )
        assertTrue(esito is AccountResult.Saved, "$esito")
        return esito.id
    }

    @Test
    fun `un movimento con un tag archiviato si scrive, tag compreso`() {
        val conto = contoDiProva()
        val categorie = it.mybudget.core.category.CategoryService(db, ledgerId, { now })
        val tag = categorie.createTag(it.mybudget.core.category.TagDraft(name = "Viaggio 2024"))
        assertTrue(tag is it.mybudget.core.category.CategoryResult.Saved, "$tag")
        categorie.setTagArchived(tag.id, archived = true)

        val scritto = TransactionAdapter(db, ledgerId).scrivi(movimentoRecord("txn-tag", conto, tagIds = listOf(tag.id)))

        assertTrue(scritto, "un tag archiviato esiste: non e' un riferimento mancante")
        assertEquals(listOf(tag.id), db.syncQueries.syncTagsOfTxn("txn-tag").executeAsList())
    }

    @Test
    fun `dopo troppa attesa il movimento si scrive senza la categoria che non arriva`() {
        val conto = contoDiProva()
        val adattatore = TransactionAdapter(db, ledgerId)
        val record = movimentoRecord("txn-orfano", conto, categoryId = "categoria-mai-arrivata")

        assertFalse(adattatore.scrivi(record), "di norma aspetta")
        assertTrue(adattatore.scrivi(record, SeMancaRiferimento.AZZERA))
        val riga = db.txnQueries.selectLinesOfTxn("txn-orfano").executeAsList().single()
        assertEquals(null, riga.category_id)
        assertEquals(conto, riga.account_id)
    }

    @Test
    fun `una cancellazione non aspetta i riferimenti`() {
        val adattatore = AdattatoreCategorie(db, ledgerId)
        val cancellata = categoriaRecord("figlia-cancellata", "madre-mai-arrivata").copy(deleted = true)
        assertTrue(adattatore.scrivi(cancellata))
    }
}
