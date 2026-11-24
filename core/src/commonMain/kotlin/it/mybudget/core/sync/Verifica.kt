package it.mybudget.core.sync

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
    private val lotto: Int = 300,
) {

    suspend fun verifica(): SyncCall<RapportoVerifica> {
        val esiti = adattatori.map { adattatore ->
            val remoti = when (val r = tuttiSulServer(adattatore.entity)) {
                is SyncCall.Ok -> r.value
                is SyncCall.Errore -> return r
            }
            confronta(adattatore, remoti)
        }
        return SyncCall.Ok(RapportoVerifica(esiti))
    }

    private suspend fun tuttiSulServer(entity: SyncEntity): SyncCall<List<SyncRecord>> {
        val tutti = mutableListOf<SyncRecord>()
        var cursore: CursoreServer? = null
        while (true) {
            val pagina = when (val r = transport.cambiate(ledgerId, entity, cursore, lotto)) {
                is SyncCall.Ok -> r.value
                is SyncCall.Errore -> return r
            }
            tutti += pagina
            val ultimo = pagina.lastOrNull() ?: break
            if (pagina.size < lotto) break
            cursore = ultimo.serverAt?.let { CursoreServer(it, ultimo.id) } ?: break
        }
        return SyncCall.Ok(tutti)
    }

    private fun tuttiInLocale(adattatore: SyncAdapter): List<SyncRecord> {
        val tutti = mutableListOf<SyncRecord>()
        var dopo = Posizione.dallInizio
        while (true) {
            val pagina = adattatore.cambiate(dopo, lotto)
            tutti += pagina
            val ultimo = pagina.lastOrNull() ?: break
            if (pagina.size < lotto) break
            dopo = Posizione(ultimo.updatedAt, ultimo.id)
        }
        return tutti
    }

    private fun confronta(adattatore: SyncAdapter, remoti: List<SyncRecord>): EsitoCollezione {
        val locali = tuttiInLocale(adattatore).associateBy { it.id }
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
                    is SyncValue.Elenco -> v.values.map { normalizza(it) }.sortedBy { it["id"].toString() }
                    else -> v
                }
            }.toSortedMap()
    }
}
