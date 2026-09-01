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
            override fun onConfigure(db: SupportSQLiteDatabase) {
                super.onConfigure(db)
                db.enableWriteAheadLogging()
                db.setForeignKeyConstraintsEnabled(true)
            }

            override fun onOpen(db: SupportSQLiteDatabase) {
                super.onOpen(db)
                // SQLite tiene le chiavi esterne spente: senza questa riga le
                // righe orfane passerebbero inosservate.
                db.setForeignKeyConstraintsEnabled(true)

                // Indici di performance per velocizzare il caricamento della home e delle query storiche
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_txn_date_active ON txn(ledger_id, deleted_at, txn_date DESC, txn_time DESC)")
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_txn_kind_note ON txn(ledger_id, kind, deleted_at, note)")
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_line_ledger_acc ON txn_line(ledger_id, account_id, deleted_at)")
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_line_ledger_cat ON txn_line(ledger_id, category_id, deleted_at)")
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_line_txn_active ON txn_line(txn_id, deleted_at)")
            }
        },
    )
}
