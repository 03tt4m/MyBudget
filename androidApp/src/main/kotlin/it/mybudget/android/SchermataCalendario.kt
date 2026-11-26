package it.mybudget.android

import androidx.compose.material.icons.rounded.ChevronLeft
import it.mybudget.ui.*

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.mybudget.core.home.DateRange
import it.mybudget.core.home.GiornoCalendario
import it.mybudget.core.home.HomeRepository
import it.mybudget.core.home.TxnRow
import it.mybudget.core.home.oggi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/** I totali giorno per giorno di un mese e i suoi movimenti. */
class DatiCalendario(versione: Flow<Long>, private val home: HomeRepository) :
    DatiSchermata<DatiCalendario.Richiesta, DatiCalendario.Stato>(
        versione, Richiesta(MeseCalendario.di(oggi()).intervallo, 0), Stato(emptyMap(), emptyList()),
    ) {
    // revisione: quella della schermata principale, che sale anche per cio'
    // che il database non vede (svuotamento, uscita dall'account).
    data class Richiesta(val mese: DateRange, val revisione: Int)
    data class Stato(val giorni: Map<Long, GiornoCalendario>, val movimenti: List<TxnRow>)

    override fun carica(p: Richiesta) = Stato(
        home.calendario(p.mese),
        home.transactions(p.mese, includeTransfers = true),
    )
}

/**
 * Il mese a calendario, come in Money Manager: per ogni giorno quanto e' entrato
 * e quanto e' uscito. Toccando un giorno si vedono i suoi movimenti sotto.
 *
 * Risponde a una domanda che l'elenco della home lascia difficile: "in quali
 * giorni ho speso", a colpo d'occhio, senza scorrere.
 */
@Composable
fun SchermataCalendario(
    home: HomeRepository,
    revisione: Int,
    onIndietro: () -> Unit,
    onApriTransazione: (String) -> Unit,
) {
    val dataOggi = remember { oggi() }
    var mese by rememberSaveable(stateSaver = MeseCalendario.Saver) { mutableStateOf(MeseCalendario.di(dataOggi)) }

    BackHandler(onBack = onIndietro)

    val dati = datiSchermata(DatiCalendario::class.java) { DatiCalendario(it, home) }
    val stato by dati.osserva(DatiCalendario.Richiesta(mese.intervallo, revisione))
    val giorni = stato.giorni
    val movimentiDelMese = stato.movimenti
    val delGiorno = movimentiDelMese.delGiorno(mese.scelto)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 16.dp)) {
        item {
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onIndietro) { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.ChevronLeft, contentDescription = null); Text("Indietro") }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { mese = mese.sposta(-1, dataOggi) }) { Text("‹", fontSize = 20.sp) }
                Text(
                    meseBreve(mese.primo).replaceFirstChar { it.uppercase() },
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                )
                TextButton(onClick = { mese = mese.sposta(1, dataOggi) }) { Text("›", fontSize = 20.sp) }
            }
            TotaliMese(giorni, Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
        }
        item {
            // Scorrendo sulla griglia si sfoglia il mese, come con le frecce.
            androidx.compose.foundation.layout.Box(Modifier.scorriMese { mese = mese.sposta(it, dataOggi) }) {
                GrigliaMese(mese, giorni, dataOggi, compatta = true, onScegli = { mese = mese.scegli(it) })
            }
        }
        item {
            Spacer(Modifier.height(14.dp))
            Text(
                etichettaGiornoIntelligente(mese.scelto, dataOggi),
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
            if (delGiorno.isEmpty()) {
                Text(
                    "Nessun movimento.", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(4.dp),
                )
            }
        }
        items(delGiorno, key = { it.txnId }) { r -> RigaMovimentoGiorno(r) { onApriTransazione(r.txnId) } }
    }
}
