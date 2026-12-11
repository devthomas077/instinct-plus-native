package com.thomas0maged.relay.data

data class Msg(
    val id: String,
    val direction: String,
    val body: String,
    val createdAt: String?,
    val state: String?,
    val pending: Boolean = false,
    val failed: Boolean = false,
    val deleted: Boolean = false,
    val pinned: Boolean = false,
    val fileId: String? = null,
    val quoteId: String? = null,
    val reactions: String? = null,
    val fileKind: String? = null,
    val fileName: String? = null,
    val fileSize: Long = 0L,
    val error: String? = null,
    /** meta.model from the worker: which model actually wrote this reply. */
    val model: String? = null,
    /** meta.label from the worker: that model's name, already written out for a screen. */
    val modelLabel: String? = null,
    /**
     * meta.failed from the worker. A turn it gave up on comes back as a saved row that says the
     * reply took too long. That row is not an answer, so the chat does not draw it as one: the
     * question it answers carries the retry instead, and a retry that works leaves nothing stale
     * behind it. Run 48379839424 showed the old shape, the apology sitting above the real answer.
     */
    val metaFailed: Boolean = false,
    /** "main", or the id of the fork this row belongs to. */
    val branch: String = "main"
) {
    val isOut: Boolean get() = direction == "out"
}

data class Conv(
    val id: String,
    val title: String,
    val lastMessage: String,
    val lastAt: String,
    val msgCount: Int,
    val unread: Int
)

data class Hit(val title: String, val url: String, val snippet: String)

data class Sched(val id: String, val body: String, val sendAt: String, val status: String)

data class Found(
    val id: String,
    val body: String,
    val createdAt: String,
    val archived: Boolean,
    val fileId: String?
)

data class SyncResult(
    val messages: List<Msg>,
    val deleted: List<String>,
    val nextSince: String
)
