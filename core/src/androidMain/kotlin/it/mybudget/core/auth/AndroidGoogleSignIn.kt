package it.mybudget.core.auth

import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

/**
 * Accesso con Google su Android, tramite Credential Manager.
 *
 * L'app non vede mai la password: chiede al sistema un token identita' e il
 * sistema mostra il selettore degli account. Il `serverClientId` e' il client
 * OAuth **web** del progetto Firebase, non quello Android: e' l'audience per
 * cui Google firma il token, e Firebase accetta solo quello. E' l'errore piu'
 * comune di questa configurazione, e produce un rifiuto che non lo spiega.
 */
class AndroidGoogleSignIn(
    private val context: Context,
    private val serverClientId: String,
) {

    /**
     * @param filtraAccountGiaUsati quando vero mostra solo gli account gia'
     *   collegati all'app, che rende il rientro piu' rapido. Al primo accesso
     *   deve essere falso, altrimenti il selettore appare vuoto.
     */
    suspend fun requestIdToken(filtraAccountGiaUsati: Boolean = false): GoogleTokenResult {
        if (serverClientId.isBlank()) {
            return GoogleTokenResult.Failure(
                "Manca il client ID web. Compila secrets.properties seguendo docs/firebase.html."
            )
        }

        val opzione = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(filtraAccountGiaUsati)
            .setServerClientId(serverClientId)
            .setAutoSelectEnabled(false)
            .build()

        val richiesta = GetCredentialRequest.Builder()
            .addCredentialOption(opzione)
            .build()

        return try {
            val risposta = CredentialManager.create(context).getCredential(context, richiesta)
            val credenziale = risposta.credential
            if (credenziale.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                return GoogleTokenResult.Failure("Il sistema ha restituito una credenziale inattesa.")
            }
            val google = GoogleIdTokenCredential.createFrom(credenziale.data)
            GoogleTokenResult.Success(google.idToken)
        } catch (e: GetCredentialCancellationException) {
            GoogleTokenResult.Cancelled
        } catch (e: NoCredentialException) {
            if (filtraAccountGiaUsati) {
                // Nessun account gia' autorizzato: si riprova mostrandoli tutti.
                requestIdToken(filtraAccountGiaUsati = false)
            } else {
                GoogleTokenResult.Failure(
                    "Nessun account Google disponibile su questo dispositivo. " +
                        "Aggiungine uno dalle impostazioni di sistema."
                )
            }
        } catch (e: GetCredentialException) {
            GoogleTokenResult.Failure(traduci(e), e)
        } catch (e: Throwable) {
            GoogleTokenResult.Failure("Accesso con Google non riuscito.", e)
        }
    }

    /**
     * Dice al sistema di dimenticare l'account scelto per questa app.
     *
     * Senza, il prossimo accesso ripropone in silenzio lo stesso account: chi
     * ha appena revocato e vuole entrare con un altro si ritroverebbe di nuovo
     * dentro con quello di prima, senza che nessuno gli abbia chiesto niente.
     *
     * Se fallisce non si fa niente: e' una comodita' del selettore, e l'account
     * lato Firebase e' gia' stato cancellato comunque.
     */
    suspend fun dimenticaAccount() {
        runCatching {
            CredentialManager.create(context)
                .clearCredentialState(ClearCredentialStateRequest())
        }
    }

    private fun traduci(e: GetCredentialException): String {
        val dettaglio = e.message.orEmpty()
        return when {
            dettaglio.contains("10:", ignoreCase = true) || dettaglio.contains("DEVELOPER_ERROR", true) ->
                "Google ha rifiutato la richiesta perche' la configurazione non combacia. " +
                    "Di solito manca l'impronta SHA-1 di questa build fra quelle registrate " +
                    "nel progetto Firebase, oppure il nome pacchetto e' diverso."
            dettaglio.contains("network", true) ->
                "Nessuna connessione. L'accesso con Google richiede la rete."
            else -> "Accesso con Google non riuscito."
        }
    }
}
