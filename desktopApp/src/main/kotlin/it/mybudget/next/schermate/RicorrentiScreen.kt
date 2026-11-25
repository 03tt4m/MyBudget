package it.mybudget.next.schermate

import it.mybudget.ui.*

import it.mybudget.next.Contenitore
import it.mybudget.next.ui.*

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import it.mybudget.core.home.oggi
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.model.TxnKind
import it.mybudget.core.recurrence.Frequenza
import it.mybudget.core.recurrence.RecurrenceDraft
import it.mybudget.core.recurrence.RecurrenceResult
import it.mybudget.core.recurrence.RecurrenceRule
import it.mybudget.core.recurrence.RecurrenceTemplate
import it.mybudget.core.recurrence.RecurrenceView
import kotlinx.datetime.LocalDate

@Composable
fun RicorrentiScreen(
    container: Contenitore,
    onChiudi: () -> Unit,
) {
    val recurrenceService = container.ricorrenze
    val dataOggi = remember { oggi() }
    var revisione by remember { mutableIntStateOf(0) }
    val ricorrenze = rememberCaricato(revisione, iniziale = emptyList<RecurrenceView>()) { recurrenceService.list(includeInactive = false) }

    var modificaRicorrenza by remember { mutableStateOf<RecurrenceView?>(null) }
    var nuovaRicorrenza by remember { mutableStateOf(false) }
    var messaggioEsito by remember { mutableStateOf<String?>(null) }

    val conti = rememberCaricato(iniziale = emptyList<it.mybudget.core.account.AccountView>()) { container.conti.activeAccountViews() }
    val categorie = rememberCaricato(iniziale = emptyList<it.mybudget.core.category.CategoryNode>()) { container.categorie.tree(CategoryKind.EXPENSE, includeArchived = false) }

    if (nuovaRicorrenza || modificaRicorrenza != null) {
        val r = modificaRicorrenza
        val draft = r?.let {
            RecurrenceDraft(
                id = it.id,
                name = it.name,
                template = it.template,
                rule = it.rule,
                startDate = it.nextDate ?: dataOggi,
                endDate = it.endDate,
                autoCreate = it.autoCreate,
                remindDays = it.remindDays,
                maxOccurrences = it.maxOccurrences,
            )
        } ?: RecurrenceDraft(
            name = "",
            template = RecurrenceTemplate(
                kind = TxnKind.EXPENSE.code,
                accountId = conti.firstOrNull()?.id.orEmpty(),
                amount = 0,
            ),
            rule = RecurrenceRule(frequenza = Frequenza.MENSILE, giornoDelMese = dataOggi.day),
            startDate = dataOggi,
        )

        DialogoRicorrenza(
            draft = draft,
            conti = conti,
            categorie = categorie,
            onChiudi = { modificaRicorrenza = null; nuovaRicorrenza = false },
            onSalva = { d ->
                when (val esito = recurrenceService.save(d)) {
                    is RecurrenceResult.Saved -> {
                        modificaRicorrenza = null
                        nuovaRicorrenza = false
                        revisione++
                        container.store.invalida()
                        emptyList()
                    }
                    is RecurrenceResult.Invalid -> esito.problems
                }
            },
            onElimina = r?.let {
                {
                    recurrenceService.delete(it.id)
                    modificaRicorrenza = null
                    revisione++
                    container.store.invalida()
                }
            },
        )
    }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // Header Superiore
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onChiudi) { Text("‹  Home") }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "Spese e Pagamenti Ricorrenti",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }

                Button(onClick = { nuovaRicorrenza = true }) {
                    Text("+  Nuovo Pagamento Ricorrente")
                }
            }

            messaggioEsito?.let { msg ->
                Box(
                    Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(msg, color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.bodySmall)
                }
            }

            HorizontalDivider()

            if (ricorrenze.isEmpty()) {
                Box(Modifier.fillMaxSize(), Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("🔄", fontSize = 36.sp)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Nessun pagamento ricorrente configurato.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = { nuovaRicorrenza = true }) {
                            Text("Aggiungi il primo pagamento (es. Affitto, Stipendio, Netflix)")
                        }
                    }
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 28.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(ricorrenze, key = { it.id }) { r ->
                        val giorni = r.giorniAllaScadenza(dataOggi)
                        val tipo = TxnKind.from(r.template.kind)
                        val nomeConto = conti.firstOrNull { it.id == r.template.accountId }?.name ?: "Conto"

                        Card(
                            Modifier.fillMaxWidth().clickable { modificaRicorrenza = r },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(r.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                        Spacer(Modifier.width(10.dp))
                                        if (giorni != null) {
                                            val badgeColor = when {
                                                giorni < 0L -> MaterialTheme.soldi.uscita
                                                giorni == 0L -> MaterialTheme.soldi.avviso
                                                giorni <= 3L -> Color(0xFF3B82F6)
                                                else -> MaterialTheme.colorScheme.surfaceVariant
                                            }
                                            val badgeTextColor = if (giorni <= 3L) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                            val badgeText = when {
                                                giorni < 0L -> "Scaduto da ${-giorni} gg"
                                                giorni == 0L -> "Scade oggi!"
                                                giorni == 1L -> "Scade domani"
                                                else -> "Fra $giorni giorni"
                                            }
                                            Box(
                                                Modifier.clip(RoundedCornerShape(6.dp)).background(badgeColor).padding(horizontal = 8.dp, vertical = 2.dp),
                                            ) {
                                                Text(badgeText, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = badgeTextColor)
                                            }
                                        }
                                    }

                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        "Cadenza: ${descriviCadenza(r.rule)} · $nomeConto" +
                                            (if (r.nextDate != null) " · Prossima: ${dataItaliana(r.nextDate!!)}" else ""),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }

                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    Text(
                                        importo(r.template.amount),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = if (tipo == TxnKind.INCOME) MaterialTheme.soldi.entrata else MaterialTheme.soldi.uscita,
                                    )

                                    Button(
                                        onClick = {
                                            val esito = recurrenceService.confirm(r.id)
                                            if (esito is RecurrenceResult.Saved) {
                                                revisione++
                                                container.store.invalida()
                                                messaggioEsito = "Movimento per '${r.name}' registrato con successo!"
                                            }
                                        },
                                    ) {
                                        Text("Registra Adesso")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DialogoRicorrenza(
    draft: RecurrenceDraft,
    conti: List<it.mybudget.core.account.AccountView>,
    categorie: List<it.mybudget.core.category.CategoryNode>,
    onChiudi: () -> Unit,
    onSalva: (RecurrenceDraft) -> List<String>,
    onElimina: (() -> Unit)?,
) {
    var nome by remember { mutableStateOf(draft.name) }
    var importoTesto by remember { mutableStateOf(if (draft.template.amount > 0) (draft.template.amount / 100.0).toString() else "") }
    var contoId by remember { mutableStateOf(draft.template.accountId.ifBlank { conti.firstOrNull()?.id.orEmpty() }) }
    var categoriaId by remember { mutableStateOf(draft.template.categoryId.orEmpty()) }
    var frequenza by remember { mutableStateOf(draft.rule.frequenza) }
    var tipo by remember { mutableStateOf(TxnKind.from(draft.template.kind)) }
    var autoCreate by remember { mutableStateOf(draft.autoCreate) }
    var problemi by remember { mutableStateOf(emptyList<String>()) }

    Dialog(onDismissRequest = onChiudi) {
        Card(
            Modifier.widthIn(min = 440.dp, max = 500.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(Modifier.padding(24.dp)) {
                Text(
                    if (draft.id == null) "Nuovo Pagamento Ricorrente" else "Modifica Pagamento Ricorrente",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(16.dp))

                OutlinedTextField(
                    value = nome,
                    onValueChange = { nome = it },
                    label = { Text("Nome (es. Affitto, Stipendio, Netflix)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Spacer(Modifier.height(10.dp))

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = importoTesto,
                        onValueChange = { importoTesto = it },
                        label = { Text("Importo (€)") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                    )

                    // Tipo
                    Column(Modifier.weight(1f)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            FilterChip(
                                selected = tipo == TxnKind.EXPENSE,
                                onClick = { tipo = TxnKind.EXPENSE },
                                label = { Text("Spesa") },
                            )
                            FilterChip(
                                selected = tipo == TxnKind.INCOME,
                                onClick = { tipo = TxnKind.INCOME },
                                label = { Text("Entrata") },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))

                // Frequenza
                Text("Frequenza di ripetizione", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Frequenza.entries.forEach { f ->
                        FilterChip(
                            selected = frequenza == f,
                            onClick = { frequenza = f },
                            label = { Text(f.etichetta.replaceFirstChar { it.uppercase() }) },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))

                // Selezione Conto
                Text("Conto addebito / accredito", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                var contoMenuAperto by remember { mutableStateOf(false) }
                val contoSelezionato = conti.firstOrNull { it.id == contoId }?.name ?: "Scegli conto"
                Button(onClick = { contoMenuAperto = true }) {
                    Text(contoSelezionato)
                }
                if (contoMenuAperto) {
                    val gruppi = remember(conti) {
                        conti.groupBy { it.typeId }.map { (id, lista) -> it.mybudget.core.account.AccountGroup(id, lista.first().typeName, lista) }
                    }
                    SelettoreConto(
                        gruppi = gruppi,
                        escluso = null,
                        titolo = "Conto addebito / accredito",
                        onChiudi = { contoMenuAperto = false },
                        onScegli = { scelta ->
                            contoId = scelta.id
                            contoMenuAperto = false
                        },
                    )
                }
                Spacer(Modifier.height(10.dp))

                // Spunta autoCreate
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = autoCreate, onCheckedChange = { autoCreate = it })
                    Spacer(Modifier.width(6.dp))
                    Text("Registra automaticamente la transazione alla scadenza", style = MaterialTheme.typography.bodySmall)
                }

                if (problemi.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(problemi.joinToString("\n"), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (onElimina != null) {
                        TextButton(onClick = onElimina) { Text("Elimina", color = MaterialTheme.colorScheme.error) }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = onChiudi) { Text("Annulla") }
                        Button(
                            onClick = {
                                val amountCents = leggiImporto(importoTesto) ?: 0L
                                val cat = categoriaId.ifBlank {
                                    categorie.firstOrNull()?.children?.firstOrNull()?.id
                                        ?: categorie.firstOrNull()?.id.orEmpty()
                                }
                                val nuovoDraft = draft.copy(
                                    name = nome,
                                    template = draft.template.copy(
                                        kind = tipo.code,
                                        accountId = contoId,
                                        categoryId = cat,
                                        amount = amountCents,
                                    ),
                                    rule = draft.rule.copy(frequenza = frequenza),
                                    autoCreate = autoCreate,
                                )
                                problemi = onSalva(nuovoDraft)
                            },
                        ) {
                            Text("Salva")
                        }
                    }
                }
            }
        }
    }
}

private fun descriviCadenza(rule: RecurrenceRule): String {
    return when (rule.frequenza) {
        Frequenza.GIORNALIERA -> "Ogni giorno"
        Frequenza.SETTIMANALE -> "Ogni settimana"
        Frequenza.MENSILE -> "Ogni mese (il giorno ${rule.giornoDelMese ?: 1})"
        Frequenza.ANNUALE -> "Ogni anno"
    }
}





