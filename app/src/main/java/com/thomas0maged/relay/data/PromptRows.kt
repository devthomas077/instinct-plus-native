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
 * Shape, not a search for those two strings: it must read like an instruction to a machine, which
 * means a persona or an imperative opener AND a marker that only appears when someone is
 * programming a model. His own English ("What can you do", "Can I get a api key from you") has
 * neither and stays.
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

private val MACHINE_MARKERS = listOf(
    "reply with only",
    "respond with only",
    "and nothing else",
    "each reply must",
    "exactly one json",
    "do not explain",
    "output only",
    "user:",
    "\nassistant:",
)

fun isPromptRow(body: String): Boolean {
    val text = body.trim()
    if (text.isEmpty()) return false
    val lower = text.lowercase()
    // A persona block is never something he types, whatever else it carries.
    if (PERSONA_OPENERS.any { lower.startsWith(it) }) return true
    val opens = INSTRUCTION_OPENERS.any { lower.startsWith(it) }
    val marker = MACHINE_MARKERS.any { lower.contains(it) }
    return opens && marker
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
