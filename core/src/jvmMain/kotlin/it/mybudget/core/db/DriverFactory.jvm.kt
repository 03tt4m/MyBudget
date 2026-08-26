package it.mybudget.core.db

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver

actual class DriverFactory {
    actual fun create(name: String?): SqlDriver {
        val url = if (name == null) JdbcSqliteDriver.IN_MEMORY else "jdbc:sqlite:$name"
        val driver = JdbcSqliteDriver(url)
        driver.execute(null, "PRAGMA foreign_keys = ON", 0)
        MyBudgetDb.Schema.create(driver)
        return driver
    }
}
