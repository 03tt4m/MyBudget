package it.mybudget.android

import android.content.Context
import it.mybudget.core.export.BackupService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Gestisce il salvataggio automatico di snapshot locali rotativi del database.
 * 
 * Ogni volta che l'applicazione viene messa in pausa/chiusa, viene generato
 * uno snapshot JSON completo salvato nello storage privato dell'app.
 * Mantiene automaticamente gli ultimi 5 snapshot per evitare consumi di spazio.
 */
object AutoSnapshotManager {

    private const val CARTELLA_SNAPSHOT = "snapshots"
    private const val MAX_SNAPSHOT = 5
    private var ultimoSalvataggioMs = 0L
    private const val MIN_INTERVALLO_MS = 60_000L // Al massimo uno snapshot ogni 60 secondi

    data class SnapshotInfo(
        val file: File,
        val nome: String,
        val dimensioneKb: Long,
        val dataFormattata: String,
    )

    fun salvaSnapshotAsincrono(container: AppContainer, context: Context) {
        val adesso = System.currentTimeMillis()
        if (adesso - ultimoSalvataggioMs < MIN_INTERVALLO_MS) return
        ultimoSalvataggioMs = adesso

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val backup = BackupService(container.db, container.ledgerId)
                val json = backup.generaBackup()

                val dir = File(context.filesDir, CARTELLA_SNAPSHOT)
                if (!dir.exists()) dir.mkdirs()

                val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date(adesso))
                val file = File(dir, "snapshot_$timestamp.json")
                file.writeText(json)

                val fileLatest = File(dir, "snapshot_latest.json")
                fileLatest.writeText(json)

                // Rotazione file vecchi
                pulisciSnapshotVecchi(dir)
            } catch (e: Exception) {
                // Non interrompe l'app se il backup automatico fallisce
                e.printStackTrace()
            }
        }
    }

    private fun pulisciSnapshotVecchi(dir: File) {
        val files = dir.listFiles { _, name -> name.startsWith("snapshot_20") && name.endsWith(".json") }
            ?.sortedByDescending { it.lastModified() }
            ?: return

        if (files.size > MAX_SNAPSHOT) {
            files.drop(MAX_SNAPSHOT).forEach { it.delete() }
        }
    }

    fun listaSnapshot(context: Context): List<SnapshotInfo> {
        val dir = File(context.filesDir, CARTELLA_SNAPSHOT)
        if (!dir.exists()) return emptyList()

        val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault())
        return dir.listFiles { _, name -> name.startsWith("snapshot_") && name.endsWith(".json") && name != "snapshot_latest.json" }
            ?.sortedByDescending { it.lastModified() }
            ?.map { f ->
                SnapshotInfo(
                    file = f,
                    nome = f.name,
                    dimensioneKb = (f.length() / 1024).coerceAtLeast(1L),
                    dataFormattata = sdf.format(Date(f.lastModified())),
                )
            } ?: emptyList()
    }

    fun ultimoSnapshot(context: Context): SnapshotInfo? =
        listaSnapshot(context).firstOrNull()
}
