package it.mybudget.core

import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.openDatabase
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.sync.AdattatoreCategorie
import it.mybudget.core.sync.RapportoVerifica
import it.mybudget.core.sync.SyncCall
import it.mybudget.core.sync.SyncEntity
import it.mybudget.core.sync.SyncRecord
import it.mybudget.core.sync.SyncValue
import it.mybudget.core.sync.VerificaAllineamento
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VerificaTest {

    private val now = 1_756_000_000_000L

    private fun categoria(id: String, nome: String = id, updatedAt: Long = now) = SyncRecord(
        entity = SyncEntity.CATEGORY, id = id, updatedAt = updatedAt, deleted = false,
        fields = mapOf(
            "parent_id" to SyncValue.Niente, "name" to SyncValue.Testo(nome), "kind" to SyncValue.Testo("expense"),
            "archived" to SyncValue.Numero(0), "sort_order" to SyncValue.Numero(0),
        ),
    )

    @Test
    fun `trova chi manca da una parte, dall'altra e chi e' diverso`() = runTest {
        val db = openDatabase(DriverFactory())
        val ledgerId = LedgerService(db).currentLedger(now).id
        val adattatore = AdattatoreCategorie(db, ledgerId)
        // Si parte da un registro gia' pieno di categorie predefinite: sul
        // "server" mettiamo esattamente quelle, piu' le differenze da trovare.
        val predefinite = generateSequence(adattatore.cambiate(it.mybudget.core.sync.Posizione.dallInizio, 1000)) { null }.first()

        listOf(categoria("uguale"), categoria("diversa")).forEach { adattatore.scrivi(it) }
        adattatore.scrivi(categoria("solo-qui"))
        val server = FintoServer(
            predefinite + listOf(categoria("uguale"), categoria("diversa", nome = "Altro nome"), categoria("solo-la"))
        )

        val esito = VerificaAllineamento(server, listOf(adattatore), ledgerId, lotto = 7).verifica()
        val rapporto = (esito as SyncCall.Ok<RapportoVerifica>).value
        val c = rapporto.collezioni.single()

        assertFalse(rapporto.allineato)
        assertEquals(listOf("solo-la"), c.mancantiInLocale)
        assertEquals(listOf("solo-qui"), c.mancantiSulServer)
        assertEquals(listOf("diversa"), c.diversi)
        assertEquals(predefinite.size + 3, c.sulServer, "con lotti da 7 deve aver letto tutte le pagine")
    }

    @Test
    fun `due copie identiche risultano allineate`() = runTest {
        val db = openDatabase(DriverFactory())
        val ledgerId = LedgerService(db).currentLedger(now).id
        val adattatore = AdattatoreCategorie(db, ledgerId)
        val tutte = adattatore.cambiate(it.mybudget.core.sync.Posizione.dallInizio, 1000)

        val esito = VerificaAllineamento(FintoServer(tutte), listOf(adattatore), ledgerId).verifica()

        assertTrue((esito as SyncCall.Ok<RapportoVerifica>).value.allineato)
    }

    @Test
    fun `i documenti precedenti a uno svuotamento non sono differenze`() = runTest {
        val db = openDatabase(DriverFactory())
        val ledgerId = LedgerService(db).currentLedger(now).id
        val adattatore = AdattatoreCategorie(db, ledgerId)
        val tutte = adattatore.cambiate(it.mybudget.core.sync.Posizione.dallInizio, 1000)
        val vecchia = categoria("di-prima-dello-svuotamento", updatedAt = now - 10)

        val esito = VerificaAllineamento(FintoServer(tutte + vecchia), listOf(adattatore), ledgerId, wipedAt = now - 1).verifica()

        assertTrue((esito as SyncCall.Ok<RapportoVerifica>).value.allineato)
    }

    @Test
    fun `l'ordine dei tag di un movimento non conta`() {
        fun movimento(vararg tag: String) = SyncRecord(
            entity = SyncEntity.TRANSACTION, id = "t", updatedAt = now, deleted = false,
            fields = mapOf("tags" to SyncValue.Elenco(tag.map { mapOf("tag_id" to SyncValue.Testo(it)) })),
        )
        assertTrue(VerificaAllineamento.uguali(movimento("b", "a"), movimento("a", "b")))
    }
}

