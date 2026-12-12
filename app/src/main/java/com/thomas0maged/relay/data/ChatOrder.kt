package com.thomas0maged.relay.data

/**
 * The order the chat draws its rows in.
 *
 * The store hands them back by `created_at`, which is right until two questions are typed within a
 * second of each other: the reply to the first can carry a later timestamp than the second
 * question, and then it is drawn under the wrong question while the server's own link says exactly
 * which question it answers (the developer proved 16 of 16 replies carry `reply_to`).
 *
 * A reply carries the id of the row it answers, so the honest order is: a reply sits directly
 * after the row it quotes. Rows with no link keep the order they came in.
 *
 * Today this changes nothing, and that is on purpose: `api/messages` returns `quote_id: null` on
 * every row (measured 12 Dec: 0 of 30 in his room), so nothing has a link to place. It is written
 * now so the day the worker starts sending the link the order is already right, and so the rule
 * has a test instead of a hope.
 */
object ChatOrder {
    fun thread(rows: List<Msg>): List<Msg> {
        if (rows.none { !it.quoteId.isNullOrBlank() }) return rows
        val byId = rows.associateBy { it.id }
        val children = rows
            .filter { r -> !r.quoteId.isNullOrBlank() && byId.containsKey(r.quoteId) }
            .groupBy { it.quoteId!! }
        val placed = HashSet<String>(rows.size)
        val out = ArrayList<Msg>(rows.size)
        for (r in rows) {
            val parent = r.quoteId
            if (!parent.isNullOrBlank() && byId.containsKey(parent)) continue
            out.add(r)
            placed.add(r.id)
            children[r.id]?.forEach { c -> if (placed.add(c.id)) out.add(c) }
        }
        return out
    }
}
