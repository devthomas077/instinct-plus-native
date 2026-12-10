package com.thomas0maged.relay.data.dispatch

/**
 * Whether a call may be made right now, and if not, what to tell the model.
 *
 * 57 of the 95 rows publish no rate limit at all. That is unknown, not permission: an agent that
 * can call in a loop will find the ceiling of an unpublished limit by hitting it, and the account
 * that gets throttled is his phone's IP. So the dispatcher keeps its own conservative default,
 * well under the strictest published limit in the file, and answers with the wait instead of
 * sending the request.
 */
sealed class DispatchVerdict {
    object Allowed : DispatchVerdict()
    /** Called this tool too recently. */
    data class TooSoon(val waitMs: Long) : DispatchVerdict()
    /** The dispatcher's own budget is spent for now, for this tool or overall. */
    data class OutOfBudget(val waitMs: Long, val why: String) : DispatchVerdict()
    /** The provider answered 401/403: it wants a key now, and the rule is to drop it, not add one. */
    data class Bury(val reason: String) : DispatchVerdict()
}

/**
 * The dispatcher's own limits, and the short-lived cache that keeps a repeated question from
 * becoming a repeated request.
 *
 * Defaults: one call per tool per 10 seconds, 50 calls per tool per day, 30 calls in any ten
 * minutes across all tools, and a response reused for ten minutes.
 *
 * The arithmetic behind them, against the limits the file does publish: the tightest per-minute
 * limits are goldprice_dev and exchangerate_dev at 10 a minute (a 10 s gap is 6), the tightest
 * daily limits are postalcodecheck, areacodecheck and cardbincheck at 100 a day (the cap is 50),
 * and Open Library publishes 1 request a second (a 10 s gap is 6 a minute). Every default sits
 * under every published limit in the file with room, and the 55 rows that publish nothing are
 * held to the same numbers as the 40 that do.
 */
class DispatchGuard(
    private val clock: () -> Long = { System.currentTimeMillis() },
    val perToolGapMs: Long = 10_000,
    val perToolDayMax: Int = 50,
    val globalWindowMs: Long = 600_000,
    val globalMaxCalls: Int = 30,
    val cacheTtlMs: Long = 600_000,
    private val cacheMax: Int = 64
) {
    private val lock = Any()
    private val lastCall = HashMap<String, Long>()
    private val dayCount = HashMap<String, Int>()
    private val dayStart = HashMap<String, Long>()
    private val window = ArrayList<Long>()
    private val cache = LinkedHashMap<String, Pair<Long, String>>()
    private val buried = HashMap<String, String>()

    fun verdict(toolId: String): DispatchVerdict = synchronized(lock) {
        buried[toolId]?.let { return DispatchVerdict.Bury(it) }
        val now = clock()
        lastCall[toolId]?.let { last ->
            val left = perToolGapMs - (now - last)
            if (left > 0) return DispatchVerdict.TooSoon(left)
        }
        val start = dayStart[toolId] ?: now
        if (now - start > 86_400_000L) {
            dayStart[toolId] = now
            dayCount[toolId] = 0
        } else if ((dayCount[toolId] ?: 0) >= perToolDayMax) {
            return DispatchVerdict.OutOfBudget(start + 86_400_000L - now, "the daily cap of " + perToolDayMax + " calls for this tool")
        }
        window.removeAll { now - it >= globalWindowMs }
        if (window.size >= globalMaxCalls) {
            return DispatchVerdict.OutOfBudget(window.first() + globalWindowMs - now, "the dispatcher's " + globalMaxCalls + " calls per " + (globalWindowMs / 60_000) + " minutes")
        }
        DispatchVerdict.Allowed
    }

    /** Recorded only when a request is actually sent. */
    fun took(toolId: String) = synchronized(lock) {
        val now = clock()
        lastCall[toolId] = now
        if (dayStart[toolId] == null || now - (dayStart[toolId] ?: now) > 86_400_000L) {
            dayStart[toolId] = now
            dayCount[toolId] = 0
        }
        dayCount[toolId] = (dayCount[toolId] ?: 0) + 1
        window.add(now)
        if (window.size > 512) window.removeAt(0)
    }

    fun bury(toolId: String, reason: String) = synchronized(lock) {
        buried[toolId] = reason
    }

    fun isBuried(toolId: String): Boolean = synchronized(lock) { buried.containsKey(toolId) }

    fun recall(key: String): Pair<Long, String>? = synchronized(lock) {
        val hit = cache[key] ?: return null
        val age = clock() - hit.first
        if (age > cacheTtlMs) {
            cache.remove(key)
            return null
        }
        hit.first to hit.second
    }

    fun remember(key: String, text: String) = synchronized(lock) {
        cache[key] = clock() to text
        while (cache.size > cacheMax) {
            val oldest = cache.keys.firstOrNull() ?: break
            cache.remove(oldest)
        }
    }

    fun cacheAgeMs(key: String): Long? = synchronized(lock) {
        cache[key]?.let { clock() - it.first }
    }
}
