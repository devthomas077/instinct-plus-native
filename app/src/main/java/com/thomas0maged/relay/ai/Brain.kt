package com.thomas0maged.relay.ai

/**
 * One entry point, several backends. Tries each provider in order and moves to the
 * next when one fails (rate limit, quota, timeout, bad key), so a free tier running
 * dry does not leave the app mute.
 */
class Brain(private val providers: List<ChatProvider>) {

    val order: List<String> get() = providers.map { it.id }

    suspend fun reply(history: List<Turn>, system: String = ""): ProviderReply {
        val failures = ArrayList<String>()
        for (p in providers) {
            try {
                return p.reply(history, system)
            } catch (e: Exception) {
                failures.add(p.id + ": " + (e.message ?: e.javaClass.simpleName))
            }
        }
        throw ProviderException("chain", 0, failures.joinToString(" | "))
    }

    companion object {
        fun fromKeys(geminiKey: () -> String, groqKey: () -> String): Brain =
            Brain(listOf(GeminiProvider(geminiKey), GroqProvider(groqKey)))
    }
}
