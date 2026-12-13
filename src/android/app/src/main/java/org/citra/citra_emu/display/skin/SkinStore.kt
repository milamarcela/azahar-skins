// Personal build: Delta/Manic skin support (not for upstream submission).
// Licensed under GPLv3 or any later version

package org.citra.citra_emu.display.skin

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Keeps one imported .deltaskin/.manicskin extracted in private app storage. */
internal class SkinStore private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val root = File(appContext.filesDir, "skins")
    private val active = File(root, "active")
    private val mutex = Mutex()
    private val current = MutableStateFlow<DeltaSkin?>(readActive())
    private val bitmapCache = HashMap<String, Bitmap>()

    val skin: StateFlow<DeltaSkin?> = current.asStateFlow()

    private fun readActive(): DeltaSkin? {
        val info = File(active, "info.json")
        if (!info.isFile) return null
        return try {
            DeltaSkinParser.parse(info.readText())
        } catch (_: Exception) {
            null
        }
    }

    fun hasSkin(): Boolean = current.value != null

    suspend fun importSkin(uri: Uri) = withContext(Dispatchers.IO) {
        mutex.withLock {
            root.mkdirs()
            val temporary = File(root, "import-" + System.nanoTime())
            if (!temporary.mkdirs()) throw IOException("Cannot create skin folder")
            try {
                val input = appContext.contentResolver.openInputStream(uri)
                    ?: throw IOException("Cannot open skin file")
                input.use { extract(it, temporary) }
                val info = File(temporary, "info.json")
                if (!info.isFile) throw IOException("The file is not a Delta skin (no info.json)")
                val parsed = try {
                    DeltaSkinParser.parse(info.readText())
                } catch (error: Exception) {
                    throw IOException("Invalid skin: " + error.message)
                }
                if (active.exists() && !active.deleteRecursively()) {
                    throw IOException("Cannot replace the current skin")
                }
                if (!temporary.renameTo(active)) throw IOException("Cannot install the skin")
                clearCache()
                current.value = parsed
            } finally {
                temporary.deleteRecursively()
            }
        }
    }

    suspend fun remove() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (active.exists() && !active.deleteRecursively()) {
                throw IOException("Cannot remove the skin")
            }
            clearCache()
            current.value = null
        }
    }

    private fun extract(input: InputStream, destination: File) {
        var total = 0L
        var entries = 0
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                entries++
                if (entries > MAX_ENTRIES) throw IOException("The skin has too many files")
                // Flatten: only the file name is used, so no entry can escape the folder.
                val name = File(entry.name).name
                val extension = name.substringAfterLast('.', "").lowercase()
                if (name.startsWith(".") || extension !in ALLOWED_EXTENSIONS) continue
                File(destination, name).outputStream().use { output ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val count = zip.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_TOTAL_BYTES) throw IOException("The skin is too large")
                        output.write(buffer, 0, count)
                    }
                }
            }
        }
    }

    private fun assetFile(name: String): File? {
        val file = File(active, File(name).name)
        return if (file.isFile) file else null
    }

    private fun clearCache() {
        synchronized(bitmapCache) { bitmapCache.clear() }
    }

    /** Renders a PDF or PNG asset of the active skin scaled to exactly width x height pixels. */
    fun render(name: String?, width: Int, height: Int): Bitmap? {
        if (name == null || width <= 0 || height <= 0) return null
        if (width.toLong() * height > MAX_PIXELS) return null
        val key = "$name:$width:$height"
        synchronized(bitmapCache) { bitmapCache[key]?.let { return it } }
        val file = assetFile(name) ?: return null
        val bitmap = try {
            if (file.extension.equals("pdf", ignoreCase = true)) {
                renderPdf(file, width, height)
            } else {
                BitmapFactory.decodeFile(file.path)?.let {
                    Bitmap.createScaledBitmap(it, width, height, true)
                }
            }
        } catch (error: Exception) {
            android.util.Log.e("SkinStore", "Cannot render $name", error)
            null
        } ?: return null
        synchronized(bitmapCache) {
            if (bitmapCache.size > MAX_CACHED) bitmapCache.clear()
            bitmapCache[key] = bitmap
        }
        return bitmap
    }

    private fun renderPdf(file: File, width: Int, height: Int): Bitmap? {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                if (renderer.pageCount < 1) return null
                renderer.openPage(0).use { page ->
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.TRANSPARENT)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    return bitmap
                }
            }
        }
    }

    companion object {
        private const val MAX_TOTAL_BYTES = 64L * 1024 * 1024
        private const val MAX_ENTRIES = 300
        private const val MAX_PIXELS = 24_000_000L
        private const val MAX_CACHED = 80
        private val ALLOWED_EXTENSIONS = setOf("json", "pdf", "png")

        @Volatile private var instance: SkinStore? = null

        fun get(context: Context): SkinStore = instance ?: synchronized(this) {
            instance ?: SkinStore(context.applicationContext).also { instance = it }
        }

        /** The store if it has already been created, without needing a Context. */
        fun peek(): SkinStore? = instance
    }
}
