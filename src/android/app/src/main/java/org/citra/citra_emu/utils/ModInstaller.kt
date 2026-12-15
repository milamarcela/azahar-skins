// Personal, unofficial fork addition: installs game mods (zip) and cheat files (.txt)
// into the user directory chosen in Azahar, so nothing has to be copied by hand.

package org.citra.citra_emu.utils

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream
import org.citra.citra_emu.CitraApplication

object ModInstaller {
    private const val MAX_ENTRIES = 20_000
    private const val MAX_BYTES = 1L shl 30
    private val TITLE_ID = Regex("^[0-9A-Fa-f]{16}$")
    private val CHEAT_NAME = Regex("^[0-9A-Fa-f]{16}\\.txt$")

    data class Result(val files: Int, val isCheat: Boolean)

    /** Installs a mod .zip (folder named by title id) or a cheat file named <titleid>.txt. */
    @Throws(IOException::class)
    fun install(context: Context, uri: Uri): Result {
        val name = displayName(context, uri) ?: throw IOException("No file name")
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open file")
        input.use {
            return when {
                name.endsWith(".zip", ignoreCase = true) -> Result(installZip(it), false)
                CHEAT_NAME.matches(name) -> {
                    writeFile("/cheats", name.uppercase().removeSuffix(".TXT") + ".txt", it, LongArray(1))
                    Result(1, true)
                }
                else -> throw IOException("Unsupported file: $name")
            }
        }
    }

    private fun installZip(input: InputStream): Int {
        val written = LongArray(1)
        var files = 0
        var entries = 0
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (++entries > MAX_ENTRIES) throw IOException("Too many entries")
                if (entry.isDirectory) continue
                val parts = entry.name.replace('\\', '/').split('/').filter { it.isNotEmpty() }
                if (parts.any { it == ".." || it == "." || it.contains(':') }) {
                    throw IOException("Unsafe path in zip")
                }
                // Find the title id folder (also accepts luma/titles/<id>/...).
                val idIndex = parts.indexOfFirst { TITLE_ID.matches(it) }
                if (idIndex < 0 || idIndex > 2 || idIndex == parts.lastIndex) continue
                val relative = parts.subList(idIndex, parts.size)
                val dir = "/load/mods/" + relative.dropLast(1).joinToString("/")
                writeFile(dir, relative.last(), zip, written)
                files++
            }
        }
        if (files == 0) throw IOException("No mod files found (folder named by title id expected)")
        return files
    }

    private fun writeFile(dir: String, fileName: String, input: InputStream, written: LongArray) {
        val tree = CitraApplication.documentsTree
        tree.folderUriHelper(dir, true) ?: throw IOException("Cannot create $dir")
        val path = "$dir/$fileName"
        if (tree.exists(path)) tree.deleteDocument(path)
        if (!tree.createFile(dir, fileName)) throw IOException("Cannot create $path")
        val fd = tree.openContentUri(path, "wt")
        if (fd < 0) throw IOException("Cannot write $path")
        ParcelFileDescriptor.adoptFd(fd).use { pfd ->
            FileOutputStream(pfd.fileDescriptor).use { out ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    written[0] += read
                    if (written[0] > MAX_BYTES) throw IOException("Mod too large")
                    out.write(buffer, 0, read)
                }
            }
        }
    }

    private fun displayName(context: Context, uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
}
