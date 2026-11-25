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

    override suspend fun disponibilita(): Disponibilita {
        if (!suWindows()) return Disponibilita.ASSENTE
        return when (esegui(SCRIPT_BASE + "Await ([Windows.Security.Credentials.UI.UserConsentVerifier]::CheckAvailabilityAsync()) ([Windows.Security.Credentials.UI.UserConsentVerifierAvailability])")) {
            "Available" -> Disponibilita.PRONTA
            "NotConfiguredForUser" -> Disponibilita.DA_CONFIGURARE
            else -> Disponibilita.ASSENTE
        }
    }

    override suspend fun verifica(motivo: String): EsitoVerifica {
        if (!suWindows()) return EsitoVerifica.NON_DISPONIBILE
        val testo = motivo.replace("'", "''")
        return when (esegui(SCRIPT_BASE + "Await ([Windows.Security.Credentials.UI.UserConsentVerifier]::RequestVerificationAsync('$testo')) ([Windows.Security.Credentials.UI.UserConsentVerificationResult])")) {
            "Verified" -> EsitoVerifica.RIUSCITA
            "DeviceNotPresent", "NotConfiguredForUser", "DisabledByPolicy" -> EsitoVerifica.NON_DISPONIBILE
            // Canceled, RetriesExhausted, DeviceBusy, o PowerShell che non risponde.
            else -> EsitoVerifica.ANNULLATA
        }
    }

    private suspend fun esegui(script: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val codificato = Base64.getEncoder().encodeToString(script.toByteArray(Charsets.UTF_16LE))
            val processo = ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-EncodedCommand", codificato)
                .redirectErrorStream(true).start()
            if (!processo.waitFor(attesaMassimaSecondi, TimeUnit.SECONDS)) {
                processo.destroyForcibly()
                return@runCatching null
            }
            processo.inputStream.bufferedReader().readLines().lastOrNull { it.isNotBlank() }?.trim()
        }.getOrNull()
    }

    private fun suWindows() = System.getProperty("os.name").orEmpty().startsWith("Windows")

    private companion object {
        /** PowerShell 5 non sa aspettare un'operazione WinRT: la si trasforma in un Task .NET. */
        val SCRIPT_BASE = """
            Add-Type -AssemblyName System.Runtime.WindowsRuntime
            ${'$'}asTask = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { ${'$'}_.Name -eq 'AsTask' -and ${'$'}_.GetParameters().Count -eq 1 -and ${'$'}_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0]
            function Await(${'$'}op, ${'$'}tipo) { ${'$'}t = ${'$'}asTask.MakeGenericMethod(${'$'}tipo).Invoke(${'$'}null, @(${'$'}op)); ${'$'}t.Wait(-1) | Out-Null; ${'$'}t.Result }
            [Windows.Security.Credentials.UI.UserConsentVerifier, Windows.Security.Credentials.UI, ContentType = WindowsRuntime] | Out-Null

        """.trimIndent() + "\n"
    }
}
