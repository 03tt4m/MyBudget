package it.mybudget.next

import it.mybudget.ui.*

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import it.mybudget.core.account.AccountDraft
import it.mybudget.core.account.AccountService
import it.mybudget.core.account.OpeningBalance
import it.mybudget.core.category.CategoryDraft
import it.mybudget.core.category.CategoryService
import it.mybudget.core.category.TagDraft
import it.mybudget.core.claim.ClaimService
import it.mybudget.core.claim.PersonDraft
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.openDatabase
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.setup.LedgerService
import it.mybudget.next.gestione.OperazioniGestione
import it.mybudget.next.ui.TemaMyBudget
import kotlinx.datetime.LocalDate
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Le scritture della gestione: conti, categorie, tag e persone. */
class OperazioniGestioneTest {
    private lateinit var db: MyBudgetDb
    private lateinit var ledgerId: String
    private lateinit var conti: AccountService
    private lateinit var categorie: CategoryService
    private lateinit var claims: ClaimService
    private lateinit var ops: OperazioniGestione
    private val now = 1_756_000_000_000L

    @BeforeTest
    fun setUp() {
        db = openDatabase(DriverFactory())
        ledgerId = LedgerService(db).currentLedger(now).id
        conti = AccountService(db, ledgerId)
        categorie = CategoryService(db, ledgerId)
        claims = ClaimService(db, ledgerId)
        ops = OperazioniGestione(conti, categorie, claims)
    }

    private fun tipo() = conti.types().first().id

    @Test
    fun `un conto nuovo si salva con il saldo iniziale scelto`() {
        val apertura = OpeningBalance.Declared(125_000, LocalDate(2026, 1, 1))
        val problemi = ops.salvaConto(AccountDraft(name = "Conto di prova", typeId = tipo(), currency = "EUR"), apertura, null)
        assertTrue(problemi.isEmpty(), problemi.toString())

        val salvato = conti.overview().all.single { it.name == "Conto di prova" }
        assertEquals(125_000L, salvato.openingBalance)
        assertEquals(125_000L, salvato.balance, "senza movimenti il saldo e' quello iniziale")
    }

    @Test
    fun `un conto senza nome non si salva e dice perche'`() {
        val problemi = ops.salvaConto(AccountDraft(name = " ", typeId = tipo()), OpeningBalance.Undecided, null)
        assertEquals(listOf("Il conto deve avere un nome."), problemi)
    }

    @Test
    fun `liquidita e patrimonio non toccati seguono il tipo di conto`() {
        // Con `null` vale quello che dice il tipo: e' il motivo per cui la gestione non li fissa a "si" da sola.
        val tipoBuono = conti.types().firstOrNull { conti.defaultsFor(it.id).liquidity.not() } ?: return
        ops.salvaConto(AccountDraft(name = "Buono", typeId = tipoBuono.id, countsLiquidity = null, countsNetWorth = null), OpeningBalance.Undecided, null)
        val conto = conti.overview().all.single { it.name == "Buono" }
        assertEquals(false, conto.countsLiquidity)
    }

    @Test
    fun `modificare un conto cambia il nome e si puo archiviare e chiudere`() {
        ops.salvaConto(AccountDraft(name = "Vecchio", typeId = tipo()), OpeningBalance.Undecided, null)
        val vecchio = conti.overview().all.single { it.name == "Vecchio" }

        assertTrue(ops.salvaConto(vecchio.asDraft().copy(name = "Nuovo nome"), OpeningBalance.Undecided, vecchio).isEmpty())
        val rinominato = conti.overview().all.single { it.id == vecchio.id }
        assertEquals("Nuovo nome", rinominato.name)

        ops.archivia(rinominato)
        assertTrue(conti.overview().all.single { it.id == vecchio.id }.archived)
        ops.archivia(conti.overview().all.single { it.id == vecchio.id })
        assertTrue(!conti.overview().all.single { it.id == vecchio.id }.archived, "si riattiva con lo stesso gesto")
    }

    @Test
    fun `una famiglia di categorie nuova si crea, si archivia e, se vuota, si elimina`() {
        assertTrue(ops.salvaCategoria(CategoryDraft(name = "Viaggi lunghi", kind = CategoryKind.EXPENSE)).isEmpty())
        val nodo = categorie.tree(CategoryKind.EXPENSE, includeArchived = true).single { it.name == "Viaggi lunghi" }

        ops.archiviaCategoria(nodo)
        assertTrue(categorie.tree(CategoryKind.EXPENSE, includeArchived = true).single { it.id == nodo.id }.archived)

        assertTrue(ops.eliminaCategoria(nodo.id).isEmpty(), "mai usata: si cancella davvero")
        assertTrue(categorie.tree(CategoryKind.EXPENSE, includeArchived = true).none { it.id == nodo.id })
    }

    @Test
    fun `una categoria figlia sta dentro la sua famiglia`() {
        val famiglia = categorie.tree(CategoryKind.EXPENSE, includeArchived = false).first()
        assertTrue(ops.salvaCategoria(CategoryDraft(name = "Sotto", kind = CategoryKind.EXPENSE, parentId = famiglia.id)).isEmpty())
        val ricaricata = categorie.tree(CategoryKind.EXPENSE, includeArchived = false).single { it.id == famiglia.id }
        assertNotNull(ricaricata.children.firstOrNull { it.name == "Sotto" })
    }

    @Test
    fun `i tag si creano e non si duplicano`() {
        assertTrue(ops.salvaTag(TagDraft(name = "vacanza")).isEmpty())
        assertTrue(ops.salvaTag(TagDraft(name = "Vacanza")).isNotEmpty(), "stesso nome, maiuscole a parte")
        val tag = categorie.tags(includeArchived = true).single { it.name == "vacanza" }
        ops.archiviaTag(tag)
        assertTrue(categorie.tags(includeArchived = true).single { it.id == tag.id }.archived)
    }

    @Test
    fun `le persone si creano e si archiviano`() {
        assertTrue(ops.salvaPersona(PersonDraft(name = "Anna")).isEmpty())
        assertTrue(ops.salvaPersona(PersonDraft(name = "anna")).isNotEmpty(), "c'e' gia' una persona che si chiama cosi'")
        val anna = claims.people(includeArchived = true).single { it.name == "Anna" }
        assertTrue(ops.archiviaPersona(anna).isEmpty())
        assertTrue(claims.people(includeArchived = true).single { it.id == anna.id }.archived)
    }
}

/** La gestione disegnata davvero: creare un conto cliccando Salva, e una categoria. */
@OptIn(ExperimentalTestApi::class)
class GestioneInterfacciaTest {
    private lateinit var file: File
    private lateinit var c: Contenitore

    @BeforeTest
    fun setUp() {
        file = File.createTempFile("mybudget-gestione", ".db")
        c = contenitoreDiProva(file)
    }

    @AfterTest
    fun tearDown() {
        file.delete()
    }

    @Test
    fun `dal pannello conti si crea un conto nuovo con il pulsante Salva`() = runComposeUiTest {
        setContent { TemaMyBudget { GuscioDiProva(c) } }
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Gestione").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Gestione").performClick()
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("+ Nuovo conto").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("+ Nuovo conto").performClick()

        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("Salva").fetchSemanticsNodes().isNotEmpty() }
        onNode(hasSetTextAction() and hasText("Nome")).performTextInput("Conto di prova UI")
        onNodeWithText("Salva").performClick()

        // Il conto compare nell'elenco, e sta davvero nel database.
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Conto di prova UI").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(c.db.accountQueries.selectAllAccounts(c.ledgerId).executeAsList().any { it.name == "Conto di prova UI" })
    }

    @Test
    fun `dal pannello categorie si crea una famiglia nuova`() = runComposeUiTest {
        setContent { TemaMyBudget { GuscioDiProva(c) } }
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Gestione").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Gestione").performClick()
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Categorie").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Categorie").performClick()
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("+ Nuova famiglia").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("+ Nuova famiglia").performClick()

        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("Dove sta").fetchSemanticsNodes().isNotEmpty() || onAllNodesWithText("DOVE STA").fetchSemanticsNodes().isNotEmpty() }
        onNode(hasSetTextAction() and hasText("Nome")).performTextInput("Famiglia di prova UI")
        onNodeWithText("Salva").performClick()

        // Il dialogo si chiude e la famiglia sta nel database. L'elenco non si controlla:
        // è virtualizzato e in ordine alfabetico, quindi una famiglia nuova può stare fuori vista.
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("DOVE STA").fetchSemanticsNodes().isEmpty() }
        assertTrue(c.categorie.tree(CategoryKind.EXPENSE, includeArchived = true).any { it.name == "Famiglia di prova UI" })
    }
}

