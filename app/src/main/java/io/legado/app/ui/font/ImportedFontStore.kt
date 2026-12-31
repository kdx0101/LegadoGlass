package io.legado.app.ui.font

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.util.LruCache
import androidx.documentfile.provider.DocumentFile
import io.legado.app.utils.FileDoc
import java.io.File
import java.io.IOException
import java.util.Locale
import org.json.JSONArray

/**
 * Single-file imports are app-owned copies. The original SAF document is read-only
 * and no persisted permission is required. The folder browser never uses removal.
 */
internal object ImportedFontStore {
    private const val MAX_BYTES = ImportedFontArchive.MAX_FONT_BYTES
    private val fontName = Regex("(?i).+\\.(ttf|otf)")

    private fun directory(context: Context) = File(context.filesDir, "imported-fonts").canonicalFile

    fun owns(context: Context, path: String): Boolean = ownsIn(directory(context), path)

    internal fun ownsIn(directory: File, path: String): Boolean {
        if (path.isEmpty()) return false
        return runCatching {
            val dir = directory.canonicalFile
            val file = File(path)
            // Reject non-absolute paths, nested paths, aliases and symlinks.
            file.isAbsolute && file.parentFile == dir && file.canonicalFile == file &&
                fontName.matches(file.name)
        }.getOrDefault(false)
    }

    /** Only a plain name in the app-owned library may be resolved by a layout. */
    fun pathForName(context: Context, name: String): String {
        if (name.isBlank() || name.length > 255 || name != File(name).name || !fontName.matches(name)) return ""
        val target = File(directory(context), name)
        return target.absolutePath.takeIf { owns(context, it) }.orEmpty()
    }

    private fun preferences(context: Context) =
        context.getSharedPreferences("readerFontLibrary", Context.MODE_PRIVATE)

    fun recent(context: Context): List<String> = runCatching {
        val array = JSONArray(preferences(context).getString("recent", "[]") ?: "[]")
        List(array.length().coerceAtMost(8)) { array.getString(it) }
    }.getOrDefault(emptyList())

    @Synchronized
    fun recordRecent(context: Context, name: String) {
        if (pathForName(context, name).isEmpty()) return
        val ordered = (listOf(name) + recent(context).filterNot { it == name }).take(8)
        preferences(context).edit().putString("recent", JSONArray(ordered).toString()).apply()
    }

    private val typefaces by lazy { LruCache<String, Typeface>(8) }

    fun typeface(context: Context, name: String): Typeface? {
        val path = pathForName(context, name)
        if (path.isEmpty()) return null
        val font = File(path)
        if (!font.isFile) return null
        val key = "$path:${font.lastModified()}:${font.length()}"
        return typefaces.get(key) ?: runCatching {
            Typeface.createFromFile(font).also { typefaces.put(key, it) }
        }.getOrNull()
    }

    @Synchronized
    fun list(context: Context): List<FileDoc> {
        return directory(context).listFiles()?.filter {
            it.isFile && owns(context, it.absolutePath)
        }?.map { FileDoc.fromFile(it) }.orEmpty()
    }

    @Synchronized
    @Throws(IOException::class)
    fun importFont(context: Context, uri: Uri) {
        require(uri.scheme == "content") { "只支持系统文件选择器提供的文件" }
        val document = DocumentFile.fromSingleUri(context, uri) ?: throw IOException("无法打开字体文件")
        val originalName = document.name ?: throw IOException("无法读取字体文件名")
        require(fontName.matches(originalName)) { "仅支持 TTF / OTF" }
        require(document.length() <= MAX_BYTES) { "字体文件过大" }
        val extension = originalName.substringAfterLast('.').lowercase(Locale.ROOT)
        val baseName = originalName.substringBeforeLast('.')
            .map { if (it.isISOControl() || it == '/' || it == '\\') '_' else it }
            .joinToString("").trim().trim('.').take(80).ifEmpty { "字体" }

        val dir = directory(context).canonicalFile
        if (!dir.exists() && !dir.mkdirs()) throw IOException("无法创建字体目录")
        val temporary = File.createTempFile(".font-", ".part", dir)
        try {
            // Stream instead of trusting provider length or allocating based on it.
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IOException("无法打开字体文件")
            input.use { source ->
                temporary.outputStream().use { target ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val read = source.read(buffer)
                        if (read == -1) break
                        total += read
                        if (total > MAX_BYTES) throw IOException("字体文件过大")
                        target.write(buffer, 0, read)
                    }
                }
            }
            validateFont(temporary)

            // Preserve both fonts with identical display names, never overwrite a copy.
            var target = File(dir, "$baseName.$extension")
            var suffix = 2
            while (target.exists()) {
                target = File(dir, "$baseName ($suffix).$extension")
                suffix++
            }
            if (!owns(context, target.absolutePath) || !temporary.renameTo(target)) {
                throw IOException("无法保存字体副本")
            }
        } finally {
            temporary.delete()
        }
    }

    private fun validateFont(file: File) {
        // Reject renamed non-font files before asking Android to load a typeface.
        val magic = file.inputStream().use { stream ->
            ByteArray(4).also { java.io.DataInputStream(stream).readFully(it) }
        }
        val sfnt = magic.contentEquals(byteArrayOf(0, 1, 0, 0)) ||
            magic.contentEquals(byteArrayOf(79, 84, 84, 79)) || // OTTO (OpenType)
            magic.contentEquals(byteArrayOf(116, 114, 117, 101)) || // true
            magic.contentEquals(byteArrayOf(116, 121, 112, 49)) // typ1
        if (!sfnt) throw IOException("字体文件无效")
        Typeface.createFromFile(file)
    }

    @Synchronized
    fun backup(context: Context, archive: File): Set<String> =
        ImportedFontArchive.write(directory(context), archive)

    @Synchronized
    fun restore(context: Context, archive: File): Map<String, String> =
        ImportedFontArchive.restore(directory(context), archive, ::validateFont).also {
            typefaces.evictAll()
        }

    @Synchronized
    fun remove(context: Context, path: String): Boolean {
        val removed = removeFrom(directory(context), path)
        if (removed) {
            typefaces.evictAll()
            val ordered = recent(context).filterNot { it == File(path).name }
            preferences(context).edit().putString("recent", JSONArray(ordered).toString()).apply()
        }
        return removed
    }

    internal fun removeFrom(directory: File, path: String): Boolean {
        if (!ownsIn(directory, path)) return false
        val file = File(path)
        return file.isFile && file.delete()
    }
}
