package it.mybudget.core

import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.openDatabase
import it.mybudget.core.setup.Bootstrap
import it.mybudget.core.sync.SyncRecord
import it.mybudget.core.sync.SyncValue
import it.mybudget.core.sync.tuttiGliAdattatori
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Il registro vero, preso da Firestore, deve attraversare gli adattatori senza
 * perdere niente.
 *
 * E' la rete di sicurezza della riprogettazione: lo schema su Firestore e'
 * congelato, e qualunque cosa si cambi nel client deve continuare a leggere i
 * documenti che ci sono e a riscriverli identici. Qui ogni documento
 * dell'export entra in un database vuoto con `scrivi` e ne esce con `leggi`:
 * un campo che non torna uguale e' un campo che la prossima sincronizzazione
 * avrebbe cambiato sul server.
 *
 * I dati sono personali e non stanno nella repository. Il file e' quello
 * prodotto da `firestore_export.py`, indicato con la variabile d'ambiente
 * `MYBUDGET_EXPORT`; senza, la prova non fa niente, come quella sullo storico.
 */
class ExportRealeRoundTripTest {

    private val export = System.getenv("MYBUDGET_EXPORT")?.let(::File)
    private val schema by lazy { SchemaCongelato.carica() }

    @Test
    fun ogniDocumentoTornaIdentico() {
        val file = export?.takeIf { it.isFile } ?: return
        val radice = Json.parseToJsonElement(file.readText()).jsonObject
        val ledgers = radice["ledgers"]?.jsonObject ?: fail("export senza ledgers")

        ledgers.forEach { (ledgerId, nodo) -> verificaRegistro(ledgerId, nodo.jsonObject) }
    }

    private fun verificaRegistro(ledgerId: String, nodo: JsonObject) {
        val db = openDatabase(DriverFactory())
        Bootstrap(db).createLedgerIfMissing(
            ledgerId = ledgerId, name = "Prova", ownerUid = "uid", now = 0L, seedDefaults = false,
        )
        val collezioni = nodo["__collections__"]?.jsonObject ?: return
        val adattatori = tuttiGliAdattatori(db, ledgerId)

        // Stesso ordine della sincronizzazione vera: prima le cose a cui le altre puntano.
        val attesi = adattatori.associateWith { adattatore ->
            collezioni[adattatore.entity.collection]?.jsonObject.orEmpty()
                .map { (id, doc) -> record(adattatore.entity, decodificaId(id), doc.jsonObject) }
        }

        // Un record che punta a qualcosa non ancora scritto torna false: si riprova,
        // come fa il motore, finche' non ne resta nessuno o non si avanza piu'.
        var inAttesa = attesi.flatMap { (a, rs) -> rs.map { a to it } }
        while (inAttesa.isNotEmpty()) {
            val rimasti = inAttesa.filterNot { (a, r) -> a.scrivi(r) }
            if (rimasti.size == inAttesa.size) {
                fail("$ledgerId: ${rimasti.size} documenti non scrivibili, es. ${rimasti.first().second.id}")
            }
            inAttesa = rimasti
        }

        var confrontati = 0
        val violazioni = mutableListOf<String>()
        attesi.forEach { (adattatore, records) ->
            records.forEach { atteso ->
                val letto = adattatore.leggi(atteso.id)
                    ?: fail("${adattatore.entity.collection}/${atteso.id} non rileggibile")
                val dove = "${adattatore.entity.collection}/${atteso.id}"
                assertEquals(atteso.updatedAt, letto.updatedAt, "$dove updated_at")
                assertEquals(atteso.deleted, letto.deleted, "$dove deleted")
                assertEquals(normalizza(atteso.fields - NON_SINCRONIZZATI), normalizza(letto.fields - NON_SINCRONIZZATI), dove)
                violazioni += contratto(adattatore.entity.collection, letto.fields)
                confrontati++
            }
        }
        assertTrue(confrontati > 0 || attesi.values.all { it.isEmpty() })
        assertTrue(violazioni.isEmpty(), "$ledgerId: il client scriverebbe fuori contratto: ${violazioni.distinct().take(10)}")

        // La verifica, con l'export a fare da server: dopo un giro completo il
        // registro locale deve risultare identico, collezione per collezione.
        val server = FintoServer(attesi.values.flatten())
        val rapporto = kotlinx.coroutines.runBlocking {
            it.mybudget.core.sync.VerificaAllineamento(server, adattatori, ledgerId).verifica()
        }
        val esito = (rapporto as it.mybudget.core.sync.SyncCall.Ok).value
        esito.collezioni.filterNot { it.allineata }.forEach {
            fail("$ledgerId/${it.collezione}: mancano qui ${it.mancantiInLocale.take(3)}, mancano la' ${it.mancantiSulServer.take(3)}, diversi ${it.diversi.take(3)}")
        }
    }

    /** Cio' che il client rispedirebbe deve stare nello schema congelato, righe comprese. */
    private fun contratto(collezione: String, campi: Map<String, SyncValue>): List<String> =
        schema.violazioni(collezione, campi) +
            (campi["lines"] as? SyncValue.Elenco)?.values.orEmpty().flatMap { schema.violazioni("$collezione.lines[]", it) }

    private fun record(entity: it.mybudget.core.sync.SyncEntity, id: String, doc: JsonObject): SyncRecord {
        val dati = doc["__data__"] as? JsonObject ?: fail("$id senza dati")
        val campi = dati.filterValues { !it.eTimestamp() }.mapValues { valore(it.value) }
        return SyncRecord(
            entity = entity,
            id = id,
            updatedAt = (campi["updated_at"] as? SyncValue.Numero)?.value ?: 0L,
            deleted = (campi["deleted"] as? SyncValue.Booleano)?.value ?: false,
            fields = campi - "updated_at" - "deleted",
        )
    }

    private companion object {
        /**
         * `import_batch_id` punta a `import_batch`, che non si sincronizza: resta
         * solo sul computer che ha importato, e altrove `TransactionAdapter` lo
         * lascia cadere per non violare la chiave esterna. E' una scelta nota,
         * non una perdita introdotta dal client: qui non si confronta.
         */
        val NON_SINCRONIZZATI = setOf("import_batch_id")
    }

    /** Come fa `FirestoreClient`: nei nomi dei documenti la barra diventa `--`. */
    private fun decodificaId(id: String) = id.replace("--", "/")

    private fun JsonElement.eTimestamp() = this is JsonObject && containsKey("__timestamp__")

    private fun valore(e: JsonElement): SyncValue = when {
        e is JsonNull -> SyncValue.Niente
        e is JsonArray -> SyncValue.Elenco(e.map { riga -> riga.jsonObject.mapValues { valore(it.value) } })
        e is JsonPrimitive && e.isString -> SyncValue.Testo(e.content)
        e is JsonPrimitive && e.booleanOrNull != null -> SyncValue.Booleano(e.booleanOrNull!!)
        e is JsonPrimitive && e.longOrNull != null -> SyncValue.Numero(e.longOrNull!!)
        e is JsonPrimitive -> SyncValue.Decimale(e.content.toDouble())
        else -> fail("valore non previsto: $e")
    }

    /**
     * Un campo assente e un campo nullo sono la stessa cosa per Firestore e per
     * gli adattatori; l'ordine delle righe di un movimento non conta, conta il
     * loro contenuto.
     */
    private fun normalizza(campi: Map<String, SyncValue>): Map<String, Any> =
        campi.filterValues { it != SyncValue.Niente }.mapValues { (_, v) ->
            when (v) {
                is SyncValue.Elenco -> v.values.map { normalizza(it) }.sortedBy { it["id"].toString() }
                else -> v
            }
        }.toSortedMap()
}
