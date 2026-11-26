package it.mybudget.next.schermate

import androidx.compose.material3.OutlinedButton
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
                Text(
                    if (ricorrenze.isEmpty()) "" else "${ricorrenze.size} pagamenti ricorrenti",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = { nuovaRicorrenza = true }) {
                    Text("+ Nuovo pagamento ricorrente")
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
                        Text(
                            "Nessun pagamento ricorrente configurato.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "Affitto, stipendio, abbonamenti: si registrano con un clic quando scadono.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                // Una tabella come Movimenti: una riga per pagamento, le colonne allineate.
                @Composable
                fun Intestazione(testo: String, modifier: Modifier, fine: Boolean = false) = Text(
                    testo, modifier, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = if (fine) androidx.compose.ui.text.style.TextAlign.End else null,
                )
                Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Intestazione("Nome", Modifier.weight(2f))
                    Intestazione("Cadenza", Modifier.weight(1.4f))
                    Intestazione("Conto", Modifier.weight(1.2f))
                    Intestazione("Prossima", Modifier.weight(1.4f))
                    Intestazione("Importo", Modifier.weight(1f), fine = true)
                    Spacer(Modifier.width(150.dp))
                }
                HorizontalDivider()
                LazyColumn(Modifier.fillMaxSize()) {
                    items(ricorrenze, key = { it.id }) { r ->
                        val giorni = r.giorniAllaScadenza(dataOggi)
                        val tipo = TxnKind.from(r.template.kind)
                        val nomeConto = conti.firstOrNull { it.id == r.template.accountId }?.name ?: "Conto"
                        Row(
                            Modifier.fillMaxWidth().clickable { modificaRicorrenza = r }.padding(horizontal = 28.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(r.name, Modifier.weight(2f), fontWeight = FontWeight.Medium, maxLines = 1)
                            Text(descriviCadenza(r.rule), Modifier.weight(1.4f), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                            Text(nomeConto, Modifier.weight(1.2f), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                            Column(Modifier.weight(1.4f)) {
                                Text(r.nextDate?.let { dataItaliana(it) } ?: "Nessuna", style = MaterialTheme.typography.bodyMedium)
                                if (giorni != null) {
                                    Text(
                                        when {
                                            giorni < 0L -> "Scaduto da ${-giorni} giorni"
                                            giorni == 0L -> "Scade oggi"
                                            giorni == 1L -> "Domani"
                                            else -> "Fra $giorni giorni"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (giorni <= 0L) FontWeight.SemiBold else FontWeight.Normal,
                                        color = when {
                                            giorni < 0L -> MaterialTheme.colorScheme.error
                                            giorni <= 3L -> MaterialTheme.soldi.avviso
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                            }
                            Text(
                                importo(r.template.amount), Modifier.weight(1f),
                                fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.End,
                                color = if (tipo == TxnKind.INCOME) MaterialTheme.soldi.entrata else MaterialTheme.soldi.uscita,
                            )
                            Box(Modifier.width(150.dp), contentAlignment = Alignment.CenterEnd) {
                                OutlinedButton(
                                    onClick = {
                                        val esito = recurrenceService.confirm(r.id)
                                        if (esito is RecurrenceResult.Saved) {
                                            revisione++
                                            container.store.invalida()
                                            messaggioEsito = "Registrato: ${r.name}."
                                        }
                                    },
                                ) { Text("Registra ora") }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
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
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            Column(Modifier.padding(24.dp)) {
                Text(
                    if (draft.id == null) "Nuovo pagamento ricorrente" else "Modifica pagamento ricorrente",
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





