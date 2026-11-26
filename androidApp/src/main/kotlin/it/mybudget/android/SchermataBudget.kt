package it.mybudget.android

import it.mybudget.core.category.ObiettivoCategoria
import it.mybudget.ui.RigaObiettivoCategoria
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import it.mybudget.core.budget.BudgetDraft
import it.mybudget.core.budget.BudgetPeriod
import it.mybudget.core.budget.BudgetResult
import it.mybudget.core.budget.BudgetView
import it.mybudget.core.budget.GoalDraft
import it.mybudget.core.budget.GoalView
import it.mybudget.core.budget.StatoBudget
import it.mybudget.core.budget.primoDelMese
import it.mybudget.core.home.oggi
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.model.Money
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

/** Quando l'avviso comincia a parlare, e da dove si colora la barra. */
private const val SOGLIA_ATTENZIONE = 80

/** Budget, obiettivi di risparmio e obiettivi per categoria, alla data di oggi. */
class DatiBudget(versione: Flow<Long>, private val container: AppContainer) :
    DatiSchermata<LocalDate, DatiBudget.Stato>(versione, oggi(), Stato(emptyList(), emptyList(), emptyList())) {
    data class Stato(
        val budget: List<BudgetView>,
        val obiettivi: List<GoalView>,
        val obiettiviCategorie: List<ObiettivoCategoria>,
    )

    override fun carica(p: LocalDate) = Stato(
        container.budget.budgets(p),
        container.budget.goals(),
        container.piani.obiettivi(p),
    )
}

/**
 * I budget e gli obiettivi di risparmio.
 *
 * Due elenchi nella stessa schermata perche' rispondono alle due facce della
 * stessa domanda - quanto posso ancora spendere, e quanto sto mettendo via - e
 * separarli in due voci di menu vorrebbe dire non vederle mai insieme, che e'
 * l'unico modo in cui si capisce se il mese sta funzionando.
 *
 * **Un budget qui non blocca niente.** Nessuna spesa viene rifiutata e nessuna
 * schermata di inserimento cambia: si vede quanto resta e a che ritmo si sta
 * andando. Un'app che vietasse un inserimento sarebbe un'app in cui, il mese in
 * cui si sfora, si smette di segnare - e da quel momento il registro mente
 * proprio nel mese in cui servirebbe di piu'.
 */
@Composable
fun SchermataBudget(
    container: AppContainer,
    onModificato: () -> Unit,
) {
    val budget = container.budget
    var inModifica by remember { mutableStateOf<BudgetDraft?>(null) }
    var obiettivoInModifica by remember { mutableStateOf<GoalDraft?>(null) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }

    val dataOggi = remember { oggi() }
    val dati = datiSchermata(DatiBudget::class.java) { DatiBudget(it, container) }
    val stato by dati.osserva(dataOggi)
    val elenco = stato.budget
    val obiettivi = stato.obiettivi
    val obiettiviCategorie = stato.obiettiviCategorie

    fun aggiornato() {
        problemi = emptyList()
        onModificato()
    }

    inModifica?.let { modulo ->
        SchedaBudget(
            container = container,
            draft = modulo,
            onChiudi = { inModifica = null },
            onSalva = { nuovo ->
                when (val esito = budget.save(nuovo)) {
                    is BudgetResult.Saved -> { inModifica = null; aggiornato(); emptyList() }
                    is BudgetResult.Invalid -> esito.problems
                }
            },
        )
        return
    }

    obiettivoInModifica?.let { modulo ->
        SchedaObiettivo(
            container = container,
            draft = modulo,
            onChiudi = { obiettivoInModifica = null },
            onSalva = { nuovo ->
                when (val esito = budget.save(nuovo)) {
                    is BudgetResult.Saved -> {
                        obiettivoInModifica = null
                        budget.segnaRaggiunti(dataOggi)
                        aggiornato()
                        emptyList()
                    }

                    is BudgetResult.Invalid -> esito.problems
                }
            },
        )
        return
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = { inModifica = BudgetDraft(name = "", amount = 0, startDate = primoDelMese(dataOggi)) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Nuovo budget", Modifier.size(28.dp))
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize()) {
            BarraSuperiore(titolo = SezioneMenu.BUDGET.titolo)

            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp,
                    top = 8.dp, bottom = padding.calculateBottomPadding() + 96.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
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

                if (elenco.isEmpty()) {
                    item {
                        Vuoto(
                            "Nessun budget. Un tetto per categoria - trecento al mese di " +
                                "alimentari - non blocca niente: dice quanto resta e se " +
                                "stai andando troppo forte. Il + qui sotto ne aggiunge uno."
                        )
                    }
                } else {
                    items(elenco, key = { it.id }) { voce ->
                        SchedaDiUnBudget(
                            budget = voce,
                            onModifica = { inModifica = bozzaDa(voce) },
                            onSospendi = { budget.setActive(voce.id, !voce.active); aggiornato() },
                            onElimina = { budget.delete(voce.id); aggiornato() },
                        )
                    }
                }

                item {
                    Spacer(Modifier.height(16.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Obiettivi di risparmio",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        TextButton(
                            onClick = {
                                obiettivoInModifica = GoalDraft(name = "", targetAmount = 0)
                            }
                        ) { Text("Aggiungi") }
                    }
                }

                if (obiettivi.isEmpty()) {
                    item {
                        Vuoto(
                            "Nessun obiettivo. Un obiettivo segue un conto - o tutta la " +
                                "liquidità - e dice quanto manca e quanto mettere via ogni " +
                                "mese per arrivarci in tempo."
                        )
                    }
                } else {
                    items(obiettivi, key = { it.id }) { obiettivo ->
                        SchedaDiUnObiettivo(
                            obiettivo = obiettivo,
                            oggi = dataOggi,
                            onModifica = { obiettivoInModifica = bozzaDa(obiettivo) },
                            onElimina = { budget.deleteGoal(obiettivo.id); aggiornato() },
                        )
                    }
                }

                if (obiettiviCategorie.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(16.dp))
                        Text("Obiettivi delle categorie", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Si impostano in Categorie, aprendone una.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(obiettiviCategorie, key = { "cat-" + it.categoryId }) { oc ->
                        Card(Modifier.fillMaxWidth()) {
                            RigaObiettivoCategoria(oc.nome, oc.avanzamento, Modifier.padding(16.dp))
                        }
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------------------- gli elenchi

@Composable
private fun Vuoto(testo: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), Alignment.Center) {
        Text(
            testo,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Un budget come si legge in un colpo d'occhio.
 *
 * La barra prima dei numeri: in un elenco di dieci budget serve capire quali
 * sono messi male senza leggere dieci coppie di cifre. I numeri restano sotto,
 * perche' "ne restano quarantasei" e' la risposta che poi si usa davvero.
 */
@Composable
private fun SchedaDiUnBudget(
    budget: BudgetView,
    onModifica: () -> Unit,
    onSospendi: () -> Unit,
    onElimina: () -> Unit,
) {
    var menuAperto by remember { mutableStateOf(false) }
    val stato = budget.stato(SOGLIA_ATTENZIONE)
    val tinta = when (stato) {
        StatoBudget.SFORATO, StatoBudget.ESAURITO -> MaterialTheme.colorScheme.error
        StatoBudget.VICINO -> ambra()
        StatoBudget.TRANQUILLO -> verde()
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        budget.name,
                        fontWeight = FontWeight.SemiBold,
                        color = if (budget.active) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        listOfNotNull(
                            budget.categoryName ?: "Tutte le uscite",
                            budget.period.etichetta.lowercase(),
                            if (budget.rollover) "col riporto" else null,
                            if (!budget.active) "sospeso" else null,
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Box {
                    TextButton(onClick = { menuAperto = true }) { Text("⋮") }
                    DropdownMenu(menuAperto, onDismissRequest = { menuAperto = false }) {
                        DropdownMenuItem(
                            text = { Text("Modifica") },
                            onClick = { menuAperto = false; onModifica() },
                        )
                        DropdownMenuItem(
                            text = { Text(if (budget.active) "Sospendi" else "Riattiva") },
                            onClick = { menuAperto = false; onSospendi() },
                        )
                        DropdownMenuItem(
                            text = {
                                Text("Elimina", color = MaterialTheme.colorScheme.error)
                            },
                            onClick = { menuAperto = false; onElimina() },
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Barra(quota = budget.quota, tinta = tinta)

            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "${importo(budget.speso)} su ${importo(budget.disponibile)}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    if (budget.residuo >= 0) "restano ${importo(budget.residuo)}"
                    else "sforato di ${importo(-budget.residuo)}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = tinta,
                )
            }

            // Il riporto si dice solo quando c'e': una riga "riportati 0,00"
            // sotto ogni budget senza rollover sarebbe rumore su tutte le
            // schede per spiegare una che non ce l'ha.
            if (budget.rollover && budget.riportato != 0L) {
                Text(
                    if (budget.riportato > 0)
                        "Ci sono dentro ${importo(budget.riportato)} avanzati prima."
                    else "Ci sono dentro ${importo(-budget.riportato)} sforati prima.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            val previsione = budget.previsione
            val alGiorno = budget.alGiorno
            if (previsione != null || alGiorno != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    listOfNotNull(
                        previsione?.let {
                            if (it > budget.disponibile)
                                "Di questo passo si finisce a ${importo(it)}"
                            else "Di questo passo si chiude a ${importo(it)}"
                        },
                        alGiorno?.let { "${importo(it)} al giorno per arrivare in fondo" },
                    ).joinToString(". ") + ".",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SchedaDiUnObiettivo(
    obiettivo: GoalView,
    oggi: LocalDate,
    onModifica: () -> Unit,
    onElimina: () -> Unit,
) {
    var menuAperto by remember { mutableStateOf(false) }
    val centrato = obiettivo.raggiunto || obiettivo.achievedAt != null

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(obiettivo.name, fontWeight = FontWeight.SemiBold)
                    Text(
                        listOfNotNull(
                            obiettivo.accountName ?: "Tutta la liquidità",
                            obiettivo.targetDate?.let { "entro il ${dataItaliana(it)}" },
                            obiettivo.achievedAt?.let { "centrato il ${dataItaliana(it)}" },
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Box {
                    TextButton(onClick = { menuAperto = true }) { Text("⋮") }
                    DropdownMenu(menuAperto, onDismissRequest = { menuAperto = false }) {
                        DropdownMenuItem(
                            text = { Text("Modifica") },
                            onClick = { menuAperto = false; onModifica() },
                        )
                        DropdownMenuItem(
                            text = { Text("Elimina", color = MaterialTheme.colorScheme.error) },
                            onClick = { menuAperto = false; onElimina() },
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Barra(quota = obiettivo.quota, tinta = if (centrato) verde() else MaterialTheme.colorScheme.primary)

            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    "${importo(obiettivo.accumulato)} su ${importo(obiettivo.targetAmount)}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    if (obiettivo.raggiunto) "ci sei" else "mancano ${importo(obiettivo.mancante)}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = if (obiettivo.raggiunto) verde() else MaterialTheme.colorScheme.onSurface,
                )
            }

            obiettivo.alMese(oggi)?.let { quanto ->
                Spacer(Modifier.height(4.dp))
                Text(
                    "${importo(quanto)} al mese per arrivarci in tempo.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * La barra di avanzamento.
 *
 * Oltre il cento per cento non si allunga - non c'e' spazio - ma cambia
 * colore: la notizia non e' di quanto si e' sforato, che sta scritto sotto in
 * cifre, e' che si e' sforato.
 */
@Composable
private fun Barra(quota: Float, tinta: Color) {
    Box(
        Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Box(
            Modifier.fillMaxWidth(quota.coerceIn(0f, 1f)).height(8.dp)
                .clip(RoundedCornerShape(4.dp)).background(tinta)
        )
    }
}

// ------------------------------------------------------------------ i moduli

@Composable
private fun SchedaBudget(
    container: AppContainer,
    draft: BudgetDraft,
    onChiudi: () -> Unit,
    onSalva: (BudgetDraft) -> List<String>,
) {
    var nome by remember(draft) { mutableStateOf(draft.name) }
    var importoTesto by remember(draft) {
        mutableStateOf(if (draft.amount > 0) Money(draft.amount, "EUR").format() else "")
    }
    var categoriaId by remember(draft) { mutableStateOf(draft.categoryId) }
    var periodo by remember(draft) { mutableStateOf(draft.period) }
    var inizio by remember(draft) { mutableStateOf(draft.startDate) }
    var fine by remember(draft) { mutableStateOf(draft.endDate) }
    var rollover by remember(draft) { mutableStateOf(draft.rollover) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }

    var selettoreCategorie by remember { mutableStateOf(false) }
    var selettoreInizio by remember { mutableStateOf(false) }
    var selettoreFine by remember { mutableStateOf(false) }
    var confermaUscita by remember { mutableStateOf(false) }

    val importoIniziale = if (draft.amount > 0) Money(draft.amount, "EUR").format() else ""
    val modificato = nome != draft.name || importoTesto != importoIniziale || categoriaId != draft.categoryId ||
        periodo != draft.period || inizio != draft.startDate || fine != draft.endDate || rollover != draft.rollover
    fun chiudiVerificando() { if (modificato) confermaUscita = true else onChiudi() }

    BackHandler(enabled = true) {
        when {
            selettoreCategorie -> selettoreCategorie = false
            selettoreInizio -> selettoreInizio = false
            selettoreFine -> selettoreFine = false
            else -> chiudiVerificando()
        }
    }
    if (confermaUscita) {
        DialogoConfermaUscita(onScarta = { confermaUscita = false; onChiudi() }, onAnnulla = { confermaUscita = false })
    }

    val categorie = remember {
        container.db.categoryQueries.selectAllCategories(container.ledgerId).executeAsList()
            .filter { it.kind == CategoryKind.EXPENSE.code }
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

    if (selettoreInizio) {
        DialogoScegliData(
            corrente = inizio,
            ultimaInserita = null,
            onAnnulla = { selettoreInizio = false },
            onScelta = { inizio = it; selettoreInizio = false },
        )
    }
    if (selettoreFine) {
        DialogoScegliData(
            corrente = fine ?: inizio,
            ultimaInserita = null,
            onAnnulla = { selettoreFine = false },
            onScelta = { fine = it; selettoreFine = false },
        )
    }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(top = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { chiudiVerificando() }) { Text("Annulla") }
                Text(
                    if (draft.id == null) "Nuovo budget" else "Modifica",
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
                    placeholder = { Text("Spesa del mese, Ristoranti, Vacanze…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = importoTesto,
                    onValueChange = { importoTesto = it },
                    label = { Text("Quanto al massimo") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(10.dp))
                RigaScelta(
                    etichetta = "Su cosa",
                    valore = categorie.firstOrNull { it.id == categoriaId }?.name
                        ?: "Tutte le uscite",
                    onTocca = { selettoreCategorie = true },
                )
                if (categoriaId != null) {
                    TextButton(onClick = { categoriaId = null }) {
                        Text("Torna a tutte le uscite")
                    }
                }
                Text(
                    "Una famiglia comprende le sue sottocategorie: un tetto su Alimentari " +
                        "conta anche la spesa al supermercato.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(14.dp))
                Text("Ogni quanto riparte", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BudgetPeriod.entries.take(3).forEach { voce ->
                        FilterChip(
                            selected = periodo == voce,
                            onClick = { periodo = voce },
                            label = { Text(voce.etichetta.removePrefix("Ogni ")) },
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BudgetPeriod.entries.drop(3).forEach { voce ->
                        FilterChip(
                            selected = periodo == voce,
                            onClick = {
                                periodo = voce
                                // Passando a "fra due date" serve una fine, e
                                // proporne una evita un modulo che si rifiuta
                                // di salvare senza dire cosa manca.
                                if (voce == BudgetPeriod.CUSTOM && fine == null) {
                                    fine = inizio.plusGiorni(30)
                                }
                            },
                            label = {
                                Text(if (voce == BudgetPeriod.CUSTOM) "Fra due date" else "Anno")
                            },
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                RigaScelta(
                    etichetta = if (periodo.siRipete) "Da quando vale" else "Dal",
                    valore = dataItaliana(inizio),
                    onTocca = { selettoreInizio = true },
                )
                if (periodo == BudgetPeriod.CUSTOM) {
                    RigaScelta(
                        etichetta = "Al",
                        valore = fine?.let { dataItaliana(it) } ?: "da scegliere",
                        onTocca = { selettoreFine = true },
                    )
                }

                if (periodo.siRipete) {
                    Spacer(Modifier.height(8.dp))
                    SpuntaConNota(
                        titolo = "Riporta quello che avanza",
                        nota = "Quello che non hai speso resta disponibile il periodo dopo. " +
                            "Vale anche al contrario: uno sforamento se lo porta dietro, " +
                            "altrimenti il budget assolverebbe ogni errore appena cambia mese.",
                        valore = rollover,
                        onCambia = { rollover = it },
                    )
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
                Spacer(Modifier.height(16.dp))
            }

            Button(
                onClick = {
                    problemi = onSalva(
                        BudgetDraft(
                            id = draft.id,
                            name = nome,
                            categoryId = categoriaId,
                            amount = centesimi(importoTesto),
                            period = periodo,
                            startDate = inizio,
                            endDate = if (periodo == BudgetPeriod.CUSTOM) fine else null,
                            rollover = periodo.siRipete && rollover,
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            ) { Text("Salva") }
        }
    }
}

@Composable
private fun SchedaObiettivo(
    container: AppContainer,
    draft: GoalDraft,
    onChiudi: () -> Unit,
    onSalva: (GoalDraft) -> List<String>,
) {
    var nome by remember(draft) { mutableStateOf(draft.name) }
    var importoTesto by remember(draft) {
        mutableStateOf(if (draft.targetAmount > 0) Money(draft.targetAmount, "EUR").format() else "")
    }
    var contoId by remember(draft) { mutableStateOf(draft.accountId) }
    var scadenza by remember(draft) { mutableStateOf(draft.targetDate) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }

    var selettoreConti by remember { mutableStateOf(false) }
    var selettoreData by remember { mutableStateOf(false) }
    var confermaUscita by remember { mutableStateOf(false) }

    val importoIniziale = if (draft.targetAmount > 0) Money(draft.targetAmount, "EUR").format() else ""
    val modificato = nome != draft.name || importoTesto != importoIniziale ||
        contoId != draft.accountId || scadenza != draft.targetDate
    fun chiudiVerificando() { if (modificato) confermaUscita = true else onChiudi() }

    BackHandler(enabled = true) {
        when {
            selettoreConti -> selettoreConti = false
            selettoreData -> selettoreData = false
            else -> chiudiVerificando()
        }
    }
    if (confermaUscita) {
        DialogoConfermaUscita(onScarta = { confermaUscita = false; onChiudi() }, onAnnulla = { confermaUscita = false })
    }

    val gruppi = remember { container.accounts.activeAccountGroups() }
    val conti = remember(gruppi) { gruppi.flatMap { it.accounts } }

    if (selettoreConti) {
        SelettoreConti(
            gruppi = gruppi,
            selezionato = contoId,
            titolo = "Conto",
            onScegli = { contoId = it; selettoreConti = false },
            onChiudi = { selettoreConti = false },
        )
        return
    }

    if (selettoreData) {
        DialogoScegliData(
            corrente = scadenza ?: oggi(),
            ultimaInserita = null,
            onAnnulla = { selettoreData = false },
            onScelta = { scadenza = it; selettoreData = false },
        )
    }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(top = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { chiudiVerificando() }) { Text("Annulla") }
                Text(
                    if (draft.id == null) "Nuovo obiettivo" else "Modifica",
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
                    placeholder = { Text("Fondo emergenze, Viaggio, Auto…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = importoTesto,
                    onValueChange = { importoTesto = it },
                    label = { Text("Quanto vuoi arrivare ad avere") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(10.dp))
                RigaScelta(
                    etichetta = "Che cosa guarda",
                    valore = conti.firstOrNull { it.id == contoId }?.name ?: "Tutta la liquidità",
                    onTocca = { selettoreConti = true },
                )
                if (contoId != null) {
                    TextButton(onClick = { contoId = null }) { Text("Guarda tutta la liquidità") }
                }
                Text(
                    "L'avanzamento è un saldo vero, non un contatore a parte: un " +
                        "salvadanaio da aggiornare a mano dopo tre mesi dice una cifra " +
                        "diversa da quella del conto, e a quel punto non ci si fida di nessuno dei due.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(12.dp))
                RigaScelta(
                    etichetta = "Entro quando",
                    valore = scadenza?.let { dataItaliana(it) } ?: "senza scadenza",
                    onTocca = { selettoreData = true },
                )
                if (scadenza != null) {
                    TextButton(onClick = { scadenza = null }) { Text("Togli la scadenza") }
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
                Spacer(Modifier.height(16.dp))
            }

            Button(
                onClick = {
                    problemi = onSalva(
                        GoalDraft(
                            id = draft.id,
                            name = nome,
                            targetAmount = centesimi(importoTesto),
                            accountId = contoId,
                            targetDate = scadenza,
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            ) { Text("Salva") }
        }
    }
}

@Composable
private fun RigaScelta(etichetta: String, valore: String, onTocca: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onTocca).padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            etichetta,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(valore, fontWeight = FontWeight.Medium)
    }
}

// ------------------------------------------------------------------ i pezzi

private fun bozzaDa(budget: BudgetView) = BudgetDraft(
    id = budget.id,
    name = budget.name,
    categoryId = budget.categoryId,
    amount = budget.amount,
    currency = budget.currency,
    period = budget.period,
    startDate = budget.startDate,
    endDate = budget.endDate,
    rollover = budget.rollover,
)

private fun bozzaDa(obiettivo: GoalView) = GoalDraft(
    id = obiettivo.id,
    name = obiettivo.name,
    targetAmount = obiettivo.targetAmount,
    currency = obiettivo.currency,
    accountId = obiettivo.accountId,
    targetDate = obiettivo.targetDate,
)

/**
 * Quello che si e' scritto, in centesimi.
 *
 * Zero quando non e' un importo: il controllo sta nel core - "il tetto deve
 * essere positivo" - e farlo anche qui vorrebbe dire due messaggi diversi per
 * lo stesso errore.
 */
private fun centesimi(testo: String): Long =
    runCatching { Money.parse(testo, "EUR").minor }.getOrDefault(0L)

private fun LocalDate.plusGiorni(quanti: Int) =
    kotlinx.datetime.LocalDate.fromEpochDays((toEpochDays() + quanti).toInt())

/** L'ambra dell'attenzione: non il colore del tema, che cambia con Material You. */
@Composable
private fun ambra(): Color =
    if (androidx.compose.foundation.isSystemInDarkTheme()) Color(0xFFD9A441)
    else Color(0xFF9A6B12)
