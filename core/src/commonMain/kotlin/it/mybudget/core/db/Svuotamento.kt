package it.mybudget.core.db

/**
 * Svuota tutte le tabelle dei dati e della sincronizzazione, nell'ordine che
 * le chiavi esterne richiedono: figli prima dei genitori.
 *
 * Un posto solo per l'ordine. Prima stava copiato nel ripristino da backup e
 * nello svuotamento, e la tabella dei modelli aggiunta a uno solo dei due
 * faceva fallire l'altro sulla chiave esterna.
 *
 * Restano registro, membri e tassi di cambio: chi chiama decide se servono.
 * Va chiamata dentro una transazione.
 */
internal fun MyBudgetDb.svuotaDatiDelRegistro() {
    with(ledgerQueries) {
        svuotaSyncOutbox()
        svuotaSyncState()
        // Le ricevute con quello che il server ha gia': senza toglierle, il
        // motore crederebbe che il server conosca righe che qui non ci sono.
        svuotaSyncAck()
        svuotaSyncConflict()
        svuotaSyncDeferred()
        svuotaDevice()

        svuotaClaimSettlement()
        svuotaClaim()

        svuotaTxnTag()
        svuotaAttachment()
        svuotaTxnLine()
        svuotaTxn()

        svuotaValuation()
        svuotaBudget()
        svuotaSavingsGoal()
        svuotaRecurrence()
        svuotaNotificationSetting()
        svuotaImportBatch()
        svuotaTxnTemplate()
        svuotaCategoryPlan()

        svuotaAccount()
        svuotaAccountType()

        // Le figlie prima delle madri: la categoria punta a se stessa.
        repeat(PROFONDITA_MASSIMA_CATEGORIE) { svuotaCategorieFiglie() }
        svuotaCategory()

        svuotaTag()
        svuotaPerson()
    }
}

/** Oggi l'albero e' a due livelli; il margine evita di darlo per scontato. */
private const val PROFONDITA_MASSIMA_CATEGORIE = 8
