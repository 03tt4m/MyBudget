package it.mybudget.next

import it.mybudget.ui.*

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import it.mybudget.core.Ids
import it.mybudget.core.model.LineDirection
import it.mybudget.core.model.TxnKind
import it.mybudget.core.db.Txn
import it.mybudget.core.db.Txn_line
import it.mybudget.next.ui.TemaMyBudget
import kotlinx.datetime.LocalDate
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test

/**
 * Prove d'interfaccia: compongono davvero le schermate e ci cliccano sopra.
 * Non dicono se il disegno è bello, dicono se qualcosa va in crash appena
 * si apre - una chiave duplicata in una lista, un campo che non esiste.
 */
@OptIn(ExperimentalTestApi::class)
class InterfacciaTest {
    private lateinit var file: File
    private lateinit var c: Contenitore
    private val now = 1_756_000_000_000L

    @BeforeTest
    fun setUp() {
        file = File.createTempFile("mybudget-ui", ".db")
        c = contenitoreDiProva(file)
        // Un conto e un paio di movimenti, perché le liste non siano vuote.
        val l = c.ledgerId
        c.db.accountQueries.insertAccount(
            it.mybudget.core.db.Account(
                id = "A_BANCA", ledger_id = l, name = "Conto Principale", type_id = Ids.scoped(l, "bank"), currency = "EUR",
                opening_balance = 100_000, opening_date = 0, needs_opening_balance = 0, counts_liquidity = 1, counts_net_worth = 1,
                archived = 0, archived_at = null, closed = 0, closed_at = null, low_balance_alert = null, color = null, icon = null,
                notes = null, sort_order = 0, cached_balance = 0, cached_at = null, updated_at = now, deleted_at = null, modified_by = null,
            )
        )
        val oggi = it.mybudget.core.home.oggi()
        listOf("Spesa Conad" to 3_420L, "Caffè" to 120L).forEach { (nota, centesimi) ->
            val id = Ids.new()
            c.db.txnQueries.insertTxn(Txn(id, l, TxnKind.EXPENSE.code, oggi.toEpochDays().toLong(), null, nota, null, null, null, now, now, null, null))
            c.db.txnQueries.insertTxnLine(
                Txn_line(
                    id = Ids.new(), txn_id = id, ledger_id = l, account_id = "A_BANCA",
                    category_id = Ids.scoped(l, "alimentari-spesa-supermercato"), amount = -centesimi, currency = "EUR",
                    amount_base = -centesimi, base_currency = "EUR", applied_rate = null, reference_rate = null,
                    entered_amount = null, entered_currency = null, direction = LineDirection.OUT.code,
                    line_note = null, sort_order = 0, updated_at = now, deleted_at = null, modified_by = null,
                )
            )
        }
        c.store.invalida()
    }

    @AfterTest
    fun tearDown() {
        file.delete()
    }

    @Test
    fun `la home si apre e mostra le uscite`() = runComposeUiTest {
        setContent { TemaMyBudget { GuscioDiProva(c) } }
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Spesa supermercato").fetchSemanticsNodes().isNotEmpty() || onAllNodesWithText("Alimentari").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun `la panoramica mostra gli indicatori e gli ultimi movimenti`() = runComposeUiTest {
        setContent { TemaMyBudget { GuscioDiProva(c) } }
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithContentDescription("Periodo precedente").fetchSemanticsNodes().isNotEmpty() }
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Spesa Conad").fetchSemanticsNodes().isNotEmpty() }
        kotlin.test.assertTrue(onAllNodesWithText("35,40 €").fetchSemanticsNodes().isNotEmpty())
        onNodeWithText("Spesa Conad").performScrollTo().performClick()
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Modifica movimento").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun `dalla home si passa alla griglia e si apre il giroconto`() = runComposeUiTest {
        setContent { TemaMyBudget { GuscioDiProva(c) } }
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Uscite").fetchSemanticsNodes().isNotEmpty() }
        voce("Movimenti").performClick()
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Inserimento rapido").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Inserimento rapido").performClick()
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Incolla da Excel").fetchSemanticsNodes().isNotEmpty() }
        // Le righe del periodo sono testo, e quella vuota in fondo è già in modifica.
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Spesa Conad").fetchSemanticsNodes().isNotEmpty() }
        onAllNodesWithText("Giroconto").onFirst().performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Servono").fetchSemanticsNodes().isEmpty() && onAllNodesWithText("Da").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun `la griglia apre una riga in modifica con un clic`() = runComposeUiTest {
        setContent { TemaMyBudget { GuscioDiProva(c) } }
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Uscite").fetchSemanticsNodes().isNotEmpty() }
        voce("Movimenti").performClick()
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Inserimento rapido").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Inserimento rapido").performClick()
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Caffè").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Caffè").performClick()
        // In modifica la riga mostra i pulsanti Salva: uno per la riga nuova e uno per questa.
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Salva").fetchSemanticsNodes().size >= 2 }
    }

    @Test
    fun `ogni sezione dell'app si apre senza errori`() = runComposeUiTest {
        setContent { TemaMyBudget { GuscioDiProva(c) } }
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Uscite").fetchSemanticsNodes().isNotEmpty() }
        // Una composizione che va in crash lancia durante l'attesa: basta aprirle tutte
        // e lasciare il tempo alle letture in sottofondo di finire.
        // Le voci del menu comune ad Android e Windows, e la ricerca dentro Movimenti.
        (it.mybudget.ui.SezioneMenu.entries.map { it.titolo } + "Movimenti" + "Inserimento rapido" + "Home").forEach { nome ->
            // La barra laterale scorre: le ultime voci possono stare sotto il bordo.
            voce(nome).performClick()
            waitForIdle()
            Thread.sleep(700)
            waitForIdle()
        }
        // E le schede delle Impostazioni.
        voce("Impostazioni").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("Aspetto").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Aspetto").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("Tema dell'applicazione").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Dati e backup").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("Backup e ripristino").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Notifiche").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("Notifiche su questo computer").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Sicurezza").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("Blocca con Windows Hello").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Movimenti e home").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("Panoramica").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Avanzate").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("Ricominciare da capo").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Account e sincronizzazione").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("Account").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun `l'elenco movimenti mostra il dettaglio della riga scelta e ordina per importo`() = runComposeUiTest {
        setContent { TemaMyBudget { GuscioDiProva(c) } }
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Uscite").fetchSemanticsNodes().isNotEmpty() }
        voce("Movimenti").performClick()
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Spesa Conad").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("2 movimenti").assertExists()
        onNodeWithText("Caffè").performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Modifica (Invio)").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Importo").performClick()
        // Il testo cercato filtra la tabella.
        onAllNodes(hasSetTextAction())[0].performTextInput("conad")
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("1 movimento").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun `un rimborso solo chiude piu' crediti spuntati`() = runComposeUiTest {
        val persona = (c.claims.createPerson(it.mybudget.core.claim.PersonDraft(name = "Anna")) as it.mybudget.core.claim.ClaimResult.Saved).id
        listOf("Cena" to 3_000L, "Taxi" to 1_200L).forEach { (nota, centesimi) ->
            val id = (c.transazioni.save(
                it.mybudget.core.txn.TransactionDraft(
                    kind = TxnKind.EXPENSE, date = it.mybudget.core.home.oggi(), note = nota,
                    lines = listOf(it.mybudget.core.txn.LineDraft("A_BANCA", Ids.scoped(c.ledgerId, "alimentari-spesa-supermercato"), amount = -centesimi)),
                )
            ) as it.mybudget.core.txn.SaveResult.Saved).id
            val riga = c.db.txnQueries.selectLinesOfTxn(id).executeAsList().first().id
            c.claims.setClaimsOnLine(riga, listOf(it.mybudget.core.claim.DebitoreQuota(persona, centesimi)), it.mybudget.core.home.oggi(), "EUR")
        }
        setContent { TemaMyBudget { GuscioDiProva(c) } }
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Uscite").fetchSemanticsNodes().isNotEmpty() }
        voce("Crediti").performClick()
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Seleziona gli aperti (2)").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Seleziona gli aperti (2)").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("Registra rimborso").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Registra rimborso").performClick()
        // Il dialogo propone la somma dei due debiti: 42 euro.
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("Registra entrata").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Registra entrata").performClick()
        waitUntil(timeoutMillis = 15_000) { c.claims.claims().none { it.isOpen } }
        kotlin.test.assertEquals(2, c.claims.claims().size)
    }

    @Test
    fun `dalla home si spuntano piu' movimenti e si eliminano insieme`() = runComposeUiTest {
        setContent { TemaMyBudget { GuscioDiProva(c) } }
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Per categoria").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Per categoria").performClick()
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Seleziona tutti (2)").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Seleziona tutti (2)").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("Elimina (2)").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Elimina (2)").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("Elimina tutti").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Elimina tutti").performClick()
        waitUntil(timeoutMillis = 15_000) { c.db.txnQueries.allLines(c.ledgerId).executeAsList().isEmpty() }
    }

    @Test
    fun `il nuovo movimento apre l'editor e accetta un importo`() = runComposeUiTest {
        setContent { TemaMyBudget { GuscioDiProva(c) } }
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Uscite").fetchSemanticsNodes().isNotEmpty() }
        voce("Nuovo movimento").performClick()
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Salva come modello").fetchSemanticsNodes().isNotEmpty() }
        onNode(hasSetTextAction() and hasText("Importo")).performTextInput("12,50")
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("12,50", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }
}


