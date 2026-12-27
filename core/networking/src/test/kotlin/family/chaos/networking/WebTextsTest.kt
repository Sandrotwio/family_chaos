package family.chaos.networking

import family.chaos.games.animal.Prompt
import family.chaos.games.orchestra.Instrument
import family.chaos.protocol.Achievement
import family.chaos.protocol.Avatars
import family.chaos.protocol.Protocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The browser version repeats a few lists by hand; this notices when they drift apart. */
class WebTextsTest {
    private val texts = WebFiles.serve("texts.js")!!.bytes.decodeToString()
    private val app = WebFiles.serve("app.js")!!.bytes.decodeToString()

    @Test
    fun `browser knows every picture, instrument, award, avatar and game in both languages`() {
        Prompt.entries.forEach {
            assertTrue(it.name, texts.contains("""${it.name}: "${it.picture}""""))
            assertTrue(it.name, Regex("""\b${it.name}: "\p{L}""").findAll(texts).count() >= 2)
        }
        (Instrument.entries.map { it.name } + Achievement.entries.map { it.name }).forEach {
            assertTrue(it, Regex("""\b$it: "\p{L}""").findAll(texts).count() >= 2)
        }
        allGames.all.forEach { assertTrue(it.id, Regex("""\b${it.id}: """").findAll(texts).count() >= 5) }
        assertTrue(texts.contains(Avatars.all.joinToString(", ") { "\"$it\"" }))
        assertEquals("const VERSION = ${Protocol.VERSION};", app.lines().first { it.startsWith("const VERSION") })
    }

    @Test
    fun `both languages have the same texts`() {
        val (de, en) = texts.substringAfter("  de: {").substringBefore("\n};").split("\n  en: {")
        fun keys(block: String) = Regex("""\b(\w+): ["{\[]""").findAll(block).map { it.groupValues[1] }.toList()
        assertEquals(keys(de), keys(en))
    }
}
