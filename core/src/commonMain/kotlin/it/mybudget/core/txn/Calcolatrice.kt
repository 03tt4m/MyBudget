package it.mybudget.core.txn

/**
 * Il tastierino con la calcolatrice dentro.
 *
 * Serve perche' la spesa reale spesso arriva gia' in pezzi: "12,50 + 8" quando
 * si divide un conto, "23,80 - 5" quando qualcuno restituisce la sua parte.
 * Senza, tocca fare il conto a mente prima di aprire l'applicazione.
 *
 * Lavora in centesimi come tutto il resto. Solo la divisione introduce
 * arrotondamento, ed e' l'unico punto dove si perde qualcosa.
 */
class Calcolatrice(iniziale: Long = 0) {

    private var accumulato: Long? = if (iniziale != 0L) iniziale else null
    private var operatore: Char? = null
    private var corrente: String = if (iniziale != 0L) formatta(iniziale) else ""

    /** Quello che si vede sul display. */
    val display: String get() = corrente.ifEmpty { "0,00" }

    /** Il valore in centesimi, con l'operazione in sospeso gia' applicata. */
    val value: Long get() = risolvi()

    val hasPendingOperation: Boolean get() = operatore != null

    /** Cifra da 0 a 9. Si scrive da destra, come sui terminali di pagamento. */
    fun digit(cifra: Int) {
        require(cifra in 0..9)
        val soloCifre = corrente.filter { it.isDigit() }
        // Oltre i dieci milioni di euro non si va: e' un importo personale,
        // e un tocco ripetuto per sbaglio non deve produrre numeri assurdi.
        if (soloCifre.length >= 9) return
        val nuove = (soloCifre + cifra.toString()).trimStart('0').ifEmpty { "0" }
        corrente = formatta(nuove.toLong())
    }

    /** Cancella l'ultima cifra. */
    fun backspace() {
        val soloCifre = corrente.filter { it.isDigit() }
        corrente = if (soloCifre.length <= 1) "" else formatta(soloCifre.dropLast(1).toLong())
    }

    fun clear() {
        accumulato = null
        operatore = null
        corrente = ""
    }

    /** Riparte da un importo dato, in centesimi (per esempio quello di un modello). */
    fun imposta(centesimi: Long) {
        clear()
        if (centesimi != 0L) corrente = formatta(centesimi)
    }

    /** @param segno uno fra + - * / */
    fun operation(segno: Char) {
        require(segno in "+-*/")
        accumulato = risolvi()
        operatore = segno
        corrente = ""
    }

    /** Chiude l'operazione in sospeso e mostra il risultato. */
    fun equals() {
        val esito = risolvi()
        accumulato = null
        operatore = null
        corrente = formatta(esito)
    }

    private fun risolvi(): Long {
        val destra = corrente.filter { it.isDigit() }.toLongOrNull() ?: 0L
        val sinistra = accumulato ?: return destra
        val op = operatore ?: return destra

        return when (op) {
            '+' -> sinistra + destra
            '-' -> sinistra - destra
            // Moltiplicare due importi in centesimi darebbe centesimi al
            // quadrato: il secondo operando si tratta come un numero puro,
            // che e' come lo si usa davvero ("3 caffe' da 1,20").
            '*' -> if (destra == 0L) sinistra else sinistra * destra / 100
            '/' -> if (destra == 0L) sinistra else sinistra * 100 / destra
            else -> destra
        }
    }

    private companion object {
        fun formatta(centesimi: Long): String {
            val segno = if (centesimi < 0) "-" else ""
            val abs = if (centesimi < 0) -centesimi else centesimi
            val intero = abs / 100
            val decimali = (abs % 100).toString().padStart(2, '0')
            val raggruppato = buildString {
                val cifre = intero.toString()
                cifre.forEachIndexed { i, c ->
                    if (i > 0 && (cifre.length - i) % 3 == 0) append('.')
                    append(c)
                }
            }
            return "$segno$raggruppato,$decimali"
        }
    }
}
