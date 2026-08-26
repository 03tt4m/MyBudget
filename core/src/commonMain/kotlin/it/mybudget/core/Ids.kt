package it.mybudget.core

import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Identificatori generati dal client.
 *
 * Non si usano chiavi autoincrementali perche' due dispositivi offline devono
 * poter creare record senza consultarsi e senza collidere quando poi si
 * sincronizzano.
 */
object Ids {
    @OptIn(ExperimentalUuidApi::class)
    fun new(): String = Uuid.random().toString()

    /**
     * Gli identificatori dei dati predefiniti sono slug leggibili invece che
     * casuali, cosi' due dispositivi che creano il registro separatamente
     * producono lo stesso albero invece di due copie da riconciliare. Il
     * prefisso col registro serve perche' la chiave primaria e' globale: senza,
     * il secondo registro non potrebbe avere anche lui una categoria
     * "alimentari".
     */
    fun scoped(ledgerId: String, slug: String): String = "$ledgerId/$slug"
}
