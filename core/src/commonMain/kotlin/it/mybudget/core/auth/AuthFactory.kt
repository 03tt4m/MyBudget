package it.mybudget.core.auth

import it.mybudget.core.config.AppConfig
import it.mybudget.core.net.createHttpClient

/**
 * Costruisce l'autenticazione senza che le applicazioni debbano sapere quale
 * libreria HTTP c'e' sotto. Se un domani Ktor venisse sostituito, i due moduli
 * dell'interfaccia non se ne accorgerebbero.
 */
fun createAuthRepository(
    store: SessionStore,
    now: () -> Long,
    apiKey: String = AppConfig.FIREBASE_API_KEY,
): AuthRepository = AuthRepository(
    client = FirebaseAuthClient(apiKey = apiKey, http = createHttpClient(), now = now),
    store = store,
    now = now,
)
