package com.thomas0maged.relay.data.dispatch

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The bridge between dispatch-tools.json and the agent loop.
 *
 * One row becomes one tool. The loop already maps a tool name to `suspend (String) -> String` and
 * prints each description in its system prompt, so nothing in the loop changes: this hands it a
 * bigger map. The call itself runs on the IO dispatcher, because the loop's own timeout counts
 * wall clock and a request on the main thread would be a NetworkOnMainThreadException instead.
 */
class DispatchRegistry(
    val catalog: List<ApiTool>,
    private val runner: DispatchRunner = DispatchRunner(),
    /** Off by default: a held row is in the file and out of the prompt. */
    private val offerHeld: Boolean = false
) {
    /** The rows the model is offered. */
    val offered: List<ApiTool> = catalog.filter { offerHeld || it.ready }

    /** Rows registered but not offered, with the reason, so the count is never a mystery. */
    val held: List<ApiTool> = catalog.filter { !it.ready }

    fun tools(): Map<String, suspend (String) -> String> {
        val out = LinkedHashMap<String, suspend (String) -> String>(offered.size)
        for (t in offered) {
            val call: suspend (String) -> String = { input ->
                withContext(Dispatchers.IO) { runner.call(t, input) }
            }
            out[t.toolName] = call
        }
        return out
    }

    fun descriptions(): Map<String, String> {
        val out = LinkedHashMap<String, String>(offered.size)
        for (t in offered) out[t.toolName] = t.promptLine()
        return out
    }

    /** What the dispatch half costs every agent prompt, in characters. Reported, not hidden. */
    fun promptChars(): Int = offered.sumOf { it.promptLine().length }

    fun byId(id: String): ApiTool? = catalog.firstOrNull { it.id == id }

    companion object {
        /** Where the file lives in the APK. Same bytes as the one the tool was built from. */
        const val ASSET = "dispatch-tools.json"

        fun fromJson(json: String, runner: DispatchRunner = DispatchRunner()): DispatchRegistry =
            DispatchRegistry(DispatchCatalog.parse(json), runner)
    }
}
