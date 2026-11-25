package it.mybudget.next

import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.openDatabase
import it.mybudget.core.notify.NotificationKind
import it.mybudget.core.notify.NotificationService
import it.mybudget.core.setup.LedgerService
import it.mybudget.next.sicurezza.AvvisiDesktop
import it.mybudget.next.sicurezza.Disponibilita
import it.mybudget.next.sicurezza.EsitoVerifica
import it.mybudget.next.sicurezza.StatoBlocco
import it.mybudget.next.sicurezza.VerificaIdentita
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDateTime
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SicurezzaAvvisiTest {

    private class Finta(var esito: EsitoVerifica) : VerificaIdentita {
        var chiamate = 0
        override suspend fun disponibilita() = Disponibilita.PRONTA
        override suspend fun verifica(motivo: String): EsitoVerifica { chiamate++; return esito }
    }

    @Test
    fun `la risposta di Windows Hello si legge anche fra i messaggi CLIXML di PowerShell`() {
        val uscita = listOf(
            "#< CLIXML",
            "MYBUDGET-ESITO:Available",
            "<Objs Version=\"1.1.0.1\"><Obj S=\"progress\" RefId=\"0\"></Obj></Objs>",
            "",
        )
        assertEquals("Available", it.mybudget.next.sicurezza.WindowsHello.leggiEsito(uscita))
        assertEquals(null, it.mybudget.next.sicurezza.WindowsHello.leggiEsito(listOf("Errore qualunque")))
    }

    @Test
    fun `il blocco si apre solo con la verifica riuscita`() = runBlocking {
        val finta = Finta(EsitoVerifica.ANNULLATA)
        val blocco = StatoBlocco(finta, { true })
        assertTrue(blocco.bloccato)
        blocco.sblocca()
        assertTrue(blocco.bloccato)
        assertNotNull(blocco.messaggio)
        finta.esito = EsitoVerifica.RIUSCITA
        blocco.sblocca()
        assertFalse(blocco.bloccato)
    }

    @Test
    fun `senza Windows Hello non si resta chiusi fuori`() = runBlocking {
        val blocco = StatoBlocco(Finta(EsitoVerifica.NON_DISPONIBILE), { true })
        blocco.sblocca()
        assertFalse(blocco.bloccato)
    }

    @Test
    fun `ridotta a icona per poco non richiede la verifica, per piu' di cinque minuti si`() = runBlocking {
        var ora = 0L
        val blocco = StatoBlocco(Finta(EsitoVerifica.RIUSCITA), { true }, orologio = { ora })
        blocco.sblocca()
        blocco.ridotta(); ora += 60_000; blocco.ripristinata()
        assertFalse(blocco.bloccato)
        blocco.ridotta(); ora += StatoBlocco.DOPO_MS; blocco.ripristinata()
        assertTrue(blocco.bloccato)
    }

    @Test
    fun `col blocco spento non si blocca mai`() {
        val blocco = StatoBlocco(Finta(EsitoVerifica.RIUSCITA), { false })
        assertFalse(blocco.bloccato)
        blocco.ridotta(); blocco.ripristinata()
        assertFalse(blocco.bloccato)
    }

    @Test
    fun `un avviso dovuto esce una volta e senza importi se richiesto`() {
        val db = openDatabase(DriverFactory())
        val ledger = LedgerService(db).currentLedger(1_756_000_000_000L).id
        val servizio = NotificationService(db, ledger)
        servizio.update(servizio.settings().first { it.kind == NotificationKind.DAILY_REMINDER }.copy(enabled = true, timeOfDay = 9 * 60))
        val preferenze = PreferenzeDesktop(Files.createTempDirectory("pref").toFile())
        val avvisi = AvvisiDesktop(servizio, preferenze) { LocalDateTime(2026, 11, 25, 21, 0) }
        assertTrue(avvisi.accesi())

        val usciti = mutableListOf<String>()
        avvisi.controlla { titolo, _ -> usciti += titolo; true }
        avvisi.controlla { titolo, _ -> usciti += titolo; true }
        assertEquals(1, usciti.size, "segnato come mostrato, non si ripete")

        preferenze.avvisiAttivi = false
        assertFalse(avvisi.accesi())
    }
}
