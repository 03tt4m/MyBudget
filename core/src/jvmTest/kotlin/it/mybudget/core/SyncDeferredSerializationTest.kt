package it.mybudget.core

import it.mybudget.core.sync.SyncEntity
import it.mybudget.core.sync.SyncRecord
import it.mybudget.core.sync.SyncRecordDto
import it.mybudget.core.sync.SyncValue
import it.mybudget.core.sync.aDto
import it.mybudget.core.sync.aRecord
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Prova diretta e isolata del giro completo JSON che [differisci] usa per
 * mettere da parte un record - qui in particolare un movimento, che a
 * differenza di un credito ha un campo `Elenco` innestato (le righe, i tag).
 * Nessun test di SyncEngine aveva mai differito un movimento vero: solo
 * record fatti di semplici stringhe/numeri.
 */
class SyncDeferredSerializationTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `un movimento con righe e tag sopravvive al giro JSON di un differito`() {
        val originale = SyncRecord(
            entity = SyncEntity.TRANSACTION,
            id = "txn-1",
            updatedAt = 1_756_000_000_000L,
            deleted = false,
            fields = mapOf(
                "kind" to SyncValue.Testo("expense"),
                "txn_date" to SyncValue.Numero(20_000),
                "note" to SyncValue.Testo("Cena"),
                "person_id" to SyncValue.Niente,
                "lines" to SyncValue.Elenco(
                    listOf(
                        mapOf(
                            "id" to SyncValue.Testo("riga-1"),
                            "account_id" to SyncValue.Testo("conto-1"),
                            "amount" to SyncValue.Numero(-6_000),
                            "currency" to SyncValue.Testo("EUR"),
                            "amount_base" to SyncValue.Numero(-6_000),
                            "applied_rate" to SyncValue.Decimale(1.0),
                            "direction" to SyncValue.Testo("out"),
                        )
                    )
                ),
                "tags" to SyncValue.Elenco(
                    listOf(mapOf("tag_id" to SyncValue.Testo("tag-1")))
                ),
            ),
            serverAt = "2026-08-28T00:00:000000001Z",
        )

        val testo = json.encodeToString(SyncRecordDto.serializer(), originale.aDto())
        val ricostruito = json.decodeFromString(SyncRecordDto.serializer(), testo).aRecord()

        assertEquals(originale, ricostruito, "il record deve tornare identico dopo il giro JSON")
    }
}
