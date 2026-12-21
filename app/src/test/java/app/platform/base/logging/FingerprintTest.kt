package app.platform.base.logging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FingerprintTest {

    private val frames = listOf(
        "java.lang.Integer.parseInt",
        "app.platform.base.updater.UpdateManager.runCheck",
        "app.platform.base.ui.HomeScreen.onClick",
        "android.os.Handler.dispatchMessage",
    )

    @Test
    fun sameInputGivesSameFingerprint() {
        assertEquals(
            Fingerprint.of("java.lang.NumberFormatException", frames),
            Fingerprint.of("java.lang.NumberFormatException", frames),
        )
    }

    @Test
    fun fingerprintIs16HexChars() {
        val value = Fingerprint.of("java.lang.NumberFormatException", frames)
        assertEquals(16, value.length)
        assertTrue(value.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun differentExceptionClassGivesDifferentFingerprint() {
        assertNotEquals(
            Fingerprint.of("java.lang.NumberFormatException", frames),
            Fingerprint.of("java.lang.IllegalStateException", frames),
        )
    }

    @Test
    fun frameOutsideAppDoesNotChangeFingerprint() {
        val withOtherSystemFrames = listOf("kotlin.Foo.bar") + frames.drop(1)
        assertEquals(
            Fingerprint.of("java.lang.NumberFormatException", frames),
            Fingerprint.of("java.lang.NumberFormatException", withOtherSystemFrames),
        )
    }

    @Test
    fun onlyFirstThreeAppFramesCount() {
        val deep = frames + listOf("app.platform.base.A.a", "app.platform.base.B.b")
        val deeper = frames + listOf("app.platform.base.A.a", "app.platform.base.Z.z")
        assertEquals(
            Fingerprint.of("x.Y", deep),
            Fingerprint.of("x.Y", deeper),
        )
    }

    @Test
    fun usesRootCauseOfWrappedException() {
        val cause = IllegalStateException("inner")
        val wrapper = RuntimeException("outer", cause)
        assertEquals(Fingerprint.of(cause), Fingerprint.of(wrapper))
    }
}
