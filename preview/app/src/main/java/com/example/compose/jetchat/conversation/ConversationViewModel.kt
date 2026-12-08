/*
 * Copyright 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.example.compose.jetchat.conversation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import androidx.lifecycle.ViewModel
import com.example.compose.jetchat.R
import com.thomas0maged.relay.preview.Relay

/**
 * Holds the conversation state so it survives configuration changes, and handles message
 * actions such as liking a message.
 *
 * @param channel the channel of the conversation
 */
class ConversationViewModel(channel: String) : ViewModel() {

    var uiState by mutableStateOf(
        ConversationUiState(
            channelName = "I+",
            channelMembers = 1,
            initialMessages = emptyList(),
        ),
    )
        private set

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var seq = 0

    init {
        refresh()
    }

    /** Kept from the sample: a double tap likes a row. */
    fun toggleLike(messageId: String) {
        uiState.toggleLike(messageId)
    }

    /** Reads the thread the worker serves. Nothing is invented when it cannot be read. */
    fun refresh() {
        scope.launch {
            val rows = try {
                Relay.messages()
            } catch (e: Exception) {
                main { uiState.upsert(unreachable(e)) }
                return@launch
            }
            val list = rows.asReversed().map { row ->
                Message(
                    author = if (row.out) ME else ASSISTANT,
                    content = row.body,
                    timestamp = Relay.clock(row.at),
                    id = row.id,
                    authorImage = if (row.out) R.drawable.ic_baseline_person_24 else R.drawable.ic_jetchat,
                )
            }
            main { uiState.replaceAll(list) }
        }
    }

    /** Sends what he typed, then draws the reply as the worker streams it. */
    fun send(text: String) {
        val body = text.trim()
        if (body.isEmpty()) return
        val outgoingId = "out-" + System.currentTimeMillis() + "-" + (seq++)
        val replyId = "reply-" + outgoingId
        uiState.upsert(
            Message(
                author = ME,
                content = body,
                timestamp = Relay.clock(null),
                id = outgoingId,
                authorImage = R.drawable.ic_baseline_person_24,
            ),
        )
        uiState.upsert(
            Message(
                author = ASSISTANT,
                content = "",
                timestamp = Relay.clock(null),
                id = replyId,
                authorImage = R.drawable.ic_jetchat,
            ),
        )
        scope.launch {
            val acc = StringBuilder()
            Relay.streamChat(
                text = body,
                onDelta = { delta ->
                    acc.append(delta)
                    val drawn = acc.toString()
                    main {
                        uiState.upsert(
                            Message(
                                author = ASSISTANT,
                                content = drawn,
                                timestamp = Relay.clock(null),
                                id = replyId,
                                authorImage = R.drawable.ic_jetchat,
                            ),
                        )
                    }
                },
                onDone = { refresh() },
                onError = { why ->
                    main {
                        uiState.removeMessage(replyId)
                        uiState.upsert(
                            Message(
                                author = ASSISTANT,
                                content = why,
                                timestamp = Relay.clock(null),
                                id = "error-" + replyId,
                            ),
                        )
                    }
                },
            )
        }
    }

    private fun unreachable(e: Exception): Message = Message(
        author = ASSISTANT,
        content = "مش قادر أوصل للسيرفر: " + (e.message ?: e.javaClass.simpleName),
        timestamp = Relay.clock(null),
        id = "unreachable",
    )

    private fun main(block: () -> Unit) {
        android.os.Handler(android.os.Looper.getMainLooper()).post(block)
    }

    private companion object {
        // Must match R.string.author_me in values-ar: the bubble side is decided by this.
        const val ME = "أنا"
        const val ASSISTANT = "I+"
    }
}
