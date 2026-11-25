package it.mybudget.next.ui

import androidx.compose.material.icons.rounded.Person
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import it.mybudget.core.sync.ConflictView
import it.mybudget.core.sync.RigaBloccata
import it.mybudget.next.sync.StatoSync

/** La prima schermata quando non si è dentro: accedere con Google, o andare avanti senza account. */
@Composable
fun SchermataAccesso(
    inCorso: Boolean,
    errore: String?,
    onAccedi: () -> Unit,
    onContinuaSenzaAccount: () -> Unit,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(400.dp)) {
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primary))
            Spacer(Modifier.height(28.dp))
            Text("MyBudget", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            Text(
                "Accedi con Google per ritrovare i tuoi conti anche sul telefono.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(32.dp))
            Button(onClick = onAccedi, enabled = !inCorso, modifier = Modifier.fillMaxWidth()) {
                if (inCorso) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Text("In attesa del browser")
                    }
                } else Text("Accedi con Google")
            }
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = onContinuaSenzaAccount, enabled = !inCorso) { Text("Continua senza account") }
            if (inCorso) {
                Spacer(Modifier.height(16.dp))
                Text(
                    "Si è aperta una scheda nel browser: completa lì l'accesso.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                )
            }
            if (errore != null) {
                Spacer(Modifier.height(20.dp))
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.errorContainer).padding(16.dp)) {
                    Text(errore, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
        }
    }
}

/**
 * Il blocco in fondo alla barra laterale: chi sei, come va la sincronizzazione,
 * e il pulsante per farla partire. Le righe ferme e i conflitti si guardano
 * toccando l'avviso.
 */
@Composable
fun PannelloAccount(
    email: String?,
    sync: StatoSync,
    onAccedi: () -> Unit,
    onEsci: () -> Unit,
    /** Barra ridotta alle icone: l'account diventa un'icona con un menu. */
    compatta: Boolean = false,
) {
    var mostraBloccate by remember { mutableStateOf(false) }
    var mostraConflitti by remember { mutableStateOf(false) }
    var conflittoAperto by remember { mutableStateOf<ConflictView?>(null) }

    if (mostraBloccate) DialogoBloccate(sync.bloccate, sync, onChiudi = { mostraBloccate = false })
    if (mostraConflitti) DialogoConflitti(sync.conflitti, onApri = { conflittoAperto = it }, onChiudi = { mostraConflitti = false })
    conflittoAperto?.let { c ->
        DialogoConflitto(
            c,
            onVisto = { sync.segnaVisto(c); conflittoAperto = null; if (sync.conflitti.size <= 1) mostraConflitti = false },
            onChiudi = { conflittoAperto = null },
        )
    }

    if (compatta) {
        var menu by remember { mutableStateOf(false) }
        val problemi = sync.bloccate.size + sync.conflitti.size
        Box(Modifier.padding(bottom = 12.dp)) {
            androidx.compose.material3.IconButton(onClick = { menu = true }) {
                androidx.compose.material3.Icon(
                    androidx.compose.material.icons.Icons.Rounded.Person,
                    contentDescription = email ?: "Account",
                    tint = if (problemi > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            androidx.compose.material3.DropdownMenu(menu, { menu = false }) {
                androidx.compose.material3.DropdownMenuItem(text = { Text(email ?: "Solo su questo computer") }, onClick = {}, enabled = false)
                if (sync.bloccate.isNotEmpty()) androidx.compose.material3.DropdownMenuItem(text = { Text("${sync.bloccate.size} ferme") }, onClick = { menu = false; mostraBloccate = true })
                if (sync.conflitti.isNotEmpty()) androidx.compose.material3.DropdownMenuItem(text = { Text("${sync.conflitti.size} sovrascritte") }, onClick = { menu = false; mostraConflitti = true })
                if (email != null) androidx.compose.material3.DropdownMenuItem(text = { Text("Esci") }, onClick = { menu = false; onEsci() })
                else androidx.compose.material3.DropdownMenuItem(text = { Text("Accedi") }, onClick = { menu = false; onAccedi() })
            }
        }
        return
    }
    Column(Modifier.fillMaxWidth().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalDivider()
        Spacer(Modifier.height(8.dp))
        if (email != null) {
            Text(email, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
            // L'indicatore discreto con stato e ora sta in alto (Guscio).
            if (sync.bloccate.isNotEmpty()) {
                Text(
                    "${sync.bloccate.size} ferme", Modifier.clickable { mostraBloccate = true },
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error,
                )
            }
            if (sync.conflitti.isNotEmpty()) {
                Text(
                    "${sync.conflitti.size} sovrascritte", Modifier.clickable { mostraConflitti = true },
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error,
                )
            }
            TextButton(onClick = onEsci) { Text("Esci", style = MaterialTheme.typography.labelSmall) }
        } else {
            Text("Solo su questo computer", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = onAccedi) { Text("Accedi", style = MaterialTheme.typography.labelMedium) }
        }
    }
}

/** L'esito della sincronizzazione, per esteso, quando c'è qualcosa da dire. */
@Composable
fun MessaggioSync(sync: StatoSync, onForzaComeBase: () -> Unit) {
    // Solo il caso su cui c'è qualcosa da decidere: gli altri errori li dice
    // l'indicatore in alto, senza un riquadro che copre la schermata.
    val errore = sync.esito?.errore ?: return
    val conflittoArchivio = errore.contains("Questo account usa già un altro archivio")
    if (!conflittoArchivio) return
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp).clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)).padding(12.dp),
    ) {
        Text(errore, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
        if (conflittoArchivio) {
            Spacer(Modifier.height(8.dp))
            Button(onClick = onForzaComeBase, enabled = !sync.inCorso) { Text("Imposta questo computer come archivio principale sul cloud (sovrascrive)") }
        }
    }
}

@Composable
private fun DialogoBloccate(righe: List<RigaBloccata>, sync: StatoSync, onChiudi: () -> Unit) {
    AlertDialog(
        onDismissRequest = onChiudi,
        title = { Text("Fermo in coda") },
        text = {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                Text(
                    "Il server rifiuta sempre queste righe, con lo stesso errore. Scartarle non tocca il dato qui sul computer: smette solo di tentare di mandarle.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                righe.forEach { riga ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(riga.entita?.name ?: riga.entityId, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "${riga.tentativi} tentativi" + (riga.ultimoErrore?.let { " · $it" } ?: ""),
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                            )
                        }
                        TextButton(onClick = { sync.scarta(riga) }) { Text("Scarta") }
                    }
                    HorizontalDivider()
                }
            }
        },
        confirmButton = { TextButton(onClick = onChiudi) { Text("Chiudi") } },
    )
}

@Composable
private fun DialogoConflitti(conflitti: List<ConflictView>, onApri: (ConflictView) -> Unit, onChiudi: () -> Unit) {
    AlertDialog(
        onDismissRequest = onChiudi,
        title = { Text("Sovrascritte da un altro dispositivo") },
        text = {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                Text(
                    "Su ognuna hanno scritto sia questo computer sia un altro dispositivo: ha vinto la modifica più recente, e quella scartata resta qui sotto.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                conflitti.forEach { c ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onApri(c) }.padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(c.entita?.name ?: c.entityId, fontWeight = FontWeight.Medium)
                        Text("Apri", color = MaterialTheme.colorScheme.primary)
                    }
                    HorizontalDivider()
                }
            }
        },
        confirmButton = { TextButton(onClick = onChiudi) { Text("Chiudi") } },
    )
}

@Composable
private fun DialogoConflitto(c: ConflictView, onVisto: () -> Unit, onChiudi: () -> Unit) {
    AlertDialog(
        onDismissRequest = onChiudi,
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
        confirmButton = { TextButton(onClick = onVisto) { Text("Segna vista") } },
        dismissButton = { TextButton(onClick = onChiudi) { Text("Chiudi") } },
    )
}
