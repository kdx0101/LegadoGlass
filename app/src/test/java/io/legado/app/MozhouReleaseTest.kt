package io.legado.app

import io.legado.app.help.update.MozhouRelease
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream

class MozhouReleaseTest {
    private val digest = "sha256:ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private fun asset() = MozhouRelease.fromAsset("V1.0.2", "", "Mozhou-V1.0.2.apk", 3, digest)

    @Test fun comparesNumbers() {
        assertTrue(MozhouRelease.newer("V1.0.10", "V1.0.9"))
        assertTrue(MozhouRelease.newer("V2.0.0", "V1.12.99"))
        assertFalse(MozhouRelease.newer("V1.0.1", "V1.0.2"))
        assertFalse(MozhouRelease.newer("V1.0.2", "V1.0.2"))
        assertFalse(MozhouRelease.newer("V1.0.3-beta", "V1.0.2"))
    }

    @Test fun reminderScope() {
        assertFalse(MozhouRelease.shouldPrompt("V1", "V1", null, 0, 1))
        assertFalse(MozhouRelease.shouldPrompt("V1", null, "V1", 2, 1))
        assertTrue(MozhouRelease.shouldPrompt("V1", null, "V1", 2, 2))
        assertTrue(MozhouRelease.shouldPrompt("V2", "V1", "V1", 2, 1))
    }

    @Test fun acceptsVerifiedBytes() {
        val output = ByteArrayOutputStream()
        var percent = 0
        asset().copyVerified("abc".byteInputStream(), output) { percent = it }
        assertEquals("abc", output.toString())
        assertEquals(100, percent)
        assertEquals("https://github.com/kdx0101/Mozhou-Reader/releases/download/V1.0.2/Mozhou-V1.0.2.apk", asset().url)
    }

    @Test fun rejectsCorruptionAndWrongSize() {
        listOf("abd", "a", "abcd").forEach {
            assertTrue(runCatching { asset().copyVerified(it.byteInputStream(), ByteArrayOutputStream()) {} }.isFailure)
        }
    }

    @Test fun rejectsWrongAssets() {
        assertTrue(runCatching { MozhouRelease.fromAsset("V1.0.2", "", "other.apk", 3, digest) }.isFailure)
        assertTrue(runCatching { MozhouRelease.fromAsset("V1.0.2", "", "Mozhou-V1.0.2.apk", 3, "") }.isFailure)
        assertTrue(runCatching { MozhouRelease.fromAsset("V1.0.2", "", "Mozhou-V1.0.2.apk", 0, digest) }.isFailure)
    }
}
