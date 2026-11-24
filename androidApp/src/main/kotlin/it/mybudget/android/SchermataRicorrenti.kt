package it.mybudget.android

import it.mybudget.ui.*

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import it.mybudget.core.home.oggi
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.model.Money
import it.mybudget.core.model.TxnKind
import it.mybudget.core.recurrence.Frequenza
import it.mybudget.core.recurrence.RecurrenceDraft
import it.mybudget.core.recurrence.RecurrenceResult
import it.mybudget.core.recurrence.RecurrenceRule
import it.mybudget.core.recurrence.RecurrenceTemplate
import it.mybudget.core.recurrence.RecurrenceView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

/**
 * I pagamenti che tornano: affitto, SIM, abbonamenti.
 *
 * Sono la parte di bilancio che si dimentica piu' facilmente proprio perche' e'
 * sempre uguale. In cima quelli da segnare - scaduti per primi, che sono la
 * cosa da fare adesso - e sotto tutti gli altri con la loro prossima volta.
 */
@Composable
fun SchermataRicorrenti(
    container: AppContainer,
    onApriMenu: () -> Unit,
    onModificato: () -> Unit,
) {
    val ricorrenti = container.recurrences
    var revisioneLocale by remember { mutableIntStateOf(0) }
    val revisione = revisioneLocale + LocalVersioneDb.current
    var inModifica by remember { mutableStateOf<RecurrenceDraft?>(null) }
    var daConfermare by remember { mutableStateOf<RecurrenceView?>(null) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }

    val dataOggi = remember { oggi() }
    val elenco by produceState<List<RecurrenceView>>(
        initialValue = emptyList(),
        revisione,
    ) {
        withContext(Dispatchers.IO) {
            value = ricorrenti.list()
        }
    }

    fun aggiornato() {
        revisioneLocale++
        problemi = emptyList()
        onModificato()
    }

    BackHandler(enabled = daConfermare != null) { daConfermare = null }

    val modulo = inModifica
    if (modulo != null) {
        SchedaRicorrente(
            container = container,
            draft = modulo,
            onChiudi = { inModifica = null },
            onSalva = { nuovo ->
                when (val esito = ricorrenti.save(nuovo)) {
                    is RecurrenceResult.Saved -> { inModifica = null; aggiornato(); emptyList() }
                    is RecurrenceResult.Invalid -> esito.problems
                }
            },
        )
        return
    }

    daConfermare?.let { ricorrenza ->
        DialogoPagato(
            ricorrenza = ricorrenza,
            onAnnulla = { daConfermare = null },
            onConferma = { importo ->
                val esito = ricorrenti.confirm(ricorrenza.id, importo = importo)
                when (esito) {
                    is RecurrenceResult.Saved -> { daConfermare = null; aggiornato(); emptyList() }
                    is RecurrenceResult.Invalid -> esito.problems
                }
            },
        )
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = { inModifica = bozzaNuova(dataOggi) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Nuovo pagamento regolare", Modifier.size(28.dp))
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize()) {
            BarraSuperiore(titolo = "Pagamenti regolari", onApriMenu = onApriMenu)

            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp,
                    top = 8.dp, bottom = padding.calculateBottomPadding() + 96.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (elenco.isEmpty()) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), Alignment.Center) {
                            Text(
                                "Niente di regolare, per ora. Affitto, SIM e abbonamenti " +
                                    "vanno qui: il + qui sotto ne aggiunge uno.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (problemi.isNotEmpty()) {
                    item {
                        Box(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.errorContainer)
                                .clickable { problemi = emptyList() }
                                .padding(12.dp)
                        ) {
                            Text(
                                problemi.joinToString("\n"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }

                items(elenco, key = { it.id }) { ricorrenza ->
                    RigaRicorrenza(
                        ricorrenza = ricorrenza,
                        oggi = dataOggi,
                        onPagato = { daConfermare = ricorrenza },
                        onSalta = {
                            val esito = ricorrenti.skip(ricorrenza.id)
                            if (esito is RecurrenceResult.Invalid) problemi = esito.problems
                            else aggiornato()
                        },
                        onModifica = { inModifica = bozzaDa(ricorrenza) },
                        onSospendi = {
                            ricorrenti.setActive(ricorrenza.id, !ricorrenza.active)
                            aggiornato()
                        },
                        onElimina = { ricorrenti.delete(ricorrenza.id); aggiornato() },
                    )
                }
            }
        }
    }
}

private fun bozzaNuova(oggi: LocalDate) = RecurrenceDraft(
    name = "",
    template = RecurrenceTemplate(),
    rule = RecurrenceRule(Frequenza.MENSILE, giornoDelMese = oggi.day),
    startDate = oggi,
)

private fun bozzaDa(ricorrenza: RecurrenceView) = RecurrenceDraft(
    id = ricorrenza.id,
    name = ricorrenza.name,
    template = ricorrenza.template,
    rule = ricorrenza.rule,
    startDate = ricorrenza.nextDate ?: oggi(),
    endDate = ricorrenza.endDate,
    autoCreate = ricorrenza.autoCreate,
    remindDays = ricorrenza.remindDays,
    maxOccurrences = ricorrenza.maxOccurrences,
)

@Composable
private fun RigaRicorrenza(
    ricorrenza: RecurrenceView,
    oggi: LocalDate,
    onPagato: () -> Unit,
    onSalta: () -> Unit,
    onModifica: () -> Unit,
    onSospendi: () -> Unit,
    onElimina: () -> Unit,
) {
    var conferma by remember { mutableStateOf(false) }
    val scaduta = ricorrenza.scaduta(oggi)
    val giorni = ricorrenza.giorniAllaScadenza(oggi)

    if (conferma) {
        AlertDialog(
            onDismissRequest = { conferma = false },
            title = { Text("Eliminare “${ricorrenza.name}”?") },
            text = {
                Text(
                    "Smette di scadere. I movimenti che ha già scritto restano dove sono: " +
                        "sono spese avvenute."
                )
            },
            confirmButton = {
                TextButton(onClick = { conferma = false; onElimina() }) { Text("Elimina") }
            },
            dismissButton = { TextButton(onClick = { conferma = false }) { Text("Annulla") } },
        )
    }

    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (scaduta && ricorrenza.active)
                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        ricorrenza.name,
                        fontWeight = FontWeight.Medium,
                        color = if (ricorrenza.active) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        buildList {
                            add(ricorrenza.rule.descrizione())
                            add(if (ricorrenza.autoCreate) "si scrive da solo" else "promemoria")
                            ricorrenza.maxOccurrences?.let {
                                add("pagate ${ricorrenza.occurrencesDone} di $it")
                            }
                            if (!ricorrenza.active) add("sospeso")
                        }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    importo(ricorrenza.template.amount),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                )
                MenuRicorrenza(
                    sospesa = !ricorrenza.active,
                    onModifica = onModifica,
                    onSospendi = onSospendi,
                    onElimina = { conferma = true },
                )
            }

            if (ricorrenza.active) {
                Spacer(Modifier.height(6.dp))
                val quandoScade = when {
                    giorni == null -> "Non scade più."
                    giorni < 0 -> "Era il ${dataItaliana(ricorrenza.nextDate!!)}, " +
                        "${-giorni} giorni fa."
                    giorni == 0L -> "Scade oggi."
                    giorni == 1L -> "Scade domani."
                    else -> "Fra $giorni giorni, il ${dataItaliana(ricorrenza.nextDate!!)}."
                }
                Text(
                    ricorrenza.occurrencesRemaining?.let { "$quandoScade Ne restano $it." } ?: quandoScade,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (scaduta) FontWeight.Medium else FontWeight.Normal,
                    color = if (scaduta) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )

                // Chi si scrive da solo non ha bisogno che glielo si dica: il
                // movimento c'e' gia', e due pulsanti che non servono sono due
                // occasioni di sbagliare.
                if (!ricorrenza.autoCreate && ricorrenza.nextDate != null) {
                    Row {
                        TextButton(onClick = onPagato) { Text("Ho pagato") }
                        TextButton(onClick = onSalta) { Text("Salta") }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuRicorrenza(
    sospesa: Boolean,
    onModifica: () -> Unit,
    onSospendi: () -> Unit,
    onElimina: () -> Unit,
) {
    var aperto by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { aperto = true }, contentPadding = PaddingValues(8.dp)) {
            Text("⋮", style = MaterialTheme.typography.titleMedium)
        }
        DropdownMenu(expanded = aperto, onDismissRequest = { aperto = false }) {
            DropdownMenuItem(
                text = { Text("Modifica") },
                onClick = { aperto = false; onModifica() },
            )
            DropdownMenuItem(
                text = { Text(if (sospesa) "Riattiva" else "Sospendi") },
                onClick = { aperto = false; onSospendi() },
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Elimina", color = MaterialTheme.colorScheme.error) },
                onClick = { aperto = false; onElimina() },
            )
        }
    }
}

/**
 * "Ho pagato": si conferma l'importo prima di scrivere.
 *
 * Propone quello del modello, che per l'affitto e' esatto e per la bolletta no:
 * chiederlo ogni volta costa un tocco e evita di scrivere un numero inventato.
 */
@Composable
private fun DialogoPagato(
    ricorrenza: RecurrenceView,
    onAnnulla: () -> Unit,
    onConferma: (Long?) -> List<String>,
) {
    var testo by remember(ricorrenza) {
        mutableStateOf(Money(ricorrenza.template.amount, "EUR").format())
    }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }
    val quanto = leggiImporto(testo)

    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text("Quanto hai pagato") },
        text = {
            Column {
                Text(
                    "${ricorrenza.name} del " +
                        "${ricorrenza.nextDate?.let { dataItaliana(it) } ?: "oggi"}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = testo,
                    onValueChange = { testo = it; problemi = emptyList() },
                    label = { Text("Importo (€)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                if (problemi.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        problemi.joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                problemi = if (quanto == null || quanto <= 0) listOf("Scrivi quanto hai pagato.")
                else onConferma(quanto)
            }) { Text("Scrivilo") }
        },
        dismissButton = { TextButton(onClick = onAnnulla) { Text("Annulla") } },
    )
}
