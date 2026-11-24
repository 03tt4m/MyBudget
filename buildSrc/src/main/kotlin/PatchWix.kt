import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.TaskAction
import java.io.File

/**
 * Sostituisce temporaneamente light.exe di WiX 3 con un wrapper trasparente che
 * aggiunge il flag -sval ("suppress MSI validation").
 *
 * Su Windows 11 la convalida ICE di WiX fallisce con errore 217 (LGHT0217) perché
 * Windows 11 disattiva VBScript di default. La validazione ICE verifica convenzioni
 * MSI interne ma non influisce sulla corretta installazione o esecuzione dell'app.
 */
abstract class PatchWix : DefaultTask() {

    @get:InputDirectory
    abstract val wixDir: DirectoryProperty

    @get:InputFile
    abstract val wrapperFile: RegularFileProperty

    @TaskAction
    fun patch() {
        val dir = wixDir.get().asFile
        val light = File(dir, "light.exe")
        val lightOrig = File(dir, "light_orig.exe")
        val lightConfig = File(dir, "light.exe.config")
        val lightOrigConfig = File(dir, "light_orig.exe.config")
        val wrapper = wrapperFile.get().asFile

        if (dir.exists() && wrapper.exists()) {
            if (!lightOrig.exists() && light.exists()) {
                light.renameTo(lightOrig)
                if (lightConfig.exists()) {
                    lightConfig.copyTo(lightOrigConfig, overwrite = true)
                }
            }
            if (lightOrig.exists()) {
                wrapper.copyTo(light, overwrite = true)
            }
        }
    }
}
