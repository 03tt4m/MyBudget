package it.mybudget.core.auth

import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.AclEntry
import java.nio.file.attribute.AclEntryPermission
import java.nio.file.attribute.AclEntryType
import java.nio.file.attribute.AclFileAttributeView

/**
 * Conserva la sessione in un file nel profilo dell'utente.
 *
 * Su Windows i permessi vengono ristretti al solo proprietario: senza, il
 * file eredita i permessi della cartella, che su alcune configurazioni sono
 * piu' larghi di quanto serva a un file contenente un refresh token.
 */
class FileSessionStore(private val file: File) : SessionStore {

    override fun load(): AuthSession? =
        if (file.isFile) SessionCodec.decode(runCatching { file.readText() }.getOrNull()) else null

    override fun save(session: AuthSession) {
        file.parentFile?.mkdirs()
        file.writeText(SessionCodec.encode(session))
        restringiPermessi()
    }

    override fun clear() {
        runCatching { file.delete() }
    }

    private fun restringiPermessi() {
        val view = Files.getFileAttributeView(file.toPath(), AclFileAttributeView::class.java)
            ?: return   // file system senza ACL: niente da fare, e non e' un errore
        runCatching {
            val proprietario = Files.getOwner(file.toPath())
            val soloProprietario = AclEntry.newBuilder()
                .setType(AclEntryType.ALLOW)
                .setPrincipal(proprietario)
                .setPermissions(
                    AclEntryPermission.READ_DATA,
                    AclEntryPermission.WRITE_DATA,
                    AclEntryPermission.APPEND_DATA,
                    AclEntryPermission.READ_ATTRIBUTES,
                    AclEntryPermission.WRITE_ATTRIBUTES,
                    AclEntryPermission.DELETE,
                    AclEntryPermission.READ_ACL,
                    AclEntryPermission.SYNCHRONIZE,
                )
                .build()
            view.acl = listOf(soloProprietario)
        }
    }

    companion object {
        /** Il percorso predefinito, accanto al database. */
        fun default(): FileSessionStore {
            val base = System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home")
            return FileSessionStore(File(File(base, "MyBudget"), "sessione.json"))
        }
    }
}
