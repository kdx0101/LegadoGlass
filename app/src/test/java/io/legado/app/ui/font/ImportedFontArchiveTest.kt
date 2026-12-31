package io.legado.app.ui.font

import io.legado.app.utils.compress.ZipUtils
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ImportedFontArchiveTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun restoresWithNameMappingAndNeverReplacesExistingFonts() {
        val source = temp.newFolder("original")
        File(source, "正文.ttf").writeText("font A")
        File(source, "标题.otf").writeText("font B")
        File(source, "not-font.txt").writeText("other")
        val archive = temp.newFile("fonts.zip")
        assertEquals(setOf("正文.ttf", "标题.otf"), ImportedFontArchive.write(source, archive))

        val target = temp.newFolder("restored")
        File(target, "正文.ttf").writeText("different existing font")
        File(target, "标题.otf").writeText("font B")
        val names = ImportedFontArchive.restore(target, archive) { check(it.length() > 0) }
        assertEquals("正文 (恢复 2).ttf", names["正文.ttf"])
        assertEquals("标题.otf", names["标题.otf"])
        assertEquals("different existing font", File(target, "正文.ttf").readText())
        assertEquals("font A", File(target, names.getValue("正文.ttf")).readText())

        // Repeating a restore finds the same matching copy, without duplicating it.
        assertEquals(names, ImportedFontArchive.restore(target, archive) {})
        assertEquals(3, target.listFiles()!!.size)
    }

    @Test
    fun rejectsTraversalAndRollsBackBeforeInstallingAnyFont() {
        val archive = temp.newFile("bad.zip")
        archive.writeBytes(zip("valid.ttf" to "valid", "../escape.ttf" to "escape"))
        val target = temp.newFolder("target")
        assertTrue(runCatching { ImportedFontArchive.restore(target, archive) {} }.isFailure)
        assertTrue(target.listFiles()!!.isEmpty())
        assertFalse(File(target.parentFile, "escape.ttf").exists())
    }

    @Test
    fun invalidFontNeverChangesTheExistingLibrary() {
        val archive = temp.newFile("invalid.zip")
        archive.writeBytes(zip("valid.ttf" to "font A", "invalid.otf" to "not a font"))
        val target = temp.newFolder("target")
        File(target, "original.ttf").writeText("keep")
        val result = runCatching {
            ImportedFontArchive.restore(target, archive) { require(it.readText() == "font A") }
        }
        assertTrue(result.isFailure)
        assertEquals(listOf("original.ttf"), target.list()!!.toList())
        assertEquals("keep", File(target, "original.ttf").readText())
    }

    @Test
    fun backupFontReferenceNeverResolvesWithoutItsArchiveMapping() {
        val encoded = ImportedFontReferences.backedName("字体.ttf", setOf("字体.ttf"))
        assertEquals("mozhou-font:字体.ttf", encoded)
        assertEquals("字体 (恢复 2).ttf", ImportedFontReferences.restoredName(encoded,
            mapOf("字体.ttf" to "字体 (恢复 2).ttf"), keepLegacy = true))
        assertEquals("", ImportedFontReferences.restoredName(encoded, null, keepLegacy = true))
        assertEquals("", ImportedFontReferences.restoredName("字体.ttf", null, keepLegacy = false))
        assertEquals("字体.ttf", ImportedFontReferences.restoredName("字体.ttf", null, keepLegacy = true))
    }

    @Test
    fun limitsNestedArchiveInOuterBackupAndRejectsSiblingTraversal() {
        val dir = temp.newFolder("backup")
        val limited = zip(ImportedFontArchive.FILE to "123456789")
        assertTrue(runCatching {
            ZipUtils.unZipToPathLimited(ByteArrayInputStream(limited), dir.path,
                mapOf(ImportedFontArchive.FILE to 8L))
        }.isFailure)
        assertFalse(File(dir, ImportedFontArchive.FILE).exists())

        val bad = zip("../backup-escape/font.ttf" to "escape")
        assertTrue(runCatching {
            ZipUtils.unZipToPathLimited(ByteArrayInputStream(bad), dir.path, emptyMap())
        }.isFailure)
        assertFalse(File(dir.parentFile, "backup-escape").exists())
    }

    private fun zip(vararg entries: Pair<String, String>): ByteArray =
        ByteArrayOutputStream().also { bytes ->
            ZipOutputStream(bytes).use { zip ->
                entries.forEach { (name, data) ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(data.toByteArray())
                    zip.closeEntry()
                }
            }
        }.toByteArray()
}
