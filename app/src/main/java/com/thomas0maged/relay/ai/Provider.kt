package com.thomas0maged.relay.ai

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** One turn of a conversation, role is "user" or "assistant". */
data class Turn(val role: String, val text: String)

data class ProviderReply(val text: String, val provider: String, val model: String)

class ProviderException(
    val provider: String,
    val status: Int,
    message: String
) : Exception(message)

interface ChatProvider {
    val id: String
    val label: String
    suspend fun reply(history: List<Turn>, system: String): ProviderReply
}

object Http {
    val json = "application/json; charset=utf-8".toMediaType()
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .build()
}
