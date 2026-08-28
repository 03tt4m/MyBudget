package it.mybudget.core.txn

import it.mybudget.core.model.Money

/**
 * Legge un importo digitato che puo' contenere le quattro operazioni, come
 * "12,50+8" quando si divide un conto in due, o "23,80-5" quando qualcuno
 * restituisce la sua parte.
 *
 * Le operazioni si applicano da sinistra a destra via via che si incontrano,
 * senza precedenza fra loro: e' la stessa regola del tastierino di Android
 * (`Calcolatrice`), che collassa il conto a ogni operatore invece di aspettare
 * la fine - qui serve a far tornare lo stesso conto sulle due piattaforme
 * anche se qui l'espressione si digita tutta insieme invece che un tasto alla
 * volta.
 *
 * @return nullo se il testo non e' un'espressione valida.
 */
fun valutaEspressione(testo: String, currency: String, decimali: Int = 2): Long? {
    val pulito = testo.trim().replace(" ", "")
    if (pulito.isEmpty()) return null

    val numeri = mutableListOf<String>()
    val operatori = mutableListOf<Char>()
    val corrente = StringBuilder()

    pulito.forEach { c ->
        val eOperatore = c in "+-*/" && corrente.isNotEmpty()
        if (eOperatore) {
            numeri += corrente.toString()
            operatori += c
            corrente.clear()
        } else {
            corrente.append(c)
        }
    }
    if (corrente.isEmpty()) return null
    numeri += corrente.toString()

    var scala = 1L
    repeat(decimali) { scala *= 10 }

    var totale = runCatching { Money.parse(numeri[0], currency, decimali).minor }.getOrNull() ?: return null
    for (i in operatori.indices) {
        val destra = numeri.getOrNull(i + 1)
            ?.let { runCatching { Money.parse(it, currency, decimali).minor }.getOrNull() }
            ?: return null
        totale = when (operatori[i]) {
            '+' -> totale + destra
            '-' -> totale - destra
            // Moltiplicare due importi in unita' minime darebbe unita' al
            // quadrato: il secondo operando si tratta come un numero puro,
            // che e' come lo si usa davvero ("3 caffe' da 1,20").
            '*' -> if (destra == 0L) totale else totale * destra / scala
            '/' -> if (destra == 0L) totale else totale * scala / destra
            else -> totale
        }
    }
    return totale
}
