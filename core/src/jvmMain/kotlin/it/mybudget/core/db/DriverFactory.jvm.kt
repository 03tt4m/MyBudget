package it.mybudget.core.db

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver

actual class DriverFactory {

    actual fun create(name: String?): SqlDriver {
        val url = if (name == null) JdbcSqliteDriver.IN_MEMORY else "jdbc:sqlite:$name"
        val driver = JdbcSqliteDriver(url)

        // SQLite tiene le chiavi esterne spente per impostazione predefinita, e
        // vanno riaccese a ogni connessione: senza, le righe orfane passerebbero
        // inosservate finche' non fanno danni.
        driver.execute(null, "PRAGMA foreign_keys = ON", 0)

        preparaSchema(driver)
        return driver
    }

    /**
     * Crea lo schema solo se il database e' nuovo, e altrimenti applica le
     * migrazioni che mancano.
     *
     * Il driver JDBC, a differenza di quello Android, non tiene traccia da solo
     * della versione dello schema: se ci si limita a chiamare `create` a ogni
     * apertura, la seconda volta l'applicazione muore con "table already
     * exists". La versione si annota nella `PRAGMA user_version`, che e' lo
     * stesso posto dove la scrive il driver Android: cosi' un database creato
     * sul computer si apre sul telefono e viceversa.
     */
    private fun preparaSchema(driver: SqlDriver) {
        val schema = MyBudgetDb.Schema
        val annotata = versioneCorrente(driver)

        if (annotata == 0L && !schemaGiaPresente(driver)) {
            schema.create(driver).value
            impostaVersione(driver, schema.version)
            return
        }

        // Le tabelle ci sono gia'. Se manca il numero e' un database creato
        // prima che la versione venisse annotata, e quello e' lo schema della
        // prima versione: va migrato come tutti gli altri, non solo timbrato.
        // Timbrarlo e basta gli farebbe saltare ogni ALTER TABLE, e la colonna
        // mancante si scoprirebbe alla prima query.
        val attuale = if (annotata == 0L) 1L else annotata
        if (attuale < schema.version) {
            schema.migrate(driver, attuale, schema.version).value
        }
        impostaVersione(driver, schema.version)
    }

    private fun versioneCorrente(driver: SqlDriver): Long =
        driver.executeQuery(
            identifier = null,
            sql = "PRAGMA user_version",
            mapper = { cursor ->
                QueryResult.Value(if (cursor.next().value) cursor.getLong(0) ?: 0L else 0L)
            },
            parameters = 0,
        ).value

    private fun schemaGiaPresente(driver: SqlDriver): Boolean =
        driver.executeQuery(
            identifier = null,
            sql = "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name = 'ledger'",
            mapper = { cursor ->
                QueryResult.Value(if (cursor.next().value) (cursor.getLong(0) ?: 0L) > 0 else false)
            },
            parameters = 0,
        ).value

    private fun impostaVersione(driver: SqlDriver, versione: Long) {
        driver.execute(null, "PRAGMA user_version = $versione", 0)
    }
}
