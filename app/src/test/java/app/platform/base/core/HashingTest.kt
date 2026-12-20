package app.platform.base.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class HashingTest {
    private val abcHash = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

    @Test
    fun sha256OfAbc() {
        assertEquals(abcHash, Hashing.sha256Hex("abc".toByteArray()))
    }

    @Test
    fun sha256OfEmpty() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            Hashing.sha256Hex(ByteArray(0)),
        )
    }

    @Test
    fun sha256OfFileEqualsSha256OfBytes() {
        val file = File.createTempFile("hashing", ".bin")
        try {
            file.writeBytes("abc".toByteArray())
            assertEquals(abcHash, Hashing.sha256Hex(file))
        } finally {
            file.delete()
        }
    }

    @Test
    fun matchesIgnoresCaseAndSurroundingSpaces() {
        assertTrue(Hashing.matches("ABC123", " abc123 "))
    }

    @Test
    fun matchesRejectsBlankAndDifferentValues() {
        assertFalse(Hashing.matches("", ""))
        assertFalse(Hashing.matches("  ", "  "))
        assertFalse(Hashing.matches("aa", "ab"))
    }
}
