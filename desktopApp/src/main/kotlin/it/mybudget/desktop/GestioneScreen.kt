package it.mybudget.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import it.mybudget.core.account.AccountDraft
import it.mybudget.core.account.AccountResult
import it.mybudget.core.account.AccountView
import it.mybudget.core.account.OpeningBalance
import it.mybudget.core.category.CategoryDraft
import it.mybudget.core.category.CategoryNode
import it.mybudget.core.category.CategoryResult
import it.mybudget.core.category.TagDraft
import it.mybudget.core.category.TagNode
import it.mybudget.core.claim.ClaimResult
import it.mybudget.core.claim.PersonDraft
import it.mybudget.core.claim.PersonNode
import it.mybudget.core.home.oggi
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.txn.valutaEspressione

/**
 * Gestione di conti, categorie, tag e persone (modulo 2.4): le stesse
 * schermate di Android, in forma tabellare e riunite in una finestra sola con
 * schede laterali invece che dietro voci separate del menu - su desktop
 * conviene tenerle vicine, perche' ci si passa da una all'altra spesso mentre
 * si sistema il registro.
 */
@Composable
fun GestioneScreen(container: AppContainer, onChiudi: () -> Unit) {
    var scheda by remember { mutableStateOf(SchedaGestione.CONTI) }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onChiudi) { Text("‹  Home") }
                Text("Gestione", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(80.dp))
            }
            HorizontalDivider()

            Row(Modifier.fillMaxSize()) {
                Column(Modifier.width(200.dp).fillMaxHeight().padding(20.dp)) {
                    SchedaGestione.entries.forEach { s ->
                        val selezionata = s == scheda
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .background(if (selezionata) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                                .clickable { scheda = s }.padding(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            Text(
                                s.etichetta,
                                fontWeight = if (selezionata) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selezionata) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                    }
                }
                Box(Modifier.width(1.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    when (scheda) {
                        SchedaGestione.CONTI -> PannelloConti(container)
                        SchedaGestione.CATEGORIE -> PannelloCategorie(container)
                        SchedaGestione.TAG -> PannelloTag(container)
                        SchedaGestione.PERSONE -> PannelloPersone(container)
                    }
                }
            }
        }
    }
}

private enum class SchedaGestione(val etichetta: String) {
    CONTI("Conti"), CATEGORIE("Categorie"), TAG("Tag"), PERSONE("Persone"),
}

// =============================================================================
//  Conti
// =============================================================================

@Composable
private fun PannelloConti(container: AppContainer) {
    var revisione by remember { mutableStateOf(0) }
    val overview = remember(revisione) { container.accounts.overview() }
    val tipi = remember { container.accounts.types() }
    val valute = remember { container.accounts.currencies() }
    var modifica by remember { mutableStateOf<AccountView?>(null) }
    var nuovo by remember { mutableStateOf(false) }

    if (nuovo) {
        DialogoConto(
            conto = null, tipi = tipi, valute = valute,
            onChiudi = { nuovo = false },
            onSalva = { draft, apertura ->
                when (val esito = container.accounts.create(draft, apertura)) {
                    is AccountResult.Saved -> { nuovo = false; revisione++; emptyList() }
                    is AccountResult.Invalid -> esito.problems
                }
            },
        )
    }
    modifica?.let { conto ->
        DialogoConto(
            conto = conto, tipi = tipi, valute = valute,
            onChiudi = { modifica = null },
            onSalva = { draft, _ ->
                when (val esito = container.accounts.update(draft)) {
                    is AccountResult.Saved -> { modifica = null; revisione++; emptyList() }
                    is AccountResult.Invalid -> esito.problems
                }
            },
            onArchivia = { container.accounts.setArchived(conto.id, !conto.archived); modifica = null; revisione++ },
            onChiudiConto = { container.accounts.setClosed(conto.id, !conto.closed); modifica = null; revisione++ },
        )
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Row(Modifier.fillMaxWidth().widthIn(max = 720.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Liquidità ${importo(overview.liquidity, overview.baseCurrency, overview.baseCurrency)} · Patrimonio ${importo(overview.netWorth, overview.baseCurrency, overview.baseCurrency)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = { nuovo = true }) { Text("+ Nuovo conto") }
            }
            Spacer(Modifier.height(12.dp))
        }
        overview.active.forEach { gruppo ->
            item { Text(gruppo.typeName.uppercase(), Modifier.widthIn(max = 720.dp).padding(top = 8.dp, bottom = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(gruppo.accounts, key = { it.id }) { RigaConto(it, valute) { modifica = it } }
        }
        if (overview.closed.isNotEmpty()) {
            item { Text("CONTI CHIUSI", Modifier.widthIn(max = 720.dp).padding(top = 14.dp, bottom = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(overview.closed, key = { it.id }) { RigaConto(it, valute) { modifica = it } }
        }
        if (overview.exhausted.isNotEmpty()) {
            item { Text("ARCHIVIATI", Modifier.widthIn(max = 720.dp).padding(top = 14.dp, bottom = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(overview.exhausted, key = { it.id }) { RigaConto(it, valute) { modifica = it } }
        }
    }
}

@Composable
private fun RigaConto(conto: AccountView, valute: List<it.mybudget.core.db.Currency>, onApri: () -> Unit) {
    Card(Modifier.fillMaxWidth().widthIn(max = 720.dp).clickable(onClick = onApri)) {
        Row(Modifier.padding(14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(coloreDaHex(conto.color) ?: MaterialTheme.colorScheme.primary))
                Spacer(Modifier.width(10.dp))
                Text(conto.name, fontWeight = FontWeight.Medium)
                if (conto.needsOpeningBalance) {
                    Spacer(Modifier.width(8.dp))
                    Text("saldo da fissare", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
            }
            Text(
                importo(conto.balance, conto.currency, conto.currency, valute.decimaliDiPubblico(conto.currency)),
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                color = if (conto.balance < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun DialogoConto(
    conto: AccountView?,
    tipi: List<it.mybudget.core.db.Account_type>,
    valute: List<it.mybudget.core.db.Currency>,
    onChiudi: () -> Unit,
    onSalva: (AccountDraft, OpeningBalance) -> List<String>,
    onArchivia: (() -> Unit)? = null,
    onChiudiConto: (() -> Unit)? = null,
) {
    var nome by remember { mutableStateOf(conto?.name.orEmpty()) }
    var tipoId by remember { mutableStateOf(conto?.typeId ?: tipi.firstOrNull()?.id.orEmpty()) }
    var valuta by remember { mutableStateOf(conto?.currency ?: "EUR") }
    var colore by remember { mutableStateOf(conto?.color) }
    var note by remember { mutableStateOf(conto?.notes.orEmpty()) }
    var soglia by remember { mutableStateOf(conto?.lowBalanceAlert?.let { importo(it, valuta, valuta) } ?: "") }
    var liquidita by remember { mutableStateOf(conto?.countsLiquidity ?: true) }
    var patrimonio by remember { mutableStateOf(conto?.countsNetWorth ?: true) }
    var importoApertura by remember { mutableStateOf("") }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }
    var menuTipo by remember { mutableStateOf(false) }
    var menuValuta by remember { mutableStateOf(false) }
    var confermaUscita by remember { mutableStateOf(false) }

    val modificato = nome != conto?.name.orEmpty() || tipoId != (conto?.typeId ?: tipi.firstOrNull()?.id.orEmpty()) ||
        valuta != (conto?.currency ?: "EUR") || colore != conto?.color || note != conto?.notes.orEmpty() ||
        soglia != (conto?.lowBalanceAlert?.let { importo(it, valuta, valuta) } ?: "") ||
        liquidita != (conto?.countsLiquidity ?: true) || patrimonio != (conto?.countsNetWorth ?: true) ||
        importoApertura.isNotBlank()
    fun chiudiVerificando() { if (modificato) confermaUscita = true else onChiudi() }

    fun salva() {
        val draft = AccountDraft(
            id = conto?.id, name = nome, typeId = tipoId, currency = valuta,
            countsLiquidity = liquidita, countsNetWorth = patrimonio,
            lowBalanceAlert = soglia.trim().takeIf { it.isNotBlank() }?.let { valutaEspressione(it, valuta) },
            color = colore, notes = note.ifBlank { null },
        )
        val apertura = importoApertura.trim().takeIf { it.isNotBlank() }
            ?.let { valutaEspressione(it, valuta) }
            ?.let { OpeningBalance.Declared(it, oggi()) } ?: OpeningBalance.Undecided
        problemi = onSalva(draft, apertura)
    }

    if (confermaUscita) {
        DialogoConfermaUscita(onScarta = { confermaUscita = false; onChiudi() }, onAnnulla = { confermaUscita = false })
    }

    Dialog(onDismissRequest = { chiudiVerificando() }) {
        Surface(Modifier.widthIn(min = 420.dp, max = 480.dp).heightIn(max = 640.dp), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(20.dp)) {
                Text(if (conto == null) "Nuovo conto" else "Modifica conto", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(nome, { nome = it }, Modifier.fillMaxWidth(), label = { Text("Nome") }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                Box {
                    OutlinedTextField(
                        tipi.firstOrNull { it.id == tipoId }?.name ?: "", {}, Modifier.fillMaxWidth().clickable { menuTipo = true },
                        label = { Text("Tipo") }, readOnly = true, singleLine = true,
                    )
                    DropdownMenu(menuTipo, { menuTipo = false }) {
                        tipi.forEach { t -> DropdownMenuItem(text = { Text(t.name) }, onClick = { tipoId = t.id; menuTipo = false }) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Box {
                    OutlinedTextField(
                        valuta, {}, Modifier.fillMaxWidth().clickable { menuValuta = true },
                        label = { Text("Valuta") }, readOnly = true, singleLine = true,
                    )
                    DropdownMenu(menuValuta, { menuValuta = false }, modifier = Modifier.heightIn(max = 400.dp)) {
                        valute.forEach { v -> DropdownMenuItem(text = { Text("${v.code} — ${v.name}") }, onClick = { valuta = v.code; menuValuta = false }) }
                    }
                }
                if (conto == null) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        importoApertura, { importoApertura = it }, Modifier.fillMaxWidth(),
                        label = { Text("Saldo iniziale (oggi)") }, singleLine = true,
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(soglia, { soglia = it }, Modifier.fillMaxWidth(), label = { Text("Avviso sotto (opzionale)") }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Note") }, singleLine = true)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth().clickable { liquidita = !liquidita }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(liquidita, { liquidita = it }); Text("Conta nella liquidità")
                }
                Row(Modifier.fillMaxWidth().clickable { patrimonio = !patrimonio }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(patrimonio, { patrimonio = it }); Text("Conta nel patrimonio")
                }
                Spacer(Modifier.height(6.dp))
                TavolozzaColoriDesktop(colore) { colore = it }

                if (problemi.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.errorContainer).padding(10.dp)) {
                        Text(problemi.joinToString("\n"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }

                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Row {
                        if (onArchivia != null && conto != null) {
                            TextButton(onClick = onArchivia) { Text(if (conto.archived) "Riattiva" else "Archivia") }
                        }
                        if (onChiudiConto != null && conto != null) {
                            TextButton(onClick = onChiudiConto) { Text(if (conto.closed) "Riapri" else "Chiudi conto") }
                        }
                    }
                    Row {
                        TextButton(onClick = { chiudiVerificando() }) { Text("Annulla") }
                        Button(onClick = ::salva) { Text("Salva") }
                    }
                }
            }
        }
    }
}

// =============================================================================
//  Categorie
// =============================================================================

@Composable
private fun PannelloCategorie(container: AppContainer) {
    var revisione by remember { mutableStateOf(0) }
    var genere by remember { mutableStateOf(CategoryKind.EXPENSE) }
    val albero = remember(genere, revisione) { container.categories.tree(genere, includeArchived = true) }
    var modifica by remember { mutableStateOf<CategoryNode?>(null) }
    var nuovaFiglia by remember { mutableStateOf<String?>(null) }
    var nuova by remember { mutableStateOf(false) }
    var errore by remember { mutableStateOf<String?>(null) }

    if (nuova || nuovaFiglia != null || modifica != null) {
        val draft = modifica?.asDraft() ?: CategoryDraft(name = "", kind = genere, parentId = nuovaFiglia)
        DialogoCategoria(
            draft = draft,
            famiglie = albero.filter { !it.archived && it.id != modifica?.id },
            onChiudi = { modifica = null; nuova = false; nuovaFiglia = null },
            onSalva = { d ->
                val esito = if (d.id == null) container.categories.createCategory(d) else container.categories.updateCategory(d)
                when (esito) {
                    is CategoryResult.Saved -> { modifica = null; nuova = false; nuovaFiglia = null; revisione++; emptyList() }
                    is CategoryResult.Invalid -> esito.problems
                }
            },
            onArchivia = modifica?.let { m -> { container.categories.setCategoryArchived(m.id, !m.archived); modifica = null; revisione++ } },
            onElimina = modifica?.let { m ->
                {
                    when (val esito = container.categories.deleteCategory(m.id)) {
                        is CategoryResult.Saved -> { modifica = null; revisione++ }
                        is CategoryResult.Invalid -> errore = esito.problems.firstOrNull()
                    }
                }
            },
        )
    }

    errore?.let { msg ->
        Dialog(onDismissRequest = { errore = null }) {
            Surface(Modifier.widthIn(max = 380.dp), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(20.dp)) {
                    Text(msg, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { Button(onClick = { errore = null }) { Text("Ho capito") } }
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Row(Modifier.widthIn(max = 720.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row {
                SchedaTipo("Uscite", genere == CategoryKind.EXPENSE, Modifier.width(120.dp)) { genere = CategoryKind.EXPENSE }
                SchedaTipo("Entrate", genere == CategoryKind.INCOME, Modifier.width(120.dp)) { genere = CategoryKind.INCOME }
            }
            Button(onClick = { nuova = true }) { Text("+ Nuova famiglia") }
        }
        Spacer(Modifier.height(14.dp))
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(albero, key = { it.id }) { famiglia ->
                Column(Modifier.widthIn(max = 720.dp)) {
                    Card(Modifier.fillMaxWidth().clickable { modifica = famiglia }) {
                        Row(Modifier.padding(12.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(10.dp).clip(CircleShape).background(coloreDaHex(famiglia.color) ?: MaterialTheme.colorScheme.primary))
                                Spacer(Modifier.width(10.dp))
                                Text(famiglia.name, fontWeight = FontWeight.Medium, color = if (famiglia.archived) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${famiglia.movements} mov.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.width(10.dp))
                                TextButton(onClick = { nuovaFiglia = famiglia.id }) { Text("+ figlia") }
                            }
                        }
                    }
                    famiglia.children.forEach { figlia ->
                        Row(
                            Modifier.fillMaxWidth().clickable { modifica = figlia }.padding(start = 28.dp, top = 8.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(figlia.name, style = MaterialTheme.typography.bodyMedium, color = if (figlia.archived) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                            Text("${figlia.movements} mov.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SchedaTipo(testo: String, selezionata: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val tinta = if (selezionata) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onClick).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(testo, fontWeight = if (selezionata) FontWeight.SemiBold else FontWeight.Normal, color = tinta)
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().height(2.dp).background(if (selezionata) tinta else Color.Transparent))
    }
}

@Composable
private fun DialogoCategoria(
    draft: CategoryDraft,
    famiglie: List<CategoryNode>,
    onChiudi: () -> Unit,
    onSalva: (CategoryDraft) -> List<String>,
    onArchivia: (() -> Unit)?,
    onElimina: (() -> Unit)?,
) {
    var nome by remember { mutableStateOf(draft.name) }
    var padre by remember { mutableStateOf(draft.parentId) }
    var colore by remember { mutableStateOf(draft.color) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }
    var menuPadre by remember { mutableStateOf(false) }
    var confermaElimina by remember { mutableStateOf(false) }
    var confermaUscita by remember { mutableStateOf(false) }

    val modificato = nome != draft.name || padre != draft.parentId || colore != draft.color
    fun chiudiVerificando() { if (modificato) confermaUscita = true else onChiudi() }
    if (confermaUscita) {
        DialogoConfermaUscita(onScarta = { confermaUscita = false; onChiudi() }, onAnnulla = { confermaUscita = false })
    }

    if (confermaElimina) {
        Dialog(onDismissRequest = { confermaElimina = false }) {
            Surface(Modifier.widthIn(max = 380.dp), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(20.dp)) {
                    Text("Eliminare \"${draft.name}\"?", fontWeight = FontWeight.SemiBold)
                    Text("Non ha mai avuto movimenti: si può cancellare invece di archiviare.", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { confermaElimina = false }) { Text("Annulla") }
                        Button(onClick = { confermaElimina = false; onElimina?.invoke() }) { Text("Elimina") }
                    }
                }
            }
        }
    }

    Dialog(onDismissRequest = { chiudiVerificando() }) {
        Surface(Modifier.widthIn(min = 380.dp, max = 440.dp), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(20.dp)) {
                Text(if (draft.id == null) "Nuova categoria" else "Modifica categoria", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(nome, { nome = it }, Modifier.fillMaxWidth(), label = { Text("Nome") }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                Box {
                    OutlinedTextField(
                        famiglie.firstOrNull { it.id == padre }?.name ?: "Categoria di primo livello", {}, Modifier.fillMaxWidth().clickable { menuPadre = true },
                        label = { Text("Dove sta") }, readOnly = true, singleLine = true,
                    )
                    DropdownMenu(menuPadre, { menuPadre = false }, modifier = Modifier.heightIn(max = 400.dp)) {
                        DropdownMenuItem(text = { Text("Categoria di primo livello") }, onClick = { padre = null; menuPadre = false })
                        famiglie.filter { it.parentId == null }.forEach { f -> DropdownMenuItem(text = { Text(f.name) }, onClick = { padre = f.id; menuPadre = false }) }
                    }
                }
                Spacer(Modifier.height(10.dp))
                TavolozzaColoriDesktop(colore) { colore = it }

                if (problemi.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(problemi.joinToString("\n"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }

                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Row {
                        if (onArchivia != null) TextButton(onClick = onArchivia) { Text("Archivia") }
                        if (onElimina != null) TextButton(onClick = { confermaElimina = true }) { Text("Elimina", color = MaterialTheme.colorScheme.error) }
                    }
                    Row {
                        TextButton(onClick = { chiudiVerificando() }) { Text("Annulla") }
                        Button(onClick = { problemi = onSalva(draft.copy(name = nome, parentId = padre, color = colore)) }) { Text("Salva") }
                    }
                }
            }
        }
    }
}

// =============================================================================
//  Tag
// =============================================================================

@Composable
private fun PannelloTag(container: AppContainer) {
    var revisione by remember { mutableStateOf(0) }
    val tag = remember(revisione) { container.categories.tags(includeArchived = true) }
    var modifica by remember { mutableStateOf<TagNode?>(null) }
    var nuovo by remember { mutableStateOf(false) }

    if (nuovo || modifica != null) {
        val draft = modifica?.let { TagDraft(id = it.id, name = it.name, color = it.color) } ?: TagDraft(name = "")
        DialogoTag(
            draft = draft,
            onChiudi = { modifica = null; nuovo = false },
            onSalva = { d ->
                val esito = if (d.id == null) container.categories.createTag(d) else container.categories.updateTag(d)
                when (esito) {
                    is CategoryResult.Saved -> { modifica = null; nuovo = false; revisione++; emptyList() }
                    is CategoryResult.Invalid -> esito.problems
                }
            },
            onArchivia = modifica?.let { m -> { container.categories.setTagArchived(m.id, !m.archived); modifica = null; revisione++ } },
        )
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Row(Modifier.widthIn(max = 720.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${tag.size} tag", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = { nuovo = true }) { Text("+ Nuovo tag") }
            }
            Spacer(Modifier.height(12.dp))
        }
        items(tag, key = { it.id }) { t ->
            Card(Modifier.fillMaxWidth().widthIn(max = 720.dp).clickable { modifica = t }) {
                Row(Modifier.padding(14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(coloreDaHex(t.color) ?: MaterialTheme.colorScheme.primary))
                        Spacer(Modifier.width(10.dp))
                        Text(t.name, color = if (t.archived) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                    }
                    Text("${t.movements} mov.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun DialogoTag(draft: TagDraft, onChiudi: () -> Unit, onSalva: (TagDraft) -> List<String>, onArchivia: (() -> Unit)?) {
    var nome by remember { mutableStateOf(draft.name) }
    var colore by remember { mutableStateOf(draft.color) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }
    var confermaUscita by remember { mutableStateOf(false) }

    val modificato = nome != draft.name || colore != draft.color
    fun chiudiVerificando() { if (modificato) confermaUscita = true else onChiudi() }
    if (confermaUscita) {
        DialogoConfermaUscita(onScarta = { confermaUscita = false; onChiudi() }, onAnnulla = { confermaUscita = false })
    }

    Dialog(onDismissRequest = { chiudiVerificando() }) {
        Surface(Modifier.widthIn(min = 360.dp, max = 420.dp), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(20.dp)) {
                Text(if (draft.id == null) "Nuovo tag" else "Modifica tag", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(nome, { nome = it }, Modifier.fillMaxWidth(), label = { Text("Nome") }, singleLine = true)
                Spacer(Modifier.height(10.dp))
                TavolozzaColoriDesktop(colore) { colore = it }
                if (problemi.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(problemi.joinToString("\n"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (onArchivia != null) TextButton(onClick = onArchivia) { Text("Archivia") } else Spacer(Modifier.width(1.dp))
                    Row {
                        TextButton(onClick = { chiudiVerificando() }) { Text("Annulla") }
                        Button(onClick = { problemi = onSalva(draft.copy(name = nome, color = colore)) }) { Text("Salva") }
                    }
                }
            }
        }
    }
}

// =============================================================================
//  Persone
// =============================================================================

@Composable
private fun PannelloPersone(container: AppContainer) {
    var revisione by remember { mutableStateOf(0) }
    val persone = remember(revisione) { container.claims.people(includeArchived = true) }
    var modifica by remember { mutableStateOf<PersonNode?>(null) }
    var nuovo by remember { mutableStateOf(false) }

    if (nuovo || modifica != null) {
        val draft = modifica?.let { PersonDraft(id = it.id, name = it.name, notes = it.notes, color = it.color) } ?: PersonDraft(name = "")
        DialogoPersonaGestione(
            draft = draft,
            onChiudi = { modifica = null; nuovo = false },
            onSalva = { d ->
                val esito = if (d.id == null) container.claims.createPerson(d) else container.claims.updatePerson(d)
                when (esito) {
                    is ClaimResult.Saved -> { modifica = null; nuovo = false; revisione++; emptyList() }
                    is ClaimResult.Invalid -> esito.problems
                }
            },
            onArchivia = modifica?.let { m -> { container.claims.setPersonArchived(m.id, !m.archived); modifica = null; revisione++ } },
        )
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Row(Modifier.widthIn(max = 720.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${persone.size} persone", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = { nuovo = true }) { Text("+ Nuova persona") }
            }
            Spacer(Modifier.height(12.dp))
        }
        items(persone, key = { it.id }) { p ->
            Card(Modifier.fillMaxWidth().widthIn(max = 720.dp).clickable { modifica = p }) {
                Row(Modifier.padding(14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(coloreDaHex(p.color) ?: MaterialTheme.colorScheme.primary))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(p.name, color = if (p.archived) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                            Text("${p.openClaims} aperti di ${p.totalClaims}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Text(
                        importo(p.outstanding),
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        color = if (p.outstanding > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun DialogoPersonaGestione(draft: PersonDraft, onChiudi: () -> Unit, onSalva: (PersonDraft) -> List<String>, onArchivia: (() -> Unit)?) {
    var nome by remember { mutableStateOf(draft.name) }
    var note by remember { mutableStateOf(draft.notes.orEmpty()) }
    var colore by remember { mutableStateOf(draft.color) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }
    var confermaUscita by remember { mutableStateOf(false) }

    val modificato = nome != draft.name || note != draft.notes.orEmpty() || colore != draft.color
    fun chiudiVerificando() { if (modificato) confermaUscita = true else onChiudi() }
    if (confermaUscita) {
        DialogoConfermaUscita(onScarta = { confermaUscita = false; onChiudi() }, onAnnulla = { confermaUscita = false })
    }

    Dialog(onDismissRequest = { chiudiVerificando() }) {
        Surface(Modifier.widthIn(min = 380.dp, max = 440.dp), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(20.dp)) {
                Text(if (draft.id == null) "Nuova persona" else "Modifica persona", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(nome, { nome = it }, Modifier.fillMaxWidth(), label = { Text("Nome") }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Note") }, singleLine = true)
                Spacer(Modifier.height(10.dp))
                TavolozzaColoriDesktop(colore) { colore = it }
                if (problemi.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(problemi.joinToString("\n"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (onArchivia != null) TextButton(onClick = onArchivia) { Text("Archivia") } else Spacer(Modifier.width(1.dp))
                    Row {
                        TextButton(onClick = { chiudiVerificando() }) { Text("Annulla") }
                        Button(onClick = { problemi = onSalva(draft.copy(name = nome, notes = note.ifBlank { null }, color = colore)) }) { Text("Salva") }
                    }
                }
            }
        }
    }
}

// =============================================================================
//  Colore, condiviso fra i quattro moduli
// =============================================================================

@Composable
private fun TavolozzaColoriDesktop(scelto: String?, onScegli: (String?) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        COLORI.forEach { esadecimale ->
            val tinta = coloreDaHex(esadecimale) ?: return@forEach
            Box(
                Modifier.size(28.dp).clip(CircleShape).background(tinta)
                    .clickable { onScegli(if (scelto == esadecimale) null else esadecimale) },
                contentAlignment = Alignment.Center,
            ) {
                if (scelto == esadecimale) Text("✓", color = Color.White, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

private fun List<it.mybudget.core.db.Currency>.decimaliDiPubblico(codice: String): Int =
    firstOrNull { it.code == codice }?.decimals?.toInt() ?: 2
