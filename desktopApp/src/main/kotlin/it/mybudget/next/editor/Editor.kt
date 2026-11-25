package it.mybudget.next.editor

import it.mybudget.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.mybudget.core.category.CategoryDraft
import it.mybudget.core.category.CategoryNode
import it.mybudget.core.category.CategoryResult
import it.mybudget.core.category.TagDraft
import it.mybudget.core.category.TagNode
import it.mybudget.core.claim.ClaimResult
import it.mybudget.core.claim.PersonDraft
import it.mybudget.core.claim.PersonNode
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.model.TxnKind
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.NoteSuggestion
import it.mybudget.next.Contenitore
import it.mybudget.next.dati.Riga
import it.mybudget.core.txn.Modello
import it.mybudget.core.txn.TemplateDraft
import it.mybudget.next.ui.DialogoConfermaUscita
import it.mybudget.next.ui.DialogoTesto
import it.mybudget.next.ui.DialogoCalendario
import it.mybudget.next.ui.SelettoreCategoria
import it.mybudget.next.ui.SelettoreConto
import it.mybudget.next.ui.SelettoreTag
import it.mybudget.next.ui.SelettoreValuta
import it.mybudget.ui.dataEstesa
import it.mybudget.ui.importo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

/** Le finestre di scelta che l'editor può avere aperte, una alla volta. */
private sealed interface Dialogo {
    /** 0 = conto di partenza, 1 = arrivo di un giroconto, da 100 in su = conti di una spesa divisa. */
    data class Conto(val indice: Int) : Dialogo
    data object Categoria : Dialogo
    data object Valuta : Dialogo
    data object Data : Dialogo
    data object Tag : Dialogo
    data object CorreggiBase : Dialogo
    data object CorreggiArrivo : Dialogo
    data object Persona : Dialogo
    data object ConfermaElimina : Dialogo
    data object ConfermaUscita : Dialogo
    data class Voce(val indice: Int?, val voce: LineDraft) : Dialogo
}

/**
 * Inserimento e modifica di un movimento, pensato per la tastiera: l'importo
 * accetta un'espressione ("12,50+8"), Invio salva, Esc chiude.
 *
 * Tutto quello che serve si legge una volta sola all'apertura, fuori dal
 * thread dell'interfaccia; salvare avviene fuori dal thread dell'interfaccia
 * e al ritorno ricarica lo store, così le altre schermate si aggiornano.
 */
@Composable
fun Editor(
    contenitore: Contenitore,
    txnId: String?,
    tipoProposto: TxnKind,
    dataProposta: LocalDate,
    onChiudi: () -> Unit,
    /** Avvisa chi sta sopra se c'è qualcosa da perdere chiudendo la finestra dalla X. */
    onModificato: (Boolean) -> Unit = {},
) {
    val dati by produceState<DatiEditor?>(null, txnId) { value = caricaDatiEditor(contenitore, txnId) }
    val pronti = dati
    if (pronti == null) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val stato = remember(pronti) { EditorStato(pronti, contenitore.tassi, tipoProposto, dataProposta) }
    ModuloEditor(contenitore, stato, onChiudi, onModificato)
}

@Composable
private fun ModuloEditor(
    c: Contenitore,
    stato: EditorStato,
    onChiudi: () -> Unit,
    onModificato: (Boolean) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var dialogo by remember { mutableStateOf<Dialogo?>(null) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }
    var inSalvataggio by remember { mutableStateOf(false) }
    val esistente = stato.esistente

    // I tassi si rileggono solo quando cambia qualcosa che li riguarda.
    LaunchedEffect(
        stato.valuta, stato.data, stato.contoId, stato.contoDestinazione, stato.tipo, stato.voci, stato.ripartizioneConti,
    ) { stato.aggiornaTassi() }

    val modificato = stato.modificato
    LaunchedEffect(modificato) { onModificato(modificato) }
    DisposableEffect(Unit) { onDispose { onModificato(false) } }

    // I suggerimenti dalla nota: la lettura parte dopo un attimo che si è
    // smesso di scrivere, e fuori dal thread dell'interfaccia. Prima partiva
    // a ogni tasto, sul thread dell'interfaccia.
    val suggerimenti by produceState(emptyList<NoteSuggestion>(), stato.nota, stato.tipo) {
        if (stato.nota.length < 2) {
            value = emptyList()
        } else {
            delay(150)
            value = withContext(Dispatchers.IO) { c.suggerimenti.notes(stato.nota, stato.tipo, limite = 5) }
        }
    }

    fun chiudiVerificando() { if (stato.modificato) dialogo = Dialogo.ConfermaUscita else onChiudi() }

    // I modelli: solo su un movimento nuovo, come su Android.
    var revisioneModelli by remember { mutableStateOf(0) }
    val modelli = rememberCaricato(revisioneModelli, iniziale = emptyList<Modello>()) {
        if (esistente == null) c.modelli.modelli() else emptyList()
    }
    var modelloDaEliminare by remember { mutableStateOf<Modello?>(null) }
    var salvaModello by remember { mutableStateOf(false) }

    if (salvaModello) {
        DialogoTesto(
            titolo = "Salva come modello", etichetta = "Nome", conferma = "Salva",
            iniziale = stato.nota,
            onAnnulla = { salvaModello = false },
            onConferma = { nome ->
                if (nome.isBlank()) listOf("Serve un nome.") else {
                    val draft = TemplateDraft(
                        name = nome, kind = stato.tipo, note = stato.nota.ifBlank { null },
                        accountId = stato.contoId, toAccountId = stato.contoDestinazione,
                        categoryId = stato.categoriaId,
                        amount = stato.importoLetto()?.takeIf { it > 0 },
                    )
                    scope.launch {
                        withContext(Dispatchers.IO) { c.modelli.salva(draft) }
                        c.store.invalida()
                        revisioneModelli++
                    }
                    salvaModello = false
                    emptyList()
                }
            },
        )
    }
    modelloDaEliminare?.let { m ->
        DialogoEliminaModello(
            modello = m,
            onConferma = {
                modelloDaEliminare = null
                scope.launch {
                    withContext(Dispatchers.IO) { c.modelli.elimina(m.id) }
                    c.store.invalida()
                    revisioneModelli++
                }
            },
            onAnnulla = { modelloDaEliminare = null },
        )
    }

    fun salva() {
        if (inSalvataggio) return
        // La bozza si costruisce qui, sul thread dell'interfaccia, dove lo
        // stato è coerente; la scrittura va altrove.
        val richiesta = stato.richiesta()
        val modello = stato.modelloApplicato
        inSalvataggio = true
        scope.launch {
            val guai = withContext(Dispatchers.IO) {
                scrivi(c, richiesta).also { if (it.isEmpty()) modello?.let(c.modelli::usa) }
            }
            inSalvataggio = false
            if (guai.isEmpty()) {
                c.store.invalida()
                onChiudi()
            } else problemi = guai
        }
    }

    fun elimina() {
        val id = esistente?.id ?: return
        scope.launch {
            withContext(Dispatchers.IO) { c.transazioni.delete(id) }
            c.store.invalida()
            onChiudi()
        }
    }

    // ---------------------------------------------------------- dialoghi
    when (val d = dialogo) {
        null -> Unit

        is Dialogo.Conto -> SelettoreConto(
            gruppi = stato.dati.gruppiConti,
            escluso = if (stato.tipo != TxnKind.TRANSFER) null else if (d.indice == 0) stato.contoDestinazione else stato.contoId,
            titolo = when {
                d.indice >= 100 -> "Conto per la spesa"
                stato.tipo != TxnKind.TRANSFER -> "Conto"
                d.indice == 0 -> "Conto di partenza"
                else -> "Conto di arrivo"
            },
            onChiudi = { dialogo = null },
            onScegli = { scelta ->
                when {
                    d.indice >= 100 -> {
                        val i = d.indice - 100
                        stato.ripartizioneConti = stato.ripartizioneConti.mapIndexed { n, cq -> if (n == i) cq.copy(contoId = scelta.id) else cq }
                    }
                    d.indice == 0 -> stato.contoCambiato(scelta)
                    else -> stato.contoDestinazione = scelta.id
                }
                dialogo = null
            },
        )

        Dialogo.Categoria -> SelettoreCategoria(
            albero = stato.albero,
            quanti = 0,
            onChiudi = { dialogo = null },
            onScegli = { stato.categoriaId = it.id; dialogo = null },
            onCrea = { nome, parentId ->
                val genere = if (stato.tipo == TxnKind.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
                when (val esito = c.categorie.createCategory(CategoryDraft(name = nome, kind = genere, parentId = parentId))) {
                    is CategoryResult.Saved -> {
                        val albero = c.categorie.tree(genere, includeArchived = false)
                        if (genere == CategoryKind.INCOME) stato.alberoEntrata = albero else stato.alberoSpesa = albero
                        c.store.invalida()
                        EditorStato.trovaCategoria(albero, esito.id) to emptyList<String>()
                    }
                    is CategoryResult.Invalid -> null to esito.problems
                }
            },
        )

        Dialogo.Valuta -> SelettoreValuta(
            valute = stato.dati.valute,
            onChiudi = { dialogo = null },
            onScegli = {
                stato.valuta = it; stato.valutaManuale = true; stato.baseManuale = null; stato.arrivoManuale = null
                dialogo = null
            },
        )

        Dialogo.Data -> DialogoCalendario(
            iniziale = stato.data,
            onAnnulla = { dialogo = null },
            onScelta = { stato.data = it; dialogo = null },
        )

        Dialogo.Tag -> SelettoreTag(
            tutti = stato.tutteLeEtichette,
            scelti = stato.tagScelti,
            onChiudi = { dialogo = null },
            onConferma = { stato.tagScelti = it; dialogo = null },
            onCrea = { nome ->
                when (val esito = c.categorie.createTag(TagDraft(name = nome))) {
                    is CategoryResult.Saved -> TagNode(esito.id, nome, null, false, 0).also { stato.aggiungiTag(it) } to emptyList<String>()
                    is CategoryResult.Invalid -> null to esito.problems
                }
            },
        )

        Dialogo.CorreggiBase -> DialogoTesto(
            titolo = "Importo in ${stato.valutaBase}", etichetta = "Importo", conferma = "Correggi",
            iniziale = stato.baseManuale ?: stato.baseAutomatica(stato.importoCorrente())
                ?.let { EditorStato.importoDa(it, stato.valutaBase, stato.dati.decimali(stato.valutaBase)) }.orEmpty(),
            onAnnulla = { dialogo = null },
            onConferma = { t -> stato.baseManuale = t.ifBlank { null }; dialogo = null; emptyList() },
        )

        Dialogo.CorreggiArrivo -> {
            val valutaArrivo = stato.arrivoScelto?.currency ?: stato.valuta
            DialogoTesto(
                titolo = "Arrivato in $valutaArrivo", etichetta = "Importo", conferma = "Correggi",
                iniziale = stato.arrivoManuale ?: stato.importoArrivo()
                    ?.let { EditorStato.importoDa(it, valutaArrivo, stato.dati.decimali(valutaArrivo)) }.orEmpty(),
                onAnnulla = { dialogo = null },
                onConferma = { t -> stato.arrivoManuale = t.ifBlank { null }; dialogo = null; emptyList() },
            )
        }

        Dialogo.Persona -> DialogoTesto(
            titolo = "Chi ti deve indietro", etichetta = "Nome", conferma = "Aggiungi",
            onAnnulla = { dialogo = null },
            onConferma = { nome ->
                when (val esito = c.claims.createPerson(PersonDraft(name = nome))) {
                    is ClaimResult.Saved -> {
                        stato.aggiungiPersona(PersonNode(esito.id, nome.trim(), null, null, false, 0, 0, 0))
                        dialogo = null
                        emptyList()
                    }
                    is ClaimResult.Invalid -> esito.problems
                }
            },
        )

        Dialogo.ConfermaElimina -> AlertDialog(
            onDismissRequest = { dialogo = null },
            title = { Text("Eliminare il movimento?") },
            text = { Text("Sparisce dagli elenchi e dai totali. L'operazione non si annulla.") },
            confirmButton = { TextButton(onClick = { dialogo = null; elimina() }) { Text("Elimina") } },
            dismissButton = { TextButton(onClick = { dialogo = null }) { Text("Annulla") } },
        )

        Dialogo.ConfermaUscita -> DialogoConfermaUscita(
            onScarta = { dialogo = null; onChiudi() },
            onAnnulla = { dialogo = null },
        )

        is Dialogo.Voce -> DialogoVoce(
            voce = d.voce,
            gruppiConti = stato.dati.gruppiConti,
            albero = stato.albero,
            decimali = stato.dati.decimali(d.voce.currency),
            entrata = stato.tipo == TxnKind.INCOME,
            onAnnulla = { dialogo = null },
            onElimina = d.indice?.let { i -> { stato.voci = stato.voci.filterIndexed { n, _ -> n != i }; dialogo = null } },
            onConferma = { nuova ->
                stato.voci = if (d.indice == null) stato.voci + nuova else stato.voci.mapIndexed { n, v -> if (n == d.indice) nuova else v }
                dialogo = null
            },
        )
    }

    // -------------------------------------------------------------- modulo
    Surface(
        Modifier.fillMaxSize().onPreviewKeyEvent { evento ->
            when {
                dialogo != null || evento.type != KeyEventType.KeyDown -> false
                evento.key == Key.Enter -> { salva(); true }
                evento.key == Key.Escape -> { chiudiVerificando(); true }
                else -> false
            }
        },
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { chiudiVerificando() }) { Text("Annulla") }
                Text(
                    if (esistente == null) "Nuovo movimento" else "Modifica movimento",
                    Modifier.weight(1f).padding(start = 8.dp),
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                )
                if (esistente != null) TextButton(onClick = { dialogo = Dialogo.ConfermaElimina }) { Text("Elimina", color = MaterialTheme.colorScheme.error) }
                else TextButton(onClick = { salvaModello = true }) { Text("Salva come modello") }
                Button(onClick = ::salva, enabled = !inSalvataggio) {
                    Text(if (esistente == null) "Salva" else "Salva modifiche")
                }
            }
            HorizontalDivider()

            val righe by c.store.snapshot.collectAsState()
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                if (maxWidth >= 900.dp) {
                    // Schermo largo: a sinistra il movimento, a destra quello che serve solo a volte.
                    Row(Modifier.widthIn(max = 1240.dp).fillMaxSize().padding(horizontal = 28.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                        Column(Modifier.weight(1.1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 24.dp)) {
                            FilaModelli(modelli = modelli, onApplica = stato::applicaModello, onElimina = { modelloDaEliminare = it }, modifier = Modifier.padding(bottom = 16.dp))
                            CampiPrincipali(stato, suggerimenti) { dialogo = it }
                            RiquadroProblemi(problemi)
                            Spacer(Modifier.height(12.dp))
                            Text("Invio salva, Esc chiude.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 24.dp)) {
                            CampiAggiuntivi(stato) { dialogo = it }
                            UltimiSimili(stato, righe.righe)
                        }
                    }
                } else {
                    Column(Modifier.widthIn(max = 620.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(28.dp)) {
                        FilaModelli(modelli = modelli, onApplica = stato::applicaModello, onElimina = { modelloDaEliminare = it }, modifier = Modifier.padding(bottom = 16.dp))
                        CampiPrincipali(stato, suggerimenti) { dialogo = it }
                        Spacer(Modifier.height(16.dp))
                        CampiAggiuntivi(stato) { dialogo = it }
                        RiquadroProblemi(problemi)
                    }
                }
            }
        }
    }
}

/** Quello che serve a ogni movimento: tipo, importo, conto, categoria, data, tag, nota. */
@Composable
private fun CampiPrincipali(
    stato: EditorStato,
    suggerimenti: List<NoteSuggestion>,
    onDialogo: (Dialogo) -> Unit,
) {
    val dati = stato.dati

    // ---- tipo
    Row(Modifier.fillMaxWidth()) {
        listOf(TxnKind.EXPENSE to "Spesa", TxnKind.INCOME to "Entrata", TxnKind.TRANSFER to "Giroconto").forEach { (k, etichetta) ->
            SchedaTipo(etichetta, stato.tipo == k, Modifier.weight(1f)) { stato.tipoCambiato(k) }
        }
    }

    // ---- importo
    Spacer(Modifier.height(20.dp))
    OutlinedTextField(
        value = stato.importoTesto, onValueChange = { stato.importoTesto = it },
        label = { Text("Importo") }, placeholder = { Text("12,50 oppure 12,50+8") },
        singleLine = true, modifier = Modifier.fillMaxWidth(), textStyle = MaterialTheme.typography.headlineSmall,
    )
    if (stato.importoTesto.isNotBlank() && stato.importoLetto() == null) {
        Text("Espressione non riconosciuta.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
    }

    // Quanto muove davvero il conto, quando si digita in un'altra valuta.
    stato.importoSulConto()?.let { (valore, valutaConto) ->
        Spacer(Modifier.height(6.dp))
        Text(
            "= ${importo(valore, valutaConto, valutaConto, dati.decimali(valutaConto))} sul conto",
            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary,
        )
    }

    if (stato.valuta != stato.valutaBase) {
        Spacer(Modifier.height(6.dp))
        val base = stato.baseEffettiva(stato.importoCorrente())
        Row(Modifier.fillMaxWidth().clickable { onDialogo(Dialogo.CorreggiBase) }, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                if (stato.tassoRiferimento == null && stato.baseManuale == null) "Nessun tasso: corretto a mano"
                else "≈ ${importo(base, stato.valutaBase, stato.valutaBase, dati.decimali(stato.valutaBase))}" +
                    if (stato.baseManuale != null) " · corretto a mano" else "",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
            )
            Text("Correggi", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
    val arrivo = stato.arrivoScelto
    if (stato.tipo == TxnKind.TRANSFER && arrivo != null && arrivo.currency != stato.valuta) {
        Spacer(Modifier.height(6.dp))
        val importoArrivo = stato.importoArrivo()
        Row(Modifier.fillMaxWidth().clickable { onDialogo(Dialogo.CorreggiArrivo) }, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                if (importoArrivo == null) "Nessun tasso per ${arrivo.currency}: scrivi tu quanto arriva"
                else "Arrivano ${importo(importoArrivo, arrivo.currency, arrivo.currency, dati.decimali(arrivo.currency))}" +
                    if (stato.arrivoManuale != null) " · corretto a mano" else "",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
            )
            Text("Correggi", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
    }

    // ---- conto, valuta, categoria, data, tag
    Spacer(Modifier.height(16.dp))
    Card(Modifier.fillMaxWidth()) {
        Column {
            if (stato.tipo == TxnKind.EXPENSE && stato.ripartizioneConti.size > 1) {
                SezioneMultiConto(stato) { onDialogo(Dialogo.Conto(100 + it)) }
            } else {
                CampoScelta(if (stato.tipo == TxnKind.TRANSFER) "Da" else "Conto", stato.contoScelto?.name) { onDialogo(Dialogo.Conto(0)) }
                if (stato.tipo == TxnKind.EXPENSE) {
                    TextButton(
                        onClick = {
                            val gia = stato.contoId
                            val altro = stato.conti.firstOrNull { it.id != gia }?.id
                            stato.ripartizioneConti = listOf(ContoQuota(gia, null), ContoQuota(altro, null))
                        },
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp),
                    ) { Text("+ Paga con più conti", style = MaterialTheme.typography.labelSmall) }
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 14.dp))
            CampoScelta("Valuta", stato.valuta) { onDialogo(Dialogo.Valuta) }
            HorizontalDivider(Modifier.padding(horizontal = 14.dp))
            if (stato.tipo == TxnKind.TRANSFER) {
                CampoScelta("A", stato.arrivoScelto?.name) { onDialogo(Dialogo.Conto(1)) }
            } else {
                CampoScelta("Categoria", stato.categoria(stato.categoriaId)?.name) { onDialogo(Dialogo.Categoria) }
            }
            HorizontalDivider(Modifier.padding(horizontal = 14.dp))
            CampoScelta("Data", dataEstesa(stato.data)) { onDialogo(Dialogo.Data) }
            HorizontalDivider(Modifier.padding(horizontal = 14.dp))
            CampoScelta(
                "Tag",
                if (stato.tagScelti.isEmpty()) null
                else stato.tutteLeEtichette.filter { it.id in stato.tagScelti }.joinToString(", ") { it.name },
                valoreVuoto = "Nessuno",
            ) { onDialogo(Dialogo.Tag) }
        }
    }

    // ---- nota e suggerimenti
    Spacer(Modifier.height(14.dp))
    OutlinedTextField(
        value = stato.nota, onValueChange = { stato.nota = it }, label = { Text("Nota") },
        singleLine = true, modifier = Modifier.fillMaxWidth(),
    )
    suggerimenti.forEach { s ->
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp).clickable {
                stato.nota = s.note
                s.categoryId?.let { stato.categoriaId = it }
                s.accountId?.let { id -> stato.conti.firstOrNull { it.id == id }?.let(stato::contoCambiato) }
            },
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(s.note, style = MaterialTheme.typography.bodySmall)
            Text("usata ${s.uses} volte", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

}

/** Quello che serve solo a volte: voci in più, rimborsi, crediti da chiudere. */
@Composable
private fun CampiAggiuntivi(stato: EditorStato, onDialogo: (Dialogo) -> Unit) {
    val dati = stato.dati
    // ---- voci in più
    if (stato.tipo != TxnKind.TRANSFER) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Voci in più", fontWeight = FontWeight.Medium)
            TextButton(onClick = {
                onDialogo(Dialogo.Voce(null, LineDraft(accountId = stato.contoId.orEmpty(), categoryId = stato.categoriaId, amount = 0, currency = stato.valuta)))
            }) { Text("+ Aggiungi voce") }
        }
        stato.voci.forEachIndexed { i, v ->
            val contoVoce = stato.conti.firstOrNull { it.id == v.accountId }
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { onDialogo(Dialogo.Voce(i, v)) }) {
                Row(Modifier.padding(12.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text(stato.categoria(v.categoryId)?.name ?: "Senza categoria", fontWeight = FontWeight.Medium)
                        Text(
                            "${contoVoce?.name ?: "Senza conto"} · ${v.note?.takeIf { it.isNotBlank() } ?: "senza nota"}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        importo(v.amount, v.currency, v.currency, dati.decimali(v.currency)),
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }

    // ---- le spese che questa entrata rimborsa
    if (dati.rimborsate.isNotEmpty()) {
        Spacer(Modifier.height(16.dp))
        Text("Rimborsa", fontWeight = FontWeight.Medium)
        dati.rimborsate.forEach { r ->
            Text("${r.claim.personName} · ${importo(r.amount)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    // ---- da farsi rimborsare (spesa) o crediti da chiudere (entrata)
    if (stato.tipo == TxnKind.EXPENSE) {
        Spacer(Modifier.height(16.dp))
        SchedaRimborso(
            stato = stato.rimborso,
            persone = stato.persone,
            importoSpesa = stato.importoCorrente(),
            onCambia = { stato.rimborso = it },
            onNuovaPersona = { onDialogo(Dialogo.Persona) },
        )
    }
    val daScegliere = remember(dati) {
        val gia = dati.rimborsate.map { it.claim.id }.toSet()
        dati.creditiAperti.filterNot { it.id in gia }
    }
    if (stato.tipo == TxnKind.INCOME && daScegliere.isNotEmpty()) {
        Spacer(Modifier.height(16.dp))
        SchedaSaldature(
            aperti = daScegliere, scelti = stato.saldature,
            importoEntrata = stato.importoCorrente() + stato.voci.sumOf { kotlin.math.abs(it.amount) },
            onCambia = { stato.saldature = it },
        )
    }

}

@Composable
private fun RiquadroProblemi(problemi: List<String>) {
    if (problemi.isEmpty()) return
    Spacer(Modifier.height(16.dp))
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.errorContainer).padding(12.dp)) {
        Text(problemi.joinToString("\n"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
    }
}

/**
 * Gli ultimi movimenti che somigliano a quello che si sta scrivendo: stessa
 * categoria se è scelta, altrimenti la nota, altrimenti lo stesso conto.
 * Un clic ne riprende nota, categoria e conto, non l'importo.
 */
@Composable
private fun UltimiSimili(stato: EditorStato, righe: List<Riga>) {
    val categoria = stato.categoriaId
    val nota = stato.nota.trim()
    val simili = remember(righe, stato.tipo, categoria, nota, stato.contoId) {
        val stessoTipo = righe.asSequence().filter { it.kind == stato.tipo && it.txnId != stato.esistente?.id }
        when {
            categoria != null -> stessoTipo.filter { it.categoryId == categoria }
            nota.length >= 2 -> stessoTipo.filter { it.note?.contains(nota, ignoreCase = true) == true }
            stato.contoId != null -> stessoTipo.filter { it.accountId == stato.contoId }
            else -> stessoTipo
        }.distinctBy { it.txnId }.take(6).toList()
    }
    if (simili.isEmpty()) return
    Spacer(Modifier.height(24.dp))
    Text(
        when {
            categoria != null -> "Ultimi in ${stato.categoria(categoria)?.name ?: "questa categoria"}"
            nota.length >= 2 -> "Ultimi con questa nota"
            else -> "Ultimi movimenti"
        },
        fontWeight = FontWeight.Medium,
    )
    Spacer(Modifier.height(6.dp))
    Card(Modifier.fillMaxWidth()) {
        simili.forEachIndexed { i, r ->
            if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 14.dp))
            Row(
                Modifier.fillMaxWidth().clickable {
                    r.note?.let { stato.nota = it }
                    if (stato.tipo != TxnKind.TRANSFER) r.categoryId?.let { stato.categoriaId = it }
                    stato.conti.firstOrNull { it.id == r.accountId }?.let(stato::contoCambiato)
                }.padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(r.note?.ifBlank { null } ?: "(senza nota)", maxLines = 1)
                    Text(
                        dataItaliana(r.date) + (stato.categoria(r.categoryId)?.name?.let { " · $it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                    )
                }
                Text(importo(r.amount, r.currency, r.currency, stato.dati.decimali(r.currency)), fontWeight = FontWeight.Medium)
            }
        }
    }
}
