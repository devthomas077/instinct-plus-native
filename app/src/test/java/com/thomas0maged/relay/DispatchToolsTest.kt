package com.thomas0maged.relay

import com.thomas0maged.relay.data.dispatch.ApiTool
import com.thomas0maged.relay.data.dispatch.DispatchCatalog
import com.thomas0maged.relay.data.dispatch.DispatchGuard
import com.thomas0maged.relay.data.dispatch.DispatchRegistry
import com.thomas0maged.relay.data.dispatch.DispatchRunner
import com.thomas0maged.relay.data.dispatch.DispatchShape
import com.thomas0maged.relay.data.dispatch.DispatchUrl
import com.thomas0maged.relay.data.dispatch.HttpAnswer
import com.thomas0maged.relay.data.dispatch.decode
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The dispatch half of the tool layer, checked without a network.
 *
 * The live calls were made once, by hand, against the real endpoints (see the delivery note). What
 * has to hold on every build is the part that decides the request: the scheme, the encoding, the
 * argument check, the trim, and the guard. Those are the parts a provider will never tell you are
 * wrong, because a badly encoded URL still answers.
 */
class DispatchToolsTest {

    private fun asset(): File {
        val candidates = listOf(
            File("src/main/assets/dispatch-tools.json"),
            File("app/src/main/assets/dispatch-tools.json")
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("dispatch-tools.json not found from " + File(".").absolutePath)
    }

    private fun catalog(): List<ApiTool> = DispatchCatalog.parse(asset().readText())

    private fun tool(id: String): ApiTool = catalog().first { it.id == id }

    /** A runner whose network is a function, so a test can answer without a socket. */
    private fun runner(
        guard: DispatchGuard = DispatchGuard(),
        answer: (String) -> HttpAnswer = { HttpAnswer(200, "{\"ok\":true}") }
    ): DispatchRunner = DispatchRunner(guard = guard, fetch = { url, _ -> answer(url) })

    // ---- the file itself -------------------------------------------------------------------

    @Test
    fun everyRowIsHttpsAndTheFiveCleartextRowsWereRaised() {
        val all = catalog()
        assertEquals(95, all.size)
        assertTrue(all.all { it.urlTemplate.startsWith("https://") })
        val raised = all.filter { it.upgradedToHttps }.map { it.id }.sorted()
        assertEquals(
            listOf("7timer", "bank_of_russia", "guerrilla_mail", "mygene_info", "open_government_ireland"),
            raised
        )
    }

    @Test
    fun noRowCarriesAKeyOrAToken() {
        for (t in catalog()) {
            val u = t.urlTemplate.lowercase()
            assertFalse(t.id, u.contains("key=") || u.contains("token=") || u.contains("apikey"))
        }
    }

    @Test
    fun everyRowBecomesOneToolWithADescriptionTheModelCanPickFrom() {
        val all = catalog()
        assertEquals(all.size, all.map { it.toolName }.distinct().size)
        for (t in all) {
            assertTrue(t.id, t.toolName.startsWith("api_"))
            val line = t.promptLine()
            assertTrue(t.id, line.contains(if (t.params.isEmpty()) "no arguments" else "args:"))
            if (t.params.isNotEmpty()) {
                // The example input in the description has to be the JSON the runner will accept.
                val example = JSONObject(t.exampleInput())
                for (p in t.requiredParams) assertTrue(t.id + " missing " + p.name, example.has(p.name))
                DispatchUrl.args(t, t.exampleInput())
            }
        }
    }

    @Test
    fun theTwoRowsThatCannotAnswerAreHeldBackAndTheRestAreOffered() {
        val reg = DispatchRegistry.fromJson(asset().readText(), runner())
        assertEquals(95, reg.catalog.size)
        assertEquals(93, reg.offered.size)
        assertEquals(listOf("daleelak", "datamuse"), reg.held.map { it.id }.sorted())
        assertFalse(reg.tools().containsKey("api_datamuse"))
        // Held is a refusal with a reason, not a silent gap: a model that calls it anyway is told why.
        assertTrue(reg.catalog.first { it.id == "datamuse" }.promptLine().contains("held"))
    }

    @Test
    fun thePromptCostOfTheDispatchHalfIsKnown() {
        // 93 rows of one line each. If a future edit doubles this, the agent prompt pays for it
        // on every turn, so the number is asserted rather than discovered in production.
        val chars = DispatchRegistry.fromJson(asset().readText(), runner()).promptChars()
        assertTrue("prompt cost was " + chars, chars in 8_000..16_000)
    }

    // ---- the request -----------------------------------------------------------------------

    @Test
    fun pathAndQueryValuesArePercentEncoded() {
        val t = tool("country")
        val url = DispatchUrl.build(t, DispatchUrl.args(t, "{\"ip\":\"2001:db8::1\",\"fields\":\"city,continent\"}"))
        assertEquals("https://api.country.is/2001%3Adb8%3A%3A1?fields=city%2Ccontinent", url)
    }

    @Test
    fun aSpaceInAQueryValueIsEncodedAndNotAPlus() {
        val t = tool("open_library")
        val url = DispatchUrl.build(t, DispatchUrl.args(t, "{\"q\":\"the hobbit\"}"))
        assertEquals("https://openlibrary.org/search.json?q=the%20hobbit", url)
    }

    @Test
    fun aMissingRequiredArgumentIsNamedWithItsTypeAndExample() {
        val t = tool("7timer")
        val out = runner().call(t, "{\"lon\":23.09,\"lat\":23.09,\"product\":\"astro\"}")
        assertTrue(out, out.startsWith("ERROR:"))
        assertTrue(out, out.contains("output"))
        assertTrue(out, out.contains("missing required argument"))
    }

    @Test
    fun aNumberArgumentThatIsNotANumberIsRefusedBeforeTheRequest() {
        var sent = 0
        val r = runner(answer = { sent++; HttpAnswer(200, "{}") })
        val out = r.call(tool("7timer"), "{\"lon\":\"cairo\",\"lat\":23.09,\"product\":\"astro\",\"output\":\"json\"}")
        assertTrue(out, out.contains("\"lon\" must be a number"))
        assertEquals(0, sent)
    }

    @Test
    fun aSingleArgumentToolAcceptsABareValue() {
        val t = tool("ipapi_co")
        assertEquals(1, t.params.size)
        assertEquals(mapOf("ip" to "8.8.8.8"), DispatchUrl.args(t, "8.8.8.8"))
    }

    @Test
    fun aToolWithNoArgumentsBuildsTheBareUrl() {
        val t = tool("uk_bank_holidays")
        assertEquals("https://www.gov.uk/bank-holidays.json", DispatchUrl.build(t, DispatchUrl.args(t, "")))
        assertEquals(0, t.params.size)
    }

    @Test
    fun numbersFromTheModelArriveAsNumbers() {
        val t = tool("7timer")
        val url = DispatchUrl.build(
            t,
            DispatchUrl.args(t, "{\"lon\":23.09,\"lat\":-5,\"product\":\"civil\",\"output\":\"json\"}")
        )
        assertTrue(url, url.contains("lon=23.09"))
        assertTrue(url, url.contains("lat=-5"))
    }

    // ---- the response ----------------------------------------------------------------------

    @Test
    fun xmlLosesItsCommentsAndIndentationButKeepsItsElements() {
        val xml = "<?xml version=\"1.0\"?>\n<!-- a comment -->\n<kurzy>\n  <radek kod=\"EUR\" kurz=\"24,450\"/>\n</kurzy>"
        val out = DispatchShape.shape(xml, "xml")
        assertFalse(out, out.contains("<!--"))
        assertTrue(out, out.contains("<radek kod=\"EUR\" kurz=\"24,450\"/>"))
    }

    @Test
    fun aLongListKeepsItsShapeAndSaysWhatItDropped() {
        val o = JSONObject()
        val events = JSONArray()
        for (i in 0 until 400) events.put(JSONObject().put("date", "2026-01-" + i).put("title", "holiday number " + i))
        o.put("england-and-wales", JSONObject().put("events", events))
        val out = DispatchShape.shape(o.toString(), "json")
        assertTrue("was " + out.length, out.length <= DispatchShape.MAX_CHARS + 80)
        // Still JSON, still says which list was cut and by how much.
        val back = JSONObject(out)
        val note = back.getJSONObject("_dispatch_trimmed")
        assertEquals("england-and-wales.events", note.getString("path"))
        assertTrue(note.getInt("dropped") > 0)
        assertEquals(400, note.getInt("kept") + note.getInt("dropped"))
    }

    @Test
    fun aShortBodyIsReturnedWholeAndNothingIsAddedToIt() {
        val body = "{\"ip\":\"77.1.2.3\",\"country\":\"DE\"}"
        val out = JSONObject(DispatchShape.shape(body, "json"))
        assertEquals("77.1.2.3", out.getString("ip"))
        assertEquals("DE", out.getString("country"))
        // No trim note on a body that needed no trimming. (Key order is org.json's, not the
        // server's: the body is re-serialized, which a model reads the same way.)
        assertFalse(out.has("_dispatch_trimmed"))
    }

    @Test
    fun aListLongerThanTenIsWrappedSoTheCountSurvives() {
        val arr = JSONArray()
        for (i in 0 until 40) arr.put(JSONObject().put("n", i))
        val out = JSONObject(DispatchShape.shape(arr.toString(), "json"))
        assertEquals(40, out.getInt("total_items"))
        assertTrue(out.getInt("showing") <= DispatchShape.MAX_ITEMS)
    }

    @Test
    fun windows1251IsDecodedWithItsOwnCharsetAndNotAsUtf8() {
        // The Bank of Russia answers windows-1251 while declaring it in the XML prolog.
        val head = "<?xml version=\"1.0\" encoding=\"windows-1251\"?><Valute><Name>".toByteArray(Charsets.ISO_8859_1)
        val name = "Австралийский доллар".toByteArray(charset("windows-1251"))
        val text = decode(head + name, "application/xml")
        assertTrue(text, text.contains("Австралийский доллар"))
    }

    // ---- the guard -------------------------------------------------------------------------

    @Test
    fun theSecondCallToTheSameToolIsRefusedWithTheWait() {
        var now = 1_000_000L
        val guard = DispatchGuard(clock = { now })
        val r = runner(guard) { HttpAnswer(200, "{\"a\":1}") }
        val t = tool("7timer")
        val first = r.call(t, "{\"lon\":1,\"lat\":1,\"product\":\"civil\",\"output\":\"json\"}")
        assertTrue(first, first.startsWith("{"))
        now += 2_000
        val second = r.call(t, "{\"lon\":2,\"lat\":1,\"product\":\"civil\",\"output\":\"json\"}")
        assertTrue(second, second.startsWith("RATE LIMITED:"))
        assertTrue(second, second.contains("8s"))
        now += 9_000
        val third = r.call(t, "{\"lon\":3,\"lat\":1,\"product\":\"civil\",\"output\":\"json\"}")
        assertTrue(third, third.startsWith("{"))
    }

    @Test
    fun theSameRequestInsideTheWindowIsAnsweredFromMemoryWithoutASocket() {
        var sent = 0
        val r = runner(answer = { sent++; HttpAnswer(200, "{\"a\":1}") })
        val t = tool("uk_bank_holidays")
        r.call(t, "")
        val again = r.call(t, "")
        assertEquals(1, sent)
        assertTrue(again, again.startsWith("[same request made"))
    }

    @Test
    fun aProviderThatStartsAskingForAKeyIsDroppedNotRetried() {
        var sent = 0
        val r = runner(answer = { sent++; HttpAnswer(403, "forbidden") })
        val t = tool("nobel_prize")
        val first = r.call(t, "")
        assertTrue(first, first.contains("403"))
        val second = r.call(t, "{\"name\":\"curie\"}")
        assertTrue(second, second.contains("dropped"))
        assertEquals(1, sent)
    }

    @Test
    fun aServerErrorIsAnObservationNotACrash() {
        val r = runner(answer = { HttpAnswer(503, "upstream is down") })
        val out = r.call(tool("uk_bank_holidays"), "")
        assertTrue(out, out.startsWith("ERROR:") && out.contains("503"))
    }

    @Test
    fun theGlobalBudgetStopsALoopEvenAcrossDifferentTools() {
        var now = 1_000_000L
        val guard = DispatchGuard(clock = { now }, globalMaxCalls = 3)
        val r = runner(guard) { HttpAnswer(200, "{\"a\":1}") }
        for (id in listOf("uk_bank_holidays", "czech_national_bank", "dogs")) {
            assertFalse(r.call(tool(id), "").startsWith("RATE LIMITED"))
            now += 1_000
        }
        val blocked = r.call(tool("country"), "{\"ip\":\"1.2.3.4\"}")
        assertTrue(blocked, blocked.startsWith("RATE LIMITED:"))
    }

    @Test
    fun aHeldRowIsRefusedBeforeAnyRequest() {
        var sent = 0
        val r = runner(answer = { sent++; HttpAnswer(200, "{}") })
        val out = r.call(tool("daleelak"), "{\"asset\":\"us-dollar\"}")
        assertTrue(out, out.startsWith("ERROR:") && out.contains("not available"))
        assertEquals(0, sent)
    }

    @Test
    fun theRegistryOffersEveryRowAsASuspendToolNamedForTheLoop() {
        val reg = DispatchRegistry.fromJson(asset().readText(), runner())
        val tools = reg.tools()
        val help = reg.descriptions()
        assertEquals(reg.offered.size, tools.size)
        assertEquals(tools.keys, help.keys)
        assertNotNull(tools["api_7timer"])
        assertTrue(tools.keys.all { it.startsWith("api_") })
    }
}
