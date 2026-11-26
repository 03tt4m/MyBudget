package it.mybudget.ui

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.mybudget.core.notify.GIORNI_DELLA_SETTIMANA
import it.mybudget.core.notify.NotificationFrequency
import it.mybudget.core.notify.NotificationSetting

/*
 * Le regolazioni di un avviso e i due controlli che usano, uguali su Android
 * e su Windows: stanno qui perche' la stessa scheda non si scriva due volte.
 */

/**
 * Un avviso con il suo interruttore, e sotto quello che si puo' regolare.
 *
 * I due che aspettano il loro modulo restano elencati e spenti: una voce che
 * compare dal nulla fra sei mesi e' peggio di una voce che dice cosa aspetta.
 *
 * Le regolazioni compaiono solo quando l'avviso e' acceso, con l'animazione di
 * apertura: sono cinque righe per dieci avvisi, e mostrarle sempre vorrebbe
 * dire cinquanta righe di cui quarantacinque non contano niente.
 */
@Composable
fun RigaAvviso(
    impostazione: NotificationSetting,
    onCambia: (NotificationSetting) -> Unit,
) {
    Card(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Column(Modifier.padding(14.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(impostazione.kind.etichetta, fontWeight = FontWeight.Medium)
                    Text(
                        if (impostazione.kind.pronto) impostazione.kind.descrizione
                        else "${impostazione.kind.descrizione} Aspetta il suo modulo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (impostazione.enabled && impostazione.kind.pronto) {
                        Text(
                            impostazione.riassunto(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Switch(
                    checked = impostazione.enabled,
                    enabled = impostazione.kind.pronto,
                    onCheckedChange = { onCambia(impostazione.copy(enabled = it)) },
                )
            }

            AnimatedVisibility(visible = impostazione.enabled && impostazione.kind.pronto) {
                Column {
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider()
                    QuandoAvviso(impostazione, onCambia)

                    impostazione.kind.soglia?.let { cosa ->
                        Spacer(Modifier.height(4.dp))
                        Regolatore(
                            etichetta = cosa,
                            valore = impostazione.threshold,
                            minimo = impostazione.kind.sogliaMinima,
                            massimo = impostazione.kind.sogliaMassima,
                            onCambia = { onCambia(impostazione.copy(threshold = it)) },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Quando esce l'avviso: la cadenza, il giorno che la cadenza richiede, e l'ora.
 *
 * La cadenza si sceglie per ogni avviso e non e' piu' decisa dal tipo: "il
 * credito fermo, tutte le domeniche" e "il credito fermo, ogni tre giorni" sono
 * entrambe risposte sensate, e quale sia la propria non poteva saperlo il
 * codice.
 */
@Composable
private fun QuandoAvviso(
    impostazione: NotificationSetting,
    onCambia: (NotificationSetting) -> Unit,
) {
    RigaTendina(
        etichetta = "Ogni quanto",
        scelto = impostazione.frequency,
        voci = NotificationFrequency.entries,
        nome = { it.etichetta },
        compatta = true,
        onScegli = { onCambia(impostazione.copy(frequency = it)) },
    )

    when (impostazione.frequency) {
        NotificationFrequency.DAILY ->
            Regolatore(
                etichetta = "ogni quanti giorni",
                valore = impostazione.intervalDays.toLong(),
                minimo = 1, massimo = 365,
                formato = { if (it == 1L) "tutti i giorni" else "$it" },
                onCambia = { onCambia(impostazione.copy(intervalDays = it.toInt())) },
            )

        NotificationFrequency.WEEKLY ->
            RigaTendina(
                etichetta = "Il giorno",
                scelto = impostazione.dayOfWeek,
                voci = listOf<Int?>(null) + (1..7).toList(),
                nome = { it?.let { g -> GIORNI_DELLA_SETTIMANA[g - 1] } ?: "Il primo giorno utile" },
                compatta = true,
                onScegli = { onCambia(impostazione.copy(dayOfWeek = it)) },
            )

        NotificationFrequency.MONTHLY ->
            RigaTendina(
                etichetta = "Il giorno",
                scelto = impostazione.dayOfMonth,
                voci = listOf<Int?>(null, NotificationSetting.ULTIMO_DEL_MESE) + (1..31).toList(),
                nome = { giorno ->
                    when (giorno) {
                        null -> "Il primo giorno utile"
                        NotificationSetting.ULTIMO_DEL_MESE -> "L'ultimo del mese"
                        else -> "Il $giorno"
                    }
                },
                compatta = true,
                onScegli = { onCambia(impostazione.copy(dayOfMonth = it)) },
            )
    }

    // A mezz'ora per volta: al quarto d'ora nessuno regola un promemoria, e
    // ventiquattro tocchi per attraversare la giornata sono gia' tanti.
    Regolatore(
        etichetta = "non prima delle",
        valore = impostazione.timeOfDay.toLong(),
        minimo = 0L, massimo = 23L * 60 + 30,
        passo = { 30L },
        formato = { NotificationSetting.ora(it.toInt()) },
        onCambia = { onCambia(impostazione.copy(timeOfDay = it.toInt())) },
    )
}

/**
 * Un numero che si alza e si abbassa a passi.
 *
 * Un campo di testo per "dopo quanti giorni" farebbe aprire la tastiera per
 * scrivere una cifra sola, e accetterebbe anche zero o milleduecento.
 */
@Composable
fun Regolatore(
    etichetta: String,
    valore: Long,
    minimo: Long = 1,
    massimo: Long = 365,
    passo: (Long) -> Long = ::passo,
    formato: (Long) -> String = { it.toString() },
    onCambia: (Long) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            etichetta,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = { onCambia((valore - passo(valore)).coerceAtLeast(minimo)) },
                enabled = valore > minimo,
            ) { Text("−") }
            Text(
                formato(valore),
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
            )
            TextButton(
                onClick = { onCambia((valore + passo(valore)).coerceAtMost(massimo)) },
                enabled = valore < massimo,
            ) { Text("+") }
        }
    }
}

/** A cinque giorni si va di uno, a novanta di cinque: sotto e' fastidioso. */
private fun passo(valore: Long): Long = if (valore >= 30) 5 else 1

/**
 * Una scelta fra tante: a sinistra la domanda, a destra la risposta di adesso,
 * e il resto in un menu che si apre solo se serve.
 *
 * [compatta] la rimpicciolisce per quando sta dentro un'altra scheda - le
 * regolazioni di un avviso - dove una riga alta come le altre farebbe sembrare
 * la sotto-domanda importante quanto la domanda.
 */
@Composable
fun <T> RigaTendina(
    etichetta: String,
    scelto: T,
    voci: List<T>,
    nome: (T) -> String,
    onScegli: (T) -> Unit,
    nota: String? = null,
    tinta: (T) -> Color? = { null },
    compatta: Boolean = false,
) {
    var aperto by remember { mutableStateOf(false) }

    Row(
        Modifier.fillMaxWidth().clickable { aperto = true }.padding(
            horizontal = if (compatta) 0.dp else 14.dp,
            vertical = if (compatta) 6.dp else 14.dp,
        ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                etichetta,
                style = if (compatta) MaterialTheme.typography.bodySmall
                else MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (nota != null) {
                Text(
                    nota,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(10.dp))

        Box {
            // La risposta si ferma prima di mangiarsi la domanda: senza un
            // limite, una voce lunga schiaccia l'etichetta a sinistra in una
            // colonna di una lettera per riga.
            Row(
                Modifier.widthIn(max = 180.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tinta(scelto)?.let { colore ->
                    Box(Modifier.size(16.dp).clip(CircleShape).background(colore))
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    nome(scelto),
                    Modifier.weight(1f, fill = false),
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                )
                Spacer(Modifier.width(6.dp))
                Text("▾", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // Il menu si limita in altezza: con trentatre giorni del mese
            // dentro, aperto tutto coprirebbe lo schermo e non si vedrebbe piu'
            // a quale domanda sta rispondendo.
            DropdownMenu(
                expanded = aperto,
                onDismissRequest = { aperto = false },
                modifier = Modifier.heightIn(max = 320.dp),
            ) {
                voci.forEach { voce ->
                    val attiva = voce == scelto
                    DropdownMenuItem(
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                tinta(voce)?.let { colore ->
                                    Box(Modifier.size(16.dp).clip(CircleShape).background(colore))
                                    Spacer(Modifier.width(10.dp))
                                }
                                Text(
                                    nome(voce),
                                    fontWeight = if (attiva) FontWeight.Bold else FontWeight.Normal,
                                    color = if (attiva) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        },
                        onClick = { aperto = false; onScegli(voce) },
                    )
                }
            }
        }
    }
}

