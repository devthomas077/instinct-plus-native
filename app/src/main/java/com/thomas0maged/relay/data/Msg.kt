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
