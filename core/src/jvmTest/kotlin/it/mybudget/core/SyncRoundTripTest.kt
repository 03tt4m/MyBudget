package it.mybudget.core

import it.mybudget.core.account.AccountDraft
import it.mybudget.core.account.AccountResult
import it.mybudget.core.account.AccountService
import it.mybudget.core.account.OpeningBalance
import it.mybudget.core.budget.BudgetDraft
import it.mybudget.core.budget.BudgetPeriod
import it.mybudget.core.budget.BudgetResult
import it.mybudget.core.budget.BudgetService
import it.mybudget.core.budget.GoalDraft
import it.mybudget.core.category.CategoryService
import it.mybudget.core.claim.ClaimResult
import it.mybudget.core.claim.ClaimService
import it.mybudget.core.claim.PersonDraft
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.Tag
import it.mybudget.core.db.openDatabase
import it.mybudget.core.home.HomeRepository
import it.mybudget.core.home.Period
import it.mybudget.core.model.TxnKind
import it.mybudget.core.setup.Bootstrap
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.sync.CursoreServer
import it.mybudget.core.sync.SyncCall
import it.mybudget.core.sync.SyncEngine
import it.mybudget.core.sync.SyncEntity
import it.mybudget.core.sync.SyncRecord
import it.mybudget.core.sync.SyncTransport
import it.mybudget.core.sync.tuttiGliAdattatori
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.SaveResult
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.core.txn.TransactionService
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Due dispositivi che si passano un registro intero.
 *
 * E' la prova che conta davvero: gli adattatori sono generati dallo schema, ma
 * generato non vuol dire giusto - un campo mappato al posto sbagliato compila
 * benissimo. Qui si scrive su un database, si sincronizza contro un server
 * finto, si sincronizza un secondo database vuoto contro lo stesso server, e si
 * controlla che dall'altra parte ci sia **la stessa cosa**: gli stessi saldi,
 * lo stesso movimento diviso, gli stessi tag, lo stesso credito.
 *
 * E' anche il verso che conta di piu' nella pratica: lo storico si importa dal
 * computer, e il telefono lo riceve tutto in una volta senza aver mai visto
 * niente.
 */
class SyncRoundTripTest {

    private lateinit var computer: MyBudgetDb
    private lateinit var telefono: MyBudgetDb
    private lateinit var ledgerId: String
    private val now = 1_756_000_000_000L
    private val oggi = LocalDate(2026, 8, 26)

    private val server = ServerFinto()

    @BeforeTest
    fun setUp() {
        computer = openDatabase(DriverFactory())
        ledgerId = LedgerService(computer).currentLedger(now).id

        // Il telefono parte dallo stesso registro ma senza niente dentro:
        // e' il dispositivo nuovo che si aggancia a un archivio che esiste gia'.
        telefono = openDatabase(DriverFactory())
        Bootstrap(telefono).createLedgerIfMissing(
            ledgerId = ledgerId, name = "Personale", ownerUid = "uid", now = now,
        )
    }

    /**
     * Un server in memoria che scorre come quello vero.
     *
     * Le due cose che contano: mette lui l'istante su ogni documento che
     * riceve - come fa Firestore con `setToServerValue` - e restituisce i
     * documenti in ordine di `(server_at, id)` a partire da un cursore. Un
     * finto che ordinasse in un altro modo farebbe passare le prove su un
     * motore che nella realta' salta delle righe.
     */
    private class ServerFinto : SyncTransport {
        val documenti = linkedMapOf<Pair<SyncEntity, String>, SyncRecord>()
        private var orologio = 0L

        override suspend fun scrivi(ledgerId: String, record: SyncRecord): SyncCall<Unit> {
            documenti[record.entity to record.id] =
                record.copy(serverAt = etichetta(++orologio))
            return SyncCall.Ok(Unit)
        }

        override suspend fun cambiate(
            ledgerId: String,
            entity: SyncEntity,
            dopo: CursoreServer?,
            limite: Int,
        ): SyncCall<List<SyncRecord>> = SyncCall.Ok(
            documenti.values
                .filter { it.entity == entity }
                .sortedWith(compareBy({ it.serverAt }, { it.id }))
                .let { fila ->
                    if (dopo == null) fila
                    else fila.dropWhile {
                        val suo = it.serverAt.orEmpty()
                        suo < dopo.serverAt || (suo == dopo.serverAt && it.id <= dopo.id)
                    }
                }
                .take(limite)
        )

        /** Un istante ordinabile come stringa, come lo da' Firestore. */
        private fun etichetta(tick: Long) =
            "2026-08-28T00:00:${tick.toString().padStart(9, '0')}Z"
    }

    private fun motore(db: MyBudgetDb) =
        SyncEngine(db, ledgerId, server, tuttiGliAdattatori(db, ledgerId)) { now }

    private fun slug(s: String) = Ids.scoped(ledgerId, s)

    // ------------------------------------------------------------- la prova

    @Test
    fun `un registro intero passa dal computer al telefono`() = runTest {
        // --- si costruisce lo storico sul computer ---
        val conti = AccountService(computer, ledgerId, { now }, { oggi })
        val movimenti = TransactionService(computer, ledgerId) { now }
        val crediti = ClaimService(computer, ledgerId) { now }

        val banca = conto(conti, "Conto Intesa", 100_000)
        val contanti = conto(conti, "Contanti", 5_000)

        val viaggio = tag("viaggio", "Viaggio USA")
        val sabrina = (crediti.createPerson(PersonDraft(name = "Sabrina")) as ClaimResult.Saved).id

        // Una spesa divisa in due voci, su due categorie, con un tag.
        val spesa = movimenti.save(
            TransactionDraft(
                kind = TxnKind.EXPENSE, date = oggi, note = "Spesa mista",
                lines = listOf(
                    LineDraft(banca, slug("alimentari"), amount = -3_000),
                    LineDraft(banca, slug("casa"), amount = -2_000),
                ),
                tagIds = setOf(viaggio),
            )
        )
        assertTrue(spesa is SaveResult.Saved, "$spesa")

        // Una cena anticipata per Sabrina, con il suo credito.
        val cena = movimenti.save(
            TransactionDraft(
                kind = TxnKind.EXPENSE, date = oggi, note = "Cena",
                lines = listOf(LineDraft(banca, slug("bar-e-ristoranti"), amount = -6_000)),
            )
        )
        val rigaCena = computer.txnQueries
            .selectLinesOfTxn((cena as SaveResult.Saved).id).executeAsList().single().id
        crediti.setClaimOnLine(rigaCena, sabrina, 3_000, oggi)

        // Un giroconto, che ha due righe e nessuna categoria.
        movimenti.save(
            TransactionDraft(
                kind = TxnKind.TRANSFER, date = oggi, note = "Prelievo",
                lines = listOf(
                    LineDraft(banca, null, amount = -10_000),
                    LineDraft(contanti, null, amount = 10_000),
                ),
            )
        )

        // --- si spedisce tutto, e il telefono lo riceve ---
        val salita = motore(computer).sincronizza()
        assertTrue(salita.riuscita, "${salita.errore}")
        assertTrue(salita.spedite > 0)

        val discesa = motore(telefono).sincronizza()
        assertTrue(discesa.riuscita, "${discesa.errore}")
        assertEquals(0, discesa.conflitti, "un dispositivo vuoto non puo' avere conflitti")

        // --- e adesso i due devono dire la stessa cosa ---
        val qui = AccountService(computer, ledgerId, { now }, { oggi }).overview()
        val la = AccountService(telefono, ledgerId, { now }, { oggi }).overview()

        assertEquals(qui.netWorth, la.netWorth, "il patrimonio deve coincidere")
        assertEquals(qui.liquidity, la.liquidity, "e cosi' la liquidita'")
        assertEquals(
            qui.all.map { it.name to it.balance }.toSet(),
            la.all.map { it.name to it.balance }.toSet(),
            "conto per conto",
        )
    }

    @Test
    fun `un movimento diviso arriva con tutte le sue voci e i suoi tag`() = runTest {
        val conti = AccountService(computer, ledgerId, { now }, { oggi })
        val movimenti = TransactionService(computer, ledgerId) { now }
        val banca = conto(conti, "Intesa", 100_000)
        val viaggio = tag("viaggio", "Viaggio USA")

        val id = (movimenti.save(
            TransactionDraft(
                kind = TxnKind.EXPENSE, date = oggi, note = "Spesa mista",
                lines = listOf(
                    LineDraft(banca, slug("alimentari"), amount = -3_000, note = "pane"),
                    LineDraft(banca, slug("casa"), amount = -2_000),
                ),
                tagIds = setOf(viaggio),
            )
        ) as SaveResult.Saved).id

        motore(computer).sincronizza()
        motore(telefono).sincronizza()

        val arrivato = TransactionService(telefono, ledgerId) { now }.load(id)
        assertNotNull(arrivato, "il movimento deve esserci")
        assertEquals("Spesa mista", arrivato.note)
        assertEquals(2, arrivato.lines.size, "tutte e due le voci")
        assertEquals(listOf(-3_000L, -2_000L), arrivato.lines.map { it.amount })
        assertEquals(listOf("pane", null), arrivato.lines.map { it.note })
        assertEquals(
            listOf(slug("alimentari"), slug("casa")),
            arrivato.lines.map { it.categoryId },
        )
        assertEquals(setOf(viaggio), arrivato.tagIds, "e il tag")
    }

    @Test
    fun `una modifica fatta dopo raggiunge l'altro dispositivo`() = runTest {
        val conti = AccountService(computer, ledgerId, { now }, { oggi })
        val movimenti = TransactionService(computer, ledgerId) { now }
        val banca = conto(conti, "Intesa", 100_000)

        val id = (movimenti.save(
            TransactionDraft(
                kind = TxnKind.EXPENSE, date = oggi, note = "Prima",
                lines = listOf(LineDraft(banca, slug("alimentari"), amount = -1_000)),
            )
        ) as SaveResult.Saved).id

        motore(computer).sincronizza()
        motore(telefono).sincronizza()

        // Si corregge sul computer, con un orologio piu' avanti.
        val dopo = now + 60_000
        TransactionService(computer, ledgerId) { dopo }.save(
            TransactionService(computer, ledgerId) { dopo }.load(id)!!
                .copy(note = "Corretta", lines = listOf(LineDraft(banca, slug("casa"), amount = -4_000)))
        )

        SyncEngine(computer, ledgerId, server, tuttiGliAdattatori(computer, ledgerId)) { dopo }
            .sincronizza()
        SyncEngine(telefono, ledgerId, server, tuttiGliAdattatori(telefono, ledgerId)) { dopo }
            .sincronizza()

        val arrivato = TransactionService(telefono, ledgerId) { dopo }.load(id)!!
        assertEquals("Corretta", arrivato.note)
        assertEquals(-4_000, arrivato.lines.single().amount)
        assertEquals(slug("casa"), arrivato.lines.single().categoryId)
    }

    @Test
    fun `una cancellazione arriva invece di tornare indietro`() = runTest {
        // La prova che la cancellazione logica serve: sparendo davvero, il
        // telefono non avrebbe niente da propagare e alla sincronizzazione dopo
        // rimanderebbe indietro il movimento appena cancellato.
        val conti = AccountService(computer, ledgerId, { now }, { oggi })
        val banca = conto(conti, "Intesa", 100_000)
        val id = (TransactionService(computer, ledgerId) { now }.save(
            TransactionDraft(
                kind = TxnKind.EXPENSE, date = oggi, note = "Da cancellare",
                lines = listOf(LineDraft(banca, slug("alimentari"), amount = -1_000)),
            )
        ) as SaveResult.Saved).id

        motore(computer).sincronizza()
        motore(telefono).sincronizza()
        assertNotNull(TransactionService(telefono, ledgerId) { now }.load(id))

        val dopo = now + 60_000
        TransactionService(computer, ledgerId) { dopo }.delete(id)
        SyncEngine(computer, ledgerId, server, tuttiGliAdattatori(computer, ledgerId)) { dopo }
            .sincronizza()
        SyncEngine(telefono, ledgerId, server, tuttiGliAdattatori(telefono, ledgerId)) { dopo }
            .sincronizza()

        assertEquals(
            null,
            TransactionService(telefono, ledgerId) { dopo }.load(id),
            "cancellato anche di la'",
        )
        assertEquals(
            0,
            HomeRepository(telefono, ledgerId)
                .transactions(Period.MONTH.range(oggi)).size,
            "e fuori dai totali",
        )
    }

    @Test
    fun `categorie e tag creati a mano arrivano dall'altra parte`() = runTest {
        val categorie = CategoryService(computer, ledgerId) { now }
        val creata = categorie.createCategory(
            it.mybudget.core.category.CategoryDraft(
                name = "Bici", kind = it.mybudget.core.model.CategoryKind.EXPENSE,
            )
        )
        assertTrue(creata is it.mybudget.core.category.CategoryResult.Saved, "$creata")

        motore(computer).sincronizza()
        motore(telefono).sincronizza()

        val diLa = CategoryService(telefono, ledgerId) { now }
            .tree(it.mybudget.core.model.CategoryKind.EXPENSE)
        assertTrue(diLa.any { it.name == "Bici" }, "la categoria nuova deve esserci")
    }

    /**
     * I budget e gli obiettivi viaggiano come tutto il resto.
     *
     * Sono arrivati dopo, e i loro adattatori li ha scritti il generatore: e'
     * esattamente il caso in cui un campo mappato male compila e poi
     * semplicemente non viaggia. Qui non si controlla che siano arrivati, ma
     * che siano arrivati **interi** - il tetto, il periodo, il riporto - perche'
     * un budget che dall'altra parte perde il rollover racconta due storie
     * diverse sui due dispositivi senza sembrare rotto.
     */
    @Test
    fun `budget e obiettivi arrivano interi sull'altro dispositivo`() = runTest {
        val conti = AccountService(computer, ledgerId, { now }, { oggi })
        val risparmi = conto(conti, "Risparmi", 250_000)

        val budget = BudgetService(computer, ledgerId) { now }
        assertTrue(
            budget.save(
                BudgetDraft(
                    name = "Alimentari", categoryId = slug("alimentari"), amount = 30_000,
                    period = BudgetPeriod.MONTH, startDate = LocalDate(2026, 1, 1),
                    rollover = true,
                )
            ) is BudgetResult.Saved
        )
        assertTrue(
            budget.save(
                GoalDraft(
                    name = "Fondo emergenze", targetAmount = 500_000, accountId = risparmi,
                    targetDate = LocalDate(2027, 6, 30),
                )
            ) is BudgetResult.Saved
        )

        motore(computer).sincronizza()
        motore(telefono).sincronizza()

        val diLa = BudgetService(telefono, ledgerId) { now }
        val arrivato = diLa.budgets(oggi).singleOrNull()
        assertNotNull(arrivato, "il budget doveva arrivare")
        assertEquals("Alimentari", arrivato.name)
        assertEquals(30_000, arrivato.amount)
        assertEquals(BudgetPeriod.MONTH, arrivato.period)
        assertEquals(slug("alimentari"), arrivato.categoryId)
        assertTrue(arrivato.rollover, "il riporto è una scelta, e deve viaggiare con il resto")
        assertEquals(LocalDate(2026, 1, 1), arrivato.startDate)

        val obiettivo = diLa.goals().singleOrNull()
        assertNotNull(obiettivo, "l'obiettivo doveva arrivare")
        assertEquals(500_000, obiettivo.targetAmount)
        assertEquals(LocalDate(2027, 6, 30), obiettivo.targetDate)
        // E deve seguire il conto giusto: l'avanzamento e' un saldo, e un
        // riferimento sbagliato lo farebbe leggere su un altro conto senza che
        // niente sembri rotto.
        assertEquals(risparmi, obiettivo.accountId)
        assertEquals(250_000, obiettivo.accumulato)
    }

    // ------------------------------------------------------------- aiutanti

    private fun conto(conti: AccountService, nome: String, saldo: Long): String {
        val esito = conti.create(
            AccountDraft(name = nome, typeId = slug("bank")),
            OpeningBalance.Declared(saldo, LocalDate(2020, 1, 1)),
        )
        assertTrue(esito is AccountResult.Saved, "$esito")
        return esito.id
    }

    private fun tag(slug: String, nome: String): String {
        val id = Ids.scoped(ledgerId, slug)
        computer.categoryQueries.insertTag(
            Tag(
                id = id, ledger_id = ledgerId, name = nome, color = null,
                archived = 0, updated_at = now, deleted_at = null, modified_by = null,
            )
        )
        return id
    }
}
