package io.legado.app.ui.font

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Portable archive containing only app-owned, imported font copies. */
internal object ImportedFontArchive {
    const val FILE = "reader-fonts.zip"
    const val MAX_FONT_BYTES = 64L * 1024 * 1024
    const val MAX_TOTAL_BYTES = 512L * 1024 * 1024
    const val MAX_ARCHIVE_BYTES = MAX_TOTAL_BYTES + 2L * 1024 * 1024
    private const val MAX_FILES = 256

    fun validName(name: String): Boolean =
        name.isNotBlank() && name.toByteArray(Charsets.UTF_8).size <= 255 &&
            name.none { it.isISOControl() || it == '/' || it == '\\' } &&
            name.matches(Regex("(?i).+\\.(ttf|otf)"))

    private fun ownedFile(dir: File, name: String): File {
        require(validName(name)) { "备份字体名称无效" }
        val file = File(dir, name)
        require(file.canonicalFile == file && file.parentFile == dir) { "备份字体路径无效" }
        return file
    }

    private fun copyBounded(input: InputStream, output: OutputStream, limit: Long): Long {
        var total = 0L
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) return total
            total += read
            if (total > limit) throw IOException("字体备份超过大小限制")
            output.write(buffer, 0, read)
        }
    }

    fun write(library: File, archive: File): Set<String> {
        val dir = library.canonicalFile
        val candidates = if (dir.exists()) requireNotNull(dir.listFiles()) { "无法读取字体目录" }.toList() else emptyList()
        val files = candidates.filter { file ->
            validName(file.name) && file.isFile && file.canonicalFile == file
        }.sortedBy { it.name }
        require(files.size <= MAX_FILES) { "字体备份数量超过限制" }
        var total = 0L
        try {
            ZipOutputStream(archive.outputStream().buffered()).use { zip ->
                for (file in files) {
                    require(file.length() in 1..MAX_FONT_BYTES) { "字体文件大小无效" }
                    zip.putNextEntry(ZipEntry(file.name))
                    total += file.inputStream().buffered().use { input ->
                        copyBounded(input, zip, minOf(MAX_FONT_BYTES, MAX_TOTAL_BYTES - total))
                    }
                    zip.closeEntry()
                }
            }
            require(archive.length() <= MAX_ARCHIVE_BYTES)
            return files.mapTo(linkedSetOf()) { it.name }
        } catch (e: Throwable) {
            archive.delete()
            throw e
        }
    }

    private fun digest(file: File): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest()
    }

    private fun collisionName(name: String, index: Int): String {
        if (index == 1) return name
        val ext = name.substringAfterLast('.')
        var base = name.substringBeforeLast('.')
        val suffix = " (恢复 $index).$ext"
        while ((base + suffix).toByteArray(Charsets.UTF_8).size > 255) base = base.dropLast(1)
        return base + suffix
    }

    /**
     * Validate and stage everything before changing the library. Identical copies are reused;
     * differing copies receive another name. Existing user files are never replaced or deleted.
     * Return old-name -> installed-name mapping for reader and theme references.
     */
    fun restore(library: File, archive: File, validate: (File) -> Unit): Map<String, String> {
        require(archive.isFile && archive.length() in 1..MAX_ARCHIVE_BYTES) { "字体备份大小无效" }
        val dir = library.canonicalFile
        require(dir.isDirectory || dir.mkdirs()) { "无法创建字体目录" }
        val staged = linkedMapOf<String, File>()
        val created = mutableListOf<File>()
        var completed = false
        try {
            var total = 0L
            ZipFile(archive).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    val name = entry.name
                    require(!entry.isDirectory && validName(name) && name !in staged) { "字体备份条目无效" }
                    require(staged.size < MAX_FILES && entry.size in 1..MAX_FONT_BYTES &&
                        entry.size <= MAX_TOTAL_BYTES - total) { "字体备份超过大小限制" }
                    // Never extract archive paths. Each font uses an app-private temporary file.
                    val temp = File.createTempFile(".font-restore-", ".part", dir)
                    staged[name] = temp
                    val crc = CRC32()
                    val size = CheckedInputStream(zip.getInputStream(entry), crc).use { input ->
                        temp.outputStream().buffered().use { output ->
                            copyBounded(input, output, minOf(MAX_FONT_BYTES, MAX_TOTAL_BYTES - total))
                        }
                    }
                    require(size == entry.size && crc.value == entry.crc) { "字体备份内容不完整" }
                    validate(temp)
                    total += size
                }
            }
            val remapped = linkedMapOf<String, String>()
            for ((name, temp) in staged) {
                val hash = digest(temp)
                var index = 1
                while (true) {
                    val target = ownedFile(dir, collisionName(name, index))
                    if (!target.exists()) {
                        check(temp.renameTo(target)) { "无法保存恢复的字体" }
                        created.add(target)
                        remapped[name] = target.name
                        break
                    }
                    if (target.isFile && target.length() == temp.length() &&
                        digest(target).contentEquals(hash)) {
                        remapped[name] = target.name
                        break
                    }
                    index++
                    check(index <= 10_000) { "字体名称冲突过多" }
                }
            }
            completed = true
            return remapped
        } finally {
            staged.values.forEach { it.delete() }
            if (!completed) created.forEach { it.delete() }
        }
    }
}
