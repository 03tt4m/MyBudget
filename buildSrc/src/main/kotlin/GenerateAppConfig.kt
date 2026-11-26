import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.util.Properties

/**
 * Scrive `AppConfig.kt` leggendo `secrets.properties` e `google-services.json`.
 *
 * Le chiavi non stanno nel codice sorgente e non finiscono su GitHub: entrambi
 * i file di partenza sono esclusi dalla repository. Se mancano, la generazione
 * non fallisce ma produce valori vuoti, cosi' chi clona il progetto riesce
 * comunque a compilarlo e scopre il problema all'avvio con un messaggio
 * comprensibile invece che con un errore di build oscuro.
 *
 * Vale la pena essere onesti su cosa questo protegge e cosa no: in
 * un'applicazione installata nessuna chiave e' davvero segreta, perche' chi ha
 * l'APK puo' estrarla. La chiave API di Firebase e' un identificatore pubblico
 * per costruzione, ed e' la sicurezza delle regole Firestore a difendere i
 * dati. Il segreto del client desktop non e' confidenziale nel flusso PKCE.
 * Tenerli fuori dalla repository serve a non regalarli a chi passa di li',
 * non a renderli irrecuperabili.
 */
abstract class GenerateAppConfig : DefaultTask() {

    @get:InputFile
    @get:Optional
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val secretsFile: RegularFileProperty

    @get:InputFile
    @get:Optional
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val googleServicesFile: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    /** La versione installata, dal file RELEASE: la mostrano le impostazioni. */
    @get:Input
    abstract val versione: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val secrets = Properties().apply {
            secretsFile.orNull?.asFile?.takeIf { it.isFile }?.inputStream()?.use { load(it) }
        }

        val googleServices = googleServicesFile.orNull?.asFile?.takeIf { it.isFile }?.readText().orEmpty()
        val apiKey = googleServices.extract("\"current_key\"\\s*:\\s*\"([^\"]+)\"")
        val projectIdFromJson = googleServices.extract("\"project_id\"\\s*:\\s*\"([^\"]+)\"")

        val projectId = secrets.getProperty("firebase.projectId").orEmpty()
            .ifBlank { projectIdFromJson }

        val values = mapOf(
            "FIREBASE_API_KEY" to apiKey,
            "FIREBASE_PROJECT_ID" to projectId,
            "GOOGLE_WEB_CLIENT_ID" to secrets.getProperty("google.webClientId").orEmpty(),
            "GOOGLE_DESKTOP_CLIENT_ID" to secrets.getProperty("google.desktopClientId").orEmpty(),
            "GOOGLE_DESKTOP_CLIENT_SECRET" to secrets.getProperty("google.desktopClientSecret").orEmpty(),
        )

        val missing = values.filterValues { it.isBlank() }.keys
        if (missing.isNotEmpty()) {
            logger.lifecycle(
                "AppConfig: valori mancanti (${missing.joinToString(", ")}). " +
                    "Compila secrets.properties seguendo docs/firebase.html."
            )
        }

        val dir = outputDir.get().asFile.resolve(packageName.get().replace('.', '/'))
        dir.mkdirs()
        dir.resolve("AppConfig.kt").writeText(buildString {
            appendLine("package ${packageName.get()}")
            appendLine()
            appendLine("/**")
            appendLine(" * Generato da Gradle a ogni build: non modificare, non versionare.")
            appendLine(" * I valori arrivano da secrets.properties e google-services.json.")
            appendLine(" */")
            appendLine("object AppConfig {")
            values.forEach { (name, value) ->
                appendLine("    const val $name: String = \"${value.escape()}\"")
            }
            appendLine("    const val VERSIONE: String = \"${versione.get().escape()}\"")
            appendLine()
            appendLine("    /** Falso quando manca la configurazione: l'app lo dice invece di fallire di colpo. */")
            appendLine("    val isConfigured: Boolean =")
            appendLine("        FIREBASE_API_KEY.isNotBlank() && FIREBASE_PROJECT_ID.isNotBlank()")
            appendLine()
            appendLine("    val hasAndroidSignIn: Boolean = isConfigured && GOOGLE_WEB_CLIENT_ID.isNotBlank()")
            appendLine("    val hasDesktopSignIn: Boolean = isConfigured && GOOGLE_DESKTOP_CLIENT_ID.isNotBlank()")
            appendLine("}")
        })
    }

    private fun String.extract(pattern: String): String =
        Regex(pattern).find(this)?.groupValues?.get(1).orEmpty()

    private fun String.escape(): String =
        replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\${'$'}")
}
