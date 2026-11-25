import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
}

// L'app Windows. Dal 27 ottobre 2026 e' quella riprogettata (vedi
// docs/riprogettazione-desktop.md): ha preso il posto della prima, il cui
// codice sta in archivio/desktopApp-1.2.8-vecchia.zip.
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
    implementation(project(":ui"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(libs.kotlinx.coroutines.swing)

    testImplementation(kotlin("test"))
    @OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)
    testImplementation(compose.uiTest)
}

tasks.test {
    useJUnitPlatform()
}

compose.desktop {
    application {
        mainClass = "it.mybudget.next.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Exe)
            packageName = "MyBudget"
            packageVersion = versioneInstaller(versioneApp())
            description = "Gestione delle spese personali"
            vendor = "Matteo"
            modules("java.sql", "java.naming", "java.management", "jdk.unsupported", "jdk.httpserver", "java.xml", "java.net.http")
            outputBaseDir.set(layout.buildDirectory.dir("v130-installers"))

            windows {
                menu = true
                shortcut = true
                iconFile.set(project.file("src/main/resources/icon.ico"))
                // Identificatore stabile, lo stesso della prima versione: e' cio' che
                // fa aggiornare l'app gia' installata invece di installarne una
                // seconda accanto. Cambiarlo trasformerebbe ogni aggiornamento in
                // una nuova installazione.
                upgradeUuid = "8f2a1c3e-5b47-4d19-9e6a-2c8f0b3d7a51"
            }
        }
    }
}

// Su Windows 11 le build recenti disabilitano VBScript di default, e WiX 3
// (usato da jpackage per generare l'installer) fallisce durante la validazione
// ICE (errore LGHT0217). Un wrapper trasparente di light.exe passa -sval
// ("suppress MSI validation") a WiX.
val patchWix = tasks.register<PatchWix>("patchWix") {
    wixDir.set(rootProject.layout.buildDirectory.dir("wix311"))
    wrapperFile.set(rootProject.layout.projectDirectory.file("tools/wix-wrapper/light.exe"))
    mustRunAfter(rootProject.tasks.matching { it.name == "unzipWix" })
}

tasks.matching { it.name.startsWith("package") && it.name.contains("Exe") }.configureEach {
    dependsOn(patchWix)
}
