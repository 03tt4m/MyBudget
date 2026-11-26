package it.mybudget.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Handshake
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.ui.graphics.vector.ImageVector

/** I gruppi del menu, nell'ordine in cui compaiono. Il primo non ha titolo. */
enum class GruppoMenu(val titolo: String?) {
    PRINCIPALE(null),
    PIANIFICAZIONE("Pianificazione"),
    ARCHIVIO("Archivio"),
    STRUMENTI("Strumenti"),
}

/**
 * Le sezioni dell'app: stesso nome, stessa icona, stesso ordine su Android e
 * su Windows. Prima ogni app aveva il suo elenco ("Grafici e statistiche" e
 * "Statistiche", "Pagamenti regolari" e "Ricorrenti", "Documenti ed Export" ed
 * "Esporta") e passando dall'una all'altra le cose non si ritrovavano.
 *
 * Qui si decide *cosa* c'e' nel menu; *come* si mostra (barra laterale su
 * Windows, schede e pagina Menu su Android) resta a ciascuna app.
 */
enum class SezioneMenu(val titolo: String, val icona: ImageVector, val gruppo: GruppoMenu) {
    HOME("Home", Icons.Rounded.Home, GruppoMenu.PRINCIPALE),
    MOVIMENTI("Movimenti", Icons.Rounded.ReceiptLong, GruppoMenu.PRINCIPALE),
    CALENDARIO("Calendario", Icons.Rounded.CalendarMonth, GruppoMenu.PRINCIPALE),
    STATISTICHE("Statistiche", Icons.Rounded.Insights, GruppoMenu.PRINCIPALE),
    BUDGET("Budget e obiettivi", Icons.Rounded.TrackChanges, GruppoMenu.PIANIFICAZIONE),
    RICORRENTI("Ricorrenti", Icons.Rounded.Autorenew, GruppoMenu.PIANIFICAZIONE),
    CREDITI("Crediti", Icons.Rounded.Handshake, GruppoMenu.PIANIFICAZIONE),
    CONTI("Conti", Icons.Rounded.AccountBalance, GruppoMenu.ARCHIVIO),
    CATEGORIE("Categorie", Icons.Rounded.Category, GruppoMenu.ARCHIVIO),
    TAG("Tag e persone", Icons.Rounded.LocalOffer, GruppoMenu.ARCHIVIO),
    IMPORTA("Importa", Icons.Rounded.FileUpload, GruppoMenu.STRUMENTI),
    ESPORTA("Esporta", Icons.Rounded.FileDownload, GruppoMenu.STRUMENTI),
    IMPOSTAZIONI("Impostazioni", Icons.Rounded.Settings, GruppoMenu.STRUMENTI);

    companion object {
        /** Le sezioni divise per gruppo, nell'ordine del menu. */
        val perGruppo: Map<GruppoMenu, List<SezioneMenu>> = entries.groupBy { it.gruppo }
    }
}
