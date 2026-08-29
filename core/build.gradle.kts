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

    // La terza piattaforma: Windows nativo, per la UI in WinUI3 (modulo del
    // restyling). Non e' un'altra JVM come Android/Desktop, quindi resta
    // fuori dalla gerarchia jvmCommonMain - qui sotto non c'e' java.util.zip
    // ne' un parser XML della piattaforma da riusare.
    //
    // Si compila come libreria condivisa (una .dll): la UI C# non parla
    // Kotlin, parla C, e binaries.sharedLib e' quello che genera sia la .dll
    // sia l'header con le firme esportate.
    mingwX64 {
        binaries {
            sharedLib {
                baseName = "mybudgetcore"
                // Il driver nativo di SQLDelight collega -lsqlite3, ma MinGW
                // non porta sqlite3 di serie come lo porta la JVM col suo
                // JDBC: qui c'e' la libreria di import generata da
                // sqlite3.dll con `dlltool` (vedi native-libs/sqlite3/README).
                linkerOpts("-L${rootDir}/native-libs/sqlite3")
            }
        }
    }

    // Android e JVM sono entrambi JVM: il lettore XLSX usa java.util.zip e
    // il parser XML della piattaforma, e non ha senso scriverlo due volte.
    applyDefaultHierarchyTemplate()

    sourceSets {
        val commonMain by getting
        val jvmCommonMain by creating { dependsOn(commonMain) }
        val jvmMain by getting { dependsOn(jvmCommonMain) }
        val androidMain by getting { dependsOn(jvmCommonMain) }
        // Gia' collegato a commonMain dal template di gerarchia qui sopra:
        // dichiararlo di nuovo produce solo un avviso di ridondanza.
        val mingwX64Main by getting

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
            // api e non implementation: AppContainer, su entrambe le
            // piattaforme, costruisce ExchangeRateService passandogli
            // direttamente un HttpClient - il tipo deve essere visibile a chi
            // consuma il modulo, non solo a chi lo compila qui dentro.
            api(libs.ktor.client.core)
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
        mingwX64Main.dependencies {
            implementation(libs.sqldelight.driver.native)
            implementation(libs.ktor.client.winhttp)
        }
    }
}

sqldelight {
    databases {
        create("MyBudgetDb") {
            packageName.set("it.mybudget.core.db")
            srcDirs.setFrom("src/commonMain/sqldelight")

            // Il dialetto e' il pavimento di SQLite su cui si puo' contare, e lo
            // fissa il minSdk: Android 15 porta una 3.4x, quindi si puo' usare la
            // piu' alta che SQLDelight offra. Serve soprattutto per UPSERT
            // (`ON CONFLICT DO UPDATE`), che permette di scrivere una riga
            // arrivata dal server con una query invece di tre. Sul computer non
            // c'e' mai stato un problema: JDBC porta la sua SQLite.
            dialect("app.cash.sqldelight:sqlite-3-38-dialect:${libs.versions.sqldelight.get()}")

            // Lo schema e' congelato: sul telefono ci sono dati veri, e da
            // `1.sqm` in avanti ogni modifica alle tabelle richiede una
            // migrazione. Questa verifica controllerebbe che migrazione e
            // CREATE restino allineati, ma per farlo vuole l'istantanea `.db`
            // di ogni versione precedente, e della 1 non ne e' mai stata
            // generata una. A tenere il punto intanto ci sono le prove in
            // DatabaseReopenTest, che aprono davvero un registro vecchio e ci
            // scrivono dentro.
            verifyMigrations.set(false)
        }
    }
}
