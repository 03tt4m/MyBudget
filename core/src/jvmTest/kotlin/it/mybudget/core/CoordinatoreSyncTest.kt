package it.mybudget.core

import it.mybudget.core.sync.CoordinatoreSync
import it.mybudget.core.sync.SyncReport
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CoordinatoreSyncTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Test
    fun `due richieste insieme fanno un giro solo`() = runBlocking {
        val giri = AtomicInteger()
        val sblocca = CompletableDeferred<Unit>()
        val c = CoordinatoreSync(scope, orologio = { 1_000L }) { giri.incrementAndGet(); sblocca.await(); SyncReport(spedite = 3) }

        val a = async { c.sincronizza() }
        withTimeout(2_000) { while (!c.stato.value.inCorso) delay(5) }
        val b = async { c.sincronizza() }
        delay(50)
        sblocca.complete(Unit)

        assertEquals(3, a.await().spedite)
        assertEquals(3, b.await().spedite)
        assertEquals(1, giri.get())
        assertFalse(c.stato.value.inCorso)
        assertEquals(1_000L, c.stato.value.ultimaRiuscita)
    }

    @Test
    fun `forzare come base aspetta il giro in corso e poi ne fa uno suo`() = runBlocking {
        val forzati = mutableListOf<Boolean>()
        val sblocca = CompletableDeferred<Unit>()
        val c = CoordinatoreSync(scope) { forza -> synchronized(forzati) { forzati += forza }; if (!forza) sblocca.await(); SyncReport() }

        val a = async { c.sincronizza() }
        withTimeout(2_000) { while (!c.stato.value.inCorso) delay(5) }
        val b = async { c.sincronizza(forzaLocaleComeBase = true) }
        delay(50)
        assertEquals(listOf(false), synchronized(forzati) { forzati.toList() })
        sblocca.complete(Unit)
        a.await(); b.await()

        assertEquals(listOf(false, true), forzati)
    }

    @Test
    fun `un giro che lancia diventa un errore e non lascia l'indicatore acceso`() = runBlocking {
        var ricordata: Long? = null
        val c = CoordinatoreSync(scope, ultimaRiuscita = 500L, ricordaRiuscita = { ricordata = it }) { error("rete giu'") }

        val esito = c.sincronizza()

        assertEquals("rete giu'", esito.errore)
        assertFalse(c.stato.value.inCorso)
        assertEquals(500L, c.stato.value.ultimaRiuscita) // resta l'ultima buona
        assertNull(ricordata)
    }

    @Test
    fun `tante scritture di fila diventano un giro solo`() = runBlocking {
        val giri = AtomicInteger()
        val c = CoordinatoreSync(scope) { giri.incrementAndGet(); SyncReport() }

        repeat(8) { c.segnala(ritardoMs = 100); delay(10) }
        delay(400)

        assertEquals(1, giri.get())
        assertTrue(c.stato.value.ultimoEsito?.riuscita == true)
    }

    @Test
    fun `una scrittura durante un giro ne fa partire un altro alla fine`() = runBlocking {
        val giri = AtomicInteger()
        val sblocca = CompletableDeferred<Unit>()
        val c = CoordinatoreSync(scope) { if (giri.incrementAndGet() == 1) sblocca.await(); SyncReport() }

        val a = async { c.sincronizza() }
        withTimeout(2_000) { while (!c.stato.value.inCorso) delay(5) }
        c.segnala(ritardoMs = 10)
        delay(100)
        assertEquals(1, giri.get())
        sblocca.complete(Unit)
        a.await()
        withTimeout(2_000) { while (giri.get() < 2) delay(5) }

        assertEquals(2, giri.get())
    }
}
