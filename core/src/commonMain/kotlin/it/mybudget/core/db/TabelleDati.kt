package it.mybudget.core.db

// Generato da tools/genera_sq.py a partire da docs/schema.sql: non modificare a mano.

/** Le tabelle con i dati dell'utente, senza quelle della sincronizzazione. */
val TABELLE_DATI: Array<String> = arrayOf(
    "account",
    "account_type",
    "attachment",
    "budget",
    "category",
    "category_plan",
    "claim",
    "claim_settlement",
    "currency",
    "exchange_rate",
    "import_batch",
    "ledger",
    "ledger_member",
    "notification_setting",
    "person",
    "recurrence",
    "savings_goal",
    "tag",
    "txn",
    "txn_line",
    "txn_tag",
    "txn_template",
    "valuation",
)
