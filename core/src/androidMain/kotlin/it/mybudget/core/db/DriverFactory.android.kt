package it.mybudget.core.db

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver

actual class DriverFactory(private val context: Context) {
    actual fun create(name: String?): SqlDriver = AndroidSqliteDriver(
        schema = MyBudgetDb.Schema,
        context = context,
        name = name ?: "mybudget.db",
        callback = object : AndroidSqliteDriver.Callback(MyBudgetDb.Schema) {
            override fun onOpen(db: SupportSQLiteDatabase) {
                super.onOpen(db)
                // SQLite tiene le chiavi esterne spente: senza questa riga le
                // righe orfane passerebbero inosservate.
                db.setForeignKeyConstraintsEnabled(true)
            }
        },
    )
}
