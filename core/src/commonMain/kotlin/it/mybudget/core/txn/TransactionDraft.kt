package it.mybudget.core.txn

import it.mybudget.core.model.TxnKind
import kotlinx.datetime.LocalDate

/**
 * Una riga in corso di compilazione. L'importo e' con segno: negativo esce,
 * positivo entra. Tenere il segno qui invece di dedurlo dal tipo permette di
 * rappresentare senza casi speciali una rettifica di cassa, che puo' andare
 * in entrambe le direzioni.
 */
data class LineDraft(
    val accountId: String,
    val categoryId: String? = null,
    /** Nella valuta del conto, in centesimi. */
    val amount: Long,
    val currency: String = "EUR",
    /** Nella valuta base. Se nullo coincide con [amount], che e' il caso normale. */
    val amountBase: Long? = null,
    val appliedRate: Double? = null,
    val referenceRate: Double? = null,
    /**
     * Quanto si e' davvero digitato, quando e' in una moneta diversa da
     * quella del conto - uno scontrino pagato in dollari con una carta in
     * euro. Nullo nel caso normale, in cui coincide con [amount]/[currency].
     */
    val enteredAmount: Long? = null,
    val enteredCurrency: String? = null,
    val note: String? = null,
) {
    val effectiveBase: Long get() = amountBase ?: amount
}

/** Una transazione in corso di compilazione, prima di finire a database. */
data class TransactionDraft(
    val id: String? = null,
    val kind: TxnKind,
    val date: LocalDate,
    /** Minuti dalla mezzanotte. Nullo quando l'ora non interessa, che e' il caso normale. */
    val time: Int? = null,
    val note: String = "",
    val personId: String? = null,
    val lines: List<LineDraft> = emptyList(),
    val tagIds: Set<String> = emptySet(),
) {
    val total: Long get() = lines.sumOf { it.effectiveBase }
    val isSplit: Boolean get() = lines.size > 1

    /**
     * Cosa impedisce di salvare. Restituisce frasi gia' leggibili, perche' un
     * elenco di codici andrebbe comunque tradotto poco piu' in la'.
     */
    fun problems(): List<String> = buildList {
        if (lines.isEmpty()) add("Manca l'importo.")
        if (lines.any { it.amount == 0L }) add("Un importo è a zero.")
        if (lines.any { it.accountId.isBlank() }) add("Manca il conto.")

        // Su spese ed entrate la categoria si sceglie, non si eredita in
        // silenzio da quello che si era fatto l'ultima volta: sessanta acquisti
        // finiti in "Da categorizzare" sono nati proprio cosi'.
        if (kind == TxnKind.EXPENSE || kind == TxnKind.INCOME) {
            if (lines.any { it.categoryId.isNullOrBlank() }) add("Manca la categoria.")
        }

        when (kind) {
            TxnKind.EXPENSE ->
                if (lines.any { it.amount > 0 }) add("In una spesa gli importi devono uscire.")

            TxnKind.INCOME ->
                if (lines.any { it.amount < 0 }) add("In un'entrata gli importi devono entrare.")

            TxnKind.TRANSFER -> {
                if (lines.size != 2) {
                    add("Un giroconto ha esattamente due righe, una per conto.")
                } else {
                    if (lines.count { it.amount < 0 } != 1 || lines.count { it.amount > 0 } != 1) {
                        add("Un giroconto esce da un conto ed entra in un altro.")
                    }
                    if (lines[0].accountId == lines[1].accountId) {
                        add("I due conti di un giroconto devono essere diversi.")
                    }
                    // In valuta base deve fare zero, altrimenti i totali del
                    // periodo direbbero che sono comparsi o spariti dei soldi.
                    if (lines.sumOf { it.effectiveBase } != 0L) {
                        add("Il giroconto non torna: in euro le due righe devono annullarsi.")
                    }
                }
            }

            TxnKind.ADJUSTMENT ->
                if (lines.size != 1) add("Una rettifica riguarda un conto solo.")
        }
    }

    val isValid: Boolean get() = problems().isEmpty()
}
