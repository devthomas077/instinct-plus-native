package com.thomas0maged.relay.data

/** One role in the chain: who it is, which model answers, and what it is told to do. */
data class TeamRole(val name: String, val modelId: String)

/** What one role said, and why it said nothing when it could not. */
data class TeamTurn(val role: String, val text: String, val note: String = "")

/**
 * Several roles in one conversation passing work to each other: the writer produces,
 * the reviewer reads it and either fixes it or says plainly that nothing is wrong,
 * and the judge reads both and says what stands.
 *
 * The chain never invents a role's answer and never runs the same model twice for a
 * role whose provider is out of quota: that role is reported as skipped instead.
 */
object TeamChain {

    fun defaultRoles(): List<TeamRole> = listOf(
        TeamRole("كاتب", "instinct"),
        TeamRole("مراجع", "instinct"),
        TeamRole("حاكم", "instinct")
    )

    fun writerPrompt(): String =
        "You are the writer. Produce the best answer you can to what the user asked. " +
            "Answer only with the answer itself, no preamble and no mention of roles."

    fun reviewerPrompt(): String =
        "You are the reviewer. Read the draft below and check it against what the user asked. " +
            "If something is wrong, missing or wrong-headed, return the corrected answer in full. " +
            "If it is correct, reply with exactly: NOTHING_WRONG - and nothing else. " +
            "Never invent a correction just to have something to say."

    fun judgePrompt(): String =
        "You are the judge. You get the draft and the reviewer's response. " +
            "Say what stands: the final answer the user should read. If the reviewer said NOTHING_WRONG, " +
            "judge the draft on its own. Be short about what you changed, then give the answer."

    /** True when a role answered by saying there was nothing to fix. */
    fun saysNothingWrong(review: String): Boolean {
        val t = review.trim()
        if (t.isEmpty()) return false
        return t.startsWith("NOTHING_WRONG") || t.contains("NOTHING_WRONG")
    }

    /**
     * Runs the three steps in order. `ask` is given (role name, prompt, the text to answer)
     * and returns the model's reply. `blocked` returns a reason when that model's provider
     * has no quota left, or an empty string when it is fine.
     */
    suspend fun run(
        question: String,
        roles: List<TeamRole>,
        ask: suspend (role: String, prompt: String, text: String) -> String,
        blocked: (String) -> String,
        onTurn: (TeamTurn) -> Unit
    ): List<TeamTurn> {
        val turns = ArrayList<TeamTurn>()
        val list = if (roles.size >= 3) roles.take(3) else roles + List(3 - roles.size) { roles.lastOrNull() ?: TeamRole("كاتب", "instinct") }
        val writer = list[0]
        val reviewer = list[1]
        val judge = list[2]

        fun stop(t: TeamTurn): List<TeamTurn> {
            turns.add(t)
            onTurn(t)
            return turns
        }

        val wWhy = blocked(writer.modelId)
        if (wWhy.isNotEmpty()) return stop(TeamTurn(writer.name, "", wWhy))
        val draft = try {
            ask(writer.name, writerPrompt(), question)
        } catch (e: Exception) {
            return stop(TeamTurn(writer.name, "", "الموديل ما ردش: " + (e.message ?: e.javaClass.simpleName)))
        }
        turns.add(TeamTurn(writer.name, draft))
        onTurn(turns.last())

        val rWhy = blocked(reviewer.modelId)
        if (rWhy.isNotEmpty()) return stop(TeamTurn(reviewer.name, "", rWhy))
        val review = try {
            ask(reviewer.name, reviewerPrompt(), question + "\n\nDraft:\n" + draft)
        } catch (e: Exception) {
            return stop(TeamTurn(reviewer.name, "", "الموديل ما ردش: " + (e.message ?: e.javaClass.simpleName)))
        }
        val clean = saysNothingWrong(review)
        turns.add(TeamTurn(reviewer.name, review, if (clean) "مفيش حاجة غلط" else ""))
        onTurn(turns.last())

        val jWhy = blocked(judge.modelId)
        if (jWhy.isNotEmpty()) return stop(TeamTurn(judge.name, "", jWhy))
        val final = try {
            ask(
                judge.name,
                judgePrompt(),
                question + "\n\nDraft:\n" + draft + "\n\nReviewer:\n" + review
            )
        } catch (e: Exception) {
            return stop(TeamTurn(judge.name, "", "الموديل ما ردش: " + (e.message ?: e.javaClass.simpleName)))
        }
        turns.add(TeamTurn(judge.name, final))
        onTurn(turns.last())
        return turns
    }
}
