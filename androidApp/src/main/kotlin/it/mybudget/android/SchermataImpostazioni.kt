package it.mybudget.android

import it.mybudget.ui.*

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import it.mybudget.core.account.AccountService
import it.mybudget.core.account.AccountView
import it.mybudget.core.account.AccountsOverview
import it.mybudget.core.account.SelectedBalance
import it.mybudget.core.export.BackupService
import it.mybudget.core.home.Period
import it.mybudget.core.notify.GIORNI_DELLA_SETTIMANA
import it.mybudget.core.notify.NotificationFrequency
import it.mybudget.core.notify.NotificationKind
import it.mybudget.core.notify.NotificationService
import it.mybudget.core.notify.NotificationSetting
import it.mybudget.core.setup.QuantoCancellato
import it.mybudget.core.sync.ConflictView
import it.mybudget.core.sync.RigaBloccata
import it.mybudget.core.sync.SyncReport
import it.mybudget.core.sync.SyncStato
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

/**
 * Le impostazioni.
 *
 * Quello che si tocca una volta e poi mai piu': l'account Google, che sta qui e
 * non in cima alla home, e i promemoria, che erano una voce del menu a se' pur
 * essendo esattamente questo - un elenco di interruttori.
 *
 * Le scelte sono menu a tendina e non file di righe o di pastiglie: sono tutte
 * "una fra queste", e in un menu la risposta corrente si legge sulla riga
 * chiusa invece di doverla cercare fra otto alternative aperte. La pagina
 * intera si scorre in uno schermo, che era il punto.
 *
 * Quali conti entrano nel saldo della home invece non sta piu' qui: la spunta
 * e' dentro il conto, ed era la stessa. Due interruttori per la stessa cosa
 * sono il modo piu' rapido di non sapere piu' quale dei due valga.
 */
/** Le pagine delle impostazioni: una per argomento, invece di un'unica pagina lunghissima. */
enum class PaginaImpostazioni(val titolo: String, val descrizione: String) {
    ACCOUNT("Account e sincronizzazione", "Accesso con Google, sincronizzazione con il cloud"),
    ASPETTO("Aspetto", "Tema, colore, AMOLED"),
    NOTIFICHE("Notifiche", "Permesso e avvisi, uno per uno"),
    SICUREZZA("Sicurezza", "Blocco con impronta o PIN, app recenti, importi nelle notifiche"),
    MOVIMENTI("Movimenti e home", "Da cosa si parte, conto predefinito, saldo della home"),
    DATI("Dati e backup", "Backup e ripristino JSON, snapshot automatici"),
    AVANZATE("Avanzate", "Verifica con il cloud, ripulitura, svuota tutto"),
    INFORMAZIONI("Informazioni", "Versione installata"),
}

@Composable
fun SchermataImpostazioni(
    conti: AccountService,
    avvisi: NotificationService,
    preferenze: Preferenze,
    /** Se il sistema ci lascia mostrare notifiche, e come chiederglielo. */
    permesso: Boolean,
    onChiediPermesso: () -> Unit,
    /** Il tema e il colore vanno riletti da chi disegna tutto, non solo da qui. */
    onPreferenzeCambiate: () -> Unit,
    emailAccount: String?,
    accessoInCorso: Boolean,
    erroreAccesso: String?,
    onAccedi: () -> Unit,
    onEsci: () -> Unit,
    statoSync: SyncStato,
    syncInCorso: Boolean,
    /** Com'e' andato l'ultimo giro, o nullo se non se n'e' ancora fatto uno. */
    esitoSync: SyncReport?,
    onSincronizza: () -> Unit,
    /** Le righe che il server rifiuta sempre e nessun giro in piu' sbloccherebbe. */
    righeBloccate: List<RigaBloccata>,
    onScartaBloccata: (Long) -> Unit,
    onSbloccaTutte: () -> Unit,
    /** Le modifiche perse perche' un altro dispositivo aveva scritto una versione piu' recente. */
    conflitti: List<ConflictView>,
    onRisolviConflitto: (String) -> Unit,
    onApriConti: () -> Unit,
    backup: BackupService,
    /**
     * Svuota il registro. Il parametro dice se cancellare anche la copia sul
     * server e far svuotare gli altri dispositivi.
     */
    onSvuota: (Boolean) -> Unit,
    /** Quanto c'e' dentro adesso, per dirlo prima di cancellarlo. */
    quantoCiSta: QuantoCancellato,
    svuotamentoInCorso: Boolean,
    erroreSvuotamento: String?,
    onRipulisciCloud: () -> Unit = {},
    ripulituraInCorso: Boolean = false,
    esitoRipulitura: String? = null,
    /** Confronta locale e cloud senza scrivere niente; nullo per non offrirlo. */
    onVerifica: (suspend () -> it.mybudget.core.sync.SyncCall<it.mybudget.core.sync.RapportoVerifica>)? = null,
) {
    val contesto = LocalContext.current
    val scope = rememberCoroutineScope()
    var revisioneRipresa by remember { mutableIntStateOf(0) }
    // La pagina aperta, o nulla per l'indice. Salvabile: sopravvive alla rotazione.
    var pagina by rememberSaveable { mutableStateOf<PaginaImpostazioni?>(null) }
    BackHandler(enabled = pagina != null) { pagina = null }
    // Tornando dalle impostazioni di sistema (permesso, sveglia esatta) si rilegge.
    val proprietario = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(proprietario) {
        val osservatore = androidx.lifecycle.LifecycleEventObserver { _, evento ->
            if (evento == androidx.lifecycle.Lifecycle.Event.ON_RESUME) revisioneRipresa++
        }
        proprietario.lifecycle.addObserver(osservatore)
        onDispose { proprietario.lifecycle.removeObserver(osservatore) }
    }
    var confermaSvuota by remember { mutableStateOf(false) }
    var confermaRipulituraCloud by remember { mutableStateOf(false) }
    var confermaUscita by remember { mutableStateOf(false) }
    var mostraBloccate by remember { mutableStateOf(false) }
    var mostraConflitti by remember { mutableStateOf(false) }
    var conflittoAperto by remember { mutableStateOf<ConflictView?>(null) }
    /** Se lo svuotamento deve arrivare anche al server e agli altri dispositivi. */
    var svuotaDappertutto by remember { mutableStateOf(false) }
    // La spunta e' il freno: non serve a raccogliere una promessa, serve a
    // costringere a fermarsi un secondo su un pulsante che non si disfa.
    var hoUnaCopia by remember { mutableStateOf(false) }

    var backupInCorso by remember { mutableStateOf(false) }
    var esitoBackup by remember { mutableStateOf<String?>(null) }
    var ripristinoInCorso by remember { mutableStateOf(false) }
    var jsonDaRipristinare by remember { mutableStateOf<String?>(null) }
    var confermaRipristinoJson by remember { mutableStateOf(false) }

    val selettoreFileBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            try {
                val contenuto = contesto.contentResolver.openInputStream(uri)?.use { stream ->
                    stream.bufferedReader().readText()
                }
                if (!contenuto.isNullOrBlank()) {
                    jsonDaRipristinare = contenuto
                    confermaRipristinoJson = true
                }
            } catch (e: Exception) {
                esitoBackup = "Errore lettura file: ${e.message}"
            }
        }
    }

    fun condividiBackupJson(json: String) {
        val cartella = File(contesto.cacheDir, "backup").apply { mkdirs() }
        val dataStr = LocalDate.fromEpochDays((System.currentTimeMillis() / (86400 * 1000)).toInt()).toString()
        val file = File(cartella, "mybudget_backup_$dataStr.json")
        file.writeText(json)
        val uri = FileProvider.getUriForFile(contesto, "it.mybudget.export", file)
        val invio = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        contesto.startActivity(
            Intent.createChooser(invio, "Condividi backup JSON")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    var revisioneLocale by remember { mutableIntStateOf(0) }

    val revisione = revisioneLocale + LocalVersioneDb.current
    // Ogni lettura solo per la pagina che la mostra: aprire "Aspetto" non deve
    // ricalcolare i saldi di tutti i conti a ogni scrittura nel database.
    val suMovimenti = pagina == PaginaImpostazioni.MOVIMENTI
    val elenco by produceState(
        initialValue = AccountsOverview(emptyList(), emptyList(), emptyList(), "EUR", 0, 0, emptyList(), emptyList()),
        revisione, quantoCiSta, suMovimenti,
    ) {
        if (suMovimenti) value = withContext(Dispatchers.IO) { conti.overview() }
    }
    val saldo by produceState(
        initialValue = SelectedBalance(0, "EUR", 0, 0, emptyList()),
        revisione, quantoCiSta, suMovimenti,
    ) {
        if (suMovimenti) value = withContext(Dispatchers.IO) { conti.balanceFor() }
    }
    fun cambiata() {
        revisioneLocale++
        onPreferenzeCambiate()
    }

    val suNotifiche = pagina == PaginaImpostazioni.NOTIFICHE
    val impostazioni by produceState(
        initialValue = emptyList<NotificationSetting>(),
        revisione, suNotifiche,
    ) {
        if (suNotifiche) value = withContext(Dispatchers.IO) { avvisi.settings() }
    }

    fun riprogramma() = riprogrammaAvvisi(contesto)

    fun aggiorna(nuova: NotificationSetting) {
        scope.launch(Dispatchers.IO) {
            avvisi.update(nuova)
            riprogramma()
        }
    }

    if (confermaRipulituraCloud) {
        AlertDialog(
            onDismissRequest = { confermaRipulituraCloud = false },
            title = { Text("Ripulire il Cloud e ripartire?") },
            text = {
                Column {
                    Text(
                        "Questa operazione azzera la coda locale delle modifiche, " +
                            "ripulisce lo storico sul server Firestore e carica un nuovo snapshot " +
                            "pulito dei soli conti, movimenti e categorie attualmente presenti.\n\n" +
                            "I nuovi dispositivi che si collegheranno riceveranno solo dati corretti, " +
                            "senza tentare di scaricare vecchie modifiche corrotte."
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        confermaRipulituraCloud = false
                        onRipulisciCloud()
                    }
                ) {
                    Text("Ripulisci adesso")
                }
            },
            dismissButton = {
                TextButton(onClick = { confermaRipulituraCloud = false }) {
                    Text("Annulla")
                }
            }
        )
    }

    // Non si disfa, e non basta dire "sei sicuro?": si dice **cosa** sparisce,
    // cosa resta, e dove arriva.
    if (confermaSvuota) {
        AlertDialog(
            onDismissRequest = { confermaSvuota = false; hoUnaCopia = false },
            title = { Text("Svuotare tutto?") },
            text = {
                Column {
                    Text(
                        "Sparisce quello che hai dentro: " +
                            "${movimenti(quantoCiSta.movimenti)}, ${quantoCiSta.conti} conti, " +
                            "${quantoCiSta.crediti} crediti, ${quantoCiSta.budget} budget. " +
                            "Categorie, tipi di conto e tag tornano quelli di partenza.\n\n" +
                            "Restano l'accesso con Google e le impostazioni di questa app."
                    )
                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(10.dp))

                    ScegliDove(
                        titolo = "Solo questo telefono",
                        nota = "Sul server resta tutto, e la prossima sincronizzazione lo " +
                            "riporta indietro. Serve a rimettere in ordine il telefono.",
                        scelto = !svuotaDappertutto,
                        abilitato = true,
                        onScegli = { svuotaDappertutto = false },
                    )
                    ScegliDove(
                        titolo = "Dappertutto",
                        nota = if (emailAccount == null)
                            "Serve l'accesso con Google: senza, non c'è nessun server da " +
                                "svuotare."
                        else "Cancella anche la copia sul server, e ogni altro dispositivo " +
                            "si svuota da solo appena si sincronizza. Quello che un " +
                            "dispositivo spento non ha ancora mandato lo perde.",
                        scelto = svuotaDappertutto,
                        abilitato = emailAccount != null,
                        onScegli = { svuotaDappertutto = true },
                    )

                    Spacer(Modifier.height(10.dp))
                    Row(
                        Modifier.fillMaxWidth().clickable { hoUnaCopia = !hoUnaCopia },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = hoUnaCopia, onCheckedChange = { hoUnaCopia = it })
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "Ho già esportato una copia dei miei dati",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Text(
                        "Non si torna indietro.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confermaSvuota = false
                        hoUnaCopia = false
                        onSvuota(svuotaDappertutto)
                    },
                    enabled = hoUnaCopia,
                ) {
                    Text(
                        if (svuotaDappertutto) "Svuota dappertutto" else "Svuota",
                        color = if (hoUnaCopia) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confermaSvuota = false; hoUnaCopia = false }) {
                    Text("Annulla")
                }
            },
        )
    }

    // Uscire porta via anche il registro di questo telefono, ed e' quello che
    // si vuole: i dati restano sul server e il telefono torna com'era prima di
    // accedere. Quello che non e' ancora partito pero' muore qui, e va detto -
    // e' l'unica cosa che si perde davvero.
    if (confermaUscita) {
        AlertDialog(
            onDismissRequest = { confermaUscita = false },
            title = { Text("Uscire dall'account?") },
            text = {
                Text(
                    buildString {
                        append(
                            "Il registro di questo telefono viene svuotato: i tuoi dati " +
                                "restano sul server, e rientrando si riscaricano.\n\n"
                        )
                        if (statoSync.inCoda > 0) {
                            append(
                                "Attenzione: ci sono ${statoSync.inCoda} modifiche non " +
                                    "ancora mandate al server, e uscendo si perdono. " +
                                    "Sincronizza prima di uscire.\n\n"
                            )
                        }
                        append("Le impostazioni di questa app restano dove sono.")
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = { confermaUscita = false; onEsci() }) {
                    Text(
                        if (statoSync.inCoda > 0) "Esci lo stesso" else "Esci",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confermaUscita = false }) { Text("Annulla") }
            },
        )
    }

    if (mostraBloccate) {
        AlertDialog(
            onDismissRequest = { mostraBloccate = false },
            title = { Text("Fermo in coda") },
            text = {
                Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        "Il server rifiuta sempre queste righe, con lo stesso errore. " +
                            "Scartarle non tocca il dato qui sul telefono: smette solo di " +
                            "tentare di mandarle.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    righeBloccate.forEach { riga ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    riga.entita?.name ?: riga.entityId,
                                    fontWeight = FontWeight.Medium,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    "${riga.tentativi} tentativi" +
                                        (riga.ultimoErrore?.let { " · $it" } ?: ""),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            TextButton(onClick = { onScartaBloccata(riga.id) }) { Text("Scarta") }
                        }
                        HorizontalDivider()
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { mostraBloccate = false }) { Text("Chiudi") }
            },
        )
    }

    if (mostraConflitti) {
        AlertDialog(
            onDismissRequest = { mostraConflitti = false },
            title = { Text("Sovrascritte da un altro dispositivo") },
            text = {
                Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        "Su ognuna hanno scritto sia questo telefono sia un altro dispositivo: " +
                            "ha vinto la modifica più recente, e quella scartata resta qui sotto.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    conflitti.forEach { c ->
                        Row(
                            Modifier.fillMaxWidth().clickable { conflittoAperto = c }.padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                c.entita?.name ?: c.entityId,
                                fontWeight = FontWeight.Medium,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text("Apri", color = MaterialTheme.colorScheme.primary)
                        }
                        HorizontalDivider()
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { mostraConflitti = false }) { Text("Chiudi") }
            },
        )
    }

    conflittoAperto?.let { c ->
        AlertDialog(
            onDismissRequest = { conflittoAperto = null },
            title = { Text(c.entita?.name ?: c.entityId) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    Text("Versione vincente (rimasta)", fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
                    Text(c.vincenteJson, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    Spacer(Modifier.height(12.dp))
                    Text("Versione scartata (persa)", fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.error)
                    Text(c.perdenteJson, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onRisolviConflitto(c.id)
                    conflittoAperto = null
                    if (conflitti.size <= 1) mostraConflitti = false
                }) { Text("Segna vista") }
            },
            dismissButton = {
                TextButton(onClick = { conflittoAperto = null }) { Text("Chiudi") }
            },
        )
    }

    Column(Modifier.fillMaxSize()) {
        BarraSuperiore(
            titolo = pagina?.titolo ?: SezioneMenu.IMPOSTAZIONI.titolo,
            onIndietro = if (pagina != null) ({ pagina = null }) else null,
        )

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (pagina == null) {
                items(PaginaImpostazioni.entries) { voce ->
                    Card(Modifier.fillMaxWidth().clickable { pagina = voce }) {
                        Column(Modifier.padding(16.dp)) {
                            Text(voce.titolo, fontWeight = FontWeight.Medium)
                            Text(
                                voce.descrizione,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                item { TextButton(onClick = { pagina = null }) { Text("‹  Impostazioni") } }
            }
            when (pagina) {
                null -> Unit
                PaginaImpostazioni.ACCOUNT -> {
                    item {
                        Sezione("Account")
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp)) {
                                Text(
                                    emailAccount ?: "Non hai fatto l'accesso",
                                    fontWeight = FontWeight.Medium,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    if (emailAccount != null)
                                        "I dati restano su questo dispositivo. L'account servirà a " +
                                            "sincronizzarli con il computer."
                                    else
                                        "L'app funziona lo stesso: i dati restano su questo dispositivo. " +
                                            "L'account serve solo a ritrovarli anche sul computer.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                erroreAccesso?.let {
                                    Spacer(Modifier.height(10.dp))
                                    Box(
                                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                            .background(MaterialTheme.colorScheme.errorContainer).padding(12.dp)
                                    ) {
                                        Text(
                                            it,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                if (accessoInCorso) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(10.dp))
                                        Text("Accesso in corso…", style = MaterialTheme.typography.bodySmall)
                                    }
                                } else if (emailAccount != null) {
                                    OutlinedButton(onClick = { confermaUscita = true }) { Text("Esci") }
                                } else {
                                    OutlinedButton(onClick = onAccedi) { Text("Accedi con Google") }
                                }
                            }
                        }
                    }

                    item {
                        Spacer(Modifier.height(10.dp))
                        Sezione("Sincronizzazione")
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp)) {
                                if (emailAccount == null) {
                                    Text(
                                        "Serve l'accesso con Google: è quello che dice al server " +
                                            "quale registro è il tuo.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else {
                                    val guaio = esitoSync?.errore
                                    Text(
                                        when {
                                            guaio != null -> guaio
                                            esitoSync == null && statoSync.tuttoAPosto ->
                                                "Non hai ancora sincronizzato da questo telefono."
                                            esitoSync == null -> "C'è qualcosa in attesa."
                                            !esitoSync.qualcosaEFatto -> "Era già tutto allineato."
                                            else ->
                                                "Mandati ${esitoSync.spedite}, ricevuti " +
                                                    "${esitoSync.ricevute}."
                                        },
                                        fontWeight = FontWeight.Medium,
                                        color = if (guaio != null) MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.onSurface,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        // La coda che resta piena non e' un dettaglio
                                        // tecnico: e' la risposta a "perche' sul
                                        // computer non lo vedo".
                                        when {
                                            statoSync.inCoda == 1 -> "1 modifica ancora da mandare."
                                            statoSync.inCoda > 1 ->
                                                "${statoSync.inCoda} modifiche ancora da mandare."
                                            else -> "Niente in attesa di partire."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (statoSync.conflitti > 0) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            "${statoSync.conflitti} " +
                                                (if (statoSync.conflitti == 1) "modifica è stata"
                                                else "modifiche sono state") +
                                                " sovrascritta da una più recente fatta altrove. " +
                                                "La versione scartata è conservata.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        TextButton(onClick = { mostraConflitti = true }) {
                                            Text("Guarda cosa è stato sovrascritto")
                                        }
                                    }
                                    if (righeBloccate.isNotEmpty()) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            // E' la spiegazione di "il numero in coda non " +
                                            // scende mai": il server rifiuta queste sempre
                                            // allo stesso modo, e nessun giro le porta via.
                                            "${righeBloccate.size} " +
                                                (if (righeBloccate.size == 1) "modifica è ferma"
                                                else "modifiche sono ferme") +
                                                " in coda: il server le rifiuta sempre, e continuano " +
                                                "a contare senza mai partire.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            TextButton(onClick = { mostraBloccate = true }) {
                                                Text("Guarda cosa è fermo")
                                            }
                                            TextButton(onClick = onSbloccaTutte) {
                                                Text("Sblocca e riprova tutte")
                                            }
                                        }
                                    }

                                    Spacer(Modifier.height(12.dp))
                                    if (syncInCorso) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            CircularProgressIndicator(
                                                Modifier.size(18.dp), strokeWidth = 2.dp,
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Text(
                                                "Sto sincronizzando…",
                                                style = MaterialTheme.typography.bodySmall,
                                            )
                                        }
                                    } else {
                                        OutlinedButton(onClick = onSincronizza) {
                                            Text("Sincronizza adesso")
                                        }
                                    }

                                    val cadenza = remember(revisione) { preferenze.cadenzaSync }
                                    val allaChiusura = remember(revisione) { preferenze.syncAllaChiusura }
                                    val daSola = cadenza.attiva || allaChiusura ||
                                        remember(revisione) { preferenze.syncAllAvvio }
                                    // L'esito automatico si mostra solo quando e' piu'
                                    // fresco di quello a mano: il lavoro periodico gira
                                    // con l'app chiusa, e raccontare il giro di stanotte
                                    // sopra quello appena chiesto direbbe la cosa
                                    // sbagliata proprio mentre si guarda.
                                    val automatico = remember(revisione, esitoSync) {
                                        preferenze.esitoSyncAutomatica
                                    }
                                    if (daSola && automatico != null && esitoSync == null) {
                                        Spacer(Modifier.height(10.dp))
                                        Text(
                                            "Da solo, ${quandoEra(automatico.quando)}: " +
                                                automatico.racconto,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (automatico.riuscita)
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            else MaterialTheme.colorScheme.error,
                                        )
                                    }

                                    Spacer(Modifier.height(6.dp))
                                    HorizontalDivider()
                                    SpuntaConNota(
                                        titolo = "Dopo ogni movimento",
                                        nota = "Un giro parte da solo pochi secondi dopo aver " +
                                            "segnato o cancellato qualcosa, cosi' non serve premere " +
                                            "\"Sincronizza adesso\" ogni volta. Segnandone parecchi " +
                                            "uno via l'altro resta comunque un giro solo.",
                                        valore = remember(revisione) { preferenze.syncDopoOgniOperazione },
                                        onCambia = { preferenze.syncDopoOgniOperazione = it; revisioneLocale++ },
                                    )
                                    SpuntaConNota(
                                        titolo = "Quando chiudi l'app",
                                        nota = "È il momento in cui hai appena finito di segnare, " +
                                            "quindi quello in cui c'è davvero qualcosa da mandare. " +
                                            "Un giro solo, non uno per movimento.",
                                        valore = remember(revisione) { preferenze.syncAllaChiusura },
                                        onCambia = { preferenze.syncAllaChiusura = it; revisioneLocale++ },
                                    )
                                    RigaTendina(
                                        etichetta = "E poi ogni tanto",
                                        nota = cadenza.descrizione,
                                        scelto = cadenza,
                                        voci = CadenzaSync.entries,
                                        nome = { it.etichetta },
                                        onScegli = {
                                            preferenze.cadenzaSync = it
                                            SyncWorker.programma(contesto, preferenze)
                                            revisioneLocale++
                                        },
                                    )
                                    if (daSola) {
                                        SpuntaConNota(
                                            titolo = "Solo con il Wi-Fi",
                                            nota = "Quello che viaggia sono righe di testo, non " +
                                                "foto: aspettare la rete di casa vuol dire non " +
                                                "sincronizzare proprio nelle ore in cui segni le spese.",
                                            valore = remember(revisione) { preferenze.syncSoloWifi },
                                            onCambia = {
                                                preferenze.syncSoloWifi = it
                                                SyncWorker.programma(contesto, preferenze)
                                                revisioneLocale++
                                            },
                                        )
                                    }
                                    SpuntaConNota(
                                        titolo = "Anche all'apertura",
                                        nota = "Un giro appena apri l'app, per trovarci già quello " +
                                            "che hai segnato sul computer.",
                                        valore = remember(revisione) { preferenze.syncAllAvvio },
                                        onCambia = { preferenze.syncAllAvvio = it; revisioneLocale++ },
                                    )
                                    if (daSola) {
                                        Text(
                                            "Un giro automatico non fa domande: se i due archivi " +
                                                "non combaciano si ferma, e te lo racconta qui la " +
                                                "prossima volta che entri. Due giri a meno di cinque " +
                                                "minuti l'uno dall'altro diventano uno: aprire e " +
                                                "chiudere l'app dieci volte è una cosa sola.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }

                                }
                            }
                        }
                    }
                }
                PaginaImpostazioni.ASPETTO -> {
                    // Aspetto e colore erano due sezioni con lo stesso oggetto - come si
                    // vede l'app - e la seconda cambiava altezza da sola quando si
                    // passava al colore scelto a mano, facendo saltare la pagina.
                    item {
                        Spacer(Modifier.height(10.dp))
                        Sezione("Aspetto")
                        Card(Modifier.fillMaxWidth()) {
                            Column {
                                val tema = remember(revisione) { preferenze.tema }
                                RigaTendina(
                                    etichetta = "Tema",
                                    nota = tema.descrizione,
                                    scelto = tema,
                                    voci = Tema.entries,
                                    nome = { it.etichetta },
                                    onScegli = { preferenze.tema = it; cambiata() },
                                )
                                HorizontalDivider(Modifier.padding(horizontal = 14.dp))

                                // Il colore di sistema e i colori scelti a mano erano
                                // due domande - "quale dei due modi" e poi "quale dei
                                // otto" - e sono una sola: quella che si vede in cima
                                // all'app. Qui e' una tendina di nove voci.
                                val diSistema = remember(revisione) { preferenze.coloreDiSistema }
                                val scelto = remember(revisione) { preferenze.colore }
                                RigaTendina(
                                    etichetta = "Colore principale",
                                    nota = if (diSistema) "Segue lo sfondo del telefono"
                                    else "Uno degli otto che si leggono sul chiaro e sullo scuro",
                                    scelto = if (diSistema) null else Preferenze.COLORI.firstOrNull { it.hex == scelto },
                                    voci = listOf<ColorePreferito?>(null) + Preferenze.COLORI,
                                    nome = { it?.nome ?: "Quello del sistema" },
                                    tinta = { it?.let { c -> coloreDaHex(c.hex) } },
                                    onScegli = { colore ->
                                        if (colore == null) {
                                            preferenze.coloreDiSistema = true
                                        } else {
                                            preferenze.coloreDiSistema = false
                                            preferenze.colore = colore.hex
                                        }
                                        cambiata()
                                    },
                                )
                            }
                        }
                    }
                }
                PaginaImpostazioni.NOTIFICHE -> {
                    item {
                        // Rilette a ogni ritorno nella pagina: il permesso e la sveglia
                        // esatta si cambiano nelle impostazioni di sistema, fuori da qui.
                        val esatta = remember(revisioneRipresa, permesso) { svegliaEsatta(contesto) }
                        var esitoProva by remember { mutableStateOf<String?>(null) }
                        Card(Modifier.fillMaxWidth()) {
                            Column {
                                SpuntaConNota(
                                    titolo = "Avvisi attivi",
                                    nota = "Spento, non parte nessun avviso, qualunque cosa sia accesa sotto.",
                                    valore = remember(revisione) { preferenze.notificheAttive },
                                    onCambia = {
                                        preferenze.notificheAttive = it
                                        scope.launch(Dispatchers.IO) { riprogramma() }
                                        revisioneLocale++
                                    },
                                )
                                HorizontalDivider(Modifier.padding(horizontal = 14.dp))
                                Column(Modifier.padding(16.dp)) {
                                    Text(
                                        if (permesso) "Permesso di notifica concesso" else "Notifiche bloccate dal sistema",
                                        fontWeight = FontWeight.Medium,
                                        color = if (permesso) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                                    )
                                    Text(
                                        if (esatta) "Gli avvisi arrivano al minuto che hai scelto."
                                        else "Senza la sveglia esatta un avviso può arrivare qualche minuto dopo l'orario scelto.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    androidx.compose.foundation.layout.FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        if (!permesso) OutlinedButton(onClick = onChiediPermesso) { Text("Dai il permesso") }
                                        OutlinedButton(onClick = {
                                            contesto.startActivity(
                                                Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, contesto.packageName)
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            )
                                        }) { Text("Impostazioni di sistema") }
                                        if (!esatta) OutlinedButton(onClick = {
                                            contesto.startActivity(
                                                Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                                                    .setData(android.net.Uri.parse("package:" + contesto.packageName))
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            )
                                        }) { Text("Consenti orario esatto") }
                                        OutlinedButton(onClick = {
                                            esitoProva = if (notificaDiProva(contesto)) "Inviata: controlla la barra delle notifiche."
                                            else "Non è partita: manca il permesso."
                                        }) { Text("Invia notifica di prova") }
                                    }
                                    esitoProva?.let {
                                        Spacer(Modifier.height(6.dp))
                                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }

                    GRUPPI_AVVISI.forEach { (titolo, tipi) ->
                        val delGruppo = impostazioni.filter { it.kind in tipi }
                        if (delGruppo.isNotEmpty()) {
                            item(key = "gruppo_$titolo") {
                                Spacer(Modifier.height(6.dp))
                                Sezione(titolo)
                            }
                            items(delGruppo, key = { it.kind.code }) { impostazione ->
                                RigaAvviso(impostazione = impostazione, onCambia = { aggiorna(it) })
                            }
                        }
                    }
                    // Quelli che un domani si aggiungono al core senza un gruppo qui.
                    val senzaGruppo = impostazioni.filter { i -> GRUPPI_AVVISI.none { i.kind in it.second } }
                    items(senzaGruppo, key = { it.kind.code }) { impostazione ->
                        RigaAvviso(impostazione = impostazione, onCambia = { aggiorna(it) })
                    }
                }
                PaginaImpostazioni.SICUREZZA -> {
                    item {
                        Spacer(Modifier.height(10.dp))
                        Sezione("Sicurezza")
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp)) {
                                val stato = remember { statoBlocco(contesto) }
                                val acceso = remember(revisione) { preferenze.bloccoConImpronta }

                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Chiedi di sbloccare", fontWeight = FontWeight.Medium)
                                        Text(
                                            when (stato) {
                                                StatoBlocco.DISPONIBILE ->
                                                    "All'apertura e ogni volta che l'app torna in " +
                                                        "primo piano. Vale l'impronta o il codice del " +
                                                        "telefono: con la sola impronta, un sensore " +
                                                        "rotto chiuderebbe fuori dai propri conti."
                                                StatoBlocco.DA_CONFIGURARE ->
                                                    "Prima serve un'impronta o un codice di sblocco " +
                                                        "nelle impostazioni del telefono: MyBudget usa " +
                                                        "quelli, non ne aggiunge di suoi."
                                                StatoBlocco.ASSENTE ->
                                                    "Questo telefono non ha nessuna serratura che si " +
                                                        "possa usare."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Switch(
                                        checked = acceso && stato == StatoBlocco.DISPONIBILE,
                                        enabled = stato == StatoBlocco.DISPONIBILE,
                                        onCheckedChange = {
                                            preferenze.bloccoConImpronta = it
                                            cambiata()
                                        },
                                    )
                                }

                                if (acceso && stato == StatoBlocco.DISPONIBILE) {
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        "Comincia dalla prossima apertura: adesso sei già dentro, e " +
                                            "sbatterti fuori nel momento in cui accendi l'interruttore " +
                                            "non avrebbe senso.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }

                                if (acceso && stato == StatoBlocco.DISPONIBILE) {
                                    Spacer(Modifier.height(4.dp))
                                    RigaTendina(
                                        etichetta = "Richiedi di nuovo dopo",
                                        scelto = remember(revisione) { preferenze.graziaBlocco },
                                        voci = listOf(0, 30, 60, 300),
                                        nome = {
                                            when (it) {
                                                0 -> "Subito"
                                                60 -> "1 minuto"
                                                300 -> "5 minuti"
                                                else -> "$it secondi"
                                            }
                                        },
                                        onScegli = { preferenze.graziaBlocco = it; cambiata() },
                                        nota = "Quanto puoi stare fuori dall'app (selettore file, un messaggio) " +
                                            "prima che chieda di nuovo l'impronta.",
                                        compatta = true,
                                    )
                                }

                                Spacer(Modifier.height(10.dp))
                                Text(
                                    "Tiene fuori chi ha il telefono in mano, non chi sa dove cercare: " +
                                        "i movimenti stanno in un file non cifrato, e cifrarli è una " +
                                        "decisione a parte che non è ancora stata presa.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    item {
                        Spacer(Modifier.height(10.dp))
                        Sezione("Riservatezza")
                        Card(Modifier.fillMaxWidth()) {
                            Column {
                                SpuntaConNota(
                                    titolo = "Nascondi dalle app recenti",
                                    nota = "Nella schermata delle app aperte MyBudget appare vuota, " +
                                        "e gli screenshot dell'app vengono bloccati.",
                                    valore = remember(revisione) { preferenze.schermoProtetto },
                                    onCambia = { preferenze.schermoProtetto = it; cambiata() },
                                )
                                HorizontalDivider(Modifier.padding(horizontal = 14.dp))
                                SpuntaConNota(
                                    titolo = "Nascondi gli importi nelle notifiche",
                                    nota = "Gli avvisi dicono \"••• €\" al posto delle cifre: " +
                                        "la schermata di blocco la vede chiunque.",
                                    valore = remember(revisione) { preferenze.nascondiImporti },
                                    onCambia = { preferenze.nascondiImporti = it; cambiata() },
                                )
                            }
                        }
                    }
                }
                PaginaImpostazioni.MOVIMENTI -> {
                    item {
                        Spacer(Modifier.height(10.dp))
                        Sezione("Da cosa si parte")
                        Card(Modifier.fillMaxWidth()) {
                            Column {
                                RigaTendina(
                                    etichetta = "Periodo della home",
                                    nota = "Su cosa si apre l'app. Prima ripartiva da “Mese” tutte le volte.",
                                    scelto = remember(revisione) { preferenze.periodo },
                                    // Tutti, non piu' i soli quattro sempre in vista:
                                    // in una tendina ci stanno, e chi guarda sempre il
                                    // trimestre non aveva modo di dirlo.
                                    voci = Period.entries.toList(),
                                    nome = { it.label },
                                    onScegli = { preferenze.periodo = it; cambiata() },
                                )
                                HorizontalDivider(Modifier.padding(horizontal = 14.dp))
                                SceltaConto(
                                    gruppi = elenco.active,
                                    scelto = remember(revisione) { preferenze.contoPredefinito },
                                    onScegli = { preferenze.contoPredefinito = it; cambiata() },
                                )
                            }
                        }
                    }

                    item {
                        Spacer(Modifier.height(10.dp))
                        Sezione("Saldo della home")
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp)) {
                                Text(
                                    "Quali conti entrano nel totale che si legge in cima alla " +
                                        "home. La scelta si fa dentro ogni singolo conto: " +
                                        "aprendo il conto, toccando Modifica e accendendo o " +
                                        "spegnendo la spunta.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(10.dp))
                                if (elenco.outsideBaseCurrency.isNotEmpty()) {
                                    Text(
                                        "${elenco.outsideBaseCurrency.size} " +
                                            (if (elenco.outsideBaseCurrency.size == 1) "conto è"
                                            else "conti sono") +
                                            " in una valuta diversa dalla valuta base " +
                                            "(${elenco.baseCurrency}) e restano fuori dal totale.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (saldo.excluded > 0) {
                                    Text(
                                        "${saldo.accounts} conti dentro, ${saldo.excluded} fuori.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                OutlinedButton(onClick = onApriConti) { Text("Vai ai conti") }
                            }
                        }
                    }
                }
                PaginaImpostazioni.DATI -> {
                    item {
                        Spacer(Modifier.height(10.dp))
                        Sezione("I tuoi dati (Backup & Ripristino)")
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp)) {
                                Text(
                                    "Backup e ripristino del database completo in formato JSON. " +
                                        "Puoi salvare una copia esatta di tutti i tuoi dati o ripristinarla in qualsiasi momento.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            backupInCorso = true
                                            try {
                                                val json = backup.generaBackup()
                                                condividiBackupJson(json)
                                                esitoBackup = "Backup JSON generato con successo."
                                            } catch (e: Exception) {
                                                esitoBackup = "Errore creazione backup: ${e.message}"
                                            } finally {
                                                backupInCorso = false
                                            }
                                        },
                                        enabled = !backupInCorso && !ripristinoInCorso,
                                    ) {
                                        Text("Crea Backup JSON")
                                    }

                                    OutlinedButton(
                                        onClick = { selettoreFileBackup.launch("application/json") },
                                        enabled = !backupInCorso && !ripristinoInCorso,
                                    ) {
                                        Text("Ripristina da JSON")
                                    }
                                }

                                if (backupInCorso || ripristinoInCorso) {
                                    Spacer(Modifier.height(8.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            if (backupInCorso) "Generazione backup…" else "Ripristino in corso…",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                }

                                esitoBackup?.let { msg ->
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        msg,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (msg.startsWith("Errore")) MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.primary,
                                    )
                                }

                                val ultimoSnapshot = remember(revisione) { AutoSnapshotManager.ultimoSnapshot(contesto) }
                                if (ultimoSnapshot != null) {
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        "🛡️ Snapshot automatico attivo: salvato il ${ultimoSnapshot.dataFormattata} (${ultimoSnapshot.dimensioneKb} KB)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }

                            }
                        }
                    }
                }
                PaginaImpostazioni.INFORMAZIONI -> {
                    item { SchedaInformazioni(piattaforma = "Android") }
                }

                PaginaImpostazioni.AVANZATE -> {
                    item {
                        Sezione("Avanzate")
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp)) {
                                if (onVerifica != null) {
                                    PannelloVerifica(onVerifica)
                                }

                                Spacer(Modifier.height(12.dp))
                                HorizontalDivider()
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "Manutenzione Cloud",
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    "Se hai modifiche bloccate o devi collegare un nuovo dispositivo, " +
                                        "puoi ripulire la coda e caricare uno snapshot pulito con solo i dati attuali.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(8.dp))
                                if (ripulituraInCorso) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            "Ripulitura cloud in corso…",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                } else {
                                    OutlinedButton(onClick = { confermaRipulituraCloud = true }) {
                                        Text("Ripulisci Cloud e riparti da pulito")
                                    }
                                }
                                if (esitoRipulitura != null) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        esitoRipulitura,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (esitoRipulitura.startsWith("Errore")) MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Spacer(Modifier.height(16.dp))
                                HorizontalDivider()
                                Spacer(Modifier.height(12.dp))
                                Text("Ricominciare da capo", fontWeight = FontWeight.Medium)
                                Text(
                                    "Svuota il registro e lo riporta com'era appena installata " +
                                        "l'app: nessun movimento, nessun conto, categorie e tag di " +
                                        "partenza. Serve a ripartire da un import fatto dal computer.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(10.dp))
                                if (svuotamentoInCorso) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        CircularProgressIndicator(
                                            Modifier.size(18.dp), strokeWidth = 2.dp,
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Text("Sto svuotando…", style = MaterialTheme.typography.bodySmall)
                                    }
                                } else {
                                    OutlinedButton(onClick = { confermaSvuota = true }) {
                                        Text("Svuota tutto", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                                erroreSvuotamento?.let { guaio ->
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        guaio,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (confermaRipristinoJson && jsonDaRipristinare != null) {
            AlertDialog(
                onDismissRequest = { confermaRipristinoJson = false; jsonDaRipristinare = null },
                title = { Text("Ripristinare database da JSON?") },
                text = {
                    Text(
                        "Attenzione: il ripristino sostituirà tutti i dati attuali del registro locale con quelli contenuti nel file di backup JSON.\n\n" +
                            "Questa operazione sovrascriverà conti, movimenti, categorie, budget e impostazioni."
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val json = jsonDaRipristinare
                            confermaRipristinoJson = false
                            jsonDaRipristinare = null
                            if (json != null) {
                                ripristinoInCorso = true
                                try {
                                    val outcome = backup.ripristinaDaJson(json)
                                    esitoBackup = "Ripristino completato: ${outcome.movimenti} movimenti, ${outcome.conti} conti, ${outcome.categorie} categorie."
                                    cambiata()
                                } catch (e: Exception) {
                                    esitoBackup = "Errore durante il ripristino: ${e.message}"
                                } finally {
                                    ripristinoInCorso = false
                                }
                            }
                        }
                    ) { Text("Ripristina adesso") }
                },
                dismissButton = {
                    TextButton(onClick = { confermaRipristinoJson = false; jsonDaRipristinare = null }) {
                        Text("Annulla")
                    }
                },
            )
        }
    }
}

/**
 * Un avviso con il suo interruttore, e sotto quello che si puo' regolare.
 *
 * I due che aspettano il loro modulo restano elencati e spenti: una voce che
 * compare dal nulla fra sei mesi e' peggio di una voce che dice cosa aspetta.
 *
 * Le regolazioni compaiono solo quando l'avviso e' acceso, con l'animazione di
 * apertura: sono cinque righe per dieci avvisi, e mostrarle sempre vorrebbe
 * dire cinquanta righe di cui quarantacinque non contano niente.
 */
@Composable
private fun RigaAvviso(
    impostazione: NotificationSetting,
    onCambia: (NotificationSetting) -> Unit,
) {
    Card(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Column(Modifier.padding(14.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(impostazione.kind.etichetta, fontWeight = FontWeight.Medium)
                    Text(
                        if (impostazione.kind.pronto) impostazione.kind.descrizione
                        else "${impostazione.kind.descrizione} Aspetta il suo modulo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (impostazione.enabled && impostazione.kind.pronto) {
                        Text(
                            impostazione.riassunto(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Switch(
                    checked = impostazione.enabled,
                    enabled = impostazione.kind.pronto,
                    onCheckedChange = { onCambia(impostazione.copy(enabled = it)) },
                )
            }

            AnimatedVisibility(visible = impostazione.enabled && impostazione.kind.pronto) {
                Column {
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider()
                    Quando(impostazione, onCambia)

                    impostazione.kind.soglia?.let { cosa ->
                        Spacer(Modifier.height(4.dp))
                        Regolatore(
                            etichetta = cosa,
                            valore = impostazione.threshold,
                            minimo = impostazione.kind.sogliaMinima,
                            massimo = impostazione.kind.sogliaMassima,
                            onCambia = { onCambia(impostazione.copy(threshold = it)) },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Quando esce l'avviso: la cadenza, il giorno che la cadenza richiede, e l'ora.
 *
 * La cadenza si sceglie per ogni avviso e non e' piu' decisa dal tipo: "il
 * credito fermo, tutte le domeniche" e "il credito fermo, ogni tre giorni" sono
 * entrambe risposte sensate, e quale sia la propria non poteva saperlo il
 * codice.
 */
@Composable
private fun Quando(
    impostazione: NotificationSetting,
    onCambia: (NotificationSetting) -> Unit,
) {
    RigaTendina(
        etichetta = "Ogni quanto",
        scelto = impostazione.frequency,
        voci = NotificationFrequency.entries,
        nome = { it.etichetta },
        compatta = true,
        onScegli = { onCambia(impostazione.copy(frequency = it)) },
    )

    when (impostazione.frequency) {
        NotificationFrequency.DAILY ->
            Regolatore(
                etichetta = "ogni quanti giorni",
                valore = impostazione.intervalDays.toLong(),
                minimo = 1, massimo = 365,
                formato = { if (it == 1L) "tutti i giorni" else "$it" },
                onCambia = { onCambia(impostazione.copy(intervalDays = it.toInt())) },
            )

        NotificationFrequency.WEEKLY ->
            RigaTendina(
                etichetta = "Il giorno",
                scelto = impostazione.dayOfWeek,
                voci = listOf<Int?>(null) + (1..7).toList(),
                nome = { it?.let { g -> GIORNI_DELLA_SETTIMANA[g - 1] } ?: "Il primo giorno utile" },
                compatta = true,
                onScegli = { onCambia(impostazione.copy(dayOfWeek = it)) },
            )

        NotificationFrequency.MONTHLY ->
            RigaTendina(
                etichetta = "Il giorno",
                scelto = impostazione.dayOfMonth,
                voci = listOf<Int?>(null, NotificationSetting.ULTIMO_DEL_MESE) + (1..31).toList(),
                nome = { giorno ->
                    when (giorno) {
                        null -> "Il primo giorno utile"
                        NotificationSetting.ULTIMO_DEL_MESE -> "L'ultimo del mese"
                        else -> "Il $giorno"
                    }
                },
                compatta = true,
                onScegli = { onCambia(impostazione.copy(dayOfMonth = it)) },
            )
    }

    // A mezz'ora per volta: al quarto d'ora nessuno regola un promemoria, e
    // ventiquattro tocchi per attraversare la giornata sono gia' tanti.
    Regolatore(
        etichetta = "non prima delle",
        valore = impostazione.timeOfDay.toLong(),
        minimo = 0L, massimo = 23L * 60 + 30,
        passo = { 30L },
        formato = { NotificationSetting.ora(it.toInt()) },
        onCambia = { onCambia(impostazione.copy(timeOfDay = it.toInt())) },
    )
}

/**
 * Un numero che si alza e si abbassa a passi.
 *
 * Un campo di testo per "dopo quanti giorni" farebbe aprire la tastiera per
 * scrivere una cifra sola, e accetterebbe anche zero o milleduecento.
 */
@Composable
private fun Regolatore(
    etichetta: String,
    valore: Long,
    minimo: Long = 1,
    massimo: Long = 365,
    passo: (Long) -> Long = ::passo,
    formato: (Long) -> String = { it.toString() },
    onCambia: (Long) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            etichetta,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = { onCambia((valore - passo(valore)).coerceAtLeast(minimo)) },
                enabled = valore > minimo,
            ) { Text("−") }
            Text(
                formato(valore),
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
            )
            TextButton(
                onClick = { onCambia((valore + passo(valore)).coerceAtMost(massimo)) },
                enabled = valore < massimo,
            ) { Text("+") }
        }
    }
}

/** A cinque giorni si va di uno, a novanta di cinque: sotto e' fastidioso. */
private fun passo(valore: Long): Long = if (valore >= 30) 5 else 1

/**
 * Una scelta fra tante: a sinistra la domanda, a destra la risposta di adesso,
 * e il resto in un menu che si apre solo se serve.
 *
 * [compatta] la rimpicciolisce per quando sta dentro un'altra scheda - le
 * regolazioni di un avviso - dove una riga alta come le altre farebbe sembrare
 * la sotto-domanda importante quanto la domanda.
 */
@Composable
private fun <T> RigaTendina(
    etichetta: String,
    scelto: T,
    voci: List<T>,
    nome: (T) -> String,
    onScegli: (T) -> Unit,
    nota: String? = null,
    tinta: (T) -> Color? = { null },
    compatta: Boolean = false,
) {
    var aperto by remember { mutableStateOf(false) }

    Row(
        Modifier.fillMaxWidth().clickable { aperto = true }.padding(
            horizontal = if (compatta) 0.dp else 14.dp,
            vertical = if (compatta) 6.dp else 14.dp,
        ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                etichetta,
                style = if (compatta) MaterialTheme.typography.bodySmall
                else MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (nota != null) {
                Text(
                    nota,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(10.dp))

        Box {
            // La risposta si ferma prima di mangiarsi la domanda: senza un
            // limite, una voce lunga schiaccia l'etichetta a sinistra in una
            // colonna di una lettera per riga.
            Row(
                Modifier.widthIn(max = 180.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tinta(scelto)?.let { colore ->
                    Box(Modifier.size(16.dp).clip(CircleShape).background(colore))
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    nome(scelto),
                    Modifier.weight(1f, fill = false),
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                )
                Spacer(Modifier.width(6.dp))
                Text("▾", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // Il menu si limita in altezza: con trentatre giorni del mese
            // dentro, aperto tutto coprirebbe lo schermo e non si vedrebbe piu'
            // a quale domanda sta rispondendo.
            DropdownMenu(
                expanded = aperto,
                onDismissRequest = { aperto = false },
                modifier = Modifier.heightIn(max = 320.dp),
            ) {
                voci.forEach { voce ->
                    val attiva = voce == scelto
                    DropdownMenuItem(
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                tinta(voce)?.let { colore ->
                                    Box(Modifier.size(16.dp).clip(CircleShape).background(colore))
                                    Spacer(Modifier.width(10.dp))
                                }
                                Text(
                                    nome(voce),
                                    fontWeight = if (attiva) FontWeight.Bold else FontWeight.Normal,
                                    color = if (attiva) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        },
                        onClick = { aperto = false; onScegli(voce) },
                    )
                }
            }
        }
    }
}

/** Il conto proposto sui movimenti nuovi, oppure nessuno. */
@Composable
private fun SceltaConto(gruppi: List<it.mybudget.core.account.AccountGroup>, scelto: String?, onScegli: (String?) -> Unit) {
    val conti = remember(gruppi) { gruppi.flatMap { it.accounts } }
    val nome = conti.firstOrNull { it.id == scelto }?.name ?: "Nessuno"
    var aperto by remember { mutableStateOf(false) }

    Row(
        Modifier.fillMaxWidth().clickable { aperto = true }.padding(14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text("Conto di un movimento nuovo", fontWeight = FontWeight.Medium)
            Text(
                "Proposto aprendo il +, e si può sempre cambiare; su “Nessuno” lo scegli ogni volta.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(nome, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(4.dp))
            Text("▾", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    if (aperto) {
        AlertDialog(
            onDismissRequest = { aperto = false },
            title = { Text("Conto predefinito") },
            text = {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    item {
                        Card(
                            Modifier.fillMaxWidth().padding(vertical = 3.dp).clickable {
                                onScegli(null)
                                aperto = false
                            }
                        ) {
                            Text(
                                "Nessuno (scegli ogni volta)",
                                Modifier.padding(14.dp),
                                fontWeight = if (scelto == null) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                    gruppi.forEach { gruppo ->
                        item(key = "tipo-${gruppo.typeId}") {
                            Text(
                                gruppo.typeName.uppercase(),
                                Modifier.padding(top = 12.dp, bottom = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        items(gruppo.accounts, key = { it.id }) { conto ->
                            val selezionato = conto.id == scelto
                            val tinta = coloreDaHex(conto.color) ?: MaterialTheme.colorScheme.primary
                            Card(
                                Modifier.fillMaxWidth().padding(vertical = 3.dp).clickable {
                                    onScegli(conto.id)
                                    aperto = false
                                }
                            ) {
                                Row(
                                    Modifier.padding(12.dp).fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        Modifier.weight(1f).padding(end = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        PallinoConto(conto.icon, tinta)
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            conto.name,
                                            fontWeight = if (selezionato) FontWeight.Bold else FontWeight.Normal,
                                        )
                                    }
                                    Text(
                                        importo(conto.balance, conto.currency, if (conto.currency == "EUR") "€" else conto.currency),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (conto.balance < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { aperto = false }) { Text("Chiudi") }
            },
        )
    }
}

/** Una delle due destinazioni dello svuotamento, dentro il dialogo. */
@Composable
private fun ScegliDove(
    titolo: String,
    nota: String,
    scelto: Boolean,
    abilitato: Boolean,
    onScegli: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .clickable(enabled = abilitato, onClick = onScegli)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        RadioButton(selected = scelto, onClick = onScegli, enabled = abilitato)
        Spacer(Modifier.width(4.dp))
        Column(Modifier.weight(1f).padding(top = 12.dp)) {
            Text(
                titolo,
                fontWeight = FontWeight.Medium,
                color = if (abilitato) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                nota,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Sezione(titolo: String) {
    Text(
        titolo,
        Modifier.padding(bottom = 6.dp),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
    )
}

/** Gli avvisi raggruppati per argomento, nella pagina Notifiche. */
private val GRUPPI_AVVISI = listOf(
    "Promemoria" to setOf(
        NotificationKind.DAILY_REMINDER, NotificationKind.INACTIVITY,
        NotificationKind.CASH_COUNT, NotificationKind.VALUATION_DUE,
    ),
    "Scadenze e crediti" to setOf(
        NotificationKind.RECURRENCE_DUE, NotificationKind.STALE_CLAIM, NotificationKind.DORMANT_GIFT_CARD,
    ),
    "Budget e saldi" to setOf(
        NotificationKind.BUDGET_ALERT, NotificationKind.LOW_BALANCE, NotificationKind.OUTLIER_AMOUNT,
    ),
    "Riepiloghi" to setOf(NotificationKind.PERIOD_SUMMARY),
)
