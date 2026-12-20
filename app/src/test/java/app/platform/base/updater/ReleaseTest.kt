package app.platform.base.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseTest {

    private fun release(code: Int) = Release(
        id = "id$code",
        channel = "beta",
        versionName = "0.1.$code",
        versionCode = code,
        apkPath = "beta/$code/app.apk",
        sha256 = "aa",
    )

    @Test
    fun newerOnlyWhenVersionCodeIsStrictlyGreater() {
        assertTrue(VersionPolicy.isNewer(1, 2))
        assertFalse(VersionPolicy.isNewer(2, 2))
        assertFalse(VersionPolicy.isNewer(3, 2))
    }

    @Test
    fun latestPicksHighestVersionCodeRegardlessOfOrder() {
        val list = listOf(release(2), release(5), release(3))
        assertEquals(5, VersionPolicy.latest(list)?.versionCode)
    }

    @Test
    fun latestOfEmptyListIsNull() {
        assertNull(VersionPolicy.latest(emptyList()))
    }

    @Test
    fun parsesServerResponseWithNullsAndUnknownFields() {
        val body = """
            [
              {"id":"a06a4203","channel":"beta","version_name":"0.1.1","version_code":1,
               "apk_path":"beta/1/app-beta-0.1.1.apk","sha256":"aa74","size_bytes":6454114,
               "changelog":"Этап 1: каркас\n\nПодробности","created_at":"2026-12-20T23:02:49+00:00","extra":"x"},
              {"id":"b","channel":"beta","version_name":"0.1.2","version_code":2,
               "apk_path":"beta/2/a.apk","sha256":"bb","size_bytes":null,"changelog":null,"created_at":null}
            ]
        """.trimIndent()
        val list = ReleaseParsing.parseList(body)
        assertEquals(2, list.size)
        assertEquals("0.1.1", list[0].versionName)
        assertEquals(6454114L, list[0].sizeBytes)
        assertEquals("beta/1/app-beta-0.1.1.apk", list[0].apkPath)
        assertNull(list[1].sizeBytes)
        assertNull(list[1].changelog)
    }

    @Test
    fun changelogTitleIsFirstNonEmptyLine() {
        val withText = release(1).copy(changelog = "\n  Первая строка  \n\nВторая")
        assertEquals("Первая строка", withText.changelogTitle())
        assertEquals("Без описания", release(2).changelogTitle())
        assertEquals("Без описания", release(3).copy(changelog = "  \n ").changelogTitle())
    }

    @Test
    fun signerPolicyRequiresExactNonEmptyMatch() {
        assertTrue(SignerPolicy.sameSigners(setOf("a"), setOf("a")))
        assertFalse(SignerPolicy.sameSigners(emptySet(), emptySet()))
        assertFalse(SignerPolicy.sameSigners(setOf("a"), setOf("b")))
        assertFalse(SignerPolicy.sameSigners(setOf("a", "b"), setOf("a")))
        assertFalse(SignerPolicy.sameSigners(setOf("a"), emptySet()))
    }
}
