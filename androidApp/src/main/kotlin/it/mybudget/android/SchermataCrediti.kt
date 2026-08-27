package it.mybudget.android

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import it.mybudget.core.claim.ClaimResult
import it.mybudget.core.claim.ClaimService
import it.mybudget.core.claim.ClaimView
import it.mybudget.core.claim.PersonClaims
import it.mybudget.core.claim.PersonDraft
import it.mybudget.core.home.oggi

/**
 * I crediti verso persone: chi ti deve dei soldi e per cosa.
 *
 * E' la funzione che manca di piu' rispetto a come l'app viene usata davvero:
 * 316 delle 596 entrate storiche sono rimborsi. In cima il totale, poi una
 * persona per volta con sotto le voci che lo compongono, perche' "Sabrina ti
 * deve 47 euro" e' inutile finche' non si sa di cosa.
 */
@Composable
fun SchermataCrediti(
    crediti: ClaimService,
    onApriMenu: () -> Unit,
    onApriTransazione: (String) -> Unit,
    onModificato: () -> Unit,
) {
    var revisione by remember { mutableIntStateOf(0) }
    var personaInModifica by remember { mutableStateOf<PersonDraft?>(null) }
    var daSaldare by remember { mutableStateOf<ClaimView?>(null) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }

    val elenco = remember(revisione) { crediti.overview() }
    val totale = remember(revisione) { crediti.totalOutstanding() }

    fun aggiornato() {
        revisione++
        problemi = emptyList()
        onModificato()
    }

    BackHandler(enabled = personaInModifica != null || daSaldare != null) {
        personaInModifica = null
        daSaldare = null
    }

    personaInModifica?.let { modulo ->
        DialogoPersona(
            draft = modulo,
            onAnnulla = { personaInModifica = null },
            onSalva = { nuova ->
                val esito = if (nuova.id == null) crediti.createPerson(nuova)
                else crediti.updatePerson(nuova)
                when (esito) {
                    is ClaimResult.Saved -> { personaInModifica = null; aggiornato(); emptyList() }
                    is ClaimResult.Invalid -> esito.problems
                }
            },
        )
    }

    daSaldare?.let { credito ->
        DialogoSaldatura(
            credito = credito,
            onAnnulla = { daSaldare = null },
            onSalda = { quanto ->
                val esito = crediti.settle(credito.id, quanto, oggi())
                when (esito) {
                    is ClaimResult.Saved -> { daSaldare = null; aggiornato(); emptyList() }
                    is ClaimResult.Invalid -> esito.problems
                }
            },
        )
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = { personaInModifica = PersonDraft(name = "") }) {
                Text("+", style = MaterialTheme.typography.headlineSmall)
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize()) {
            BarraSuperiore(titolo = "Crediti", onApriMenu = onApriMenu)

            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp,
                    top = 8.dp, bottom = padding.calculateBottomPadding() + 96.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(18.dp)) {
                            Text(
                                "TI DEVONO IN TUTTO",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                importo(totale),
                                style = MaterialTheme.typography.headlineMedium,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                color = if (totale > 0) verde() else MaterialTheme.colorScheme.onSurface,
                            )
                            val aperti = elenco.sumOf { it.open.size }
                            if (aperti > 0) {
                                val quante = elenco.count { it.person.outstanding > 0 }
                                Text(
                                    "$aperti " + (if (aperti == 1) "credito aperto" else "crediti aperti") +
                                        " · $quante " + (if (quante == 1) "persona" else "persone"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                if (problemi.isNotEmpty()) {
                    item {
                        Box(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.errorContainer).padding(12.dp)
                        ) {
                            Text(
                                problemi.joinToString("\n"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }

                if (elenco.isEmpty()) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), Alignment.Center) {
                            Text(
                                "Nessuna persona. Il + qui sotto ne aggiunge una,\n" +
                                    "poi la spesa si marca “da farsi rimborsare” dall'editor.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                }

                items(elenco, key = { it.person.id }) { persona ->
                    SchedaPersona(
                        persona = persona,
                        onModifica = {
                            personaInModifica = PersonDraft(
                                it.person.id, it.person.name, it.person.notes, it.person.color,
                            )
                        },
                        onArchivia = { p, archivia ->
                            val esito = crediti.setPersonArchived(p.person.id, archivia)
                            when (esito) {
                                is ClaimResult.Saved -> aggiornato()
                                is ClaimResult.Invalid -> problemi = esito.problems
                            }
                        },
                        onSalda = { daSaldare = it },
                        onRinuncia = { crediti.waive(it.id); aggiornato() },
                        onRiapri = { crediti.reopen(it.id); aggiornato() },
                        onApriMovimento = onApriTransazione,
                    )
                }
            }
        }
    }
}

@Composable
private fun SchedaPersona(
    persona: PersonClaims,
    onModifica: (PersonClaims) -> Unit,
    onArchivia: (PersonClaims, Boolean) -> Unit,
    onSalda: (ClaimView) -> Unit,
    onRinuncia: (ClaimView) -> Unit,
    onRiapri: (ClaimView) -> Unit,
    onApriMovimento: (String) -> Unit,
) {
    var aperta by remember { mutableStateOf(persona.person.outstanding > 0) }
    var mostraChiusi by remember { mutableStateOf(false) }
    val tinta = coloreDaHex(persona.person.color) ?: MaterialTheme.colorScheme.primary

    Card(Modifier.fillMaxWidth()) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable { aperta = !aperta }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(tinta))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        persona.person.name,
                        fontWeight = FontWeight.Medium,
                        color = if (persona.person.archived)
                            MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        buildList {
                            if (persona.open.isNotEmpty()) add("${persona.open.size} da rientrare")
                            if (persona.closed.isNotEmpty()) add("${persona.closed.size} chiusi")
                            if (persona.person.archived) add("archiviata")
                            if (isEmpty()) add("nessun credito")
                        }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    importo(persona.person.outstanding),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = if (persona.person.outstanding > 0) verde()
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                MenuPersona(
                    persona = persona,
                    onModifica = onModifica,
                    onArchivia = onArchivia,
                )
            }

            if (aperta) {
                HorizontalDivider(Modifier.padding(horizontal = 14.dp))
                persona.open.forEach { credito ->
                    RigaCredito(
                        credito = credito,
                        onSalda = { onSalda(credito) },
                        onRinuncia = { onRinuncia(credito) },
                        onRiapri = null,
                        onApri = { onApriMovimento(credito.txnId) },
                    )
                }
                if (persona.open.isEmpty()) {
                    Text(
                        "Niente da farsi rimborsare.",
                        Modifier.padding(14.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (persona.closed.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().clickable { mostraChiusi = !mostraChiusi }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "${persona.closed.size} già chiusi",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            if (mostraChiusi) "Nascondi" else "Mostra",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (mostraChiusi) {
                        persona.closed.forEach { credito ->
                            RigaCredito(
                                credito = credito,
                                onSalda = null,
                                onRinuncia = null,
                                onRiapri = { onRiapri(credito) },
                                onApri = { onApriMovimento(credito.txnId) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RigaCredito(
    credito: ClaimView,
    onSalda: (() -> Unit)?,
    onRinuncia: (() -> Unit)?,
    onRiapri: (() -> Unit)?,
    onApri: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onApri).padding(14.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    credito.note?.takeIf { it.isNotBlank() } ?: "(senza nota)",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    buildString {
                        append(dataItaliana(credito.date))
                        if (credito.settled > 0) {
                            append(" · rientrati ${importo(credito.settled)} di ${importo(credito.expected)}")
                        }
                        when (credito.status) {
                            it.mybudget.core.model.ClaimStatus.WAIVED -> append(" · hai rinunciato")
                            it.mybudget.core.model.ClaimStatus.SETTLED ->
                                if (credito.settled == 0L) append(" · chiuso")
                            else -> Unit
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                importo(if (credito.isOpen) credito.remaining else credito.expected),
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = if (credito.isOpen) verde() else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row {
            onSalda?.let { TextButton(onClick = it) { Text("Ho ricevuto") } }
            onRinuncia?.let { TextButton(onClick = it) { Text("Rinuncia") } }
            onRiapri?.let { TextButton(onClick = it) { Text("Riapri") } }
        }
    }
}

@Composable
private fun MenuPersona(
    persona: PersonClaims,
    onModifica: (PersonClaims) -> Unit,
    onArchivia: (PersonClaims, Boolean) -> Unit,
) {
    var aperto by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { aperto = true }, contentPadding = PaddingValues(8.dp)) {
            Text("⋮", style = MaterialTheme.typography.titleMedium)
        }
        DropdownMenu(expanded = aperto, onDismissRequest = { aperto = false }) {
            DropdownMenuItem(
                text = { Text("Modifica") },
                onClick = { aperto = false; onModifica(persona) },
            )
            DropdownMenuItem(
                text = { Text(if (persona.person.archived) "Riattiva" else "Archivia") },
                onClick = { aperto = false; onArchivia(persona, !persona.person.archived) },
            )
        }
    }
}

@Composable
private fun DialogoPersona(
    draft: PersonDraft,
    onAnnulla: () -> Unit,
    onSalva: (PersonDraft) -> List<String>,
) {
    var nome by remember(draft) { mutableStateOf(draft.name) }
    var note by remember(draft) { mutableStateOf(draft.notes.orEmpty()) }
    var colore by remember(draft) { mutableStateOf(draft.color) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }

    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text(if (draft.id == null) "Nuova persona" else "Modifica persona") },
        text = {
            Column {
                OutlinedTextField(
                    value = nome,
                    onValueChange = { nome = it; problemi = emptyList() },
                    label = { Text("Nome") },
                    supportingText = { Text("Può essere anche un ente, tipo CRI.") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Note") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                )
                Spacer(Modifier.height(14.dp))
                Etichetta("Colore")
                TavolozzaColori(colore) { colore = it }

                if (problemi.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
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
                problemi = onSalva(draft.copy(name = nome, notes = note, color = colore))
            }) { Text(if (draft.id == null) "Crea" else "Salva") }
        },
        dismissButton = { TextButton(onClick = onAnnulla) { Text("Annulla") } },
    )
}

/**
 * "Ho ricevuto": quanto e' rientrato di questo credito.
 *
 * Propone quello che manca, che e' quasi sempre la risposta, ma si puo'
 * cambiare perche' i rimborsi arrivano anche a pezzi.
 */
@Composable
private fun DialogoSaldatura(
    credito: ClaimView,
    onAnnulla: () -> Unit,
    onSalda: (Long) -> List<String>,
) {
    var testo by remember(credito) {
        mutableStateOf(it.mybudget.core.model.Money(credito.remaining, credito.currency).format())
    }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }
    val quanto = leggiImporto(testo, credito.currency)

    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text("Quanto è rientrato") },
        text = {
            Column {
                Text(
                    "${credito.personName} ti deve ${importo(credito.remaining)} " +
                        "per “${credito.note?.takeIf { it.isNotBlank() } ?: "senza nota"}” " +
                        "del ${dataItaliana(credito.date)}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = testo,
                    onValueChange = { testo = it; problemi = emptyList() },
                    label = { Text("Ricevuto (€)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                if (quanto != null && quanto < credito.remaining) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Resteranno ${importo(credito.remaining - quanto)} da farsi rimborsare.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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
                problemi = if (quanto == null) listOf("Scrivi quanto è rientrato.")
                else onSalda(quanto)
            }) { Text("Registra") }
        },
        dismissButton = { TextButton(onClick = onAnnulla) { Text("Annulla") } },
    )
}
