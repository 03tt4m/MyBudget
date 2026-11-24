package it.mybudget.next

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import it.mybudget.next.ui.TemaMyBudget
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test

/**
 * Misure sui dati reali: partono solo se `MYBUDGET_DB_COPIA` punta a una
 * copia del database, e scrivono i tempi sull'uscita standard (righe MISURA).
 *
 * Misurano il lavoro di composizione e di calcolo, non il disegno su schermo:
 * nel test non c'è una GPU. Dicono se un'interazione costa quaranta
 * millisecondi o quattrocento, non quanti fotogrammi al secondo si vedono.
 */
@OptIn(ExperimentalTestApi::class)
class MisureTest {
    private fun ms(da: Long) = (System.nanoTime() - da) / 1_000_000

    @Test
    fun `avvio e interazioni principali sui dati reali`() {
        val copia = System.getenv("MYBUDGET_DB_COPIA") ?: return
        val lavoro = File.createTempFile("misure", ".db").also { File(copia).copyTo(it, overwrite = true) }

        val t0 = System.nanoTime()
        val c = contenitoreDiProva(lavoro)
        println("MISURA apertura database e servizi: ${ms(t0)} ms")

        val t1 = System.nanoTime()
        runBlocking { while (!c.store.caricato.value) kotlinx.coroutines.delay(5) }
        println("MISURA prima lettura del registro (${c.store.snapshot.value.righe.size} righe): ${ms(t1)} ms")

        runComposeUiTest {
            val t2 = System.nanoTime()
            setContent { TemaMyBudget { GuscioDiProva(c) } }
            waitUntil(timeoutMillis = 30_000) { onAllNodesWithText("Uscite").fetchSemanticsNodes().isNotEmpty() }
            waitForIdle()
            println("MISURA home pronta dalla composizione: ${ms(t2)} ms")

            // Aspetta che lo schermo smetta di cambiare: i dati caricati in sottofondo
            // arrivano dopo la composizione, e senza questo si misura solo la metà.
            fun stabile() {
                waitForIdle()
                var ultimo = ""; var uguali = 0
                val limite = System.nanoTime() + 15_000_000_000L
                while (uguali < 5 && System.nanoTime() < limite) {
                    Thread.sleep(20); waitForIdle()
                    val adesso = onRoot().printToString(Int.MAX_VALUE)
                    if (adesso == ultimo) uguali++ else { uguali = 0; ultimo = adesso }
                }
            }

            fun misura(nome: String, azione: () -> Unit) {
                azione(); stabile()
                val tempi = (1..3).map { val s = System.nanoTime(); azione(); stabile(); ms(s) }
                println("MISURA $nome: ${tempi.joinToString(" / ")} ms")
            }

            // Riferimento: un clic che non cambia niente. È il costo fisso del banco di prova
            // (un fotogramma di test più l'albero semantico), da togliere alle misure sotto.
            misura("riferimento, due clic su una voce già scelta") { onNodeWithText("Mese").performClick(); waitForIdle(); onNodeWithText("Mese").performClick() }
            misura("home: da Anno a Mese") { onNodeWithText("Anno").performClick(); waitForIdle(); onNodeWithText("Mese").performClick() }
            misura("home: Uscite -> Entrate -> Uscite") { onNodeWithText("Entrate").performClick(); waitForIdle(); onNodeWithText("Uscite").performClick() }
            onNodeWithText("Anno").performClick(); waitForIdle()
            misura("home (anno intero): Uscite -> Entrate -> Uscite") { onNodeWithText("Entrate").performClick(); waitForIdle(); onNodeWithText("Uscite").performClick() }

            val tg = System.nanoTime()
            onAllNodesWithText("Griglia")[0].performClick()
            waitUntil(timeoutMillis = 30_000) { onAllNodesWithText("Incolla da Excel").fetchSemanticsNodes().isNotEmpty() }
            waitForIdle()
            println("MISURA apertura griglia (periodo anno): ${ms(tg)} ms")

            val te = System.nanoTime()
            onNodeWithContentDescription("Nuovo movimento").performClick()
            // (via il pulsante della barra: comprende il cambio di schermata)
            waitUntil(timeoutMillis = 30_000) { onAllNodesWithText("Salva (Invio)").fetchSemanticsNodes().isNotEmpty() }
            waitForIdle()
            println("MISURA apertura editor nuovo movimento: ${ms(te)} ms")
        }
        // Le stesse due schermate montate da sole, come nella misura della vecchia app.
        runComposeUiTest {
            val tg = System.nanoTime()
            setContent {
                TemaMyBudget {
                    it.mybudget.next.griglia.Griglia(
                        contenitore = c,
                        stato = it.mybudget.next.griglia.StatoGriglia().also { s -> s.periodo = it.mybudget.core.home.PeriodSelection.Calendar(it.mybudget.core.home.Period.YEAR) },
                        onApriEditor = {}, onModificato = {},
                    )
                }
            }
            waitUntil(timeoutMillis = 60_000) { onAllNodesWithText("Incolla da Excel").fetchSemanticsNodes().isNotEmpty() }
            waitForIdle()
            println("MISURA griglia da sola (anno): ${ms(tg)} ms")
        }
        runComposeUiTest {
            val te = System.nanoTime()
            setContent {
                TemaMyBudget {
                    it.mybudget.next.editor.Editor(c, null, it.mybudget.core.model.TxnKind.EXPENSE, it.mybudget.core.home.oggi(), onChiudi = {})
                }
            }
            waitUntil(timeoutMillis = 60_000) { onAllNodesWithText("Salva (Invio)").fetchSemanticsNodes().isNotEmpty() }
            waitForIdle()
            println("MISURA editor da solo: ${ms(te)} ms")
        }
        lavoro.delete()
    }
}


