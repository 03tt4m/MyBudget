package it.mybudget.core.db

import app.cash.sqldelight.db.SqlDriver

/**
 * Ogni piattaforma apre il database a modo suo: Android col driver nativo,
 * Windows via JDBC. Il resto del core non deve saperlo.
 */
expect class DriverFactory {
    /** @param name percorso del file, oppure null per un database in memoria. */
    fun create(name: String?): SqlDriver
}

/**
 * Apre il database applicando lo schema se serve.
 *
 * Le chiavi esterne vanno accese esplicitamente a ogni connessione: SQLite
 * le tiene spente per impostazione predefinita, e senza di esse le righe
 * orfane passerebbero inosservate.
 */
fun openDatabase(factory: DriverFactory, name: String? = null): MyBudgetDb {
    val driver = factory.create(name)
    return MyBudgetDb(driver)
}
