package it.mybudget.android

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import it.mybudget.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import it.mybudget.core.home.oggi
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/**
 * Il selettore di data dell'editor: le tre risposte quasi sempre giuste, e il
 * calendario per tutte le altre.
 *
 * Inserendo scontrini a mano la data e' quasi sempre oggi, ieri, o la stessa
 * dell'ultimo movimento appena scritto. Farla scegliere sul calendario ogni
 * volta vorrebbe dire far pagare a tutti il caso raro.
 */
@Composable
fun DialogoScegliData(
    corrente: LocalDate,
    ultimaInserita: LocalDate?,
    onAnnulla: () -> Unit,
    onScelta: (LocalDate) -> Unit,
) {
    val dataOggi = remember { oggi() }
    var calendario by remember { mutableStateOf(false) }

    if (calendario) {
        DialogoCalendario(
            iniziale = corrente,
            onAnnulla = { calendario = false },
            onScelta = onScelta,
        )
        return
    }

    val ieri = dataOggi.plus(DatePeriod(days = -1))

    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text("Quando") },
        text = {
            Column {
                ScorciatoiaData("Oggi", dataOggi, corrente) { onScelta(dataOggi) }
                ScorciatoiaData("Ieri", ieri, corrente) { onScelta(ieri) }
                // Manca finche' il registro e' vuoto: un pulsante che non sa
                // dove mandarti e' peggio di un pulsante che non c'e'.
                if (ultimaInserita != null) {
                    ScorciatoiaData("Come l'ultima", ultimaInserita, corrente) {
                        onScelta(ultimaInserita)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    Modifier.fillMaxWidth().clickable { calendario = true }.padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.Icon(Icons.Rounded.CalendarMonth, contentDescription = null, Modifier.padding(end = 12.dp))
                    Text("Scegli sul calendario", fontWeight = FontWeight.Medium)
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onAnnulla) { Text("Annulla") } },
    )
}

@Composable
private fun ScorciatoiaData(
    etichetta: String,
    data: LocalDate,
    corrente: LocalDate,
    onClick: () -> Unit,
) {
    val scelta = data == corrente
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            etichetta,
            fontWeight = if (scelta) FontWeight.Bold else FontWeight.Medium,
            color = if (scelta) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurface,
        )
        Text(
            dataEstesa(data),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Un calendario a comparsa per scegliere una data.
 *
 * E' scritto a mano invece di prendere quello di Material3, che e' ancora
 * sperimentale e localizzato dal sistema: qui i nomi dei mesi e dei giorni
 * devono venire uguali a quelli del resto dell'app, e l'anno deve potersi
 * cambiare con un tocco perche' capita spesso di inserire un movimento
 * vecchio di mesi.
 */
@Composable
fun DialogoCalendario(
    iniziale: LocalDate,
    titolo: String = "Scegli la data",
    onAnnulla: () -> Unit,
    onScelta: (LocalDate) -> Unit,
) {
    val dataOggi = remember { oggi() }
    var scelta by remember(iniziale) { mutableStateOf(iniziale) }
    // Il mese mostrato: sempre ancorato al primo giorno, cosi' spostarsi di un
    // mese non inciampa sul 31 di un mese che ne ha 30.
    var mese by remember(iniziale) { mutableStateOf(LocalDate(iniziale.year, iniziale.month, 1)) }
    var scegliAnno by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text(titolo) },
        text = {
            Column {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = { mese = mese.plus(DatePeriod(months = -1)) },
                        enabled = !scegliAnno,
                    ) { androidx.compose.material3.Icon(Icons.Rounded.ChevronLeft, contentDescription = "Mese prima") }

                    // Toccando il titolo si salta di anno: senza, per arrivare
                    // al 2021 servirebbero sessanta tocchi sulla freccia.
                    TextButton(onClick = { scegliAnno = !scegliAnno }) {
                        Text(
                            "${nomeMese(mese).replaceFirstChar { it.uppercase() }} ${mese.year}",
                            fontWeight = FontWeight.SemiBold,
                        )
                        androidx.compose.material3.Icon(if (scegliAnno) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null)
                    }

                    TextButton(
                        onClick = { mese = mese.plus(DatePeriod(months = 1)) },
                        enabled = !scegliAnno,
                    ) { androidx.compose.material3.Icon(Icons.Rounded.ChevronRight, contentDescription = "Mese dopo") }
                }

                Spacer(Modifier.height(8.dp))

                if (scegliAnno) {
                    ElencoAnni(
                        selezionato = mese.year,
                        finoA = dataOggi.year + 1,
                        onAnno = {
                            mese = LocalDate(it, mese.month, 1)
                            scegliAnno = false
                        },
                    )
                } else {
                    GrigliaMese(
                        mese = mese,
                        selezionata = scelta,
                        oggi = dataOggi,
                        onGiorno = { scelta = it },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { onScelta(scelta) }) { Text("Scegli") } },
        dismissButton = { TextButton(onClick = onAnnulla) { Text("Annulla") } },
    )
}

/**
 * Le due date di un intervallo scelto a mano.
 *
 * Ognuna apre lo stesso calendario: due campi da digitare sarebbero stati meno
 * codice, ma e' esattamente la cosa che non funzionava.
 */
@Composable
fun DialogoIntervallo(
    daIniziale: LocalDate,
    aIniziale: LocalDate,
    onAnnulla: () -> Unit,
    onScelto: (LocalDate, LocalDate) -> Unit,
) {
    var da by remember { mutableStateOf(daIniziale) }
    var a by remember { mutableStateOf(aIniziale) }
    var apri by remember { mutableStateOf<Int?>(null) }

    val quale = apri
    if (quale != null) {
        DialogoCalendario(
            iniziale = if (quale == 0) da else a,
            titolo = if (quale == 0) "Dal giorno" else "Al giorno",
            onAnnulla = { apri = null },
            onScelta = {
                if (quale == 0) da = it else a = it
                apri = null
            },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text("Periodo personalizzato") },
        text = {
            Column {
                EstremoIntervallo("Dal", da) { apri = 0 }
                EstremoIntervallo("Al", a) { apri = 1 }
                Spacer(Modifier.height(8.dp))
                Text(
                    "${giorniFra(da, a)} giorni, estremi compresi.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onScelto(da, a) }) { Text("Mostra") } },
        dismissButton = { TextButton(onClick = onAnnulla) { Text("Annulla") } },
    )
}

@Composable
private fun EstremoIntervallo(etichetta: String, data: LocalDate, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(etichetta, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(dataEstesa(data), fontWeight = FontWeight.Medium)
    }
}

private fun giorniFra(da: LocalDate, a: LocalDate): Int {
    val primo = minOf(da, a).toEpochDays()
    val ultimo = maxOf(da, a).toEpochDays()
    return (ultimo - primo).toInt() + 1
}

@Composable
private fun GrigliaMese(
    mese: LocalDate,
    selezionata: LocalDate,
    oggi: LocalDate,
    onGiorno: (LocalDate) -> Unit,
) {
    val giorniNelMese = mese.plus(DatePeriod(months = 1)).plus(DatePeriod(days = -1)).day
    // Lunedi' in prima colonna, come si legge un calendario italiano.
    val vuotiIniziali = mese.dayOfWeek.ordinal
    val celle = buildList<LocalDate?> {
        repeat(vuotiIniziali) { add(null) }
        (1..giorniNelMese).forEach { add(LocalDate(mese.year, mese.month, it)) }
    }

    Column {
        Row(Modifier.fillMaxWidth()) {
            listOf("L", "M", "M", "G", "V", "S", "D").forEach { g ->
                Text(
                    g,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        celle.chunked(7).forEach { settimana ->
            Row(Modifier.fillMaxWidth()) {
                // L'ultima settimana puo' essere corta: si riempie di vuoti,
                // altrimenti i giorni scivolerebbero sotto la colonna sbagliata.
                (settimana + List(7 - settimana.size) { null }).forEach { giorno ->
                    Box(Modifier.weight(1f).padding(2.dp), Alignment.Center) {
                        if (giorno != null) {
                            Giorno(giorno, giorno == selezionata, giorno == oggi) { onGiorno(giorno) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Giorno(giorno: LocalDate, selezionato: Boolean, eOggi: Boolean, onClick: () -> Unit) {
    val sfondo = when {
        selezionato -> MaterialTheme.colorScheme.primary
        eOggi -> MaterialTheme.colorScheme.secondaryContainer
        else -> Color.Transparent
    }
    Box(
        Modifier.size(38.dp).clip(CircleShape).background(sfondo).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            giorno.day.toString(),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selezionato || eOggi) FontWeight.SemiBold else FontWeight.Normal,
            color = when {
                selezionato -> MaterialTheme.colorScheme.onPrimary
                eOggi -> MaterialTheme.colorScheme.onSecondaryContainer
                else -> MaterialTheme.colorScheme.onSurface
            },
        )
    }
}

@Composable
private fun ElencoAnni(selezionato: Int, finoA: Int, onAnno: (Int) -> Unit) {
    // Dal 2018: lo storico comincia nel 2021 e un margine non fa male.
    val anni = (finoA downTo 2018).toList()
    LazyColumn(Modifier.heightIn(max = 260.dp)) {
        items(anni) { anno ->
            Text(
                anno.toString(),
                Modifier.fillMaxWidth().clickable { onAnno(anno) }.padding(vertical = 12.dp),
                textAlign = TextAlign.Center,
                fontWeight = if (anno == selezionato) FontWeight.Bold else FontWeight.Normal,
                color = if (anno == selezionato) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

private fun nomeMese(data: LocalDate): String = listOf(
    "gennaio", "febbraio", "marzo", "aprile", "maggio", "giugno",
    "luglio", "agosto", "settembre", "ottobre", "novembre", "dicembre",
)[data.month.ordinal]
