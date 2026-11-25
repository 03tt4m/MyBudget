package it.mybudget.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.mybudget.core.sync.IndicatoreSync
import it.mybudget.ui.IndicatoreSincronizzazione
import it.mybudget.ui.SezioneMenu

/**
 * Dove si e' nell'app: la sezione aperta e, sopra, la pagina Menu se e'
 * aperta. Uno stato solo, cosi' le due cose non possono contraddirsi e ogni
 * passaggio (schede, menu, indietro) sta qui invece che sparso fra i clic.
 *
 * Il menu e' uno solo: la scheda Menu in basso. Fino alla 1.5 c'era anche un
 * menu a scomparsa da sinistra con le stesse voci in un altro ordine.
 */
data class Posizione(
    val sezione: SezioneMenu = SezioneMenu.HOME,
    val inMenu: Boolean = false,
) {
    /** La scheda da evidenziare in basso. */
    val scheda: Scheda get() = if (inMenu) Scheda.MENU else sezione.scheda()

    /** Sulla home, a guardare i movimenti: e' da qui che il + propone il periodo aperto. */
    val suHome: Boolean get() = sezione == SezioneMenu.HOME && !inMenu

    fun vai(s: SezioneMenu) = Posizione(s)

    fun apri(s: Scheda) = s.sezione?.let(::vai) ?: copy(inMenu = true)

    /**
     * Il tasto indietro: dal Menu alla home, da una sezione aperta dal Menu al
     * Menu, dalle altre alla home. Nullo sulla home: tocca a chi chiama
     * decidere se uscire.
     */
    fun indietro(): Posizione? = when {
        inMenu -> Posizione()
        sezione.scheda() == Scheda.MENU -> copy(inMenu = true)
        sezione != SezioneMenu.HOME -> Posizione()
        else -> null
    }
}

/**
 * L'intestazione comune: il titolo, con la freccia indietro quando la
 * schermata e' una pagina dentro una sezione.
 */
@Composable
fun BarraSuperiore(
    titolo: String,
    onIndietro: (() -> Unit)? = null,
    /** Lo stato della sincronizzazione, per l'indicatore discreto a destra del titolo. */
    sync: IndicatoreSync? = null,
    onSincronizza: (() -> Unit)? = null,
    azioni: @Composable () -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 24.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onIndietro != null) {
            IconButton(onClick = onIndietro, modifier = Modifier.size(44.dp)) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Indietro",
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        Text(
            titolo,
            Modifier.weight(1f).padding(start = if (onIndietro != null) 6.dp else 12.dp),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        Row(horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            if (sync != null && onSincronizza != null) IndicatoreSincronizzazione(sync, onSincronizza)
            azioni()
        }
    }
}

/** Importa: c'e' nel menu come su Windows; l'import di un CSV arriva con la 2.0. */
@Composable
fun SchermataImportaInArrivo(onIndietro: () -> Unit) {
    androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.fillMaxWidth()) {
        BarraSuperiore(titolo = SezioneMenu.IMPORTA.titolo, onIndietro = onIndietro)
        Text(
            "Qui arriva l'import di un file CSV dalla banca, con la scelta delle colonne " +
                "e il controllo dei movimenti gia' presenti.",
            Modifier.padding(24.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
