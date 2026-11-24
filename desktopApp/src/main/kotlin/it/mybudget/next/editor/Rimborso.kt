package it.mybudget.next.editor

import it.mybudget.ui.*

import it.mybudget.ui.leggiImporto

/** Come si divide una spesa fra chi deve rimborsarla. */
enum class ModalitaRipartizione(val etichetta: String) {
    IMPORTO("Per importo"),
    QUOTE("Per quote"),
    PERCENTUALE("Per percentuale"),
}

/**
 * Un debitore con il valore digitato per lui: euro per [ModalitaRipartizione.IMPORTO],
 * numero di parti per QUOTE, percentuale per PERCENTUALE.
 */
data class DebitoreVoce(
    val personaId: String,
    val valoreTesto: String = "",
)

/**
 * Cosa si è deciso su "da farsi rimborsare". Nessuna persona è preselezionata:
 * attivandolo si sceglie chi, perché la prima dell'elenco alfabetico non vuol
 * dire niente e finiva per far rimborsare la spesa alla persona sbagliata.
 */
data class Rimborso(
    val attivo: Boolean = false,
    val debitori: List<DebitoreVoce> = emptyList(),
    val modalita: ModalitaRipartizione = ModalitaRipartizione.IMPORTO,
)

/**
 * Un conto di una spesa pagata con più conti. L'ultimo prende il residuo, e
 * per questo il suo importo manuale non conta: il totale in cima resta quello
 * digitato, e la somma delle parti non può discostarsene.
 */
data class ContoQuota(
    val contoId: String?,
    val importoManuale: Long? = null,
)

/**
 * Le quote in centesimi di ciascun debitore.
 *
 * Con le quote e le percentuali l'importo di una persona dipende da quello
 * delle altre: l'ultima delle quote prende il resto, così la somma torna
 * sempre al centesimo.
 */
fun calcolaQuoteRimborsi(
    importoSpesa: Long,
    debitori: List<DebitoreVoce>,
    modalita: ModalitaRipartizione,
): Map<String, Long> {
    if (debitori.isEmpty()) return emptyMap()
    return when (modalita) {
        ModalitaRipartizione.IMPORTO -> debitori.associate { d ->
            val quota = if (debitori.size == 1 && d.valoreTesto.isBlank()) importoSpesa
            else (leggiImporto(d.valoreTesto) ?: 0L).coerceAtLeast(0L)
            d.personaId to quota
        }

        ModalitaRipartizione.QUOTE -> {
            val parti = debitori.map { d -> d.personaId to (d.valoreTesto.trim().toIntOrNull()?.coerceAtLeast(1) ?: 1) }
            val sommaParti = parti.sumOf { it.second }
            if (sommaParti <= 0) return debitori.associate { it.personaId to 0L }
            var assegnati = 0L
            val res = mutableMapOf<String, Long>()
            parti.forEachIndexed { i, (pid, p) ->
                val quota = if (i == parti.lastIndex) {
                    (importoSpesa - assegnati).coerceAtLeast(0L)
                } else {
                    val q = (importoSpesa * p) / sommaParti
                    assegnati += q
                    q
                }
                res[pid] = quota
            }
            res
        }

        ModalitaRipartizione.PERCENTUALE -> debitori.associate { d ->
            val perc = d.valoreTesto.trim().replace(',', '.').toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
            d.personaId to kotlin.math.round(importoSpesa * (perc / 100.0)).toLong().coerceAtLeast(0L)
        }
    }
}

/**
 * Le quote di una spesa su più conti: tutti tranne l'ultimo hanno un importo
 * scritto a mano, l'ultimo prende quello che resta del totale.
 */
fun quoteSuPiuConti(totale: Long, ripartizione: List<ContoQuota>): List<Long> {
    if (ripartizione.isEmpty()) return emptyList()
    val manuali = ripartizione.dropLast(1).map { it.importoManuale ?: 0L }
    val residuo = (totale - manuali.sum()).coerceAtLeast(0L)
    return manuali + residuo
}
