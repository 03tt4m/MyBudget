package it.mybudget.android

import it.mybudget.ui.*

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Handshake
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import it.mybudget.core.export.EsitoExport
import it.mybudget.core.export.ExportService
import it.mybudget.core.export.ModalitaGiroconti
import it.mybudget.core.export.RaggruppamentoConti
import it.mybudget.core.export.SceltaExport
import it.mybudget.core.export.TipoExport
import it.mybudget.core.home.Period
import it.mybudget.core.home.PeriodSelection
import it.mybudget.core.home.oggi
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

/**
 * Quali conti entrano in un estratto conto.
 */
private enum class AmbitoConti(val etichetta: String) {
    TUTTI("Tutti"),
    TIPOLOGIA("Una tipologia"),
    SCELTI("Scelti da me"),
}

/**
 * Passo 1: Che tipo di documento generare.
 */
enum class CategoriaDocumento(
    val titolo: String,
    val descrizione: String,
    val icona: ImageVector,
) {
    ESTRATTO_CONTO(
        "Estratto conto",
        "Saldo iniziale, movimenti con saldo progressivo e saldo finale.",
        Icons.Rounded.AccountBalance,
    ),
    REPORT_ANALITICO(
        "Report analitico",
        "Entrate e uscite del periodo, confronto col periodo prima e ripartizione per categorie.",
        Icons.Rounded.Insights,
    ),
    ESTRATTO_DEBITORE(
        "Estratto per debitore",
        "Anticipi e rimborsi per persona: spese già rimborsate e ancora aperte.",
        Icons.Rounded.Handshake,
    ),
    LISTA_MOVIMENTI(
        "Lista movimenti completa",
        "Tutti i movimenti, split di spesa, categorie, tag e cambi valuta.",
        Icons.AutoMirrored.Rounded.FormatListBulleted,
    ),
}

/**
 * Passo 2: Formato del file.
 */
enum class FormatoExport(
    val etichetta: String,
    val descrizione: String,
    val estensione: String,
    val icona: ImageVector,
) {
    PDF("Documento PDF (.pdf)", "Impaginato, pronto da stampare o inviare.", "pdf", Icons.Rounded.PictureAsPdf),
    EXCEL("Foglio di calcolo Excel (.xlsx)", "Tabellare con formule e dati modificabili.", "xlsx", Icons.Rounded.TableChart),
}

/**
 * Schermata Documenti ed Export (a 2 passi: Tipo Documento + Formato).
 */
@Composable
fun SchermataExport(
    container: AppContainer,
    onIndietro: () -> Unit,
) {
    val contesto = LocalContext.current
    val scope = rememberCoroutineScope()
    val dataOggi = remember { oggi() }

    var docScelto by remember { mutableStateOf(CategoriaDocumento.ESTRATTO_CONTO) }
    var formatoScelto by remember { mutableStateOf(FormatoExport.PDF) }

    var periodo by remember { mutableStateOf<PeriodSelection>(sceltaIniziale()) }
    var ambito by remember { mutableStateOf(AmbitoConti.TUTTI) }
    var tipologia by remember { mutableStateOf<String?>(null) }
    var scelti by remember { mutableStateOf<Set<String>>(emptySet()) }
    var modalitaGiroconti by remember { mutableStateOf(ModalitaGiroconti.INCLUDI) }
    var raggruppamentoConti by remember { mutableStateOf(RaggruppamentoConti.CRONOLOGICO) }
    var debitore by remember { mutableStateOf<String?>(null) }
    var inCorso by remember { mutableStateOf(false) }
    var esito by remember { mutableStateOf<EsitoExport?>(null) }

    val conti = remember { container.accounts.activeAccountViews() }
    val tipiConto = remember { container.accounts.types() }
    val debitori = remember { ExportService(container.db, container.ledgerId).debitori() }

    var sceltaData by remember { mutableStateOf<QualeData?>(null) }
    var sceltaMeseAnno by remember { mutableStateOf(false) }
    var sceltaAnno by remember { mutableStateOf(false) }

    fun dimentica() {
        esito = null
    }

    // Risolviamo il TipoExport corretto in base alla combinazione Passo 1 + Passo 2
    val tipo: TipoExport = when (docScelto) {
        CategoriaDocumento.ESTRATTO_CONTO ->
            if (formatoScelto == FormatoExport.PDF) TipoExport.PDF_ESTRATTO else TipoExport.EXCEL_ESTRATTO
        CategoriaDocumento.REPORT_ANALITICO ->
            if (formatoScelto == FormatoExport.PDF) TipoExport.PDF_REPORT else TipoExport.EXCEL_COMPLETO
        CategoriaDocumento.ESTRATTO_DEBITORE ->
            if (formatoScelto == FormatoExport.PDF) TipoExport.PDF_PERSONE else TipoExport.EXCEL_PERSONE
        CategoriaDocumento.LISTA_MOVIMENTI ->
            if (formatoScelto == FormatoExport.PDF) TipoExport.PDF_REPORT else TipoExport.EXCEL_COMPATIBILE
    }

    sceltaData?.let { quale ->
        val corrente = periodo as? PeriodSelection.Custom
            ?: PeriodSelection.Custom(dataOggi, dataOggi)
        DialogoScegliData(
            corrente = if (quale == QualeData.DA) corrente.from else corrente.to,
            ultimaInserita = null,
            onAnnulla = { sceltaData = null },
            onScelta = { data ->
                periodo =
                    if (quale == QualeData.DA) corrente.copy(from = data)
                    else corrente.copy(to = data)
                sceltaData = null
                dimentica()
            },
        )
    }

    if (sceltaMeseAnno) {
        val cal = periodo as? PeriodSelection.Calendar ?: PeriodSelection.Calendar(Period.MONTH)
        val r = cal.range(dataOggi)
        DialogoScegliMeseAnno(
            annoIniziale = r.from.year,
            meseIniziale = r.from.month.ordinal + 1,
            annoMassimo = dataOggi.year,
            meseMassimo = dataOggi.month.ordinal + 1,
            onAnnulla = { sceltaMeseAnno = false },
            onScelta = { a, m ->
                periodo = PeriodSelection.ofMonth(a, m, dataOggi)
                sceltaMeseAnno = false
                dimentica()
            },
        )
    }

    if (sceltaAnno) {
        val cal = periodo as? PeriodSelection.Calendar ?: PeriodSelection.Calendar(Period.YEAR)
        val r = cal.range(dataOggi)
        DialogoScegliAnno(
            annoIniziale = r.from.year,
            annoMassimo = dataOggi.year,
            onAnnulla = { sceltaAnno = false },
            onScelta = { a ->
                periodo = PeriodSelection.ofYear(a, dataOggi)
                sceltaAnno = false
                dimentica()
            },
        )
    }

    fun ambitoScelto(): Pair<Set<String>, String> = when (ambito) {
        AmbitoConti.TUTTI -> emptySet<String>() to "Tutti i conti"
        AmbitoConti.TIPOLOGIA -> {
            val quale = tipologia
            val dentro = conti.filter { it.typeId == quale }
            dentro.map { it.id }.toSet() to
                (tipiConto.firstOrNull { it.id == quale }?.name ?: "Tutti i conti")
        }

        AmbitoConti.SCELTI ->
            scelti to when {
                scelti.isEmpty() -> "Tutti i conti"
                scelti.size == 1 -> conti.first { it.id == scelti.first() }.name
                else -> "${scelti.size} conti"
            }
    }

    val bloccato = when {
        docScelto == CategoriaDocumento.ESTRATTO_CONTO && ambito == AmbitoConti.TIPOLOGIA && tipologia == null -> true
        docScelto == CategoriaDocumento.ESTRATTO_CONTO && ambito == AmbitoConti.SCELTI && scelti.isEmpty() -> true
        else -> false
    }

    fun esporta() {
        if (inCorso || bloccato) return
        inCorso = true
        esito = null
        val (ids, titolo) = ambitoScelto()
        scope.launch {
            val prodotto = withContext(Dispatchers.IO) {
                scrivi(
                    contesto, container, tipo, periodo, ids, titolo, debitore, debitori,
                    modalitaGiroconti, raggruppamentoConti
                )
            }
            esito = prodotto
            inCorso = false
            if (prodotto is EsitoExport.Fatto) condividi(contesto, prodotto.file, tipo)
        }
    }

    BackHandler(enabled = sceltaData != null || sceltaMeseAnno || sceltaAnno) {
        sceltaData = null
        sceltaMeseAnno = false
        sceltaAnno = false
    }

    Column(Modifier.fillMaxSize()) {
        IntestazioneSelettore(
            titolo = SezioneMenu.ESPORTA.titolo,
            onChiudi = onIndietro,
            etichettaChiudi = "Indietro",
        )

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // PASSO 1
            item {
                Testata("1. Tipo di documento")
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 6.dp)) {
                        CategoriaDocumento.entries.forEach { voce ->
                            Scelta(
                                titolo = voce.titolo,
                                nota = voce.descrizione,
                                icona = voce.icona,
                                scelto = voce == docScelto,
                                onScegli = {
                                    docScelto = voce
                                    dimentica()
                                    if (voce != CategoriaDocumento.ESTRATTO_DEBITORE) debitore = null
                                },
                            )
                        }
                    }
                }
            }

            // PASSO 2
            item {
                Spacer(Modifier.height(10.dp))
                Testata("2. Formato di esportazione")
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 6.dp)) {
                        FormatoExport.entries.forEach { formato ->
                            Scelta(
                                titolo = formato.etichetta,
                                nota = formato.descrizione,
                                icona = formato.icona,
                                scelto = formato == formatoScelto,
                                onScegli = {
                                    formatoScelto = formato
                                    dimentica()
                                },
                            )
                        }
                    }
                }
            }

            // DETTAGLI E PERIODO
            item {
                Spacer(Modifier.height(10.dp))
                Testata("3. Periodo da includere")
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        SceltaDelPeriodo(
                            selezione = periodo,
                            oggi = dataOggi,
                            onSelezione = { periodo = it; dimentica() },
                            onScegliMeseAnno = { sceltaMeseAnno = true },
                            onScegliAnno = { sceltaAnno = true },
                            onScegliData = { sceltaData = it },
                        )
                    }
                }
            }

            if (docScelto == CategoriaDocumento.ESTRATTO_CONTO) {
                item {
                    Spacer(Modifier.height(10.dp))
                    Testata("Filtro conti")
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                AmbitoConti.entries.forEach { voce ->
                                    FilterChip(
                                        selected = ambito == voce,
                                        onClick = { ambito = voce; dimentica() },
                                        label = { Text(voce.etichetta, maxLines = 1, softWrap = false) },
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            when (ambito) {
                                AmbitoConti.TUTTI -> Text(
                                    "Include tutti i conti del registro. I conti in valute diverse (es. EUR, USD) avranno ciascuno la propria sezione dedicata.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )

                                AmbitoConti.TIPOLOGIA ->
                                    tipiConto.forEach { tipoConto ->
                                        val quanti = conti.count { it.typeId == tipoConto.id }
                                        if (quanti > 0) {
                                            Scelta(
                                                titolo = tipoConto.name,
                                                nota = if (quanti == 1) "1 conto"
                                                else "$quanti conti",
                                                scelto = tipologia == tipoConto.id,
                                                onScegli = { tipologia = tipoConto.id; dimentica() },
                                            )
                                        }
                                    }

                                AmbitoConti.SCELTI -> {
                                    val gruppi = remember(conti) {
                                        conti.groupBy { it.typeId }.map { (id, lista) -> it.mybudget.core.account.AccountGroup(id, lista.first().typeName, lista) }
                                    }
                                    gruppi.forEach { gruppo ->
                                        Text(
                                            gruppo.typeName.uppercase(),
                                            Modifier.padding(top = 10.dp, bottom = 4.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        gruppo.accounts.forEach { conto ->
                                            RigaSpunta(
                                                titolo = conto.name,
                                                nota = "${movimenti(conto.movements)} - " +
                                                    importo(conto.balance, conto.currency, conto.currency),
                                                spuntato = conto.id in scelti,
                                                onCambia = {
                                                    scelti =
                                                        if (it) scelti + conto.id else scelti - conto.id
                                                    dimentica()
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Spacer(Modifier.height(10.dp))
                    Testata("Gestione giroconti")
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ModalitaGiroconti.entries.forEach { modo ->
                                    FilterChip(
                                        selected = modalitaGiroconti == modo,
                                        onClick = { modalitaGiroconti = modo; dimentica() },
                                        label = { Text(modo.etichetta, maxLines = 1, softWrap = false) },
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                modalitaGiroconti.descrizione,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                item {
                    Spacer(Modifier.height(10.dp))
                    Testata("Organizzazione movimenti")
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                RaggruppamentoConti.entries.forEach { ragg ->
                                    FilterChip(
                                        selected = raggruppamentoConti == ragg,
                                        onClick = { raggruppamentoConti = ragg; dimentica() },
                                        label = { Text(ragg.etichetta, maxLines = 1, softWrap = false) },
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                raggruppamentoConti.descrizione,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                item {
                    Spacer(Modifier.height(10.dp))
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f))
                            .padding(12.dp)
                    ) {
                        Text(
                            "Supporto multi-valuta: tutti i conti selezionati saranno inclusi. " +
                                "I conti in valute diverse (es. EUR, USD, GBP) avranno ciascuno la propria sezione dedicata nel documento con saldo iniziale, movimenti e saldo finale.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (docScelto == CategoriaDocumento.ESTRATTO_DEBITORE) {
                item {
                    Spacer(Modifier.height(10.dp))
                    Testata("Filtro persona / debitore")
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(vertical = 6.dp)) {
                            if (debitori.isEmpty()) {
                                Text(
                                    "Non hai ancora anticipato niente per nessuno: non c'è " +
                                        "nessun debitore di cui fare un estratto.",
                                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                Scelta(
                                    titolo = "Tutti i debitori",
                                    nota = "Una sezione per ognuno nello stesso documento.",
                                    scelto = debitore == null,
                                    onScegli = { debitore = null; dimentica() },
                                )
                                debitori.forEach { (id, nome) ->
                                    Scelta(
                                        titolo = nome,
                                        nota = "Solo l'estratto per $nome.",
                                        scelto = debitore == id,
                                        onScegli = { debitore = id; dimentica() },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(16.dp))
                if (inCorso) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Sto generando il documento…", style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    Button(
                        onClick = { esporta() },
                        enabled = !bloccato,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Genera e condividi (${formatoScelto.estensione.uppercase()})") }
                    if (bloccato) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (ambito == AmbitoConti.TIPOLOGIA) "Scegli una tipologia."
                            else "Scegli almeno un conto.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                when (val fine = esito) {
                    is EsitoExport.Fatto -> Nota(
                        "${fine.file.name}: ${movimenti(fine.righe)}. Il documento è stato generato con successo.",
                        errore = false,
                    )

                    is EsitoExport.Vuoto -> Nota(fine.messaggio, errore = false)
                    is EsitoExport.Fallito -> Nota(fine.messaggio, errore = true)
                    null -> {}
                }
            }
        }
    }
}

// ------------------------------------------------------------------ componenti

private fun formattaData(data: LocalDate): String =
    "${data.day.toString().padStart(2, '0')}/${(data.month.ordinal + 1).toString().padStart(2, '0')}/${data.year}"

private fun sceltaIniziale(): PeriodSelection = PeriodSelection.Calendar(Period.MONTH)

private enum class QualeData { DA, A }

@Composable
private fun Testata(titolo: String) {
    Text(
        titolo,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
    )
}

@Composable
private fun Scelta(
    titolo: String,
    nota: String,
    scelto: Boolean,
    icona: ImageVector? = null,
    onScegli: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onScegli).padding(
            horizontal = 14.dp, vertical = 10.dp,
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = scelto, onClick = onScegli)
        if (icona != null) {
            Spacer(Modifier.width(8.dp))
            Icon(
                icona,
                contentDescription = null,
                tint = if (scelto) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(titolo, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text(
                nota,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RigaSpunta(
    titolo: String,
    nota: String,
    spuntato: Boolean,
    onCambia: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable { onCambia(!spuntato) }.padding(
            horizontal = 14.dp, vertical = 8.dp,
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = spuntato, onCheckedChange = onCambia)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(titolo, fontWeight = FontWeight.Medium)
            Text(
                nota,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SelettoreDropdown(
    valore: String,
    etichetta: String,
    aperto: Boolean,
    onApri: () -> Unit,
    onChiudi: () -> Unit,
    modifier: Modifier = Modifier,
    contenutoMenu: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier) {
        OutlinedTextField(
            value = valore,
            onValueChange = {},
            readOnly = true,
            label = { Text(etichetta) },
            trailingIcon = { Text("▾", modifier = Modifier.padding(end = 4.dp)) },
            modifier = Modifier.fillMaxWidth(),
        )
        Box(
            Modifier
                .matchParentSize()
                .clip(RoundedCornerShape(4.dp))
                .clickable(onClick = onApri)
        )
        DropdownMenu(
            expanded = aperto,
            onDismissRequest = onChiudi,
            modifier = Modifier.heightIn(max = 280.dp),
            content = contenutoMenu,
        )
    }
}

@Composable
private fun SceltaDelPeriodo(
    selezione: PeriodSelection,
    oggi: LocalDate,
    onSelezione: (PeriodSelection) -> Unit,
    onScegliMeseAnno: () -> Unit,
    onScegliAnno: () -> Unit,
    onScegliData: (QualeData) -> Unit,
) {
    val modoMese = selezione is PeriodSelection.Calendar && selezione.period == Period.MONTH
    val modoAnno = selezione is PeriodSelection.Calendar && selezione.period == Period.YEAR
    val modoPersonalizzato = selezione is PeriodSelection.Custom
    val modoTutti = selezione is PeriodSelection.Calendar && selezione.period == Period.ALL

    Column {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = modoMese,
                onClick = {
                    if (!modoMese) onSelezione(PeriodSelection.Calendar(Period.MONTH))
                },
                label = { Text("Mese", maxLines = 1, softWrap = false) },
            )
            FilterChip(
                selected = modoAnno,
                onClick = {
                    if (!modoAnno) onSelezione(PeriodSelection.Calendar(Period.YEAR))
                },
                label = { Text("Anno", maxLines = 1, softWrap = false) },
            )
            FilterChip(
                selected = modoPersonalizzato,
                onClick = {
                    if (!modoPersonalizzato) {
                        val r = selezione.range(oggi)
                        onSelezione(PeriodSelection.Custom(r.from, r.to))
                    }
                },
                label = { Text("Date a mano", maxLines = 1, softWrap = false) },
            )
            FilterChip(
                selected = modoTutti,
                onClick = {
                    if (!modoTutti) onSelezione(PeriodSelection.Calendar(Period.ALL))
                },
                label = { Text("Tutto", maxLines = 1, softWrap = false) },
            )
        }

        Spacer(Modifier.height(8.dp))

        when (selezione) {
            is PeriodSelection.Calendar -> when (selezione.period) {
                Period.MONTH -> {
                    val r = selezione.range(oggi)

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = { onSelezione(selezione.shifted(-1, oggi)) }) {
                            Text("‹", style = MaterialTheme.typography.titleLarge)
                        }
                        Column(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onScegliMeseAnno)
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    selezione.describe(oggi),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("▾", style = MaterialTheme.typography.labelMedium)
                            }
                            Text(
                                "${formattaData(r.from)} – ${formattaData(r.to)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(
                            onClick = { onSelezione(selezione.shifted(1, oggi)) },
                            enabled = selezione.canGoForward(oggi),
                        ) {
                            Text("›", style = MaterialTheme.typography.titleLarge)
                        }
                    }

                    if (!selezione.isCurrent(oggi)) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "Torna a questo mese",
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .clickable { onSelezione(PeriodSelection.Calendar(Period.MONTH)) }
                                .padding(vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    val annoSel = r.from.year
                    val meseSel = r.from.month.ordinal + 1
                    var menuMese by remember { mutableStateOf(false) }
                    var menuAnno by remember { mutableStateOf(false) }

                    Spacer(Modifier.height(10.dp))

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                        onSelezione(PeriodSelection.ofMonth(annoSel, m, oggi))
                                        menuMese = false
                                    },
                                )
                            }
                        }

                        SelettoreDropdown(
                            valore = annoSel.toString(),
                            etichetta = "Anno",
                            aperto = menuAnno,
                            onApri = { menuAnno = true },
                            onChiudi = { menuAnno = false },
                            modifier = Modifier.weight(1f),
                        ) {
                            (oggi.year downTo 2015).forEach { y ->
                                DropdownMenuItem(
                                    text = { Text(y.toString()) },
                                    onClick = {
                                        onSelezione(PeriodSelection.ofMonth(y, meseSel, oggi))
                                        menuAnno = false
                                    },
                                )
                            }
                        }
                    }
                }

                Period.YEAR -> {
                    val r = selezione.range(oggi)
                    val anno = r.from.year

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = { onSelezione(selezione.shifted(-1, oggi)) }) {
                            Text("‹", style = MaterialTheme.typography.titleLarge)
                        }
                        Column(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onScegliAnno)
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "$anno",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("▾", style = MaterialTheme.typography.labelMedium)
                            }
                            Text(
                                "${formattaData(r.from)} – ${formattaData(r.to)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(
                            onClick = { onSelezione(selezione.shifted(1, oggi)) },
                            enabled = selezione.canGoForward(oggi),
                        ) {
                            Text("›", style = MaterialTheme.typography.titleLarge)
                        }
                    }

                    if (anno != oggi.year) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "Torna a quest'anno",
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .clickable { onSelezione(PeriodSelection.Calendar(Period.YEAR)) }
                                .padding(vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    var menuSoloAnno by remember { mutableStateOf(false) }

                    Spacer(Modifier.height(10.dp))

                    SelettoreDropdown(
                        valore = anno.toString(),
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
                                    onSelezione(PeriodSelection.ofYear(y, oggi))
                                    menuSoloAnno = false
                                },
                            )
                        }
                    }
                }

                else -> {
                    Text(
                        "Include tutti i movimenti dell'archivio storico (dal 1970 ad oggi).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
            }

            is PeriodSelection.Custom -> {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.weight(1f)) {
                        RigaTestoEValore(etichetta = "Da", valore = formattaData(selezione.from)) {
                            onScegliData(QualeData.DA)
                        }
                    }
                    Box(Modifier.weight(1f)) {
                        RigaTestoEValore(etichetta = "A", valore = formattaData(selezione.to)) {
                            onScegliData(QualeData.A)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DialogoScegliMeseAnno(
    annoIniziale: Int,
    meseIniziale: Int,
    annoMassimo: Int,
    meseMassimo: Int,
    onAnnulla: () -> Unit,
    onScelta: (anno: Int, mese: Int) -> Unit,
) {
    var anno by remember(annoIniziale) { mutableStateOf(annoIniziale) }
    var mese by remember(meseIniziale) { mutableStateOf(meseIniziale) }

    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text("Scegli mese e anno") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = { if (anno > 2015) anno-- }) {
                        Text("‹", style = MaterialTheme.typography.titleLarge)
                    }
                    Text(
                        "$anno",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    TextButton(
                        onClick = { if (anno < annoMassimo) anno++ },
                        enabled = anno < annoMassimo,
                    ) {
                        Text("›", style = MaterialTheme.typography.titleLarge)
                    }
                }

                Spacer(Modifier.height(12.dp))

                val mesiNomi = listOf(
                    "Gen", "Feb", "Mar", "Apr", "Mag", "Giu",
                    "Lug", "Ago", "Set", "Ott", "Nov", "Dic",
                )

                (1..12).chunked(3).forEach { terna ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        terna.forEach { m ->
                            val eFuturo = (anno == annoMassimo && m > meseMassimo)
                            val selezionato = (m == mese)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        when {
                                            selezionato -> MaterialTheme.colorScheme.primary
                                            eFuturo -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                            else -> MaterialTheme.colorScheme.surfaceVariant
                                        }
                                    )
                                    .clickable { mese = m }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    mesiNomi[m - 1],
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (selezionato) FontWeight.Bold else FontWeight.Normal,
                                    color = when {
                                        selezionato -> MaterialTheme.colorScheme.onPrimary
                                        eFuturo -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onScelta(anno, mese) }) {
                Text("Conferma")
            }
        },
        dismissButton = {
            TextButton(onClick = onAnnulla) {
                Text("Annulla")
            }
        },
    )
}

@Composable
private fun DialogoScegliAnno(
    annoIniziale: Int,
    annoMassimo: Int,
    onAnnulla: () -> Unit,
    onScelta: (anno: Int) -> Unit,
) {
    val anni = (annoMassimo downTo 2015).toList()
    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text("Scegli l'anno") },
        text = {
            LazyColumn(Modifier.heightIn(max = 260.dp)) {
                items(anni) { a ->
                    val selezionato = a == annoIniziale
                    Text(
                        a.toString(),
                        Modifier
                            .fillMaxWidth()
                            .clickable { onScelta(a) }
                            .padding(vertical = 12.dp),
                        textAlign = TextAlign.Center,
                        fontWeight = if (selezionato) FontWeight.Bold else FontWeight.Normal,
                        color = if (selezionato) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onAnnulla) {
                Text("Annulla")
            }
        },
    )
}

@Composable
private fun RigaTestoEValore(etichetta: String, valore: String, onTocca: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onTocca).padding(vertical = 8.dp),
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

@Composable
private fun Nota(testo: String, errore: Boolean) {
    Spacer(Modifier.height(12.dp))
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(
            if (errore) MaterialTheme.colorScheme.errorContainer
            else MaterialTheme.colorScheme.surfaceVariant
        ).padding(12.dp)
    ) {
        Text(
            testo,
            style = MaterialTheme.typography.bodySmall,
            color = if (errore) MaterialTheme.colorScheme.onErrorContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun scrivi(
    contesto: Context,
    container: AppContainer,
    tipo: TipoExport,
    periodo: PeriodSelection,
    accountIds: Set<String>,
    titoloConti: String,
    personId: String?,
    debitori: List<Pair<String, String>>,
    modalitaGiroconti: ModalitaGiroconti = ModalitaGiroconti.INCLUDI,
    raggruppamentoConti: RaggruppamentoConti = RaggruppamentoConti.CRONOLOGICO,
): EsitoExport {
    val cartella = File(contesto.cacheDir, "export").apply { mkdirs() }
    val limite = System.currentTimeMillis() - 10 * 60 * 1000
    cartella.listFiles()?.filter { it.lastModified() < limite }?.forEach { it.delete() }

    val servizio = ExportService(container.db, container.ledgerId)
    val oggi = oggi()
    val precedente = periodo.previous(oggi)

    val dettaglio = when (tipo.scelta) {
        SceltaExport.CONTI -> titoloConti
        SceltaExport.PERSONE -> personId?.let { id -> debitori.firstOrNull { it.first == id }?.second }
        SceltaExport.NIENTE -> null
    }
    val destinazione = File(cartella, servizio.nomeFile(tipo, oggi, dettaglio))

    return servizio.esporta(
        tipo = tipo,
        destinazione = destinazione,
        periodo = periodo.range(oggi),
        nomePeriodo = periodo.describe(oggi),
        accountIds = accountIds,
        titoloConti = titoloConti,
        personId = personId,
        periodoPrima = precedente?.range(oggi),
        nomePeriodoPrima = precedente?.describe(oggi),
        modalitaGiroconti = modalitaGiroconti,
        raggruppamento = raggruppamentoConti,
    )
}

private fun condividi(contesto: Context, file: File, tipo: TipoExport) {
    val uri = FileProvider.getUriForFile(contesto, "it.mybudget.export", file)
    val invio = Intent(Intent.ACTION_SEND).apply {
        type = when (tipo.estensione) {
            "pdf" -> "application/pdf"
            else -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        }
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, file.name)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    contesto.startActivity(
        Intent.createChooser(invio, "Condividi ${file.name}")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}
