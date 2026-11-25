package it.mybudget.core

import it.mybudget.core.category.CategoryDraft
import it.mybudget.core.category.CategoryResult
import it.mybudget.core.category.CategoryService
import it.mybudget.core.category.TagDraft
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.openDatabase
import it.mybudget.core.home.DateRange
import it.mybudget.core.home.HomeRepository
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.model.TxnKind
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.SaveResult
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.core.txn.TransactionService
import it.mybudget.core.db.Account
import kotlinx.datetime.LocalDate
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CategoryServiceTest {

    private lateinit var db: MyBudgetDb
    private lateinit var ledgerId: String
    private lateinit var categorie: CategoryService
    private lateinit var movimenti: TransactionService
    private lateinit var home: HomeRepository
    private val now = 1_756_000_000_000L
    private val oggi = LocalDate(2026, 8, 26)

    @BeforeTest
    fun setUp() {
        db = openDatabase(DriverFactory())
        ledgerId = LedgerService(db).currentLedger(now).id
        categorie = CategoryService(db, ledgerId) { now }
        movimenti = TransactionService(db, ledgerId) { now }
        home = HomeRepository(db, ledgerId)
        conto("A_BANCA", "Conto")
    }

    private fun slug(s: String) = Ids.scoped(ledgerId, s)

    private fun spesa(categoria: String, centesimi: Long = 1_000, nota: String = "Spesa"): String {
        val esito = movimenti.save(
            TransactionDraft(
                kind = TxnKind.EXPENSE, date = oggi, note = nota,
                lines = listOf(LineDraft("A_BANCA", categoria, amount = -centesimi)),
            )
        )
        assertTrue(esito is SaveResult.Saved, "$esito")
        return esito.id
    }

    /**
     * I movimenti di una categoria. Chiedendola all'elenco si ottengono le sole
     * voci che ci stanno dentro: di una spesa divisa, quella giusta.
     */
    private fun righeDi(categoria: String?) =
        home.transactions(DateRange(oggi, oggi), categoryId = categoria)
            .filter { categoria == null || it.categoryId == categoria }

    // ------------------------------------------------------------ l'albero

    @Test
    fun `l'albero arriva a due livelli, con le figlie dentro le famiglie`() {
        val uscite = categorie.tree(CategoryKind.EXPENSE)

        val alimentari = uscite.first { it.id == slug("alimentari") }
        assertTrue(alimentari.isFamily)
        assertTrue(
            alimentari.children.any { it.name == "Spesa supermercato" },
            "le figlie stanno dentro, non in fila con le famiglie",
        )
        assertTrue(uscite.none { it.parentId != null }, "in cima ci sono solo famiglie")
    }

    @Test
    fun `il conteggio di una famiglia comprende le sue figlie`() {
        spesa(slug("alimentari-spesa-supermercato"))
        spesa(slug("alimentari-spesa-supermercato"))
        spesa(slug("alimentari"))

        val alimentari = categorie.tree(CategoryKind.EXPENSE).first { it.id == slug("alimentari") }

        assertEquals(3, alimentari.movements, "e' come si legge nel riepilogo della home")
        assertEquals(1, alimentari.ownMovements, "ma una sola sta proprio sulla famiglia")
        assertEquals(
            2,
            alimentari.children.first { it.id == slug("alimentari-spesa-supermercato") }.movements,
        )
    }

    @Test
    fun `le uscite e le entrate sono due alberi separati`() {
        val uscite = categorie.tree(CategoryKind.EXPENSE)
        val entrate = categorie.tree(CategoryKind.INCOME)

        assertTrue(uscite.isNotEmpty() && entrate.isNotEmpty())
        assertTrue(uscite.all { it.kind == CategoryKind.EXPENSE })
        assertTrue(entrate.all { it.kind == CategoryKind.INCOME })
        assertTrue(
            uscite.map { it.id }.intersect(entrate.map { it.id }.toSet()).isEmpty(),
            "nessuna categoria compare in tutti e due gli alberi",
        )

        // "Altro" c'e' da tutte e due le parti, e va bene: l'altro delle spese e
        // l'altro delle entrate sono due cose diverse che si chiamano uguale.
        val altroUscita = uscite.first { it.name == "Altro" }
        val altroEntrata = entrate.first { it.name == "Altro" }
        assertNotEquals(altroUscita.id, altroEntrata.id)
    }

    // ------------------------------------------------------------ creazione

    @Test
    fun `si crea una famiglia nuova e si mette al suo posto alfabetico`() {
        val esito = categorie.createCategory(
            CategoryDraft(name = "Animali", kind = CategoryKind.EXPENSE, icon = "family", color = "#4AB88F")
        )
        assertTrue(esito is CategoryResult.Saved)

        val albero = categorie.tree(CategoryKind.EXPENSE)
        val nuova = albero.single { it.name == "Animali" }
        assertEquals("#4AB88F", nuova.color)
        val nomi = albero.map { it.name }
        assertEquals(nomi.sortedBy { it.lowercase() }, nomi, "fra le A, non in coda")
    }

    @Test
    fun `si crea una sottocategoria dentro una famiglia`() {
        val esito = categorie.createCategory(
            CategoryDraft(name = "Toelettatura", kind = CategoryKind.EXPENSE, parentId = slug("casa"))
        )
        assertTrue(esito is CategoryResult.Saved, "$esito")

        val casa = categorie.tree(CategoryKind.EXPENSE).first { it.id == slug("casa") }
        assertTrue(casa.children.any { it.name == "Toelettatura" })
    }

    @Test
    fun `una categoria senza nome viene rifiutata`() {
        val esito = categorie.createCategory(CategoryDraft(name = "  ", kind = CategoryKind.EXPENSE))

        assertTrue(esito is CategoryResult.Invalid)
        assertTrue(esito.problems.any { it.contains("nome") })
    }

    // --------------------------------------------------- i due livelli tengono

    @Test
    fun `non si mette una categoria dentro una sottocategoria, farebbe tre livelli`() {
        val esito = categorie.createCategory(
            CategoryDraft(
                name = "Ancora piu' dentro", kind = CategoryKind.EXPENSE,
                parentId = slug("alimentari-spesa-supermercato"),
            )
        )

        assertTrue(esito is CategoryResult.Invalid)
        assertTrue(esito.problems.single().contains("due livelli"), esito.problems.single())
    }

    @Test
    fun `non si sposta dentro un'altra una famiglia che ha figlie`() {
        val alimentari = categorie.node(slug("alimentari"))!!

        val esito = categorie.updateCategory(alimentari.asDraft().copy(parentId = slug("casa")))

        assertTrue(esito is CategoryResult.Invalid)
        assertTrue(esito.problems.single().contains("tre livelli"), esito.problems.single())
    }

    @Test
    fun `una famiglia senza figlie invece si puo' spostare dentro un'altra`() {
        val nuova = (categorie.createCategory(
            CategoryDraft(name = "Veterinario", kind = CategoryKind.EXPENSE)
        ) as CategoryResult.Saved).id

        val esito = categorie.updateCategory(
            categorie.node(nuova)!!.asDraft().copy(parentId = slug("casa"))
        )

        assertTrue(esito is CategoryResult.Saved, "$esito")
        val casa = categorie.tree(CategoryKind.EXPENSE).first { it.id == slug("casa") }
        assertTrue(casa.children.any { it.id == nuova })
    }

    @Test
    fun `una categoria di uscita non entra fra le entrate`() {
        val nuova = (categorie.createCategory(
            CategoryDraft(name = "Qualcosa", kind = CategoryKind.EXPENSE)
        ) as CategoryResult.Saved).id

        val entrata = categorie.tree(CategoryKind.INCOME).first()
        val esito = categorie.updateCategory(
            categorie.node(nuova)!!.asDraft().copy(parentId = entrata.id)
        )

        assertTrue(esito is CategoryResult.Invalid)
        assertTrue(esito.problems.single().contains("entrate"), esito.problems.single())
    }

    @Test
    fun `una categoria non sta dentro se stessa`() {
        val alimentari = categorie.node(slug("alimentari"))!!

        val esito = categorie.updateCategory(alimentari.asDraft().copy(parentId = alimentari.id))

        assertTrue(esito is CategoryResult.Invalid)
        assertTrue(esito.problems.any { it.contains("se stessa") }, "${esito.problems}")
    }

    // ------------------------------------------------------------ modifica

    @Test
    fun `rinominare una categoria non tocca i movimenti che la usano`() {
        spesa(slug("alimentari-spesa-supermercato"))
        val figlia = categorie.node(slug("alimentari-spesa-supermercato"))!!

        categorie.updateCategory(figlia.asDraft().copy(name = "Supermercato"))

        assertEquals("Supermercato", categorie.node(figlia.id)!!.name)
        assertEquals(1, categorie.node(figlia.id)!!.movements, "il movimento e' rimasto attaccato")
    }

    @Test
    fun `spostando una figlia in un'altra famiglia si mette al suo posto alfabetico`() {
        val figlia = categorie.node(slug("alimentari-altro-cibo"))!!

        categorie.updateCategory(figlia.asDraft().copy(parentId = slug("casa")))

        val casa = categorie.tree(CategoryKind.EXPENSE).first { it.id == slug("casa") }
        val alimentari = categorie.tree(CategoryKind.EXPENSE).first { it.id == slug("alimentari") }
        assertEquals(
            casa.children.map { it.name }.sortedBy { it.lowercase() },
            casa.children.map { it.name },
            "non in coda: dove le dice la sua iniziale",
        )
        assertTrue(casa.children.any { it.id == figlia.id })
        assertTrue(alimentari.children.none { it.id == figlia.id }, "e via dalla vecchia")
    }

    // ------------------------------------------------------------- ordine

    @Test
    fun `le famiglie escono in ordine alfabetico`() {
        val nomi = categorie.tree(CategoryKind.EXPENSE).map { it.name }

        assertEquals(nomi.sortedBy { it.lowercase() }, nomi)
    }

    @Test
    fun `anche le figlie escono in ordine alfabetico`() {
        val alimentari = categorie.tree(CategoryKind.EXPENSE).first { it.id == slug("alimentari") }
        val nomi = alimentari.children.map { it.name }

        assertEquals(nomi.sortedBy { it.lowercase() }, nomi)
    }

    @Test
    fun `una categoria nuova non finisce in fondo ma al suo posto`() {
        // Prima finiva in coda perche' l'ordine era quello di creazione: e'
        // proprio il modo in cui un elenco disposto a mano invecchia male.
        categorie.createCategory(
            CategoryDraft(name = "Abbonamenti", kind = CategoryKind.EXPENSE)
        )

        val nomi = categorie.tree(CategoryKind.EXPENSE).map { it.name }
        assertEquals(nomi.sortedBy { it.lowercase() }, nomi)
        assertTrue(
            nomi.indexOf("Abbonamenti") < nomi.lastIndex,
            "sta fra le A e non in coda: $nomi",
        )
    }

    @Test
    fun `i tag stanno in ordine alfabetico senza badare alle maiuscole`() {
        categorie.createTag(TagDraft(name = "Zalando"))
        categorie.createTag(TagDraft(name = "aliexpress2"))

        val nomi = categorie.tags().filterNot { it.archived }.map { it.name }
        assertEquals(nomi.sortedBy { it.lowercase() }, nomi)
    }

    // ---------------------------------------------------------- cancellazione

    @Test
    fun `una categoria che non ha mai usato nessuno si cancella`() {
        val nuova = (categorie.createCategory(
            CategoryDraft(name = "Provvisoria", kind = CategoryKind.EXPENSE)
        ) as CategoryResult.Saved).id

        val esito = categorie.deleteCategory(nuova)

        assertTrue(esito is CategoryResult.Saved, "$esito")
        assertNull(categorie.node(nuova), "non esiste piu'")
        assertTrue(categorie.tree(CategoryKind.EXPENSE).none { it.id == nuova })
    }

    @Test
    fun `una famiglia vuota se ne va con le sue figlie vuote`() {
        val famiglia = (categorie.createCategory(
            CategoryDraft(name = "Provvisoria", kind = CategoryKind.EXPENSE)
        ) as CategoryResult.Saved).id
        val figlia = (categorie.createCategory(
            CategoryDraft(name = "Sotto", kind = CategoryKind.EXPENSE, parentId = famiglia)
        ) as CategoryResult.Saved).id

        assertTrue(categorie.deleteCategory(famiglia) is CategoryResult.Saved)

        assertNull(categorie.node(famiglia))
        assertNull(categorie.node(figlia), "una figlia orfana sarebbe irraggiungibile")
    }

    @Test
    fun `una categoria usata non si cancella`() {
        spesa(slug("alimentari"), 3_000)

        val esito = categorie.deleteCategory(slug("alimentari"))

        assertTrue(esito is CategoryResult.Invalid)
        assertTrue(esito.problems.single().contains("archiviare"), esito.problems.single())
        assertNotNull(categorie.node(slug("alimentari")), "e' rimasta dov'era")
    }

    @Test
    fun `una famiglia vuota con una figlia usata non si cancella`() {
        // Il conteggio di una famiglia va fatto con le figlie dentro: guardando
        // solo i suoi, "Alimentari" risulterebbe vuota e se ne porterebbe via
        // la spesa al supermercato.
        spesa(slug("alimentari-spesa-supermercato"), 3_000)

        val esito = categorie.deleteCategory(slug("alimentari"))

        assertTrue(esito is CategoryResult.Invalid, "$esito")
        assertNotNull(categorie.node(slug("alimentari-spesa-supermercato")))
    }

    @Test
    fun `le categorie che servono all'app non si cancellano`() {
        // Sparendo, la prima rettifica di cassa scriverebbe una riga che punta
        // a una categoria che non c'e' piu'.
        val esito = categorie.deleteCategory(slug("altro-rettifiche-di-cassa"))

        assertTrue(esito is CategoryResult.Invalid, "$esito")
        assertNotNull(categorie.node(slug("altro-rettifiche-di-cassa")))
    }

    @Test
    fun `cancellare la famiglia non si porta via le categorie di sistema`() {
        // "Rettifiche di cassa" e "Non categorizzato" stanno dentro "Altro":
        // senza guardare le figlie, cancellare Altro le portarebbe con se'.
        val esito = categorie.deleteCategory(slug("altro"))

        assertTrue(esito is CategoryResult.Invalid, "$esito")
        assertNotNull(categorie.node(slug("altro-rettifiche-di-cassa")))
    }

    // ------------------------------------------------------------ archiviazione

    @Test
    fun `archiviare una famiglia archivia anche le sue figlie`() {
        categorie.setCategoryArchived(slug("alimentari"), true)

        val vive = categorie.tree(CategoryKind.EXPENSE, includeArchived = false)
        assertTrue(vive.none { it.id == slug("alimentari") })

        val tutte = categorie.tree(CategoryKind.EXPENSE)
        val alimentari = tutte.first { it.id == slug("alimentari") }
        assertTrue(alimentari.archived)
        assertTrue(
            alimentari.children.all { it.archived },
            "lasciarle attive le renderebbe irraggiungibili: il selettore le mostra sotto la famiglia",
        )
    }

    @Test
    fun `archiviare non cancella niente e si torna indietro`() {
        spesa(slug("alimentari"))

        categorie.setCategoryArchived(slug("alimentari"), true)
        assertEquals(1, righeDi(slug("alimentari")).size, "il movimento e' ancora li'")

        categorie.setCategoryArchived(slug("alimentari"), false)
        assertFalse(categorie.node(slug("alimentari"))!!.archived)
    }

    // ------------------------------------------------- ricategorizzazione in blocco

    @Test
    fun `si spostano piu' movimenti su un'altra categoria in una volta`() {
        // E' il caso dei sessanta acquisti online finiti in "Da categorizzare".
        val daCategorizzare = slug("da-categorizzare")
        repeat(4) { spesa(daCategorizzare, nota = "Acquisto $it") }
        spesa(slug("alimentari"), nota = "Questa no")

        val daSpostare = righeDi(daCategorizzare).flatMap { it.lineIds }.toSet()
        val spostate = categorie.recategorise(daSpostare, slug("tecnologia-informatica"))

        assertEquals(4, spostate)
        assertTrue(righeDi(daCategorizzare).isEmpty())
        assertEquals(4, righeDi(slug("tecnologia-informatica")).size)
        assertEquals(1, righeDi(slug("alimentari")).size, "quella fuori dalla selezione non si e' mossa")
    }

    @Test
    fun `ricategorizzare tocca solo le righe scelte di una spesa divisa`() {
        // Una spesa mista: la parte alimentare resta, quella di casa si sposta.
        val id = (movimenti.save(
            TransactionDraft(
                kind = TxnKind.EXPENSE, date = oggi, note = "Spesa mista",
                lines = listOf(
                    LineDraft("A_BANCA", slug("alimentari"), amount = -3_000),
                    LineDraft("A_BANCA", slug("casa"), amount = -2_000),
                ),
            )
        ) as SaveResult.Saved).id

        val rigaCasa = righeDi(slug("casa")).single { it.txnId == id }
        categorie.recategorise(rigaCasa.lineIds.toSet(), slug("tecnologia"))

        val ricaricata = movimenti.load(id)!!
        assertEquals(2, ricaricata.lines.size, "la transazione ha ancora due righe")
        assertEquals(
            setOf(slug("alimentari"), slug("tecnologia")),
            ricaricata.lines.map { it.categoryId }.toSet(),
        )
    }

    @Test
    fun `ricategorizzare e aggiungere tag in blocco segnano il movimento per la sincronizzazione`() {
        // La sync si accorge dei movimenti cambiati dal loro updated_at.
        var orologio = now
        val cat = CategoryService(db, ledgerId) { orologio }
        val mov = TransactionService(db, ledgerId) { orologio }
        val id = spesa(slug("alimentari"))
        val altro = spesa(slug("alimentari"), nota = "Fuori")
        fun quando(t: String) = db.txnQueries.selectTxnById(t).executeAsOne().updated_at

        orologio = now + 1_000
        cat.recategorise(righeDi(slug("alimentari")).single { it.txnId == id }.lineIds.toSet(), slug("casa"))
        assertEquals(now + 1_000, quando(id))
        assertEquals(now, quando(altro), "quello non spostato resta com'era")

        val tag = (categorie.createTag(TagDraft(name = "Viaggio")) as CategoryResult.Saved).id
        orologio = now + 2_000
        assertEquals(2, mov.aggiungiTag(setOf(id, altro), setOf(tag)))
        assertEquals(now + 2_000, quando(id))
        assertEquals(now + 2_000, quando(altro))
        assertEquals(listOf(tag), db.txnQueries.tagsOfTxn(altro).executeAsList().map { it.id })
    }

    @Test
    fun `aggiungere tag in blocco lascia quelli che c'erano`() {
        val primo = (categorie.createTag(TagDraft(name = "Lavoro")) as CategoryResult.Saved).id
        val secondo = (categorie.createTag(TagDraft(name = "Viaggio")) as CategoryResult.Saved).id
        val id = (movimenti.save(
            TransactionDraft(
                kind = TxnKind.EXPENSE, date = oggi, note = "Treno", tagIds = setOf(primo),
                lines = listOf(LineDraft("A_BANCA", slug("alimentari"), amount = -1_000)),
            )
        ) as SaveResult.Saved).id

        movimenti.aggiungiTag(setOf(id), setOf(secondo))

        assertEquals(setOf(primo, secondo), movimenti.load(id)!!.tagIds)
    }

    @Test
    fun `ricategorizzare niente non fa niente`() {
        assertEquals(0, categorie.recategorise(emptySet(), slug("alimentari")))
    }

    // ------------------------------------------------------------------ tag

    @Test
    fun `si crea un tag, si rinomina e si archivia`() {
        val id = (categorie.createTag(TagDraft(name = "Viaggio USA 2027", color = "#4A9BE8"))
            as CategoryResult.Saved).id

        assertEquals("Viaggio USA 2027", categorie.tags().first { it.id == id }.name)

        categorie.updateTag(TagDraft(id = id, name = "Viaggio USA", color = "#E8544A"))
        val rinominato = categorie.tags().first { it.id == id }
        assertEquals("Viaggio USA", rinominato.name)
        assertEquals("#E8544A", rinominato.color)

        categorie.setTagArchived(id, true)
        assertTrue(categorie.tags().first { it.id == id }.archived)
        assertTrue(categorie.tags(includeArchived = false).none { it.id == id })

        categorie.setTagArchived(id, false)
        assertFalse(categorie.tags().first { it.id == id }.archived)
    }

    @Test
    fun `due tag con lo stesso nome non servono a niente e vengono rifiutati`() {
        // "famiglia" e' fra i tag predefiniti: il doppione arriva da li'.
        assertTrue(categorie.tags().any { it.name == "famiglia" })

        val doppione = categorie.createTag(TagDraft(name = "  Famiglia "))

        assertTrue(doppione is CategoryResult.Invalid)
        assertTrue(doppione.problems.single().contains("già"), doppione.problems.single())
    }

    @Test
    fun `rinominare un tag lasciandogli il suo nome non e' un doppione`() {
        val id = (categorie.createTag(TagDraft(name = "Viaggio Spagna")) as CategoryResult.Saved).id

        val esito = categorie.updateTag(TagDraft(id = id, name = "Viaggio Spagna", color = "#000000"))

        assertTrue(esito is CategoryResult.Saved, "$esito")
    }

    @Test
    fun `un tag senza nome viene rifiutato`() {
        val esito = categorie.createTag(TagDraft(name = "   "))

        assertTrue(esito is CategoryResult.Invalid)
        assertTrue(esito.problems.any { it.contains("nome") })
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
