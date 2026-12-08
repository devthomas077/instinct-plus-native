package com.thomas0maged.relay.data

/**
 * A row in the chat that is really a machine instruction, not something he typed.
 *
 * The relay-model lane stores the whole prompt block as an outgoing message, so the phone shows
 * "You are an agent working for one person on his phone…" as if he had written it, and tool
 * instructions like "Use the convert tool to change 10 km to miles and reply with only the tool
 * output." as if he had asked for them. Run 48067837084 photographed two of those pairs sitting
 * in his conversation (frames 01-chat, 17-offline-open, 33-composer-task-mode, 34-drawer-back).
 *
 * The worker is being taught to hide them by shape. This is the same rule on the phone, because
 * the phone keeps its own copy: once the server stops sending them, the rows already in the local
 * store would keep showing, and he would rightly say it was not fixed.
 *
 * Shape, not a search for those strings: it must read like an instruction to a machine. That is a
 * persona block, or a named tool together with a directive on how to answer, or an imperative
 * opener together with a marker only used when programming a model. His own English ("What can you
 * do", "Can I get a api key from you") has none of those and stays.
 */
private val PERSONA_OPENERS = listOf(
    "you are an agent working for one person",
    "you are instinct, the assistant",
    "you are instinct the assistant",
    "you are a helpful assistant",
)

private val INSTRUCTION_OPENERS = listOf(
    "you are ",
    "use the ",
    "act as ",
    "system:",
    "instructions:",
)

// A tool instruction names a tool and tells the model how to answer. Both together are the tell:
// "What is the current weather in Cairo? Use the weather tool and reply with its output only." is a
// prompt, while his own "use the weather tool to check cairo" names a tool and asks a question.
private val TOOL_MENTION = Regex("""\buse (the )?[a-z0-9_]+ tool\b""", RegexOption.IGNORE_CASE)

private val REPLY_DIRECTIVES = listOf(
    "reply with",
    "respond with",
    "output only",
    "and nothing else",
    "each reply must",
    "exactly one json",
    "do not explain",
    "tool output",
)

// Weak on its own: a line break with a role name is a chat transcript as often as a prompt.
private val WEAK_MARKERS = listOf(
    "user:",
    "\nassistant:",
)

fun isPromptRow(body: String): Boolean {
    val text = body.trim()
    if (text.isEmpty()) return false
    val lower = text.lowercase()
    // A persona block is never something he types, whatever else it carries.
    if (PERSONA_OPENERS.any { lower.startsWith(it) }) return true
    val directive = REPLY_DIRECTIVES.any { lower.contains(it) }
    // A named tool plus a directive is a prompt even when it opens with a question, which is the
    // shape that walked past the first version of this rule in run 48072529765.
    if (TOOL_MENTION.containsMatchIn(lower) && directive) return true
    val opens = INSTRUCTION_OPENERS.any { lower.startsWith(it) }
    return opens && (directive || WEAK_MARKERS.any { lower.contains(it) })
}

/**
 * The rows the chat may show.
 *
 * A machine instruction goes, and so does the answer that came straight back to it: hiding only
 * the question leaves an answer to nothing on his screen, which reads as a bug of its own and is
 * the corpse of a different one. The answer is dropped by adjacency, never by its text, because a
 * reply that mentions a tool is indistinguishable from a real answer about a tool.
 */
fun visibleRows(rows: List<Msg>): List<Msg> {
    val kept = ArrayList<Msg>(rows.size)
    var hideTheAnswer = false
    for (row in rows) {
        if (row.isOut && isPromptRow(row.body)) {
            hideTheAnswer = true
            continue
        }
        if (hideTheAnswer) {
            hideTheAnswer = false
            // Only the reply that answers it goes; his own next message is not collateral.
            if (!row.isOut) continue
        }
        kept.add(row)
    }
    return kept
}
