package com.thomas0maged.relay.data

/**
 * Whether the room has already answered a row this phone wrote.
 *
 * `api/messages` carries `state` and `answered_ms`, and both are computed from the worker's own
 * `reply_to` link: a row the worker answered comes back as `answered` with `answered_ms` set
 * (measured in his room: 14 of 30 rows carry `answered_ms`). That is the answer to "sent forever"
 * that needs no deploy and no `reply_status` call: the phone does not have to ask about an id the
 * server never issued, because the room already says which of its rows were answered.
 *
 * `quote_id` is not used here. It means a quotation, and null is its correct value when nothing is
 * quoted, so it says nothing about whether a reply exists.
 */
object Answered {
    private val STATES = setOf("answered", "seen", "read", "ok", "delivered", "picked_up")

    fun stateIsAnswered(state: String?): Boolean =
        !state.isNullOrBlank() && state.trim().lowercase() in STATES

    /** The newest room row with these words that the worker has answered, or null. */
    fun answeredTwin(body: String, remote: List<Msg>): Msg? {
        if (body.isBlank()) return null
        return remote
            .filter { it.isOut && it.body == body && stateIsAnswered(it.state) }
            .maxByOrNull { it.createdAt ?: "" }
    }
}
