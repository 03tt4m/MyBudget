package it.mybudget.next.schermate

import it.mybudget.ui.*

import it.mybudget.next.Contenitore

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.mybudget.core.home.GiornoCalendario
import it.mybudget.core.home.TxnRow
import it.mybudget.core.home.oggi

/**
 * Il mese a calendario, come su Android: entrate e uscite di ogni giorno, e a
 * destra i movimenti del giorno scelto. Si rilegge quando cambia lo snapshot,
 * cioè dopo un salvataggio o una sincronizzazione.
 */
@Composable
fun CalendarioScreen(
    container: Contenitore,
    onChiudi: () -> Unit,
    onApriTransazione: (String) -> Unit,
) {
    val dataOggi = remember { oggi() }
    var mese by remember { mutableStateOf(MeseCalendario.di(dataOggi)) }
    val snapshot by container.store.snapshot.collectAsState()

    val giorni = rememberCaricato(mese.primo, snapshot, iniziale = emptyMap<Long, GiornoCalendario>()) {
        container.home.calendario(mese.intervallo)
    }
    val movimentiDelMese = rememberCaricato(mese.primo, snapshot, iniziale = emptyList<TxnRow>()) {
        container.home.transactions(mese.intervallo, includeTransfers = true)
    }
    val delGiorno = movimentiDelMese.delGiorno(mese.scelto)

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onChiudi) { Text("‹  Home") }
                Spacer(Modifier.width(12.dp))
                Text("Calendario", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { mese = mese.sposta(-1, dataOggi) }) { Text("‹", fontSize = 20.sp) }
                Text(
                    meseBreve(mese.primo).replaceFirstChar { it.uppercase() },
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                )
                TextButton(onClick = { mese = mese.sposta(1, dataOggi) }) { Text("›", fontSize = 20.sp) }
                TextButton(onClick = { mese = MeseCalendario.di(dataOggi) }) { Text("Oggi") }
            }
            TotaliMese(giorni, Modifier.padding(horizontal = 36.dp), disposizione = Arrangement.spacedBy(28.dp))
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxSize().padding(start = 28.dp, end = 28.dp, bottom = 20.dp)) {
                GrigliaMese(
                    mese, giorni, dataOggi, compatta = false,
                    onScegli = { mese = mese.scegli(it) },
                    modifier = Modifier.weight(1.6f).fillMaxHeight(),
                )
                Spacer(Modifier.width(20.dp))
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Text(
                        etichettaGiornoIntelligente(mese.scelto, dataOggi),
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    if (delGiorno.isEmpty()) {
                        Text("Nessun movimento.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(delGiorno, key = { it.txnId }) { r -> RigaMovimentoGiorno(r) { onApriTransazione(r.txnId) } }
                    }
                }
            }
        }
    }
}
