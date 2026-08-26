package it.mybudget.core.auth

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.awt.Desktop
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * Accesso con Google per l'applicazione Windows.
 *
 * Il flusso e' quello previsto per le applicazioni installate: si apre il
 * browser di sistema, l'utente si autentica li' e Google rimanda un codice a
 * un server temporaneo che ascolta su 127.0.0.1. L'applicazione non vede mai
 * la password, e l'utente si autentica nella finestra del proprio browser,
 * dove puo' controllare l'indirizzo.
 *
 * Il codice e' protetto da PKCE: chi intercettasse il codice non potrebbe
 * comunque scambiarlo, perche' non conosce il verificatore. Il parametro
 * `state` protegge invece dal caso opposto, cioe' una risposta indotta da
 * qualcun altro verso il nostro server locale.
 */
class DesktopGoogleSignIn(
    private val clientId: String,
    private val clientSecret: String,
    private val openBrowser: (String) -> Unit = ::apriNelBrowser,
) {

    /**
     * @return il token identita' di Google, da passare a [FirebaseAuthClient].
     */
    suspend fun requestIdToken(): GoogleTokenResult = withContext(Dispatchers.IO) {
        if (clientId.isBlank()) {
            return@withContext GoogleTokenResult.Failure(
                "Manca il client ID desktop. Compila secrets.properties seguendo docs/firebase.html."
            )
        }

        val verifier = randomUrlSafe(64)
        val challenge = sha256Base64Url(verifier)
        val state = randomUrlSafe(24)

        val attesa = CompletableFuture<CallbackResult>()
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        val porta = server.address.port
        val redirectUri = "http://127.0.0.1:$porta"

        server.createContext("/") { exchange -> gestisciRitorno(exchange, state, attesa) }
        server.executor = null
        server.start()

        try {
            openBrowser(authorizeUrl(redirectUri, challenge, state))

            // Cinque minuti: il tempo di scegliere l'account, inserire la
            // password e superare eventualmente la verifica in due passaggi.
            val esito = withTimeoutOrNull(5 * 60 * 1000L) {
                runCatching { attesa.get(5, TimeUnit.MINUTES) }.getOrNull()
            } ?: return@withContext GoogleTokenResult.Failure(
                "Tempo scaduto in attesa della risposta di Google."
            )

            when (esito) {
                is CallbackResult.Denied -> GoogleTokenResult.Cancelled
                is CallbackResult.Error -> GoogleTokenResult.Failure(esito.message)
                is CallbackResult.Code -> scambiaCodice(esito.code, verifier, redirectUri)
            }
        } catch (e: Throwable) {
            GoogleTokenResult.Failure("Non e' stato possibile avviare l'accesso con Google.", e)
        } finally {
            server.stop(1)
        }
    }

    private fun authorizeUrl(redirectUri: String, challenge: String, state: String): String =
        buildString {
            append("https://accounts.google.com/o/oauth2/v2/auth")
            append("?client_id=").append(enc(clientId))
            append("&redirect_uri=").append(enc(redirectUri))
            append("&response_type=code")
            append("&scope=").append(enc("openid email profile"))
            append("&code_challenge=").append(challenge)
            append("&code_challenge_method=S256")
            append("&state=").append(state)
            // Costringe a scegliere l'account invece di riusare in silenzio
            // l'ultimo usato nel browser: su un computer condiviso e' la
            // differenza fra accedere col proprio account e con quello di un altro.
            append("&prompt=select_account")
        }

    private fun gestisciRitorno(
        exchange: HttpExchange,
        statoAtteso: String,
        attesa: CompletableFuture<CallbackResult>,
    ) {
        val parametri = queryParams(exchange.requestURI.rawQuery)
        val risultato = when {
            parametri["state"] != statoAtteso ->
                CallbackResult.Error("La risposta di Google non corrisponde alla richiesta inviata.")
            parametri["error"] == "access_denied" -> CallbackResult.Denied
            parametri["error"] != null ->
                CallbackResult.Error("Google ha rifiutato l'accesso: ${parametri["error"]}")
            parametri["code"] != null -> CallbackResult.Code(parametri.getValue("code"))
            else -> CallbackResult.Error("Risposta di Google incompleta.")
        }

        val pagina = paginaDiChiusura(risultato)
        val byte = pagina.toByteArray(Charsets.UTF_8)
        exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
        exchange.sendResponseHeaders(200, byte.size.toLong())
        exchange.responseBody.use { it.write(byte) }
        attesa.complete(risultato)
    }

    private suspend fun scambiaCodice(
        code: String,
        verifier: String,
        redirectUri: String,
    ): GoogleTokenResult = withContext(Dispatchers.IO) {
        val corpo = buildString {
            append("code=").append(enc(code))
            append("&client_id=").append(enc(clientId))
            if (clientSecret.isNotBlank()) append("&client_secret=").append(enc(clientSecret))
            append("&code_verifier=").append(enc(verifier))
            append("&grant_type=authorization_code")
            append("&redirect_uri=").append(enc(redirectUri))
        }

        val connection = (URI("https://oauth2.googleapis.com/token").toURL().openConnection()
            as java.net.HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            connectTimeout = 15_000
            readTimeout = 15_000
        }
        try {
            connection.outputStream.use { it.write(corpo.toByteArray(Charsets.UTF_8)) }
            val testo = if (connection.responseCode in 200..299) {
                connection.inputStream.bufferedReader().use { it.readText() }
            } else {
                val errore = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                return@withContext GoogleTokenResult.Failure(traduciErroreToken(errore))
            }
            val idToken = estrai(testo, "id_token")
            if (idToken.isBlank()) {
                GoogleTokenResult.Failure("Google non ha restituito un token identita'.")
            } else {
                GoogleTokenResult.Success(idToken)
            }
        } catch (e: Throwable) {
            GoogleTokenResult.Failure("Scambio del codice con Google non riuscito.", e)
        } finally {
            connection.disconnect()
        }
    }

    private fun traduciErroreToken(corpo: String): String = when {
        corpo.contains("invalid_client") ->
            "Google non riconosce il client desktop. Controlla client ID e segreto in secrets.properties."
        corpo.contains("redirect_uri_mismatch") ->
            "L'indirizzo di ritorno non e' accettato. Il client OAuth deve essere di tipo " +
                "\"Applicazione desktop\", non web."
        corpo.contains("invalid_grant") ->
            "Il codice ricevuto da Google non e' piu' valido. Riprova ad accedere."
        else -> "Google ha rifiutato lo scambio del codice."
    }

    private sealed interface CallbackResult {
        data class Code(val code: String) : CallbackResult
        data object Denied : CallbackResult
        data class Error(val message: String) : CallbackResult
    }

    /**
     * Quello che l'utente vede nel browser quando torna indietro. Vale la pena
     * curarla: e' l'unica pagina web di tutta l'applicazione, e una schermata
     * bianca con scritto "OK" fa sembrare rotto qualcosa che ha funzionato.
     */
    private fun paginaDiChiusura(risultato: CallbackResult): String {
        val (titolo, messaggio, colore) = when (risultato) {
            is CallbackResult.Code -> Triple(
                "Accesso completato",
                "Puoi chiudere questa scheda e tornare a MyBudget.",
                "#1E6B49",
            )
            CallbackResult.Denied -> Triple(
                "Accesso annullato",
                "Non e' stato concesso nessun permesso. Puoi chiudere questa scheda.",
                "#5D6860",
            )
            is CallbackResult.Error -> Triple(
                "Qualcosa non ha funzionato",
                risultato.message,
                "#A3382A",
            )
        }
        return """
            <!doctype html>
            <html lang="it">
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width, initial-scale=1">
              <title>$titolo - MyBudget</title>
              <style>
                :root { color-scheme: light dark; }
                body {
                  margin: 0; min-height: 100vh;
                  display: flex; align-items: center; justify-content: center;
                  background: #F6F8F4; color: #151A16;
                  font-family: "Segoe UI", system-ui, sans-serif;
                }
                @media (prefers-color-scheme: dark) {
                  body { background: #0F1210; color: #E7EDE6; }
                  .card { background: #171B18 !important; border-color: #2A312B !important; }
                }
                .card {
                  background: #fff; border: 1px solid #DCE3D6;
                  padding: 40px 44px; max-width: 30rem; text-align: center;
                }
                .mark { width: 34px; height: 34px; border-radius: 5px; background: $colore; margin: 0 auto 22px; }
                h1 { font-size: 1.35rem; margin: 0 0 10px; font-weight: 600; }
                p { margin: 0; opacity: .75; line-height: 1.6; }
              </style>
            </head>
            <body>
              <div class="card">
                <div class="mark"></div>
                <h1>$titolo</h1>
                <p>$messaggio</p>
              </div>
            </body>
            </html>
        """.trimIndent()
    }

    private fun queryParams(raw: String?): Map<String, String> =
        raw.orEmpty().split("&").mapNotNull { pezzo ->
            val i = pezzo.indexOf('=')
            if (i <= 0) null
            else pezzo.substring(0, i) to java.net.URLDecoder.decode(pezzo.substring(i + 1), "UTF-8")
        }.toMap()

    private fun estrai(json: String, campo: String): String =
        Regex("\"$campo\"\\s*:\\s*\"([^\"]+)\"").find(json)?.groupValues?.get(1).orEmpty()

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private companion object {
        val random = SecureRandom()

        fun randomUrlSafe(bytes: Int): String {
            val buffer = ByteArray(bytes)
            random.nextBytes(buffer)
            return Base64.getUrlEncoder().withoutPadding().encodeToString(buffer)
        }

        fun sha256Base64Url(value: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.US_ASCII))
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
        }
    }
}

private fun apriNelBrowser(url: String) {
    val desktop = if (Desktop.isDesktopSupported()) Desktop.getDesktop() else null
    if (desktop != null && desktop.isSupported(Desktop.Action.BROWSE)) {
        desktop.browse(URI(url))
    } else {
        // Riserva per gli ambienti dove AWT non riesce ad aprire il browser.
        ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url).start()
    }
}
