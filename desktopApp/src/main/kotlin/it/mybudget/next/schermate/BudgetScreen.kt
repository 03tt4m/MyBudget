package it.mybudget.next.schermate

import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import it.mybudget.core.category.ObiettivoCategoria
import it.mybudget.ui.RigaObiettivoCategoria
import it.mybudget.ui.*

import it.mybudget.next.Contenitore
import it.mybudget.next.ui.*
import it.mybudget.next.editor.SchedaTipo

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import it.mybudget.core.budget.BudgetDraft
import it.mybudget.core.budget.BudgetPeriod
import it.mybudget.core.budget.BudgetResult
import it.mybudget.core.budget.BudgetView
import it.mybudget.core.budget.GoalDraft
import it.mybudget.core.budget.GoalView
import it.mybudget.core.category.CategoryNode
import it.mybudget.core.home.oggi
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.txn.valutaEspressione
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/**
 * Budget e obiettivi di risparmio (modulo 2.5 / 3.6): il motore e' lo stesso
 * di Android (`BudgetService`), qui manca solo la schermata da cui lanciarlo.
 */
@Composable
fun BudgetScreen(container: Contenitore, onChiudi: () -> Unit) {
    var scheda by remember { mutableStateOf(0) }
    var revisione by remember { mutableStateOf(0) }
    val oggi = remember { oggi() }
    val budgetService = container.budget

    val budgets = rememberCaricato(revisione, iniziale = emptyList<it.mybudget.core.budget.BudgetView>()) { budgetService.budgets(oggi) }
    val obiettivi = rememberCaricato(revisione, iniziale = emptyList<it.mybudget.core.budget.GoalView>()) { budgetService.goals() }
    val obiettiviCategorie = rememberCaricato(revisione, iniziale = emptyList<ObiettivoCategoria>()) { container.piani.obiettivi(oggi) }
    var modificaBudget by remember { mutableStateOf<BudgetView?>(null) }
    var nuovoBudget by remember { mutableStateOf(false) }
    var modificaObiettivo by remember { mutableStateOf<GoalView?>(null) }
    var nuovoObiettivo by remember { mutableStateOf(false) }

    val categorie = rememberCaricato(iniziale = emptyList<it.mybudget.core.category.CategoryNode>()) { container.categorie.tree(CategoryKind.EXPENSE, includeArchived = false) }
    val conti = rememberCaricato(iniziale = emptyList<it.mybudget.core.account.AccountView>()) { container.conti.activeAccountViews() }

    if (nuovoBudget || modificaBudget != null) {
        val b = modificaBudget
        val draft = b?.let { BudgetDraft(it.id, it.name, it.categoryId, it.amount, it.currency, it.period, it.startDate, it.endDate, it.rollover) }
            ?: BudgetDraft(name = "", amount = 0, startDate = oggi)
        DialogoBudget(
            draft = draft, categorie = categorie,
            onChiudi = { modificaBudget = null; nuovoBudget = false },
            onSalva = { d ->
                when (val esito = budgetService.save(d)) {
                    is BudgetResult.Saved -> {
                        modificaBudget = null
                        nuovoBudget = false
                        revisione++
                        container.store.invalida()
                        emptyList()
                    }
                    is BudgetResult.Invalid -> esito.problems
                }
            },
            onElimina = b?.let {
                {
                    budgetService.delete(it.id)
                    container.store.invalida()
                    modificaBudget = null
                    revisione++
                }
            },
            onAttivo = b?.let {
                {
                    budgetService.setActive(it.id, !it.active)
                    container.store.invalida()
                    modificaBudget = null
                    revisione++
                }
            },
        )
    }

    if (nuovoObiettivo || modificaObiettivo != null) {
        val o = modificaObiettivo
        val draft = o?.let { GoalDraft(it.id, it.name, it.targetAmount, it.currency, it.accountId, it.targetDate) }
            ?: GoalDraft(name = "", targetAmount = 0)
        DialogoObiettivo(
            draft = draft, conti = conti,
            onChiudi = { modificaObiettivo = null; nuovoObiettivo = false },
            onSalva = { d ->
                when (val esito = budgetService.save(d)) {
                    is BudgetResult.Saved -> {
                        modificaObiettivo = null
                        nuovoObiettivo = false
                        revisione++
                        container.store.invalida()
                        emptyList()
                    }
                    is BudgetResult.Invalid -> esito.problems
                }
            },
            onElimina = o?.let {
                {
                    budgetService.deleteGoal(it.id)
                    container.store.invalida()
                    modificaObiettivo = null
                    revisione++
                }
            },
        )
    }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {

            Row(Modifier.fillMaxWidth().padding(top = 16.dp, start = 28.dp)) {
                SchedaTipo("Budget", scheda == 0, Modifier.width(120.dp)) { scheda = 0 }
                SchedaTipo("Obiettivi", scheda == 1, Modifier.width(120.dp)) { scheda = 1 }
            }

            // Schede affiancate: su uno schermo largo se ne vedono tre o quattro per riga.
            val tutta: (androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope) -> androidx.compose.foundation.lazy.grid.GridItemSpan =
                { androidx.compose.foundation.lazy.grid.GridItemSpan(it.maxLineSpan) }
            LazyVerticalGrid(
                GridCells.Adaptive(320.dp), Modifier.fillMaxSize(),
                contentPadding = PaddingValues(24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (scheda == 0) {
                    item(span = tutta) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("${budgets.size} budget", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Button(onClick = { nuovoBudget = true }) { Text("+ Nuovo budget") }
                        }
                    }
                    if (budgets.isEmpty()) item(span = tutta) {
                        Text(
                            "Nessun budget. Un budget mette un tetto a una categoria, o a tutte le uscite, per settimana, mese o anno.",
                            Modifier.padding(vertical = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(budgets, key = { it.id }) { b -> RigaBudget(b) { modificaBudget = b } }
                } else {
                    item(span = tutta) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("${obiettivi.size} obiettivi", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Button(onClick = { nuovoObiettivo = true }) { Text("+ Nuovo obiettivo") }
                        }
                    }
                    if (obiettivi.isEmpty()) item(span = tutta) {
                        Text(
                            "Nessun obiettivo di risparmio. Un obiettivo dice quanto vuoi mettere da parte e per quando.",
                            Modifier.padding(vertical = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(obiettivi, key = { it.id }) { o -> RigaObiettivo(o) { modificaObiettivo = o } }
                    if (obiettiviCategorie.isNotEmpty()) {
                        item(span = tutta) {
                            Column(Modifier.padding(top = 12.dp)) {
                                Text("Obiettivi delle categorie", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Si impostano in Categorie, aprendone una.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        items(obiettiviCategorie, key = { "cat-" + it.categoryId }) { oc ->
                            Card(Modifier.fillMaxWidth()) {
                                RigaObiettivoCategoria(oc.nome, oc.avanzamento, Modifier.padding(14.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RigaBudget(b: BudgetView, onApri: () -> Unit) {
    val tinta = coloreBudget(b)
    Card(Modifier.fillMaxWidth().clickable(onClick = onApri)) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(b.name, fontWeight = FontWeight.Medium, color = if (b.active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        (b.categoryName ?: "Tutte le uscite") + " · " + b.period.etichetta,
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(importo(b.residuo), style = MaterialTheme.typography.titleLarge, color = tinta, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                Box(Modifier.fillMaxWidth(b.quota.coerceIn(0f, 1f)).height(4.dp).clip(RoundedCornerShape(2.dp)).background(tinta))
            }
        }
    }
}

@Composable
private fun RigaObiettivo(o: GoalView, onApri: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onApri)) {
        Column(Modifier.padding(14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(o.name, fontWeight = FontWeight.Medium)
                Text(
                    if (o.raggiunto) "Raggiunto" else "${importo(o.accumulato)} / ${importo(o.targetAmount)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (o.raggiunto) verde() else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                Box(Modifier.fillMaxWidth(o.quota).height(4.dp).clip(RoundedCornerShape(2.dp)).background(if (o.raggiunto) verde() else MaterialTheme.colorScheme.primary))
            }
        }
    }
}

@Composable
private fun DialogoBudget(
    draft: BudgetDraft,
    categorie: List<CategoryNode>,
    onChiudi: () -> Unit,
    onSalva: (BudgetDraft) -> List<String>,
    onElimina: (() -> Unit)?,
    onAttivo: (() -> Unit)?,
) {
    var nome by remember { mutableStateOf(draft.name) }
    var categoriaId by remember { mutableStateOf(draft.categoryId) }
    var importoTesto by remember { mutableStateOf(if (draft.amount > 0) importo(draft.amount) else "") }
    var periodo by remember { mutableStateOf(draft.period) }
    var dataInizio by remember { mutableStateOf(draft.startDate) }
    var dataFine by remember { mutableStateOf(draft.endDate ?: draft.startDate.plus(kotlinx.datetime.DatePeriod(months = 1))) }
    var rollover by remember { mutableStateOf(draft.rollover) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }
    var menuCategoria by remember { mutableStateOf(false) }
    var menuPeriodo by remember { mutableStateOf(false) }
    var apriCalendarioInizio by remember { mutableStateOf(false) }
    var apriCalendarioFine by remember { mutableStateOf(false) }

    fun tuttePiuFiglie(): List<CategoryNode> = categorie.flatMap { listOf(it) + it.children }

    Dialog(onDismissRequest = onChiudi) {
        Surface(Modifier.widthIn(min = 400.dp, max = 460.dp), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    if (draft.id == null) "Nuovo budget" else "Modifica budget",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = nome,
                    onValueChange = { nome = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Nome") },
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = importoTesto,
                    onValueChange = { importoTesto = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Tetto massimo") },
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))

                // Selettore Categoria con overlay cliccabile funzionante
                SelettoreDropdown(
                    valore = tuttePiuFiglie().firstOrNull { it.id == categoriaId }?.name ?: "Tutte le uscite",
                    etichetta = "Categoria",
                    aperto = menuCategoria,
                    onApri = { menuCategoria = true },
                    onChiudi = { menuCategoria = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("Tutte le uscite (complessivo)", fontWeight = FontWeight.Medium) },
                        onClick = { categoriaId = null; menuCategoria = false },
                    )
                    HorizontalDivider()
                    tuttePiuFiglie().forEach { c ->
                        DropdownMenuItem(
                            text = { Text(c.name) },
                            onClick = { categoriaId = c.id; menuCategoria = false },
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Selettore Periodo ("Ogni quanto") con overlay cliccabile funzionante
                SelettoreDropdown(
                    valore = periodo.etichetta,
                    etichetta = "Ogni quanto",
                    aperto = menuPeriodo,
                    onApri = { menuPeriodo = true },
                    onChiudi = { menuPeriodo = false },
                ) {
                    BudgetPeriod.entries.forEach { p ->
                        DropdownMenuItem(
                            text = { Text(p.etichetta) },
                            onClick = { periodo = p; menuPeriodo = false },
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Date inizio e fine
                if (periodo == BudgetPeriod.CUSTOM) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) {
                            OutlinedTextField(
                                value = dataEstesa(dataInizio),
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Data inizio") },
                                trailingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.CalendarMonth, contentDescription = null) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Box(
                                Modifier.matchParentSize().clip(RoundedCornerShape(4.dp)).clickable { apriCalendarioInizio = true }
                            )
                        }
                        Box(Modifier.weight(1f)) {
                            OutlinedTextField(
                                value = dataEstesa(dataFine),
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Data fine") },
                                trailingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.CalendarMonth, contentDescription = null) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Box(
                                Modifier.matchParentSize().clip(RoundedCornerShape(4.dp)).clickable { apriCalendarioFine = true }
                            )
                        }
                    }
                } else {
                    Box(Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = dataEstesa(dataInizio),
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("A partire dal") },
                            trailingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.CalendarMonth, contentDescription = null) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Box(
                            Modifier.matchParentSize().clip(RoundedCornerShape(4.dp)).clickable { apriCalendarioInizio = true }
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth().clickable { rollover = !rollover }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(rollover, { rollover = it })
                    Spacer(Modifier.width(6.dp))
                    Text("Quello che avanza si porta al periodo dopo", style = MaterialTheme.typography.bodyMedium)
                }

                if (problemi.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(problemi.joinToString("\n"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Row {
                        if (onElimina != null) TextButton(onClick = onElimina) { Text("Elimina", color = MaterialTheme.colorScheme.error) }
                        if (onAttivo != null) TextButton(onClick = onAttivo) { Text("Sospendi/Riattiva") }
                    }
                    Row {
                        TextButton(onClick = onChiudi) { Text("Annulla") }
                        Button(onClick = {
                            val imp = valutaEspressione(importoTesto, "EUR") ?: 0L
                            problemi = onSalva(
                                draft.copy(
                                    name = nome,
                                    categoryId = categoriaId,
                                    amount = imp,
                                    period = periodo,
                                    startDate = dataInizio,
                                    endDate = if (periodo == BudgetPeriod.CUSTOM) dataFine else null,
                                    rollover = rollover,
                                )
                            )
                        }) { Text("Salva") }
                    }
                }
            }
        }
    }

    if (apriCalendarioInizio) {
        DialogoCalendario(
            iniziale = dataInizio,
            titolo = "Data inizio budget",
            onAnnulla = { apriCalendarioInizio = false },
            onScelta = { dataInizio = it; apriCalendarioInizio = false },
        )
    }
    if (apriCalendarioFine) {
        DialogoCalendario(
            iniziale = dataFine,
            titolo = "Data fine budget",
            onAnnulla = { apriCalendarioFine = false },
            onScelta = { dataFine = it; apriCalendarioFine = false },
        )
    }
}

@Composable
private fun DialogoObiettivo(
    draft: GoalDraft,
    conti: List<it.mybudget.core.account.AccountView>,
    onChiudi: () -> Unit,
    onSalva: (GoalDraft) -> List<String>,
    onElimina: (() -> Unit)?,
) {
    var nome by remember { mutableStateOf(draft.name) }
    var importoTesto by remember { mutableStateOf(if (draft.targetAmount > 0) importo(draft.targetAmount) else "") }
    var contoId by remember { mutableStateOf(draft.accountId) }
    var scadenza by remember { mutableStateOf(draft.targetDate) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }
    var menuConto by remember { mutableStateOf(false) }
    var apriCalendarioScadenza by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onChiudi) {
        Surface(Modifier.widthIn(min = 380.dp, max = 440.dp), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    if (draft.id == null) "Nuovo obiettivo" else "Modifica obiettivo",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = nome,
                    onValueChange = { nome = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Nome") },
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = importoTesto,
                    onValueChange = { importoTesto = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Cifra da raggiungere") },
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))

                // Selettore Conto con overlay cliccabile funzionante
                SelettoreDropdown(
                    valore = conti.firstOrNull { it.id == contoId }?.name ?: "Tutta la liquidità",
                    etichetta = "Conto",
                    aperto = menuConto,
                    onApri = { menuConto = true },
                    onChiudi = { menuConto = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("Tutta la liquidità (tutti i conti)", fontWeight = FontWeight.Medium) },
                        onClick = { contoId = null; menuConto = false },
                    )
                    HorizontalDivider()
                    conti.forEach { c ->
                        DropdownMenuItem(
                            text = { Text(c.name) },
                            onClick = { contoId = c.id; menuConto = false },
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Scadenza opzionale dell'obiettivo
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        OutlinedTextField(
                            value = scadenza?.let { dataEstesa(it) } ?: "Nessuna data di scadenza",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Entro il (opzionale)") },
                            trailingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.CalendarMonth, contentDescription = null) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Box(
                            Modifier.matchParentSize().clip(RoundedCornerShape(4.dp)).clickable { apriCalendarioScadenza = true }
                        )
                    }
                    if (scadenza != null) {
                        Spacer(Modifier.width(6.dp))
                        TextButton(onClick = { scadenza = null }) {
                            Text("Rimuovi")
                        }
                    }
                }

                if (problemi.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(problemi.joinToString("\n"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (onElimina != null) TextButton(onClick = onElimina) { Text("Elimina", color = MaterialTheme.colorScheme.error) } else Spacer(Modifier.width(1.dp))
                    Row {
                        TextButton(onClick = onChiudi) { Text("Annulla") }
                        Button(onClick = {
                            val imp = valutaEspressione(importoTesto, "EUR") ?: 0L
                            problemi = onSalva(
                                draft.copy(
                                    name = nome,
                                    targetAmount = imp,
                                    accountId = contoId,
                                    targetDate = scadenza,
                                )
                            )
                        }) { Text("Salva") }
                    }
                }
            }
        }
    }

    if (apriCalendarioScadenza) {
        DialogoCalendario(
            iniziale = scadenza ?: oggi(),
            titolo = "Data scadenza obiettivo",
            onAnnulla = { apriCalendarioScadenza = false },
            onScelta = { scadenza = it; apriCalendarioScadenza = false },
        )
    }
}






