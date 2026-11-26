package it.mybudget.next.sicurezza

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Base64
import java.util.concurrent.TimeUnit

/** Se sul computer c'e' un modo per dire "sono io". */
enum class Disponibilita {
    /** Windows Hello e' pronto: volto, impronta o PIN. */
    PRONTA,

    /** Il computer lo supporta ma l'utente non ha configurato nessun metodo. */
    DA_CONFIGURARE,

    /** Non c'e' (non e' Windows, o i criteri lo vietano). */
    ASSENTE,
}

enum class EsitoVerifica { RIUSCITA, ANNULLATA, NON_DISPONIBILE }

/**
 * Chi sa chiedere all'utente di confermare la propria identita'. Un'interfaccia
 * perche' le prove e i sistemi diversi da Windows ne diano una propria.
 */
interface VerificaIdentita {
    suspend fun disponibilita(): Disponibilita
    suspend fun verifica(motivo: String): EsitoVerifica

    /** Cosa ha risposto il sistema l'ultima volta, per capire un "non disponibile". */
    val ultimaRisposta: String? get() = null
}

/**
 * Windows Hello attraverso `UserConsentVerifier` (WinRT), chiamato da
 * PowerShell: e' gia' su ogni Windows 10 e 11, e non serve portarsi dietro
 * una libreria nativa per due chiamate.
 *
 * Lo script arriva codificato (`-EncodedCommand`), cosi' le virgolette del
 * motivo non devono sopravvivere a due interpreti.
 */
class WindowsHello(private val attesaMassimaSecondi: Long = 120) : VerificaIdentita {

    @Volatile
    override var ultimaRisposta: String? = null
        private set

    override suspend fun disponibilita(): Disponibilita {
        if (!suWindows()) return Disponibilita.ASSENTE
        return when (esegui("Await ([Windows.Security.Credentials.UI.UserConsentVerifier]::CheckAvailabilityAsync()) ([Windows.Security.Credentials.UI.UserConsentVerifierAvailability])")) {
            "Available" -> Disponibilita.PRONTA
            "NotConfiguredForUser" -> Disponibilita.DA_CONFIGURARE
            else -> Disponibilita.ASSENTE
        }
    }

    override suspend fun verifica(motivo: String): EsitoVerifica {
        if (!suWindows()) return EsitoVerifica.NON_DISPONIBILE
        val testo = motivo.replace("'", "''")
        return when (esegui("Await ([Windows.Security.Credentials.UI.UserConsentVerifier]::RequestVerificationAsync('$testo')) ([Windows.Security.Credentials.UI.UserConsentVerificationResult])")) {
            "Verified" -> EsitoVerifica.RIUSCITA
            "DeviceNotPresent", "NotConfiguredForUser", "DisabledByPolicy" -> EsitoVerifica.NON_DISPONIBILE
            // Canceled, RetriesExhausted, DeviceBusy, o PowerShell che non risponde.
            else -> EsitoVerifica.ANNULLATA
        }
    }

    /**
     * Esegue [chiamata] e restituisce il risultato WinRT come testo.
     *
     * Il risultato esce su una riga marcata ([MARCA]) e lo stderr si butta:
     * PowerShell, quando l'uscita e' rediretta, scrive i messaggi di
     * avanzamento come CLIXML, e prendere "l'ultima riga" leggeva quelli
     * invece della risposta (alpha.2: "non disponibile" con l'impronta pronta).
     */
    private suspend fun esegui(chiamata: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val script = SCRIPT_BASE + "Write-Output ('$MARCA' + (" + chiamata + "))"
            val codificato = Base64.getEncoder().encodeToString(script.toByteArray(Charsets.UTF_16LE))
            val processo = ProcessBuilder(powershell(), "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-EncodedCommand", codificato)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
            // L'uscita utile e' una riga: sta tutta nel buffer della pipe mentre si aspetta.
            if (!processo.waitFor(attesaMassimaSecondi, TimeUnit.SECONDS)) {
                processo.destroyForcibly()
                return@runCatching null
            }
            leggiEsito(processo.inputStream.bufferedReader().readLines())
        }.getOrNull().also { ultimaRisposta = it ?: "nessuna risposta da PowerShell" }
    }

    /** Il PowerShell di sistema; dal PATH solo se quello manca. */
    private fun powershell(): String {
        val diSistema = java.io.File(System.getenv("SystemRoot") ?: "C:\\Windows", "System32\\WindowsPowerShell\\v1.0\\powershell.exe")
        return if (diSistema.isFile) diSistema.path else "powershell.exe"
    }

    private fun suWindows() = System.getProperty("os.name").orEmpty().startsWith("Windows")

    companion object {
        internal const val MARCA = "MYBUDGET-ESITO:"

        /** La risposta nell'uscita di PowerShell, ignorando tutto il resto. */
        internal fun leggiEsito(righe: List<String>): String? =
            righe.lastOrNull { it.trim().startsWith(MARCA) }?.trim()?.removePrefix(MARCA)?.trim()?.takeIf { it.isNotEmpty() }

        /** PowerShell 5 non sa aspettare un'operazione WinRT: la si trasforma in un Task .NET. */
        private val SCRIPT_BASE = """
            ${'$'}ProgressPreference = 'SilentlyContinue'
            Add-Type -AssemblyName System.Runtime.WindowsRuntime
            ${'$'}asTask = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { ${'$'}_.Name -eq 'AsTask' -and ${'$'}_.GetParameters().Count -eq 1 -and ${'$'}_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0]
            function Await(${'$'}op, ${'$'}tipo) { ${'$'}t = ${'$'}asTask.MakeGenericMethod(${'$'}tipo).Invoke(${'$'}null, @(${'$'}op)); ${'$'}t.Wait(-1) | Out-Null; ${'$'}t.Result }
            [Windows.Security.Credentials.UI.UserConsentVerifier, Windows.Security.Credentials.UI, ContentType = WindowsRuntime] | Out-Null

        """.trimIndent() + "\n"
    }
}
