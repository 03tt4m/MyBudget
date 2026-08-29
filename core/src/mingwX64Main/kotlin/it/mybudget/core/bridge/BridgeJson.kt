package it.mybudget.core.bridge

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.set
import kotlinx.cinterop.nativeHeap
import kotlinx.cinterop.toKString

/**
 * Le poche cose di JSON che servono al confine con C#, condivise fra tutti i
 * file `Bridge*.kt`. Vedi [Bridge.kt] per il perche' non si usa
 * `kotlinx.serialization` per le viste in uscita.
 */

/** Una stringa Kotlin come letterale JSON, con le virgolette e gli escape a posto. */
internal fun jsonStringa(testo: String): String {
    val fuori = StringBuilder(testo.length + 2).append('"')
    for (c in testo) {
        when (c) {
            '"' -> fuori.append("\\\"")
            '\\' -> fuori.append("\\\\")
            '\n' -> fuori.append("\\n")
            '\r' -> fuori.append("\\r")
            '\t' -> fuori.append("\\t")
            else -> fuori.append(c)
        }
    }
    return fuori.append('"').toString()
}

/** Come [jsonStringa], ma per un campo che puo' mancare del tutto. */
internal fun jsonStringaONull(testo: String?): String = testo?.let { jsonStringa(it) } ?: "null"

/** Copia una stringa Kotlin in una stringa C null-terminated sull'heap nativo. */
@OptIn(ExperimentalForeignApi::class)
internal fun String.toNativeCString(): CPointer<ByteVar> {
    val bytes = encodeToByteArray()
    val puntatore = nativeHeap.allocArray<ByteVar>(bytes.size + 1)
    for (i in bytes.indices) puntatore[i] = bytes[i]
    puntatore[bytes.size] = 0
    return puntatore
}

@OptIn(ExperimentalForeignApi::class)
internal fun CPointer<ByteVar>.leggiStringa(): String = toKString()
