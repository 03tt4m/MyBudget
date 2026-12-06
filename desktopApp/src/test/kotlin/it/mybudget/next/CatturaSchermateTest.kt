package it.mybudget.next

import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runDesktopComposeUiTest
import it.mybudget.core.Ids
import it.mybudget.core.account.AccountDraft
import it.mybudget.core.account.OpeningBalance
import it.mybudget.core.home.oggi
import it.mybudget.core.model.TxnKind
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.next.sync.StatoSync
import it.mybudget.next.ui.AspettoSistema
import it.mybudget.next.ui.Guscio
import it.mybudget.next.ui.TemaMyBudget
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.minus
import java.io.File
import javax.imageio.ImageIO
import kotlin.random.Random
import kotlin.test.Test

/**
 * Non una prova: fotografa le schermate principali con dati di esempio, per
 * guardare il disegno senza un Windows sotto mano. Parte solo con la
 * variabile MYBUDGET_CATTURE (la cartella dove salvare i PNG); il tema scuro
 * con MYBUDGET_CATTURE_TEMA=SCURO.
 */
@OptIn(ExperimentalTestApi::class)
class CatturaSchermateTest {

    @Test
    fun fotografa() {
        val cartella = System.getenv("MYBUDGET_CATTURE")?.let(::File) ?: return
        cartella.mkdirs()
        val file = File.createTempFile("mybudget-catture", ".db")
        val c = contenitoreDiProva(file)
        popola(c)
        val scuro = System.getenv("MYBUDGET_CATTURE_TEMA") == "SCURO"

        runDesktopComposeUiTest((System.getenv("MYBUDGET_CATTURE_LARGHEZZA") ?: "1360").toInt(), 860) {
            setContent {
                TemaMyBudget(if (scuro) TemaDesktop.SCURO else TemaDesktop.CHIARO, false, System.getenv("MYBUDGET_CATTURE_COLORE") ?: "#1E3A8A", AspettoSistema(), stile = it.mybudget.ui.StileGrafico.da(System.getenv("MYBUDGET_CATTURE_STILE"))) {
                    val scope = rememberCoroutineScope()
                    val sync = remember { StatoSync(c, scope) }
                    val preferenze = remember { PreferenzeDesktop(c.cartellaDati) }
                    androidx.compose.material3.Surface {
                        Guscio(
                            contenitore = c, sync = sync, email = "demo@example.com", preferenze = preferenze, sistema = AspettoSistema(),
                            onPreferenzeCambiate = {}, onAccedi = {}, onEsci = {},
                        )
                    }
                }
            }
            waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Uscite").fetchSemanticsNodes().isNotEmpty() }
            val voci = (System.getenv("MYBUDGET_CATTURE_VOCI") ?: "Home,Movimenti,Statistiche,Conti").split(",")
            voci.forEach { nome ->
                // "Nuovo" apre l'editor di un movimento invece di una voce del menu.
                when (nome) {
                    "Nuovo" -> onAllNodesWithText("Nuovo movimento").onFirst().performClick()
                    "Rapido" -> { voce("Movimenti").performClick(); waitForIdle(); onAllNodesWithText("Inserimento rapido").onFirst().performClick() }
                    else -> voce(nome).performClick()
                }
                waitForIdle(); Thread.sleep(1_200); waitForIdle()
                ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", File(cartella, "${nome.lowercase()}${if (scuro) "-scuro" else ""}.png"))
            }
        }
        file.delete()
    }

    private fun popola(c: Contenitore) {
        val l = c.ledgerId
        val oggi = oggi()
        val conti = listOf("Conto corrente" to "bank", "Carta prepagata" to "prepaid", "Contanti" to "cash").mapNotNull { (nome, tipo) ->
            (c.conti.create(AccountDraft(name = nome, typeId = Ids.scoped(l, tipo)), OpeningBalance.Declared(250_000, oggi.minus(DatePeriod(months = 7))))
                as? it.mybudget.core.account.AccountResult.Saved)?.id
        }
        val spese = c.db.categoryQueries.selectAllCategories(l).executeAsList().filter { it.kind == "expense" && it.parent_id != null }.take(14)
        val entrata = c.db.categoryQueries.selectAllCategories(l).executeAsList().first { it.kind == "income" && it.parent_id != null }
        val note = listOf("Conad", "Esselunga", "Benzina", "Bolletta luce", "Farmacia", "Cena fuori", "Abbonamento", "Treno", "Libri", "Palestra")
        val r = Random(7)
        for (giorni in 0 until 180) {
            val data = oggi.minus(DatePeriod(days = giorni))
            if (data.day == 27) c.transazioni.save(TransactionDraft(kind = TxnKind.INCOME, date = data, note = "Stipendio", lines = listOf(LineDraft(conti[0], entrata.id, amount = 185_000))))
            repeat(r.nextInt(0, 3)) {
                c.transazioni.save(
                    TransactionDraft(
                        kind = TxnKind.EXPENSE, date = data, note = note[r.nextInt(note.size)],
                        lines = listOf(LineDraft(conti[r.nextInt(conti.size)], spese[r.nextInt(spese.size)].id, amount = -r.nextLong(250, 9_000))),
                    )
                )
            }
        }
        // Due ricorrenti, per vedere la tabella.
        listOf(Triple("Affitto", 65_000L, 1), Triple("Palestra", 4_500L, 15)).forEach { (nome, importo, giorno) ->
            c.ricorrenze.save(
                it.mybudget.core.recurrence.RecurrenceDraft(
                    name = nome,
                    template = it.mybudget.core.recurrence.RecurrenceTemplate(
                        kind = TxnKind.EXPENSE.code, note = nome, accountId = conti[0], categoryId = spese[0].id, amount = importo,
                    ),
                    rule = it.mybudget.core.recurrence.RecurrenceRule(it.mybudget.core.recurrence.Frequenza.MENSILE, giornoDelMese = giorno),
                    startDate = oggi.minus(DatePeriod(months = 2)),
                )
            )
        }
        // Qualche credito, per vedere la schermata Crediti piena.
        val persone = listOf("Sabrina", "Marco").map { nome -> (c.claims.createPerson(it.mybudget.core.claim.PersonDraft(name = nome)) as it.mybudget.core.claim.ClaimResult.Saved).id }
        val righeSpesa = c.db.txnQueries.allLines(l).executeAsList().filter { it.amount < 0 }.sortedByDescending { it.txnDate }.take(6)
        righeSpesa.forEachIndexed { i, r ->
            val data = kotlinx.datetime.LocalDate.fromEpochDays(r.txnDate.toInt())
            val id = (c.claims.setClaimOnLine(r.lineId, persone[i % 2], -r.amount / 2, data) as it.mybudget.core.claim.ClaimResult.Saved).id
            if (i == 4) c.claims.settle(id, -r.amount / 2, oggi)
            if (i == 3) c.claims.settle(id, -r.amount / 4, oggi)
        }
        c.store.invalida()
    }
}
