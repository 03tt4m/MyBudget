package it.mybudget.next.ui

import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

/**
 * Selettore a tendina comune per campi di testo in sola lettura.
 *
 * Su Compose Desktop, OutlinedTextField consuma i puntatori del mouse
 * internamente; l'overlay trasparente assicura che il clic apra
 * affidabilmente il DropdownMenu.
 */
@Composable
fun SelettoreDropdown(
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
            singleLine = true,
            label = { Text(etichetta) },
            trailingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.ExpandMore, contentDescription = null) },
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
            modifier = Modifier.heightIn(max = 300.dp),
            content = contenutoMenu,
        )
    }
}

