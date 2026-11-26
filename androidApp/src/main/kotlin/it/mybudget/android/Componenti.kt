package it.mybudget.android

import it.mybudget.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import it.mybudget.core.category.CategoryNode
import it.mybudget.core.cercando

/**
 * I pezzi di interfaccia che compaiono in piu' schermate.
 *
 * Stanno insieme perche' un pallino colorato disegnato in tre modi diversi in
 * tre schermate si nota, e perche' la tavolozza dei colori deve essere una
 * sola: due elenchi di esadecimali che divergono nel tempo sono un modo lento
 * di rompere l'aspetto dell'app.
 */


/** L'icona di un conto nel suo cerchietto, o un pallino del suo colore. */
@Composable
fun PallinoConto(icona: String?, tinta: Color, dimensione: Int = 30) {
    IconaTonda(icona, tinta, dimensione)
}

/** L'icona di una categoria nel suo cerchietto, o un pallino del suo colore. */
@Composable
fun IconaCategoria(icona: String?, tinta: Color, dimensione: Int = 30) {
    IconaTonda(icona, tinta, dimensione)
}

@Composable
private fun IconaTonda(icona: String?, tinta: Color, dimensione: Int) {
    val glifo = glifoIcona(icona)
    if (glifo != null) {
        Box(
            Modifier.size(dimensione.dp).clip(CircleShape).background(tinta.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) { Text(glifo) }
    } else {
        Box(Modifier.size(dimensione.dp), Alignment.Center) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(tinta))
        }
    }
}

/** Un cerchietto di colore da scegliere. Nullo e' "nessun colore". */
@Composable
fun Pastiglia(hex: String?, selezionato: Boolean, onClick: () -> Unit) {
    val tinta = coloreDaHex(hex) ?: MaterialTheme.colorScheme.surfaceVariant
    Box(
        Modifier.size(34.dp).clip(CircleShape).background(tinta)
            .border(
                width = if (selezionato) 3.dp else 1.dp,
                color = if (selezionato) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.outlineVariant,
                shape = CircleShape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (hex == null) Text("–", style = MaterialTheme.typography.labelMedium)
    }
}

/**
 * La fila dei colori, con "nessuno" davanti e in fondo il "+" per uno a
 * scelta. Un colore personalizzato già scelto compare in fila come gli altri.
 * Si salva sempre come "#RRGGBB", lo stesso formato dei predefiniti e di
 * Firestore: Windows e le versioni vecchie lo leggono senza saperne niente.
 */
@Composable
fun TavolozzaColori(scelto: String?, onScegli: (String?) -> Unit) {
    var personalizza by remember { mutableStateOf(false) }
    val fuoriTavolozza = scelto?.takeIf { s -> COLORI.none { it.equals(s, ignoreCase = true) } }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Pastiglia(null, scelto == null) { onScegli(null) }
        COLORI.forEach { hex -> Pastiglia(hex, scelto.equals(hex, ignoreCase = true)) { onScegli(hex) } }
        if (fuoriTavolozza != null) Pastiglia(fuoriTavolozza, true) { personalizza = true }
        Box(
            Modifier.size(34.dp).clip(CircleShape)
                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                .clickable { personalizza = true },
            contentAlignment = Alignment.Center,
        ) { Text("+", style = MaterialTheme.typography.titleMedium) }
    }
    if (personalizza) {
        DialogoColore(
            iniziale = scelto ?: COLORI.first(),
            onAnnulla = { personalizza = false },
            onConferma = { personalizza = false; onScegli(it) },
        )
    }
}

/** Tinta, saturazione e luminosità con tre cursori, oppure il codice esadecimale scritto a mano. */
@Composable
private fun DialogoColore(iniziale: String, onAnnulla: () -> Unit, onConferma: (String) -> Unit) {
    val hsv = remember {
        FloatArray(3).also { android.graphics.Color.colorToHSV((coloreDaHex(iniziale) ?: Color.Gray).toArgb(), it) }
    }
    var tinta by remember { mutableStateOf(hsv[0]) }
    var saturazione by remember { mutableStateOf(hsv[1]) }
    var luminosita by remember { mutableStateOf(hsv[2]) }
    val colore = Color.hsv(tinta, saturazione, luminosita)
    val hex = "#%06X".format(colore.toArgb() and 0xFFFFFF)
    var scritto by remember(hex) { mutableStateOf(hex) }

    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text("Colore personalizzato") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.fillMaxWidth().height(48.dp).clip(MaterialTheme.shapes.medium).background(colore))
                Text("Tinta", style = MaterialTheme.typography.labelMedium)
                Slider(tinta, { tinta = it }, valueRange = 0f..359.9f)
                Text("Saturazione", style = MaterialTheme.typography.labelMedium)
                Slider(saturazione, { saturazione = it })
                Text("Luminosità", style = MaterialTheme.typography.labelMedium)
                Slider(luminosita, { luminosita = it })
                OutlinedTextField(
                    value = scritto,
                    onValueChange = { testo ->
                        scritto = testo
                        val pulito = testo.trim().removePrefix("#")
                        if (pulito.length == 6) coloreDaHex(pulito)?.let { c ->
                            val nuovo = FloatArray(3)
                            android.graphics.Color.colorToHSV(c.toArgb(), nuovo)
                            tinta = nuovo[0]; saturazione = nuovo[1]; luminosita = nuovo[2]
                        }
                    },
                    label = { Text("Codice (#RRGGBB)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onConferma(hex) }) { Text("Usa") } },
        dismissButton = { TextButton(onClick = onAnnulla) { Text("Annulla") } },
    )
}

/** La fila delle icone fra cui scegliere, con "nessuna" davanti. */
@Composable
fun SelettoreIcone(nomi: List<String>, scelta: String?, onScegli: (String?) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = scelta == null,
            onClick = { onScegli(null) },
            label = { Text("Nessuna") },
        )
        nomi.forEach { nome ->
            FilterChip(
                selected = scelta == nome,
                onClick = { onScegli(nome) },
                label = { Text(glifoIcona(nome).orEmpty()) },
            )
        }
    }
}

/** L'etichetta piccola sopra un gruppo di controlli. */
@Composable
fun Etichetta(testo: String) {
    Text(
        testo.uppercase(),
        Modifier.padding(top = 6.dp, bottom = 4.dp),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Una spunta con sotto la riga che spiega cosa cambia ad accenderla. */
@Composable
fun SpuntaConNota(titolo: String, nota: String, valore: Boolean, onCambia: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onCambia(!valore) }.padding(12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(titolo, style = MaterialTheme.typography.bodyMedium)
            Text(
                nota,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = valore, onCheckedChange = onCambia)
    }
}

/**
 * La casella per cercare in un elenco lungo.
 *
 * Una sola, condivisa: i posti dove si cerca una categoria sono tre, e tre
 * caselle scritte a mano diventano tre caselle diverse - una senza la crocetta
 * per svuotarla, una con il tasto invio sbagliato - alla prima correzione.
 */
@Composable
fun CasellaRicerca(
    valore: String,
    etichetta: String = "Cerca",
    onCambia: (String) -> Unit,
) {
    OutlinedTextField(
        value = valore,
        onValueChange = onCambia,
        label = { Text(etichetta) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        trailingIcon = {
            if (valore.isNotEmpty()) {
                TextButton(onClick = { onCambia("") }) { Text("✕") }
            }
        },
    )
}

/** Quello che si dice quando una ricerca non trova niente. */
@Composable
fun NessunRisultato(testo: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), Alignment.Center) {
        Text(
            testo,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Una categoria trovata cercando, con la famiglia in cui sta. */
data class CategoriaTrovata(val categoria: CategoryNode, val famiglia: CategoryNode?)

/**
 * Le categorie che si chiamano cosi', famiglie e figlie insieme.
 *
 * L'ordine e la tolleranza agli accenti stanno nel core, dove sono sotto test:
 * qui resta solo lo srotolamento dell'albero in un elenco piatto, perche' chi
 * cerca "farmacia" non sta pensando a dove sta dentro l'albero.
 */
fun cercaNellAlbero(albero: List<CategoryNode>, cerca: String): List<CategoriaTrovata> {
    val tutte = albero.flatMap { famiglia ->
        listOf(CategoriaTrovata(famiglia, null)) +
            famiglia.children.map { CategoriaTrovata(it, famiglia) }
    }
    return cercando(tutte, cerca) { it.categoria.name }
}

/**
 * Una riga di risultato: l'icona, il nome, e in quale famiglia sta.
 *
 * La famiglia si dice sempre, perche' "Farmacia" da solo non direbbe se e'
 * quella di Salute o di un'altra parte.
 */
@Composable
fun RigaCategoriaTrovata(
    trovata: CategoriaTrovata,
    selezionata: Boolean = false,
    onClick: () -> Unit,
) {
    val famiglia = trovata.famiglia
    val tinta = coloreDaHex(trovata.categoria.color ?: famiglia?.color)
        ?: MaterialTheme.colorScheme.primary

    Card(Modifier.fillMaxWidth().padding(vertical = 3.dp).clickable(onClick = onClick)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            IconaCategoria(trovata.categoria.icon ?: famiglia?.icon, tinta)
            Spacer(Modifier.size(12.dp))
            Column {
                Text(
                    trovata.categoria.name,
                    fontWeight = if (selezionata) FontWeight.Bold else FontWeight.Medium,
                )
                Text(
                    if (famiglia != null) "in ${famiglia.name}" else "famiglia",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * "Uscire senza salvare?" - la stessa domanda, ovunque nell'app si stia
 * modificando qualcosa e si prema indietro, Annulla, o si chiuda la finestra.
 *
 * Una sola volta invece che scritta a mano in ogni schermata: la frase deve
 * restare la stessa dappertutto, e un domani che cambia cambia in un posto solo.
 */
@Composable
fun DialogoConfermaUscita(onScarta: () -> Unit, onAnnulla: () -> Unit) {
    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text("Uscire senza salvare?") },
        text = { Text("Le modifiche fatte finora andranno perse.") },
        confirmButton = { TextButton(onClick = onScarta) { Text("Esci senza salvare") } },
        dismissButton = { TextButton(onClick = onAnnulla) { Text("Continua a modificare") } },
    )
}

/** Header stilizzato per raggruppare i movimenti per giorno con subtotale. */
@Composable
fun IntestazioneGiorno(
    epochDay: Long,
    oggi: kotlinx.datetime.LocalDate,
    subtotale: Long? = null,
    valuta: String = "EUR",
    simbolo: String = "€",
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 4.dp, start = 4.dp, end = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = etichettaGiornoIntelligente(epochDay, oggi),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )
        if (subtotale != null && subtotale != 0L) {
            Text(
                text = importoConSegno(subtotale, valuta, simbolo),
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = if (subtotale > 0) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
fun IntestazioneGiorno(
    data: kotlinx.datetime.LocalDate,
    oggi: kotlinx.datetime.LocalDate,
    subtotale: Long? = null,
    valuta: String = "EUR",
    simbolo: String = "€",
    modifier: Modifier = Modifier,
) {
    IntestazioneGiorno(
        epochDay = data.toEpochDays().toLong(),
        oggi = oggi,
        subtotale = subtotale,
        valuta = valuta,
        simbolo = simbolo,
        modifier = modifier,
    )
}

/** L'intestazione di una schermata che si apre sopra un'altra e si chiude. */
@Composable
fun IntestazioneSelettore(
    titolo: String,
    onChiudi: () -> Unit,
    etichettaChiudi: String = "Chiudi",
    /** Falso nelle sezioni a cui si arriva dalla barra in basso: lì non c'è un "indietro". */
    conIndietro: Boolean = true,
    azioni: @Composable () -> Unit = {},
) {
    Column {
        Spacer(Modifier.height(24.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (conIndietro) {
                IconButton(onClick = onChiudi) {
                    Icon(
                        Icons.Rounded.ArrowBack,
                        contentDescription = etichettaChiudi,
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Spacer(Modifier.width(4.dp))
            } else Spacer(Modifier.width(12.dp))
            Text(
                titolo,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            azioni()
        }
        Spacer(Modifier.height(4.dp))
    }
}

/**
 * La valuta da scegliere, cercabile: sono centocinquanta e scorrerle tutte
 * per trovare "corona norvegese" non e' praticabile. Usato sia nell'importo
 * di un movimento sia nella valuta di un conto - due schermate diverse che
 * cercano la stessa cosa nello stesso identico elenco.
 */
@Composable
fun SelettoreValuta(
    valute: List<it.mybudget.core.db.Currency>,
    selezionata: String,
    onScegli: (String) -> Unit,
    onChiudi: () -> Unit,
) {
    var cerca by remember { mutableStateOf("") }
    val trovate = remember(cerca, valute) {
        if (cerca.isBlank()) valute
        else valute.filter {
            it.code.contains(cerca, ignoreCase = true) || it.name.contains(cerca, ignoreCase = true)
        }
    }

    Surface(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            item {
                IntestazioneSelettore("Valuta", onChiudi)
                CasellaRicerca(cerca) { cerca = it }
                Spacer(Modifier.height(6.dp))
            }
            if (trovate.isEmpty()) {
                item { NessunRisultato("Nessuna valuta si chiama così.") }
            }
            items(trovate, key = { it.code }) { v ->
                Card(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp).clickable { onScegli(v.code) }
                ) {
                    Row(
                        Modifier.padding(14.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                v.code,
                                fontWeight = if (v.code == selezionata) FontWeight.Bold else FontWeight.Medium,
                            )
                            Text(
                                v.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        v.symbol?.let {
                            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

