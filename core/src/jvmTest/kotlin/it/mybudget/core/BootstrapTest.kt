package it.mybudget.core

import it.mybudget.core.Ids
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.openDatabase
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.setup.Bootstrap
import it.mybudget.core.setup.DefaultAccountTypes
import it.mybudget.core.setup.DefaultCategories
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BootstrapTest {

    private lateinit var db: MyBudgetDb
    private lateinit var bootstrap: Bootstrap
    private val now = 1_756_000_000_000L

    @BeforeTest
    fun setUp() {
        db = openDatabase(DriverFactory())
        bootstrap = Bootstrap(db)
    }

    @Test
    fun `un registro nuovo nasce con categorie, tipi di conto e tag`() {
        assertTrue(bootstrap.createLedgerIfMissing("L", "Personale", "uid-matteo", now = now))

        val types = db.accountQueries.selectAllAccountTypes("L").executeAsList()
        assertEquals(DefaultAccountTypes.all.size, types.size)
        assertTrue(types.all { it.is_system == 1L })

        val categories = db.categoryQueries.selectAllCategories("L").executeAsList()
        assertEquals(
            DefaultCategories.expense.size + DefaultCategories.income.size,
            categories.size,
        )

        val tags = db.categoryQueries.selectAllTags("L").executeAsList().map { it.name }
        assertTrue("amazon" in tags && "famiglia" in tags && "justeat" in tags)
    }

    @Test
    fun `eseguirlo due volte non duplica niente`() {
        assertTrue(bootstrap.createLedgerIfMissing("L", "Personale", "uid-matteo", now = now))
        assertFalse(bootstrap.createLedgerIfMissing("L", "Personale", "uid-matteo", now = now))

        assertEquals(1, db.ledgerQueries.selectLedgers().executeAsList().size)
        assertEquals(
            DefaultCategories.expense.size + DefaultCategories.income.size,
            db.categoryQueries.selectAllCategories("L").executeAsList().size,
        )
    }

    @Test
    fun `l'albero delle categorie ha due livelli e nessun genitore orfano`() {
        bootstrap.createLedgerIfMissing("L", "Personale", "uid-matteo", now = now)
        val all = db.categoryQueries.selectAllCategories("L").executeAsList()
        val ids = all.map { it.id }.toSet()

        all.mapNotNull { it.parent_id }.forEach { parentId ->
            assertTrue(parentId in ids, "genitore inesistente: $parentId")
        }
        // Due livelli e non tre: nessuna sottocategoria fa da genitore.
        val parents = all.mapNotNull { it.parent_id }.toSet()
        parents.forEach { parentId ->
            assertEquals(null, all.first { it.id == parentId }.parent_id)
        }
    }

    @Test
    fun `le categorie che l'app usa per nome esistono davvero`() {
        bootstrap.createLedgerIfMissing("L", "Personale", "uid-matteo", now = now)
        val ids = db.categoryQueries.selectAllCategories("L").executeAsList().map { it.id }.toSet()

        // Se una di queste due sparisse dall'albero, le rettifiche di cassa e
        // l'import degli acquisti senza dettaglio si romperebbero in silenzio.
        assertTrue(DefaultCategories.cashAdjustmentId("L") in ids)
        assertTrue(DefaultCategories.uncategorisedId("L") in ids)
    }

    @Test
    fun `uscite ed entrate restano due piani separati`() {
        bootstrap.createLedgerIfMissing("L", "Personale", "uid-matteo", now = now)

        val spese = db.categoryQueries.selectRootCategories("L", CategoryKind.EXPENSE.code).executeAsList()
        val entrate = db.categoryQueries.selectRootCategories("L", CategoryKind.INCOME.code).executeAsList()

        assertEquals(22, spese.size, "22 famiglie di uscita")
        assertEquals(8, entrate.size, "8 famiglie di entrata")

        // "Rimborsi" in entrata e "Anticipi per altri" in uscita sono due cose
        // diverse, e devono restare tali.
        assertNotNull(entrate.firstOrNull { it.name == "Rimborsi" })
        val figliRegali = db.categoryQueries
            .selectChildCategories("L", Ids.scoped("L", "regali-e-altre-persone")).executeAsList().map { it.name }
        assertTrue("Anticipi per altri" in figliRegali)
    }

    @Test
    fun `i sottoconti di Bar e ristoranti sono quelli concordati`() {
        bootstrap.createLedgerIfMissing("L", "Personale", "uid-matteo", now = now)
        val figli = db.categoryQueries
            .selectChildCategories("L", Ids.scoped("L", "bar-e-ristoranti")).executeAsList().map { it.name }.toSet()

        assertEquals(
            setOf(
                "Caffetteria", "Ristorante", "Fast food", "Pizzeria",
                "Sushi e etnico", "Gelateria e pasticceria",
                "Aperitivi e drink", "Mensa universitaria",
            ),
            figli,
        )
        // Il delivery e' uscito dalla ristorazione ed e' famiglia sua.
        assertTrue("Delivery" in db.categoryQueries.selectAllCategories("L").executeAsList().map { it.name })
    }
}
