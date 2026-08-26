plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.sqldelight)
}

kotlin {
    jvm()
    android {
        namespace = "it.mybudget.core"
        compileSdk = libs.versions.androidCompileSdk.get().toInt()
        minSdk = libs.versions.androidMinSdk.get().toInt()
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.datetime)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.sqldelight.runtime)
            implementation(libs.sqldelight.coroutines)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
        jvmMain.dependencies {
            implementation(libs.sqldelight.driver.sqlite)
        }
        androidMain.dependencies {
            implementation(libs.sqldelight.driver.android)
            implementation(libs.kotlinx.coroutines.android)
        }
    }
}

sqldelight {
    databases {
        create("MyBudgetDb") {
            packageName.set("it.mybudget.core.db")
            srcDirs.setFrom("src/commonMain/sqldelight")

            // Da riaccendere quando lo schema viene congelato, cioe' alla prima
            // build che finisce sul telefono con dentro dati veri. Da quel
            // momento ogni modifica alle tabelle richiede un .sqm e questa
            // verifica controlla che migrazione e CREATE restino allineati.
            verifyMigrations.set(false)
        }
    }
}
