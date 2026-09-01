import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
}

// Java e Kotlin devono puntare alla stessa versione della JVM, altrimenti
// Gradle si ferma. 21 e' LTS ed e' abbondantemente coperta dal JDK 25 con
// cui si compila.
kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

dependencies {
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(libs.kotlinx.coroutines.swing)
}

compose.desktop {
    application {
        mainClass = "it.mybudget.desktop.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "MyBudget"
            packageVersion = "1.1.0"
            description = "Gestione delle spese personali"
            vendor = "Matteo"

            windows {
                menu = true
                shortcut = true
                iconFile.set(project.file("src/main/resources/icon.ico"))
                // Identificatore stabile: cambiarlo trasforma gli aggiornamenti
                // in seconde installazioni affiancate.
                upgradeUuid = "8f2a1c3e-5b47-4d19-9e6a-2c8f0b3d7a51"
            }
        }
    }
}
