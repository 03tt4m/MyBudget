package it.mybudget.core

import it.mybudget.core.sync.SyncValue
import java.io.File

/**
 * Il contratto con Firestore, letto da `docs/firestore-schema-congelato.txt`.
 *
 * Per ogni collezione: i campi che esistono e i tipi che hanno. Un client che
 * scrive un campo nuovo non previsto, o un tipo diverso (un importo che
 * diventa decimale), cambia i documenti degli altri dispositivi: qui lo si
 * vede prima che succeda. I campi nuovi della 2.0 sono ammessi solo se
 * elencati in [ADDITIVI] e sempre facoltativi.
 */
class SchemaCongelato private constructor(private val collezioni: Map<String, Map<String, Set<String>>>) {

    fun conosce(collezione: String) = collezione in collezioni

    /** Le violazioni di un documento: campi sconosciuti o tipi mai visti. */
    fun violazioni(collezione: String, campi: Map<String, SyncValue>): List<String> {
        val previsti = collezioni[collezione] ?: return emptyList()
        val ammessi = ADDITIVI[collezione].orEmpty()
        return campi.mapNotNull { (nome, valore) ->
            val tipi = previsti[nome]
            when {
                tipi == null && nome in ammessi -> null
                tipi == null -> "$collezione.$nome: campo non previsto"
                valore == SyncValue.Niente -> null
                // Un campo visto solo nullo non dice che tipo avra': non si giudica.
                tipi == setOf("null") -> null
                tipo(valore) !in tipi -> "$collezione.$nome: ${tipo(valore)} invece di $tipi"
                else -> null
            }
        }
    }

    private fun tipo(v: SyncValue) = when (v) {
        is SyncValue.Testo -> "string"
        is SyncValue.Numero -> "int64"
        is SyncValue.Booleano -> "bool"
        is SyncValue.Decimale -> "double"
        is SyncValue.Elenco -> "array"
        SyncValue.Niente -> "null"
    }

    companion object {
        /** Campi aggiunti dopo il congelamento: solo additivi e facoltativi. */
        val ADDITIVI: Map<String, Set<String>> = emptyMap()

        fun carica(file: File = trova()): SchemaCongelato {
            val collezioni = linkedMapOf<String, MutableMap<String, Set<String>>>()
            var corrente: MutableMap<String, Set<String>>? = null
            file.readLines().forEach { riga ->
                when {
                    riga.isBlank() || riga.startsWith("#") -> Unit
                    !riga.startsWith(" ") -> corrente = linkedMapOf<String, Set<String>>()
                        .also { collezioni[riga.trim().substringAfterLast("/")] = it }
                    else -> {
                        val (nome, tipi) = riga.trim().split(":", limit = 2)
                        corrente!![nome.trim()] = tipi.split("|").map { it.trim() }.toSet()
                    }
                }
            }
            return SchemaCongelato(collezioni)
        }

        /** Le prove partono dalla cartella del modulo: il file sta in docs/ alla radice. */
        private fun trova(): File = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "docs/firestore-schema-congelato.txt") }
            .first { it.isFile }
    }
}
