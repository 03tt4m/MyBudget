package it.mybudget.core.db

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver

/**
 * Il driver nativo sa gia' creare lo schema e applicare le migrazioni da
 * solo, guardando `PRAGMA user_version` - la stessa cosa che fanno gia' il
 * driver Android e quello JDBC, e per lo stesso motivo: e' il modo in cui un
 * database aperto su un dispositivo si riconosce aperto anche su un altro.
 *
 * **`name` non puo' essere un percorso assoluto.** Sotto, `sqliter` lo
 * combina col percorso base facendo una semplice concatenazione (`File(base,
 * name)`, non `java.io.File` che riconoscerebbe un percorso gia' assoluto):
 * passargli l'intero `C:\Users\...\mybudget.db` come nome produrrebbe un
 * percorso incollato due volte e SQLite direbbe "impossibile aprire il file"
 * senza spiegare perche'. Cartella e nome file vanno quindi separati, e la
 * cartella passata come `basePath` nella configurazione.
 */
actual class DriverFactory {
    actual fun create(name: String?): SqlDriver {
        val percorso = name ?: "mybudget.db"
        val ultimoSeparatore = percorso.lastIndexOfAny(charArrayOf('\\', '/'))
        val cartella = if (ultimoSeparatore >= 0) percorso.substring(0, ultimoSeparatore) else null
        val nomeFile = if (ultimoSeparatore >= 0) percorso.substring(ultimoSeparatore + 1) else percorso

        val driver = NativeSqliteDriver(MyBudgetDb.Schema, nomeFile, onConfiguration = { config ->
            if (cartella == null) config
            else config.copy(extendedConfig = config.extendedConfig.copy(basePath = cartella))
        })
        // SQLite tiene le chiavi esterne spente per impostazione predefinita,
        // come sulle altre due piattaforme: vanno riaccese a ogni apertura.
        driver.execute(null, "PRAGMA foreign_keys = ON", 0)
        return driver
    }
}
