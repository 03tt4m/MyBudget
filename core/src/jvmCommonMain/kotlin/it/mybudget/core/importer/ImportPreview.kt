package it.mybudget.core.importer

/** Un conto trovato nel file, con quello che si e' capito di lui. */
data class DiscoveredAccount(
    val name: String,
    val movements: Int,
    val currencies: Set<String>,
    /** Tipo proposto in base al nome: resta modificabile dall'utente. */
    val suggestedType: String,
    /** Il saldo che risulterebbe partendo da zero. Se negativo manca il saldo iniziale. */
    val impliedBalance: Long,
) {
    val needsOpeningBalance: Boolean get() = impliedBalance < 0
}

/** Una categoria trovata nel file e dove finirebbe nel nuovo albero. */
data class DiscoveredCategory(
    val name: String,
    val income: Boolean,
    val movements: Int,
    val total: Long,
    /** Slug della categoria di destinazione, gia' proposto. */
    val suggestedTarget: String,
    /** Tag da applicare, quando la categoria di origine ne nascondeva uno. */
    val suggestedTags: List<String> = emptyList(),
)

/** Qualcosa che merita di essere segnalato prima di confermare. */
data class ImportWarning(
    val kind: Kind,
    val message: String,
    val details: List<String> = emptyList(),
) {
    enum class Kind {
        /** Un conto che, ricostruito da zero, va sotto zero. */
        MISSING_OPENING_BALANCE,

        /** Nomi che differiscono solo per spazi o maiuscole. */
        SIMILAR_ACCOUNT_NAMES,

        /** Righe che sembrano le due meta' di uno stesso acquisto. */
        MANUAL_SPLIT,

        /** Un conto che compare solo in uscita e mai in entrata. */
        ORPHAN_ACCOUNT,

        /** Movimenti in valuta diversa da quella base. */
        FOREIGN_CURRENCY,

        /** Righe gia' presenti a database con stessa data, conto e importo. */
        POSSIBLE_DUPLICATES,

        /** Righe che il parser non ha saputo leggere. */
        SKIPPED_ROWS,
    }
}

/**
 * Cosa succederebbe confermando l'import.
 *
 * L'anteprima esiste perche' un import di duemila movimenti non si controlla
 * dopo: o si guarda prima, o ci si accorge del problema fra sei mesi guardando
 * un grafico che non torna.
 */
data class ImportPreview(
    val accounts: List<DiscoveredAccount>,
    val categories: List<DiscoveredCategory>,
    val warnings: List<ImportWarning>,
    val skipped: List<SkippedRow>,
    val expenses: Int,
    val incomes: Int,
    val transfers: Int,
    val firstDate: String?,
    val lastDate: String?,
    val totalExpenses: Long,
    val totalIncomes: Long,
) {
    val totalRows: Int get() = expenses + incomes + transfers

    val hasBlockingProblems: Boolean get() = totalRows == 0
}
