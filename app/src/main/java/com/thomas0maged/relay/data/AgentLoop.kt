package com.thomas0maged.relay.data

import org.json.JSONObject

/** One step shown to him as a card: which tool, what it got, what came back, how long it took. */
data class AgentStep(
    val n: Int,
    val tool: String,
    val input: String,
    val output: String,
    val ms: Long,
    val failed: Boolean
)

sealed class AgentResult {
    data class Final(val text: String, val steps: List<AgentStep>) : AgentResult()
    data class Stopped(val reason: String, val steps: List<AgentStep>) : AgentResult()
}

/** What the model said: a final answer, one tool call, or something the loop cannot read. */
sealed class Envelope {
    data class Answer(val text: String) : Envelope()
    data class Call(val tool: String, val input: String) : Envelope()
    data class Invalid(val why: String) : Envelope()
}

object AgentEnvelope {
    /** Pulls the first balanced JSON object out of the reply (models often wrap it in fences). */
    fun firstObject(text: String): String? {
        val start = text.indexOf('{')
        if (start < 0) return null
        var depth = 0
        var inStr = false
        var esc = false
        for (i in start until text.length) {
            val c = text[i]
            if (inStr) {
                if (esc) esc = false else if (c == '\\') esc = true else if (c == '"') inStr = false
                continue
            }
            when (c) {
                '"' -> inStr = true
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return text.substring(start, i + 1)
                }
            }
        }
        return null
    }

    fun parse(reply: String, offered: Set<String>): Envelope {
        val raw = firstObject(reply) ?: return Envelope.Invalid("no JSON object in the reply")
        val o = try {
            JSONObject(raw)
        } catch (e: Exception) {
            return Envelope.Invalid("the JSON did not parse")
        }
        val hasFinal = o.has("final")
        val hasTool = o.has("tool")
        if (hasFinal == hasTool) return Envelope.Invalid("exactly one of \"final\" or \"tool\" is required")
        if (hasFinal) {
            val f = o.opt("final")
            return if (f is String && f.isNotBlank()) Envelope.Answer(f) else Envelope.Invalid("\"final\" must be a non-empty string")
        }
        val tool = o.opt("tool") as? String ?: return Envelope.Invalid("\"tool\" must be a string")
        if (tool !in offered) return Envelope.Invalid("tool \"" + tool + "\" is not one of: " + offered.sorted().joinToString(", "))
        val input = o.opt("input")
        return if (input is String) Envelope.Call(tool, input) else Envelope.Invalid("\"input\" must be a string")
    }

    fun systemPrompt(offered: Set<String>, descriptions: Map<String, String>, language: String = "ar"): String {
        val sb = StringBuilder()
        sb.append("You are Instinct, the assistant that lives on his phone. If he asks who you are, you are Instinct.\n")
        sb.append("You are an agent working for one person on his phone. Each reply must be exactly ONE JSON object and nothing else.\n")
        sb.append("Either a tool call: {\"tool\":\"<name>\",\"input\":\"<string>\"}\n")
        sb.append("Or the final answer: {\"final\":\"<your answer to him>\"}\n")
        sb.append("After a tool call you will get the observation and continue. Never invent an observation. Use a tool only when it helps; if you can answer, answer.\n")
        sb.append("Tools available (and no others):\n")
        for (t in offered.sorted()) sb.append("- ").append(t).append(": ").append(descriptions[t] ?: "").append('\n')
        sb.append("Example: {\"tool\":\"run_js\",\"input\":\"6*7\"} then after the observation 42: {\"final\":\"6*7 is 42\"}\n")
        // The answer follows him, not the prompt: Arabic in, Arabic out.
        sb.append(
            if (language == "en") "Write the answer in English, the language the app is showing him.\n"
            else "Write the answer in Arabic, the way he writes. Arabic in, Arabic out: never answer an Arabic message in English.\n"
        )
        return sb.toString()
    }
}

/** One earlier message, as the model sees it. */
data class Turn(val fromUser: Boolean, val text: String)

/** Twelve turns fit beside a reply with room for eight tool steps; each is capped at 600 chars. */
const val HISTORY_TURNS = 12
const val HISTORY_CHARS = 600

/**
 * The agent loop. `ask` sends the whole transcript to the model and returns its reply;
 * `tools` maps a tool name to a local executor. A tool failure or timeout becomes the
 * observation and the loop goes on. Nothing is called that the model did not ask for.
 */
class AgentLoop(
    private val ask: suspend (String) -> String,
    private val tools: Map<String, suspend (String) -> String>,
    private val descriptions: Map<String, String>,
    private val replyLanguage: String = "ar",
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val maxSteps: Int = 8,
    /** The phone's own clock, read at send time: a model with no clock cannot answer "what day is it". */
    private val now: () -> String = {
        val f = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm EEEE", java.util.Locale.US)
        f.format(java.util.Date()) + " (" + java.util.TimeZone.getDefault().id + ")"
    },
    private val shown: Int = 400
) {
    suspend fun run(
        question: String,
        isStopped: () -> Boolean,
        onStep: (AgentStep) -> Unit,
        history: List<Turn> = emptyList()
    ): AgentResult {
        val offered = tools.keys
        // THE TRANSCRIPT IS A CONTRACT WITH THE SERVER. When text on api/chat_stream is an agent
        // prompt, the worker keeps what comes after the LAST "\nUser: " as the person's own words
        // and stores that as the message. So the marker below (the `transcript.append("\nUser: ")`
        // near the end of this method) must not change shape, and no other "\nUser: " may be added
        // anywhere in this transcript: either change would make every row store the wrong text
        // silently, with nothing on screen to show it. Tell the server side first if it must move.
        val transcript = StringBuilder()
        transcript.append(AgentEnvelope.systemPrompt(offered, descriptions, replyLanguage))
        transcript.append("\nThe date and time on his phone right now: ").append(now()).append('\n')
        // The thread he is looking at, before the question. Without it the model answered a single
        // sentence with no history and said, truthfully, that it had no data about anything.
        val recent = history.filter { it.text.isNotBlank() }.takeLast(HISTORY_TURNS)
        if (recent.isNotEmpty()) {
            transcript.append("\nThe conversation so far, oldest first:\n")
            for (t in recent) {
                transcript.append(if (t.fromUser) "User: " else "Assistant: ")
                    .append(t.text.take(HISTORY_CHARS)).append('\n')
            }
        }
        // The last "\nUser: " in the transcript: the worker splits on it. See the note above.
        transcript.append("\nUser: ").append(question)
        val steps = ArrayList<AgentStep>()
        var corrected = false
        while (true) {
            if (isStopped()) return AgentResult.Stopped("وقفتها بإيدك", steps)
            val reply = try {
                ask(transcript.toString())
            } catch (e: Exception) {
                return AgentResult.Stopped("الموديل ما ردش: " + (e.message ?: e.javaClass.simpleName), steps)
            }
            if (isStopped()) return AgentResult.Stopped("وقفتها بإيدك", steps)
            when (val env = AgentEnvelope.parse(reply, offered)) {
                is Envelope.Answer -> return AgentResult.Final(env.text, steps)
                is Envelope.Invalid -> {
                    if (corrected) return AgentResult.Stopped("الموديل رد بشكل مش مفهوم مرتين (" + env.why + ") فوقفت", steps)
                    corrected = true
                    transcript.append("\nAssistant: ").append(reply.take(600))
                        .append("\nSystem: Invalid reply: ").append(env.why)
                        .append(". Reply with exactly one JSON object, either {\"tool\":..,\"input\":..} or {\"final\":..}.")
                }
                is Envelope.Call -> {
                    if (steps.size >= maxSteps) return AgentResult.Stopped("وصلت لحد " + maxSteps + " خطوات فوقفت", steps)
                    corrected = false
                    val t0 = clock()
                    var failed = false
                    val out = try {
                        tools.getValue(env.tool)(env.input)
                    } catch (e: Throwable) {
                        failed = true
                        "ERROR: " + (e.message ?: e.javaClass.simpleName)
                    }
                    val step = AgentStep(steps.size + 1, env.tool, env.input.take(shown), out.take(shown), clock() - t0, failed || out.startsWith("ERROR") || out.startsWith("خطأ"))
                    steps.add(step)
                    onStep(step)
                    transcript.append("\nAssistant: ").append(reply.take(600))
                        .append("\nObservation (").append(env.tool).append("): ").append(out.take(4000))
                }
            }
        }
    }
}
