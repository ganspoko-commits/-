package app.platform.base.feedback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class FeedbackRulesTest {

    @Test
    fun bodyIsTrimmed() {
        assertEquals(BodyResult.Ok("не открывается экран"), FeedbackRules.validateBody("  не открывается экран \n"))
    }

    @Test
    fun blankBodyIsEmpty() {
        assertEquals(BodyResult.Empty, FeedbackRules.validateBody(""))
        assertEquals(BodyResult.Empty, FeedbackRules.validateBody("  \n\t "))
    }

    @Test
    fun limitIsFourThousandCharacters() {
        assertTrue(FeedbackRules.validateBody("a".repeat(4000)) is BodyResult.Ok)
        assertEquals(BodyResult.TooLong(4001), FeedbackRules.validateBody("a".repeat(4001)))
    }

    @Test
    fun limitCountsUnicodeCharactersLikeTheServer() {
        // Эмодзи занимает 2 единицы UTF-16, но 1 символ для char_length на сервере.
        val emoji = "\uD83D\uDE00"
        assertTrue(FeedbackRules.validateBody(emoji.repeat(4000)) is BodyResult.Ok)
        assertEquals(BodyResult.TooLong(4001), FeedbackRules.validateBody(emoji.repeat(4001)))
    }

    @Test
    fun screenshotPathStartsWithUserFolder() {
        assertEquals("u-1/f-2.jpg", FeedbackRules.screenshotPath("u-1", "f-2"))
    }

    @Test
    fun insertWithScreenshotHasPathInUserFolder() {
        val draft = FeedbackDraft("f-2", FeedbackKind.BUG, "текст", "sess", 5, hasScreenshot = true)
        val insert = FeedbackRules.toInsert(draft, "u-1")
        assertEquals("u-1/f-2.jpg", insert.screenshotPath)
        assertEquals("bug", insert.kind)
        assertEquals("sess", insert.sessionId)
        assertEquals(5, insert.appVersionCode)
    }

    @Test
    fun insertWithoutScreenshotHasNoPath() {
        val draft = FeedbackDraft("f-2", FeedbackKind.IDEA, "текст", null, null, hasScreenshot = false)
        val insert = FeedbackRules.toInsert(draft, "u-1")
        assertNull(insert.screenshotPath)
        assertEquals("idea", insert.kind)
    }

    @Test
    fun smallImageIsNotScaled() {
        assertEquals(ImageSize(800, 600), FeedbackRules.scaleSize(800, 600))
        assertEquals(ImageSize(1280, 720), FeedbackRules.scaleSize(1280, 720))
    }

    @Test
    fun largeImageIsScaledByLongestSide() {
        assertEquals(ImageSize(1280, 720), FeedbackRules.scaleSize(1920, 1080))
        assertEquals(ImageSize(576, 1280), FeedbackRules.scaleSize(1080, 2400))
    }

    @Test
    fun scaledSideIsNeverZero() {
        assertEquals(ImageSize(1280, 1), FeedbackRules.scaleSize(10000, 1))
    }

    @Test
    fun previewTakesFirstNonBlankLine() {
        assertEquals("первая строка", FeedbackRules.preview("\n  \n  первая строка \nвторая"))
        assertEquals("", FeedbackRules.preview("   \n "))
    }

    @Test
    fun longPreviewIsCutWithEllipsis() {
        val preview = FeedbackRules.preview("x".repeat(200))
        assertEquals(80, preview.length)
        assertTrue(preview.endsWith("…"))
        assertEquals("коротко", FeedbackRules.preview("коротко"))
    }

    @Test
    fun dateIsShownInDeviceTimeZone() {
        val moscow = ZoneId.of("Europe/Moscow")
        assertEquals("21.12.2026 03:26", FeedbackRules.formatCreatedAt("2026-12-21T00:26:42.945+00:00", moscow))
        assertEquals("21.12.2026 03:26", FeedbackRules.formatCreatedAt("2026-12-21T00:26:42.945123+00:00", moscow))
    }

    @Test
    fun unparsableDateIsReturnedAsIs() {
        assertEquals("вчера", FeedbackRules.formatCreatedAt("вчера"))
    }

    @Test
    fun kindLabelsAndWireValues() {
        assertEquals("bug", FeedbackKind.BUG.wire)
        assertEquals("idea", FeedbackKind.IDEA.wire)
        assertEquals(FeedbackKind.IDEA, FeedbackKind.fromWire("idea"))
        assertNull(FeedbackKind.fromWire("other"))
    }
}
