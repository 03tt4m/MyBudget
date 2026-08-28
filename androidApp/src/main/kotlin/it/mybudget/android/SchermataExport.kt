package it.mybudget.android

import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import it.mybudget.core.export.EsitoExport
import it.mybudget.core.export.ExportService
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
 *
 * Le tre risposte che si danno davvero: tutti, quelli di un tipo - "i conti
 * bancari", "le prepagate" - oppure una manciata scelta a mano. Un conto solo
 * non e' un quarto caso: e' [SCELTI] con dentro uno.
 */
private enum class AmbitoConti(val etichetta: String) {
    TUTTI("Tutti"),
    TIPOLOGIA("Una tipologia"),
    SCELTI("Scelti da me"),
}

/**
 * Portarsi via i propri dati.
 *
 * E' la porta d'uscita dall'applicazione, ed e' il motivo per cui viene prima
 * di "cancella tutto": finche' non c'e' un modo di uscire con i propri cinque
 * anni di movimenti in mano, l'unico modo di lasciare l'app e' perderli.
 *
 * Il file si scrive nella cache e si condivide subito, invece di finire in
 * Download: cosi' non serve nessun permesso sullo spazio del telefono, e chi
 * esporta decide dove mandarlo - Drive, una mail a se stessi, il computer.
 * Quello che resta in cache lo pulisce Android da solo.
 */
@Composable
fun SchermataExport(
    container: AppContainer,
    onIndietro: () -> Unit,
) {
    val contesto = LocalContext.current
    val scope = rememberCoroutineScope()
    val dataOggi = remember { oggi() }

    var tipo by remember { mutableStateOf(TipoExport.EXCEL_COMPATIBILE) }
    var periodo by remember { mutableStateOf<PeriodSelection>(sceltaIniziale()) }
    var ambito by remember { mutableStateOf(AmbitoConti.TUTTI) }
    var tipologia by remember { mutableStateOf<String?>(null) }
    var scelti by remember { mutableStateOf<Set<String>>(emptySet()) }
    var debitore by remember { mutableStateOf<String?>(null) }
    var inCorso by remember { mutableStateOf(false) }
    var esito by remember { mutableStateOf<EsitoExport?>(null) }

    val conti = remember { container.accounts.overview().all }
    val tipiConto = remember { container.accounts.types() }
    val debitori = remember { ExportService(container.db, container.ledgerId).debitori() }

    // Il selettore di date si apre sopra tutto: nullo chiuso, altrimenti dice
    // quale dei due estremi si sta scegliendo.
    var sceltaData by remember { mutableStateOf<QualeData?>(null) }

    fun dimentica() {
        esito = null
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

    /** Se manca ancora una scelta senza la quale il documento non ha senso. */
    val bloccato = when (tipo.scelta) {
        SceltaExport.CONTI ->
            (ambito == AmbitoConti.TIPOLOGIA && tipologia == null) ||
                (ambito == AmbitoConti.SCELTI && scelti.isEmpty())

        else -> false
    }

    fun esporta() {
        if (inCorso || bloccato) return
        inCorso = true
        esito = null
        val (ids, titolo) = ambitoScelto()
        scope.launch {
            val prodotto = withContext(Dispatchers.IO) {
                scrivi(contesto, container, tipo, periodo, ids, titolo, debitore, debitori)
            }
            esito = prodotto
            inCorso = false
            // Si condivide subito, senza un secondo pulsante: un file scritto
            // in cache che nessuno manda da nessuna parte e' un file che fra
            // due giorni Android cancella, e nel frattempo l'export sembra
            // riuscito senza aver portato via niente.
            if (prodotto is EsitoExport.Fatto) condividi(contesto, prodotto.file, tipo)
        }
    }

    BackHandler(enabled = sceltaData != null) { sceltaData = null }

    Column(Modifier.fillMaxSize()) {
        IntestazioneSelettore(
            titolo = "Esporta i dati", onChiudi = onIndietro, etichettaChiudi = "Indietro",
        )

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Testata("Che cosa")
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 6.dp)) {
                        TipoExport.entries.forEach { voce ->
                            Scelta(
                                titolo = voce.etichetta,
                                nota = voce.descrizione,
                                scelto = voce == tipo,
                                onScegli = {
                                    tipo = voce
                                    dimentica()
                                    // Il debitore si propone solo quando serve,
                                    // e solo se ce n'e' uno: proporlo sempre
                                    // vorrebbe dire scegliere al posto di chi
                                    // magari voleva tutti.
                                    if (voce.scelta != SceltaExport.PERSONE) debitore = null
                                },
                            )
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(10.dp))
                Testata("Di quando")
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        SceltaDelPeriodo(
                            selezione = periodo,
                            oggi = dataOggi,
                            onSelezione = { periodo = it; dimentica() },
                            onScegliData = { sceltaData = it },
                        )
                    }
                }
            }

            if (tipo.scelta == SceltaExport.CONTI) {
                item {
                    Spacer(Modifier.height(10.dp))
                    Testata("Quali conti")
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AmbitoConti.entries.forEach { voce ->
                                    FilterChip(
                                        selected = ambito == voce,
                                        onClick = { ambito = voce; dimentica() },
                                        label = { Text(voce.etichetta) },
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            when (ambito) {
                                AmbitoConti.TUTTI -> Text(
                                    "Un estratto solo, con dentro tutti i conti nella valuta " +
                                        "base. Quelli in un'altra valuta restano fuori dal " +
                                        "totale e vengono nominati nel documento.",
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

                                AmbitoConti.SCELTI ->
                                    conti.forEach { conto ->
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

            if (tipo.scelta == SceltaExport.PERSONE) {
                item {
                    Spacer(Modifier.height(10.dp))
                    Testata("Per chi")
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
                                    titolo = "Tutti",
                                    nota = "Una pagina per ognuno, nello stesso documento.",
                                    scelto = debitore == null,
                                    onScegli = { debitore = null; dimentica() },
                                )
                                debitori.forEach { (id, nome) ->
                                    Scelta(
                                        titolo = nome,
                                        nota = "Solo il suo estratto.",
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
                        Text("Sto scrivendo il file…", style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    Button(
                        onClick = { esporta() },
                        enabled = !bloccato,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Esporta e condividi") }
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
                        "${fine.file.name}: ${movimenti(fine.righe)}. Se la finestra di " +
                            "condivisione si è chiusa senza mandarlo, ripremi il pulsante.",
                        errore = false,
                    )

                    is EsitoExport.Vuoto -> Nota(fine.messaggio, errore = false)
                    is EsitoExport.Fallito -> Nota(fine.messaggio, errore = true)
                    null -> Unit
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    "Il file esce da qui e non resta sul telefono: viene scritto in una " +
                        "cartella temporanea e passato a chi scegli tu. I dati sono quelli " +
                        "di questo dispositivo, non quelli del server.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ---------------------------------------------------------------- il periodo

private enum class QualeData { DA, A }

/**
 * Da dove parte un export nuovo: il mese scorso.
 *
 * Non "questo mese", che a meta' mese e' un periodo a meta': quasi tutto quello
 * che si esporta e' un periodo chiuso - un estratto conto, un riepilogo da
 * mandare a qualcuno - e un mese ancora in corso non lo e'.
 */
private fun sceltaIniziale(): PeriodSelection =
    PeriodSelection.Calendar(Period.MONTH, offset = -1)

/**
 * Il periodo, con gli stessi otto della home piu' l'intervallo fra due date.
 *
 * Il selettore e' quello che si usa guardando i movimenti, e non un elenco di
 * scorciatoie: chi esporta l'estratto conto di marzo 2024 deve poterci
 * arrivare, e nessun elenco di "questo mese, il mese scorso" ci arriva. Le
 * frecce fanno esattamente quello che fanno in home, e in avanti si fermano
 * dove si ferma il calendario.
 */
@Composable
private fun SceltaDelPeriodo(
    selezione: PeriodSelection,
    oggi: LocalDate,
    onSelezione: (PeriodSelection) -> Unit,
    onScegliData: (QualeData) -> Unit,
) {
    val calendario = selezione as? PeriodSelection.Calendar

    RigaTendinaExport(
        etichetta = "Periodo",
        valore = calendario?.period?.label ?: "Fra due date",
        voci = Period.entries.map { it.label } + "Fra due date",
        onScegli = { scelta ->
            val trovato = Period.entries.firstOrNull { it.label == scelta }
            onSelezione(
                if (trovato != null) PeriodSelection.Calendar(trovato)
                else PeriodSelection.Custom(oggi.menoGiorni(30), oggi)
            )
        },
    )

    if (calendario != null) {
        if (calendario.period.supportsNavigation) {
            Spacer(Modifier.height(4.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { onSelezione(calendario.shifted(-1, oggi)) }) { Text("◀") }
                Text(
                    calendario.describe(oggi),
                    fontWeight = FontWeight.Medium,
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(
                    onClick = { onSelezione(calendario.shifted(1, oggi)) },
                    enabled = calendario.canGoForward(oggi),
                ) { Text("▶") }
            }
        }
    } else {
        val fra = selezione as PeriodSelection.Custom
        Spacer(Modifier.height(4.dp))
        HorizontalDivider()
        RigaTestoEValore("Dal", dataItaliana(fra.from)) { onScegliData(QualeData.DA) }
        RigaTestoEValore("Al", dataItaliana(fra.to)) { onScegliData(QualeData.A) }
    }

    Spacer(Modifier.height(4.dp))
    val intervallo = selezione.range(oggi)
    Text(
        if (calendario?.period == Period.ALL) "Dal primo movimento all'ultimo"
        else "${dataItaliana(intervallo.from)} - ${dataItaliana(intervallo.to)}",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun LocalDate.menoGiorni(quanti: Int) =
    LocalDate.fromEpochDays((toEpochDays() - quanti).toInt())

// -------------------------------------------------------------------- i pezzi

@Composable
private fun Testata(titolo: String) {
    Text(
        titolo,
        Modifier.padding(bottom = 6.dp),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun Scelta(titolo: String, nota: String, scelto: Boolean, onScegli: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onScegli() }.padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        RadioButton(selected = scelto, onClick = onScegli)
        Spacer(Modifier.width(4.dp))
        Column(Modifier.weight(1f).padding(top = 12.dp)) {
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
private fun RigaSpunta(titolo: String, nota: String, spuntato: Boolean, onCambia: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onCambia(!spuntato) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = spuntato, onCheckedChange = onCambia)
        Spacer(Modifier.width(4.dp))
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
private fun RigaTestoEValore(etichetta: String, valore: String, onTocca: () -> Unit) {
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

/**
 * Una tendina di stringhe.
 *
 * Non e' quella delle impostazioni perche' quella e' privata di quel file, e
 * qui serve una cosa sola - nove etichette e una scelta - senza colori, note
 * ne' forma compatta.
 */
@Composable
private fun RigaTendinaExport(
    etichetta: String,
    valore: String,
    voci: List<String>,
    onScegli: (String) -> Unit,
) {
    var aperto by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable { aperto = true }.padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            etichetta,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(valore, fontWeight = FontWeight.Medium)
                Spacer(Modifier.width(6.dp))
                Text("▾", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            androidx.compose.material3.DropdownMenu(
                expanded = aperto,
                onDismissRequest = { aperto = false },
                modifier = Modifier.heightIn(max = 320.dp),
            ) {
                voci.forEach { voce ->
                    androidx.compose.material3.DropdownMenuItem(
                        text = {
                            Text(
                                voce,
                                fontWeight = if (voce == valore) FontWeight.Bold
                                else FontWeight.Normal,
                                color = if (voce == valore) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface,
                            )
                        },
                        onClick = { aperto = false; onScegli(voce) },
                    )
                }
            }
        }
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

/**
 * Scrive il file, fuori dal thread che disegna.
 *
 * Cinquemila movimenti da impaginare in un PDF non sono istantanei, e farlo
 * dove si disegna vorrebbe dire l'app ferma senza spiegazioni proprio mentre
 * fa la cosa piu' lenta che sa fare.
 */
private fun scrivi(
    contesto: Context,
    container: AppContainer,
    tipo: TipoExport,
    periodo: PeriodSelection,
    accountIds: Set<String>,
    titoloConti: String,
    personId: String?,
    debitori: List<Pair<String, String>>,
): EsitoExport {
    val cartella = File(contesto.cacheDir, "export").apply { mkdirs() }
    // Quelli vecchi si tolgono: la cartella e' raggiungibile dal provider, e
    // lasciarci dentro dieci export di ieri vuol dire tenere i propri movimenti
    // in chiaro molto piu' a lungo del necessario. Non quelli di adesso pero':
    // chi esporta due volte di fila mentre Drive sta ancora leggendo il primo
    // se lo vedrebbe sparire da sotto, e il caricamento fallirebbe senza dire
    // perche'.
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
    )
}

/** Passa il file a chi lo vuole: Drive, una mail, il computer. */
private fun condividi(contesto: Context, file: File, tipo: TipoExport) {
    val uri = FileProvider.getUriForFile(contesto, "it.mybudget.export", file)
    val invio = Intent(Intent.ACTION_SEND).apply {
        type = when (tipo.estensione) {
            "pdf" -> "application/pdf"
            else -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        }
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, file.name)
        // Il permesso di lettura vale per questo invio e per questo file:
        // scade da solo quando l'altra applicazione ha finito.
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    contesto.startActivity(
        Intent.createChooser(invio, "Manda ${file.name}")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}
