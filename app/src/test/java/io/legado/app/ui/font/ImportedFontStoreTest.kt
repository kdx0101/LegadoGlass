package io.legado.app.ui.font

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ImportedFontStoreTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun removalOnlyDeletesPrivateCopy() {
        val library = temp.newFolder("imported-fonts").canonicalFile
        val originals = temp.newFolder("originals").canonicalFile
        val original = File(originals, "Example.ttf").apply { writeText("original") }
        val copy = File(library, "Example.ttf").apply { writeText("copy") }
        assertFalse(ImportedFontStore.removeFrom(library, original.absolutePath))
        assertTrue(ImportedFontStore.removeFrom(library, copy.absolutePath))
        assertFalse(copy.exists())
        assertTrue(original.exists())
    }

    @Test
    fun rejectsNestedPathsAliasesAndNonFonts() {
        val library = temp.newFolder("imported-fonts").canonicalFile
        val nested = File(library, "nested").apply { mkdir() }
        val font = File(library, "Example.OTF").apply { writeText("copy") }
        val other = File(library, "Other.txt").apply { writeText("other") }
        assertTrue(ImportedFontStore.ownsIn(library, font.absolutePath))
        assertFalse(ImportedFontStore.ownsIn(library, other.absolutePath))
        assertFalse(ImportedFontStore.ownsIn(library, "Example.OTF"))
        assertFalse(ImportedFontStore.ownsIn(library, File(nested, "Example.OTF").absolutePath))
        assertFalse(ImportedFontStore.ownsIn(library, File(library, "../Example.OTF").absolutePath))
    }
}
