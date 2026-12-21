package app.platform.base.flags

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureFlagsTest {

    private class MemoryStore(var text: String? = null) : FlagsStore {
        var saves = 0
        override fun load(): String? = text
        override fun save(text: String) {
            this.text = text
            saves++
        }
    }

    @Test
    fun onlyEnabledFlagsOfTheChannelCount() {
        val rows = listOf(
            FlagRow("a", true, "beta"),
            FlagRow("b", true, "stable"),
            FlagRow("c", false, "beta"),
            FlagRow("d", true, null),
        )
        assertEquals(setOf("a", "d"), FeatureFlagRules.enabledKeys(rows, "beta"))
        assertEquals(setOf("b", "d"), FeatureFlagRules.enabledKeys(rows, "stable"))
    }

    @Test
    fun parsesServerResponseWithNullChannelAndUnknownFields() {
        val text = """[{"key":"diagnostics","enabled":true,"channel":"beta","extra":1},{"key":"x","enabled":false,"channel":null}]"""
        val rows = FeatureFlagRules.parse(text)
        assertEquals(FlagRow("diagnostics", true, "beta"), rows[0])
        assertEquals(FlagRow("x", false, null), rows[1])
    }

    @Test
    fun cacheRoundTripAndBrokenCacheIsEmpty() {
        val keys = setOf("b", "a")
        assertEquals(keys, FeatureFlagRules.decodeCache(FeatureFlagRules.encodeCache(keys)))
        assertEquals(emptySet<String>(), FeatureFlagRules.decodeCache(null))
        assertEquals(emptySet<String>(), FeatureFlagRules.decodeCache(""))
        assertEquals(emptySet<String>(), FeatureFlagRules.decodeCache("{not json"))
    }

    @Test
    fun startsFromCacheAndUnknownKeyIsDisabled() {
        val flags = FeatureFlags("beta", MemoryStore(FeatureFlagRules.encodeCache(setOf("diagnostics"))))
        assertTrue(flags.isEnabled("diagnostics"))
        assertFalse(flags.isEnabled("something_else"))
    }

    @Test
    fun applyReportsChangeAndPersists() {
        val store = MemoryStore()
        val flags = FeatureFlags("beta", store)
        assertTrue(flags.apply(listOf(FlagRow("diagnostics", true, "beta"))))
        assertTrue(flags.isEnabled("diagnostics"))
        assertEquals(setOf("diagnostics"), FeatureFlagRules.decodeCache(store.text))
        assertEquals(setOf("diagnostics"), flags.enabled.value)
    }

    @Test
    fun applyingTheSameSetDoesNotSaveAgain() {
        val store = MemoryStore()
        val flags = FeatureFlags("beta", store)
        flags.apply(listOf(FlagRow("diagnostics", true, "beta")))
        assertFalse(flags.apply(listOf(FlagRow("diagnostics", true, "beta"))))
        assertEquals(1, store.saves)
    }

    @Test
    fun flagRemovedOnServerGetsDisabled() {
        val flags = FeatureFlags("beta", MemoryStore())
        flags.apply(listOf(FlagRow("diagnostics", true, "beta")))
        assertTrue(flags.apply(emptyList()))
        assertFalse(flags.isEnabled("diagnostics"))
    }

    @Test
    fun betaOnlyFlagDoesNotApplyToStable() {
        val flags = FeatureFlags("stable", MemoryStore())
        flags.apply(listOf(FlagRow("diagnostics", true, "beta")))
        assertFalse(flags.isEnabled("diagnostics"))
    }
}
