package it.mybudget.core

import it.mybudget.core.sync.CursoreServer
import it.mybudget.core.sync.SyncCall
import it.mybudget.core.sync.SyncEntity
import it.mybudget.core.sync.SyncRecord
import it.mybudget.core.sync.SyncTransport

/** Un Firestore in memoria che sa solo rispondere alle letture, in ordine di id. */
class FintoServer(records: List<SyncRecord>) : SyncTransport {
    private val perCollezione = records.groupBy { it.entity }
        .mapValues { (_, rs) -> rs.sortedBy { it.id }.map { it.copy(serverAt = "t") } }

    var letture = 0
        private set

    override suspend fun scrivi(ledgerId: String, record: SyncRecord): SyncCall<Unit> =
        error("la verifica non deve scrivere sul server")

    override suspend fun cambiate(ledgerId: String, entity: SyncEntity, dopo: CursoreServer?, limite: Int): SyncCall<List<SyncRecord>> {
        val tutti = perCollezione[entity].orEmpty()
        val pagina = tutti.filter { dopo == null || it.id > dopo.id }.take(limite)
        letture += pagina.size
        return SyncCall.Ok(pagina)
    }
}
