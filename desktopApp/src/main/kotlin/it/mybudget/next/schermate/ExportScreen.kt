package it.mybudget.next.schermate

import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import it.mybudget.ui.*

import it.mybudget.next.Contenitore
import it.mybudget.next.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import it.mybudget.core.export.EsitoExport
import it.mybudget.core.export.ModalitaGiroconti
import it.mybudget.core.export.RaggruppamentoConti
import it.mybudget.core.export.SceltaExport
import it.mybudget.core.export.TipoExport
import it.mybudget.core.home.Period
import it.mybudget.core.home.PeriodSelection
import it.mybudget.core.home.oggi
import java.awt.FileDialog
import java.io.File

private enum class ModoPeriodo(val etichetta: String) {
    MESE("Mese"),
    ANNO("Anno"),
    INTERVALLO("Fra due date…"),
    TUTTI("Tutti i tempi"),
}


/**
 * Portarsi via i propri dati (modulo 2.5 / 3.2): il motore e' lo stesso di
 * Android, condiviso in `ExportService`; qui manca solo la schermata, ed e'
 * anche piu' naturale che sul telefono - il file si salva dove si vuole,
 * senza passare dalla condivisione.
 */
@Composable
fun ExportScreen(container: Contenitore, onChiudi: () -> Unit) {
    val oggi = remember { oggi() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var tipo by remember { mutableStateOf(TipoExport.EXCEL_COMPATIBILE) }
    var periodo by remember { mutableStateOf<PeriodSelection>(PeriodSelection.Calendar(Period.MONTH)) }
    val intervallo = remember(periodo) { periodo.range(oggi) }
    val debitori = rememberCaricato(iniziale = emptyList<Pair<String, String>>()) { container.esportazione.debitori() }
    var personaId by remember { mutableStateOf<String?>(null) }
    var esito by remember { mutableStateOf<EsitoExport?>(null) }
    var modoPeriodo by remember { mutableStateOf(ModoPeriodo.MESE) }
    var menuMese by remember { mutableStateOf(false) }
    var menuAnnoMese by remember { mutableStateOf(false) }
    var menuSoloAnno by remember { mutableStateOf(false) }
    var menuPersona by remember { mutableStateOf(false) }
    var scegliIntervallo by remember { mutableStateOf(false) }

    val conti = rememberCaricato(iniziale = emptyList<it.mybudget.core.account.AccountView>()) { container.conti.activeAccountViews() }
    var sceltiConti by remember { mutableStateOf<Set<String>>(emptySet()) }
    var tuttiIConti by remember { mutableStateOf(true) }
    var modalitaGiroconti by remember { mutableStateOf(ModalitaGiroconti.INCLUDI) }
    var raggruppamentoConti by remember { mutableStateOf(RaggruppamentoConti.CRONOLOGICO) }

    if (scegliIntervallo) {
        val r = periodo.range(oggi)
        DialogoIntervallo(
            daIniziale = r.from,
            aIniziale = r.to,
            onAnnulla = { scegliIntervallo = false },
            onScelto = { da, a ->
                scegliIntervallo = false
                periodo = PeriodSelection.Custom(da, a)
            },
        )
    }

    fun esporta() {
        esito = null
        val dettaglio = when (tipo.scelta) {
            SceltaExport.CONTI ->
                if (tuttiIConti || sceltiConti.isEmpty()) "Tutti i conti"
                else if (sceltiConti.size == 1) conti.firstOrNull { it.id in sceltiConti }?.name ?: "1 conto"
                else "${sceltiConti.size} conti"
            SceltaExport.PERSONE -> debitori.firstOrNull { it.first == personaId }?.second
            SceltaExport.NIENTE -> null
        }
        val nomeFile = container.esportazione.nomeFile(tipo, oggi, dettaglio = dettaglio)
        val dialogo = FileDialog(null as java.awt.Frame?, "Salva come", FileDialog.SAVE)
        dialogo.file = nomeFile
        dialogo.isVisible = true
        val cartella = dialogo.directory ?: return
        val nome = dialogo.file ?: return
        // Generare un PDF o un Excel da anni di movimenti non è cosa da thread
        // dell'interfaccia: la finestra restava ferma finché non finiva.
        val periodoPrima = periodo.previous(oggi)
        val tipoScelto = tipo; val periodoScelto = periodo; val contiScelti = if (tuttiIConti) emptySet() else sceltiConti
        scope.launch { esito = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { container.esportazione.esporta(
            tipo = tipoScelto,
            destinazione = File(cartella, nome),
            periodo = intervallo,
            nomePeriodo = periodoScelto.describe(oggi),
            accountIds = contiScelti,
            titoloConti = dettaglio ?: "Tutti i conti",
            personId = personaId,
            periodoPrima = periodoPrima?.range(oggi),
            nomePeriodoPrima = periodoPrima?.describe(oggi),
            modalitaGiroconti = modalitaGiroconti,
            raggruppamento = raggruppamentoConti,
        ) } }
    }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {

            // Le opzioni del formato scelto: a destra su schermo largo, sotto i formati altrimenti.
            val opzioni: @Composable () -> Unit = {
                Spacer(Modifier.height(14.dp))
                Text("Periodo da includere", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ModoPeriodo.entries.forEach { modo ->
                                FilterChip(
                                    selected = modo == modoPeriodo,
                                    onClick = {
                                        modoPeriodo = modo
                                        when (modo) {
                                            ModoPeriodo.MESE -> {
                                                if ((periodo as? PeriodSelection.Calendar)?.period != Period.MONTH) {
                                                    periodo = PeriodSelection.Calendar(Period.MONTH)
                                                }
                                            }
                                            ModoPeriodo.ANNO -> {
                                                if ((periodo as? PeriodSelection.Calendar)?.period != Period.YEAR) {
                                                    periodo = PeriodSelection.Calendar(Period.YEAR)
                                                }
                                            }
                                            ModoPeriodo.INTERVALLO -> {
                                                if (periodo !is PeriodSelection.Custom) {
                                                    val r = periodo.range(oggi)
                                                    periodo = PeriodSelection.Custom(r.from, r.to)
                                                }
                                            }
                                            ModoPeriodo.TUTTI -> {
                                                periodo = PeriodSelection.Calendar(Period.ALL)
                                            }
                                        }
                                    },
                                    label = { Text(modo.etichetta) },
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        when (modoPeriodo) {
                            ModoPeriodo.MESE -> {
                                val cal = periodo as? PeriodSelection.Calendar ?: PeriodSelection.Calendar(Period.MONTH)
                                val r = cal.range(oggi)
                                val annoSel = r.from.year
                                val meseSel = r.from.month.ordinal + 1

                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    TextButton(onClick = { periodo = cal.shifted(-1, oggi) }) {
                                        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.ChevronLeft, contentDescription = "Precedente")
                                    }
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            periodo.describe(oggi),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        if (!cal.isCurrent(oggi)) {
                                            Text(
                                                "Torna a questo mese",
                                                modifier = Modifier.clickable { periodo = PeriodSelection.Calendar(Period.MONTH) },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                    TextButton(
                                        onClick = { periodo = cal.shifted(1, oggi) },
                                        enabled = cal.canGoForward(oggi),
                                    ) {
                                        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.ChevronRight, contentDescription = "Successivo")
                                    }
                                }

                                Spacer(Modifier.height(10.dp))

                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    SelettoreDropdown(
                                        valore = Period.mese(meseSel).replaceFirstChar { it.uppercase() },
                                        etichetta = "Mese",
                                        aperto = menuMese,
                                        onApri = { menuMese = true },
                                        onChiudi = { menuMese = false },
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        (1..12).forEach { m ->
                                            DropdownMenuItem(
                                                text = { Text(Period.mese(m).replaceFirstChar { it.uppercase() }) },
                                                onClick = {
                                                    periodo = PeriodSelection.ofMonth(annoSel, m, oggi)
                                                    menuMese = false
                                                },
                                            )
                                        }
                                    }

                                    SelettoreDropdown(
                                        valore = annoSel.toString(),
                                        etichetta = "Anno",
                                        aperto = menuAnnoMese,
                                        onApri = { menuAnnoMese = true },
                                        onChiudi = { menuAnnoMese = false },
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        (oggi.year downTo 2015).forEach { y ->
                                            DropdownMenuItem(
                                                text = { Text(y.toString()) },
                                                onClick = {
                                                    periodo = PeriodSelection.ofMonth(y, meseSel, oggi)
                                                    menuAnnoMese = false
                                                },
                                            )
                                        }
                                    }
                                }

                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "Intervallo: ${dataEstesa(r.from)} – ${dataEstesa(r.to)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            ModoPeriodo.ANNO -> {
                                val cal = periodo as? PeriodSelection.Calendar ?: PeriodSelection.Calendar(Period.YEAR)
                                val r = cal.range(oggi)
                                val annoSel = r.from.year

                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    TextButton(onClick = { periodo = cal.shifted(-1, oggi) }) {
                                        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.ChevronLeft, contentDescription = "Precedente")
                                    }
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            annoSel.toString(),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        if (annoSel != oggi.year) {
                                            Text(
                                                "Torna a quest'anno",
                                                modifier = Modifier.clickable { periodo = PeriodSelection.Calendar(Period.YEAR) },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                    TextButton(
                                        onClick = { periodo = cal.shifted(1, oggi) },
                                        enabled = cal.canGoForward(oggi),
                                    ) {
                                        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.ChevronRight, contentDescription = "Successivo")
                                    }
                                }

                                Spacer(Modifier.height(10.dp))

                                SelettoreDropdown(
                                    valore = annoSel.toString(),
                                    etichetta = "Anno da esportare",
                                    aperto = menuSoloAnno,
                                    onApri = { menuSoloAnno = true },
                                    onChiudi = { menuSoloAnno = false },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    (oggi.year downTo 2015).forEach { y ->
                                        DropdownMenuItem(
                                            text = { Text(y.toString()) },
                                            onClick = {
                                                periodo = PeriodSelection.ofYear(y, oggi)
                                                menuSoloAnno = false
                                            },
                                        )
                                    }
                                }

                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "Intervallo: ${dataEstesa(r.from)} – ${dataEstesa(r.to)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            ModoPeriodo.INTERVALLO -> {
                                val r = periodo.range(oggi)
                                Row(
                                    Modifier.fillMaxWidth().clickable { scegliIntervallo = true }.padding(vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column {
                                        Text("Intervallo personalizzato", fontWeight = FontWeight.Medium)
                                        Text(
                                            "Dal ${dataEstesa(r.from)} al ${dataEstesa(r.to)}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    TextButton(onClick = { scegliIntervallo = true }) {
                                        Text("Modifica date…")
                                    }
                                }
                                val giorni = (r.to.toEpochDays() - r.from.toEpochDays() + 1).toInt()
                                Text(
                                    "$giorni giorni, estremi compresi.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            ModoPeriodo.TUTTI -> {
                                Text(
                                    "Include l'intero archivio: tutti i movimenti registrati dall'inizio ad oggi.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 8.dp),
                                )
                            }
                        }
                    }
                }

                if (tipo.scelta == SceltaExport.CONTI) {
                    Spacer(Modifier.height(14.dp))
                    Text("Quali conti includere", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = tuttiIConti,
                            onClick = { tuttiIConti = true },
                            label = { Text("Tutti i conti") },
                        )
                        FilterChip(
                            selected = !tuttiIConti,
                            onClick = { tuttiIConti = false },
                            label = { Text("Scelti da me (${if (sceltiConti.isEmpty()) "nessuno" else "${sceltiConti.size}"})") },
                        )
                    }
                    if (!tuttiIConti) {
                        Spacer(Modifier.height(8.dp))
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        ) {
                            Column(Modifier.padding(10.dp)) {
                                val gruppi = remember(conti) {
                                    conti.groupBy { it.typeId }.map { (id, lista) -> it.mybudget.core.account.AccountGroup(id, lista.first().typeName, lista) }
                                }
                                gruppi.forEach { gruppo ->
                                    Text(
                                        gruppo.typeName.uppercase(),
                                        Modifier.padding(top = 8.dp, bottom = 4.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    gruppo.accounts.forEach { conto ->
                                        val selezionato = conto.id in sceltiConti
                                        Row(
                                            Modifier.fillMaxWidth().clickable {
                                                sceltiConti = if (selezionato) sceltiConti - conto.id else sceltiConti + conto.id
                                            }.padding(vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Checkbox(
                                                checked = selezionato,
                                                onCheckedChange = { checked ->
                                                    sceltiConti = if (checked) sceltiConti + conto.id else sceltiConti - conto.id
                                                },
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(conto.name, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                                            Text(
                                                importo(conto.balance, conto.currency, conto.currency),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Text("Gestione giroconti", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ModalitaGiroconti.entries.forEach { modo ->
                            FilterChip(
                                selected = modalitaGiroconti == modo,
                                onClick = { modalitaGiroconti = modo },
                                label = { Text(modo.etichetta) },
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        modalitaGiroconti.descrizione,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Spacer(Modifier.height(14.dp))
                    Text("Organizzazione movimenti", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RaggruppamentoConti.entries.forEach { ragg ->
                            FilterChip(
                                selected = raggruppamentoConti == ragg,
                                onClick = { raggruppamentoConti = ragg },
                                label = { Text(ragg.etichetta) },
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        raggruppamentoConti.descrizione,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Spacer(Modifier.height(12.dp))
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f))
                            .padding(10.dp)
                    ) {
                        Text(
                            "Supporto multi-valuta: tutti i conti selezionati saranno inclusi. " +
                                "I conti in valute diverse (es. EUR, USD, GBP) avranno ciascuno la propria sezione dedicata nel documento.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (tipo.scelta == SceltaExport.PERSONE) {
                    Spacer(Modifier.height(14.dp))
                    Text("Per chi", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    SelettoreDropdown(
                        valore = debitori.firstOrNull { it.first == personaId }?.second ?: "Tutti",
                        etichetta = "Per chi",
                        aperto = menuPersona,
                        onApri = { menuPersona = true },
                        onChiudi = { menuPersona = false },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        DropdownMenuItem(text = { Text("Tutti") }, onClick = { personaId = null; menuPersona = false })
                        debitori.forEach { (id, nome) -> DropdownMenuItem(text = { Text(nome) }, onClick = { personaId = id; menuPersona = false }) }
                    }
                }

                Spacer(Modifier.height(20.dp))
                Button(onClick = ::esporta) { Text("Esporta…") }

                esito?.let { e ->
                    Spacer(Modifier.height(14.dp))
                    val (messaggio, colore) = when (e) {
                        is EsitoExport.Fatto -> "Scritto ${e.file.name}: ${e.righe} righe." to MaterialTheme.colorScheme.primary
                        is EsitoExport.Vuoto -> e.messaggio to MaterialTheme.colorScheme.onSurfaceVariant
                        is EsitoExport.Fallito -> e.messaggio to MaterialTheme.colorScheme.error
                    }
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(colore.copy(alpha = 0.12f)).padding(12.dp)) {
                        Text(messaggio, style = MaterialTheme.typography.bodySmall, color = colore)
                    }
                }
            }
            BoxWithConstraints(Modifier.fillMaxSize()) {
                if (maxWidth >= 1000.dp) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 28.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 28.dp)) {
                            ElencoFormati(tipo, colonne = 2) { tipo = it; personaId = null }
                        }
                        Column(Modifier.width(460.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 14.dp)) {
                            opzioni()
                        }
                    }
                } else {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp).widthIn(max = 640.dp)) {
                        ElencoFormati(tipo, colonne = 1) { tipo = it; personaId = null }
                        opzioni()
                    }
                }
            }
        }
    }
}

/** I formati, in una o due colonne. */
@Composable
private fun ElencoFormati(tipo: TipoExport, colonne: Int, onScegli: (TipoExport) -> Unit) {
    Text("Cosa", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(6.dp))
    TipoExport.entries.chunked(colonne).forEach { fila ->
        Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min).padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            fila.forEach { t ->
                Card(
                    Modifier.weight(1f).fillMaxHeight().clickable { onScegli(t) },
                    colors = CardDefaults.cardColors(containerColor = if (t == tipo) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(t.etichetta, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text(t.descrizione, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            repeat(colonne - fila.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}









