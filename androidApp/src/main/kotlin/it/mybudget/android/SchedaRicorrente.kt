package it.mybudget.android

import it.mybudget.ui.*

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.model.Money
import it.mybudget.core.model.TxnKind
import it.mybudget.core.recurrence.Frequenza
import it.mybudget.core.recurrence.RecurrenceDraft
import it.mybudget.core.recurrence.RecurrenceRule

/**
 * Il modulo di un pagamento regolare.
 *
 * Sopra cosa si paga, sotto ogni quanto. La scelta fra "scrivilo da solo" e
 * "ricordamelo" sta in fondo con scritto cosa cambia, perche' e' la decisione
 * che conta: l'affitto e' sempre lo stesso e puo' scriversi da solo, la
 * bolletta no, e un movimento scritto in automatico con un importo inventato
 * sporca i totali finche' qualcuno non se ne accorge.
 */
@Composable
fun SchedaRicorrente(
    container: AppContainer,
    draft: RecurrenceDraft,
    onChiudi: () -> Unit,
    onSalva: (RecurrenceDraft) -> List<String>,
) {
    var nome by remember(draft) { mutableStateOf(draft.name) }
    var tipo by remember(draft) { mutableStateOf(TxnKind.from(draft.template.kind)) }
    var importoTesto by remember(draft) {
        mutableStateOf(
            if (draft.template.amount > 0) Money(draft.template.amount, "EUR").format() else ""
        )
    }
    var nota by remember(draft) { mutableStateOf(draft.template.note) }
    var contoId by remember(draft) { mutableStateOf(draft.template.accountId.ifBlank { null }) }
    var categoriaId by remember(draft) { mutableStateOf(draft.template.categoryId) }
    var regola by remember(draft) { mutableStateOf(draft.rule) }
    var inizio by remember(draft) { mutableStateOf(draft.startDate) }
    var automatico by remember(draft) { mutableStateOf(draft.autoCreate) }
    var anticipo by remember(draft) { mutableStateOf(draft.remindDays) }
    var limitata by remember(draft) { mutableStateOf(draft.maxOccurrences != null) }
    var numeroOccorrenze by remember(draft) { mutableStateOf(draft.maxOccurrences ?: 12) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }

    var selettoreConti by remember { mutableStateOf(false) }
    var selettoreCategorie by remember { mutableStateOf(false) }
    var selettoreData by remember { mutableStateOf(false) }
    var confermaUscita by remember { mutableStateOf(false) }

    val importoIniziale = if (draft.template.amount > 0) Money(draft.template.amount, "EUR").format() else ""
    val modificato = nome != draft.name || tipo != TxnKind.from(draft.template.kind) ||
        importoTesto != importoIniziale || nota != draft.template.note ||
        contoId != draft.template.accountId.ifBlank { null } || categoriaId != draft.template.categoryId ||
        regola != draft.rule || inizio != draft.startDate || automatico != draft.autoCreate ||
        anticipo != draft.remindDays || limitata != (draft.maxOccurrences != null) ||
        (limitata && numeroOccorrenze != (draft.maxOccurrences ?: 12))
    fun chiudiVerificando() { if (modificato) confermaUscita = true else onChiudi() }

    BackHandler(enabled = true) {
        when {
            selettoreConti -> selettoreConti = false
            selettoreCategorie -> selettoreCategorie = false
            selettoreData -> selettoreData = false
            else -> chiudiVerificando()
        }
    }
    if (confermaUscita) {
        DialogoConfermaUscita(onScarta = { confermaUscita = false; onChiudi() }, onAnnulla = { confermaUscita = false })
    }

    val gruppiConti = remember { container.accounts.activeAccountGroups() }
    val conti = remember(gruppiConti) { gruppiConti.flatMap { it.accounts } }
    val categorie = remember(tipo) {
        val genere = if (tipo == TxnKind.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
        container.db.categoryQueries.selectAllCategories(container.ledgerId).executeAsList()
            .filter { it.kind == genere.code }
    }

    if (selettoreConti) {
        SelettoreConti(
            gruppi = gruppiConti,
            selezionato = contoId,
            titolo = "Conto",
            onScegli = { contoId = it; selettoreConti = false },
            onChiudi = { selettoreConti = false },
        )
        return
    }

    if (selettoreCategorie) {
        SelettoreCategorie(
            categorie = categorie,
            selezionata = categoriaId,
            onScegli = { categoriaId = it; selettoreCategorie = false },
            onChiudi = { selettoreCategorie = false },
        )
        return
    }

    if (selettoreData) {
        DialogoScegliData(
            corrente = inizio,
            ultimaInserita = null,
            onAnnulla = { selettoreData = false },
            onScelta = {
                inizio = it
                // Cambiando la data di partenza cambia anche il giorno su cui
                // cade: chi sposta l'inizio al 12 intende pagare il 12.
                regola = when (regola.frequenza) {
                    Frequenza.MENSILE, Frequenza.ANNUALE ->
                        regola.copy(giornoDelMese = it.day, mese = it.month.ordinal + 1)
                    Frequenza.SETTIMANALE ->
                        regola.copy(giornoDellaSettimana = it.dayOfWeek.ordinal + 1)
                    else -> regola
                }
                selettoreData = false
            },
        )
    }

    val contoScelto = conti.firstOrNull { it.id == contoId }
    val categoriaScelta = categorie.firstOrNull { it.id == categoriaId }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(top = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { chiudiVerificando() }) { Text("Annulla") }
                Text(
                    if (draft.id == null) "Nuovo pagamento" else "Modifica",
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.width(72.dp))
            }

            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = nome,
                    onValueChange = { nome = it },
                    label = { Text("Come si chiama") },
                    placeholder = { Text("Affitto, Vodafone, Netflix…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(TxnKind.EXPENSE to "Esce", TxnKind.INCOME to "Entra").forEach { (k, e) ->
                        FilterChip(
                            selected = tipo == k,
                            onClick = { tipo = k; categoriaId = null },
                            label = { Text(e) },
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = importoTesto,
                    onValueChange = { importoTesto = it },
                    label = { Text("Quanto (€)") },
                    supportingText = {
                        Text(
                            if (automatico) "Verrà scritto esattamente questo."
                            else "È il previsto: confermando potrai correggerlo."
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )

                Spacer(Modifier.height(10.dp))
                Card(Modifier.fillMaxWidth()) {
                    Column {
                        RigaSceltaSemplice("Conto", contoScelto?.name) { selettoreConti = true }
                        HorizontalDivider(Modifier.padding(horizontal = 14.dp))
                        RigaSceltaSemplice("Categoria", categoriaScelta?.name) {
                            selettoreCategorie = true
                        }
                        HorizontalDivider(Modifier.padding(horizontal = 14.dp))
                        RigaSceltaSemplice("Prima scadenza", dataEstesa(inizio)) {
                            selettoreData = true
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = nota,
                    onValueChange = { nota = it },
                    label = { Text("Nota del movimento") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(14.dp))
                Text("Ogni quanto", fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                SceltaFrequenza(regola = regola, onCambia = { regola = it })

                Spacer(Modifier.height(14.dp))
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        SpuntaConNota(
                            titolo = "Solo un certo numero di volte",
                            nota = "Passate quelle, il pagamento si sospende da solo - " +
                                "come un affitto con una scadenza contata, non datata.",
                            valore = limitata,
                            onCambia = { limitata = it },
                        )
                        if (limitata) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "Quante in tutto",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(
                                        onClick = { numeroOccorrenze = (numeroOccorrenze - 1).coerceAtLeast(1) },
                                        enabled = numeroOccorrenze > 1,
                                    ) { Text("−") }
                                    Text("$numeroOccorrenze", fontWeight = FontWeight.Medium)
                                    TextButton(
                                        onClick = { numeroOccorrenze = (numeroOccorrenze + 1).coerceAtMost(999) },
                                    ) { Text("+") }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        SpuntaConNota(
                            titolo = "Scrivilo da solo",
                            nota = "Alla scadenza il movimento compare senza chiedere. " +
                                "Va bene per quello che è sempre uguale.",
                            valore = automatico,
                            onCambia = { automatico = it },
                        )
                        if (!automatico) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "Avvisami giorni prima",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(
                                        onClick = { anticipo = (anticipo - 1).coerceAtLeast(0) },
                                        enabled = anticipo > 0,
                                    ) { Text("−") }
                                    Text("$anticipo", fontWeight = FontWeight.Medium)
                                    TextButton(
                                        onClick = { anticipo = (anticipo + 1).coerceAtMost(30) },
                                    ) { Text("+") }
                                }
                            }
                        }
                    }
                }

                if (problemi.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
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
                Spacer(Modifier.height(12.dp))
            }

            Button(
                onClick = {
                    problemi = onSalva(
                        draft.copy(
                            name = nome,
                            template = draft.template.copy(
                                kind = tipo.code,
                                note = nota,
                                accountId = contoId.orEmpty(),
                                categoryId = categoriaId,
                                amount = leggiImporto(importoTesto) ?: 0,
                            ),
                            rule = regola,
                            startDate = inizio,
                            autoCreate = automatico,
                            remindDays = anticipo,
                            maxOccurrences = if (limitata) numeroOccorrenze else null,
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(if (draft.id == null) "Salva" else "Salva modifiche") }
            Spacer(Modifier.height(20.dp))
        }
    }
}

/**
 * Frequenza e passo.
 *
 * Il giorno su cui cade non si sceglie qui: arriva dalla prima scadenza, che e'
 * gia' una data. Chiederlo due volte sarebbe un modo di farsi dire due cose
 * diverse e doverne scegliere una.
 */
@Composable
private fun SceltaFrequenza(regola: RecurrenceRule, onCambia: (RecurrenceRule) -> Unit) {
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                Frequenza.SETTIMANALE to "Settimana",
                Frequenza.MENSILE to "Mese",
                Frequenza.ANNUALE to "Anno",
            ).forEach { (f, etichetta) ->
                FilterChip(
                    selected = regola.frequenza == f,
                    onClick = { onCambia(regola.copy(frequenza = f)) },
                    label = { Text(etichetta) },
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Ogni quante ${regola.frequenza.etichetta}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = { onCambia(regola.copy(ogni = (regola.ogni - 1).coerceAtLeast(1))) },
                    enabled = regola.ogni > 1,
                ) { Text("−") }
                Text("${regola.ogni}", fontWeight = FontWeight.Medium)
                TextButton(
                    onClick = { onCambia(regola.copy(ogni = (regola.ogni + 1).coerceAtMost(24))) },
                ) { Text("+") }
            }
        }

        if (regola.frequenza == Frequenza.MENSILE) {
            SpuntaConNota(
                titolo = "L'ultimo giorno del mese",
                nota = "Non il 30: a febbraio è il 28, e nei bisestili il 29.",
                valore = regola.giornoDelMese == RecurrenceRule.ULTIMO,
                onCambia = { ultimo ->
                    onCambia(
                        regola.copy(giornoDelMese = if (ultimo) RecurrenceRule.ULTIMO else null)
                    )
                },
            )
        }

        Spacer(Modifier.height(4.dp))
        Text(
            "Cadrà ${regola.descrizione()}.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RigaSceltaSemplice(etichetta: String, valore: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            etichetta,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                valore ?: "Scegli",
                fontWeight = if (valore != null) FontWeight.Medium else FontWeight.Normal,
                color = if (valore != null) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.width(6.dp))
            Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
