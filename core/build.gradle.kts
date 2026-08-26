plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.sqldelight)
}

// La configurazione (chiavi Firebase e client OAuth) viene generata a ogni
// build da secrets.properties e google-services.json: nessuna chiave nel
// codice sorgente, nessuna su GitHub.
val generateAppConfig = tasks.register<GenerateAppConfig>("generateAppConfig") {
    secretsFile.set(rootProject.layout.projectDirectory.file("secrets.properties"))
    googleServicesFile.set(rootProject.layout.projectDirectory.file("androidApp/google-services.json"))
    packageName.set("it.mybudget.core.config")
    outputDir.set(layout.buildDirectory.dir("generated/appconfig"))
}

kotlin {
    jvm()
    android {
        namespace = "it.mybudget.core"
        compileSdk = libs.versions.androidCompileSdk.get().toInt()
        minSdk = libs.versions.androidMinSdk.get().toInt()
    }

    // Android e JVM sono entrambi JVM: il lettore XLSX usa java.util.zip e
    // il parser XML della piattaforma, e non ha senso scriverlo due volte.
    applyDefaultHierarchyTemplate()

    sourceSets {
        val commonMain by getting
        val jvmCommonMain by creating { dependsOn(commonMain) }
        val jvmMain by getting { dependsOn(jvmCommonMain) }
        val androidMain by getting { dependsOn(jvmCommonMain) }

        commonMain {
            kotlin.srcDir(generateAppConfig)
        }
        commonMain.dependencies {
            implementation(libs.kotlinx.coroutines.core)
            // I tipi di data compaiono nell'API pubblica di Period e DateRange,
            // quindi va esposto e non solo usato internamente.
            api(libs.kotlinx.datetime)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.sqldelight.runtime)
            implementation(libs.sqldelight.coroutines)
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.serialization.json)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
        jvmMain.dependencies {
            implementation(libs.sqldelight.driver.sqlite)
            implementation(libs.ktor.client.cio)
        }
        androidMain.dependencies {
            implementation(libs.sqldelight.driver.android)
            implementation(libs.kotlinx.coroutines.android)
            implementation(libs.ktor.client.okhttp)
            implementation(libs.androidx.credentials)
            implementation(libs.androidx.credentials.play.services)
            implementation(libs.google.id)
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
