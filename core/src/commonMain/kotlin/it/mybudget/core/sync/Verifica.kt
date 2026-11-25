package it.mybudget.core.sync

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Quanto la copia locale e quella su Firestore coincidono, collezione per
 * collezione.
 *
 * Solo lettura, da tutte e due le parti: non scrive niente ne' sul server ne'
 * nel database, e non sposta i segnalibri della sincronizzazione. Serve a
 * rispondere con un numero a "ho perso qualcosa?", invece di fidarsi.
 *
 * Costa una lettura Firestore per documento (con il registro di oggi circa
 * tremila): sul piano gratuito ne restano decine di migliaia al giorno.
 */
data class EsitoCollezione(
    val collezione: String,
    val sulServer: Int,
    val inLocale: Int,
    /** Sul server ma non qui: la prossima sincronizzazione dovrebbe portarli. */
    val mancantiInLocale: List<String>,
    /** Qui ma non sul server: in coda, o mai partiti. */
    val mancantiSulServer: List<String>,
    /** In tutti e due i posti, ma con contenuto diverso. */
    val diversi: List<String>,
) {
    val allineata: Boolean get() = mancantiInLocale.isEmpty() && mancantiSulServer.isEmpty() && diversi.isEmpty()
}

data class RapportoVerifica(val collezioni: List<EsitoCollezione>) {
    val allineato: Boolean get() = collezioni.all { it.allineata }
    val documentiSulServer: Int get() = collezioni.sumOf { it.sulServer }
}

class VerificaAllineamento(
    private val transport: SyncTransport,
    private val adattatori: List<SyncAdapter>,
    private val ledgerId: String,
    /**
     * L'ultimo svuotamento onorato: i documenti precedenti restano sul server
     * ma la sincronizzazione li ignora apposta, quindi non sono differenze.
     */
    private val wipedAt: Long = 0L,
    private val lotto: Int = 300,
) {

    /** Le collezioni si leggono in parallelo: il tempo e' quello della piu' lunga. */
    suspend fun verifica(): SyncCall<RapportoVerifica> = coroutineScope {
        val letture = adattatori.map { adattatore ->
            async { adattatore to transport.pagine(ledgerId, adattatore.entity, null, lotto) }
        }
        val esiti = letture.awaitAll().map { (adattatore, letto) ->
            when (letto) {
                is SyncCall.Ok -> confronta(adattatore, letto.value.flatten().filter { it.updatedAt > wipedAt })
                is SyncCall.Errore -> return@coroutineScope letto
            }
        }
        SyncCall.Ok(RapportoVerifica(esiti))
    }

    private fun confronta(adattatore: SyncAdapter, remoti: List<SyncRecord>): EsitoCollezione {
        val locali = adattatore.tutte(lotto).associateBy { it.id }
        val perId = remoti.associateBy { it.id }
        val diversi = perId.values.filter { r -> locali[r.id]?.let { !uguali(it, r) } ?: false }.map { it.id }
        return EsitoCollezione(
            collezione = adattatore.entity.collection,
            sulServer = perId.size,
            inLocale = locali.size,
            mancantiInLocale = (perId.keys - locali.keys).sorted(),
            mancantiSulServer = (locali.keys - perId.keys).sorted(),
            diversi = diversi.sorted(),
        )
    }

    companion object {
        /**
         * `import_batch_id` resta solo sul dispositivo che ha importato (vedi
         * TransactionAdapter): non e' una differenza.
         */
        private val SOLO_LOCALI = setOf("import_batch_id")

        /**
         * Lo stesso contenuto, a meno di quello che non conta: un campo assente
         * e uno nullo sono la stessa cosa, e l'ordine delle righe di un
         * movimento no.
         */
        fun uguali(a: SyncRecord, b: SyncRecord): Boolean =
            a.updatedAt == b.updatedAt && a.deleted == b.deleted && normalizza(a.fields) == normalizza(b.fields)

        private fun normalizza(campi: Map<String, SyncValue>): Map<String, Any> =
            (campi - SOLO_LOCALI).filterValues { it != SyncValue.Niente }.mapValues { (_, v) ->
                when (v) {
                    // Ordinate per tutto il contenuto e non per "id": i tag di un
                    // movimento non ce l'hanno, e un ordine diverso fra server e
                    // locale li faceva sembrare diversi.
                    is SyncValue.Elenco -> v.values.map { normalizza(it) }.sortedBy { it.toString() }
                    else -> v
                }
            }.toSortedMap()
    }
}
