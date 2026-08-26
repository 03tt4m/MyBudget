package it.mybudget.core.auth

import android.content.Context

/**
 * Conserva la sessione nelle preferenze private dell'applicazione.
 *
 * Su Android la cartella dati di un'app e' isolata dalle altre app dal
 * sistema operativo: e' questa la protezione, non la cifratura del file.
 * Su un dispositivo con root o gia' sbloccato in mano a qualcun altro non
 * difende, ed e' bene saperlo invece di illudersi.
 */
class PrefsSessionStore(context: Context) : SessionStore {

    private val prefs = context.applicationContext
        .getSharedPreferences("mybudget.sessione", Context.MODE_PRIVATE)

    override fun load(): AuthSession? = SessionCodec.decode(prefs.getString(CHIAVE, null))

    override fun save(session: AuthSession) {
        prefs.edit().putString(CHIAVE, SessionCodec.encode(session)).apply()
    }

    override fun clear() {
        prefs.edit().remove(CHIAVE).apply()
    }

    private companion object {
        const val CHIAVE = "sessione"
    }
}
