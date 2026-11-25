package it.mybudget.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.mybudget.core.config.AppConfig

/**
 * Quale MyBudget e' installato: serve a capire se un aggiornamento e' arrivato
 * e a dire quale versione ha un problema. La versione viene dal file RELEASE,
 * la stessa da cui escono APK, EXE e release su GitHub.
 */
@Composable
fun SchedaInformazioni(piattaforma: String, modifier: Modifier = Modifier) {
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("MyBudget", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Riga("Versione installata", AppConfig.VERSIONE)
            Riga("Piattaforma", piattaforma)
        }
    }
}

@Composable
private fun Riga(etichetta: String, valore: String) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(etichetta, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(valore, fontWeight = FontWeight.Medium)
    }
}
