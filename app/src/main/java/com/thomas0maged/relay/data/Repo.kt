package com.thomas0maged.relay.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import com.thomas0maged.relay.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

data class NetState(
    val online: Boolean = false,
    val lastSync: String? = null,
    val error: String? = null
)

/**
 * Open for one reason: the guard test needs a repo whose `older()` stays in flight, so it can assert
 * about a page that is genuinely still loading instead of hoping the scheduler left one open.
 */
open class Repo(context: Context) {

    private val appCtx = context.applicationContext

    private val store = MessageStore(context)
    private val api = RelayApi("", provider = { RelayLink.get(appCtx) }, threadProvider = { RelayLink.thread(appCtx) })
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val flushing = AtomicBoolean(false)
    /** Rows being delivered right now, so a send and a queue flush can never post the same words. */
    private val inFlight = java.util.Collections.synchronizedSet(HashSet<String>())

    private val _messages = MutableStateFlow<List<Msg>>(emptyList())
    val messages: StateFlow<List<Msg>> = _messages

    private val _net = MutableStateFlow(NetState())
    val net: StateFlow<NetState> = _net

    init {
        store.requeueStuck()
        // The screen follows the store instead of being told when to look. Before this, _messages
        // changed only when Repo called publish() after one of its own writes, so a row written by
        // anyone else sat in the table unseen until the next Repo action: the gaveUp walk printed
        // "question in store=true, on screen=false" (run 48806018275), which a person reads as
        // "I asked and nothing happened". No operator on top: a StateFlow already keeps only the
        // latest value, so a burst of writes that a slow publish overtakes draws once. (conflate()
        // here is a deprecated no-op on a StateFlow, and this module fails the build on it.)
        scope.launch {
            MessageStore.changes.collect { publish() }
        }
        try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    scope.launch { flush() }
                }
            })
        } catch (e: Exception) {
        }
    }

    private fun publish() {
        // The worker keeps soft-deleted rows in api/messages with an empty body.
        // Rendering them produced empty bubbles, so they never reach the UI.
        // The chat shows one branch at a time: "main" unless a fork is open.
        val rows = store.branch(activeBranch()).filter { m ->
            !m.deleted && (visibleText(m.body) || m.fileId != null)
        }
        // A turn the worker gave up on is saved as a row that apologises for being slow, flagged
        // meta.failed. Drawn as a reply it read as an answer that arrived, with the real answer
        // under it a moment later (run 48379839424). It is not an answer: the row stays in the
        // store but never reaches the screen, and the question it was replying to carries the
        // retry, so a retry that works leaves no apology stranded above the reply.
        _messages.value = withoutGaveUpRows(rows)
    }

    /** Which branch the chat is showing: "main" or a fork id. */
    fun activeBranch(): String = Prefs.get(appCtx, "branch", "main")

    suspend fun switchBranch(id: String) = withContext(Dispatchers.IO) {
        Prefs.put(appCtx, "branch", if (id.isBlank()) "main" else id)
        publish()
    }

    /**
     * Copies the chat up to [messageId] into a new branch and opens it. The main
     * chat keeps every message it had; the dead end lives only inside the branch.
     */
    suspend fun forkFrom(messageId: String): Int = withContext(Dispatchers.IO) {
        val id = "fork-" + System.currentTimeMillis().toString(36)
        val n = store.fork(messageId, id, activeBranch())
        if (n > 0) {
            Prefs.put(appCtx, "branch", id)
            publish()
        }
        n
    }

    suspend fun loadLocal() = withContext(Dispatchers.IO) {
        publish()
    }

    suspend fun refresh(): Boolean = withContext(Dispatchers.IO) {
        try {
            val remote = api.messages()
            // Only the main thread is reconciled with the server; a fork's rows are local.
            // Rows the worker took without sending their copy back are kept on the screen as
            // "sent" (see deliver), so they are reconciled here too: when the room's copy arrives
            // the local row goes, and the sentence shows once, with the server's id.
            val waiting = store.all().filter { it.branch == "main" && (it.pending || it.state == "sent") }
            for (m in remote) store.upsert(m)
            // Matching on the words is the fallback for a row the server never gave an id back for,
            // so it gets a minute, not ten: the same sentence typed twice in one evening is
            // ordinary, and a ten-minute window swallows the second one. Every reconciliation by
            // words is logged, because it is the weaker of the two paths and its count is the
            // measure of how often the id is missing.
            var byWords = 0
            for (p in waiting) {
                // The room's own answer wins: a row the worker marked answered is answered, even if
                // this phone cannot match ids or times with it (Answered.kt). The narrower body
                // window below is only for a row the server has not marked yet.
                val twin = Answered.answeredTwin(p.body, remote)
                val landed = (twin != null && closeEnough(twin.createdAt, p.createdAt, 10 * 60 * 1000L)) ||
                    remote.any { r -> r.isOut && r.body == p.body && closeEnough(r.createdAt, p.createdAt, 60_000L) }
                if (landed) {
                    byWords++
                    // The worker keeps the row under the id the phone sent it, so the row just
                    // upserted from the room IS this message. Deleting it here deleted the room's
                    // own copy: run 49021937287 logged "reconciled by words=1" after each send and
                    // still ended with STORE copies=0 and nothing on screen. A row the room does
                    // not carry is the only one this may remove.
                    if (remote.none { it.id == p.id }) store.delete(p.id)
                }
            }
            if (byWords > 0) android.util.Log.i("I+", "reconciled by words=" + byWords)
            publish()
            sweepStale()
            if (Prefs.get(appCtx, "sync.since", "").isBlank()) Prefs.put(appCtx, "sync.since", nowIso())
            _net.value = NetState(online = true, lastSync = nowIso(), error = null)
            true
        } catch (e: Exception) {
            _net.value = _net.value.copy(online = false, error = e.message)
            false
        }
    }

    /**
     * A send that never got an answer must not sit on the screen forever. A local row still
     * pending after [maxAgeMs] ends as failed, with a tap-to-retry, unless the phone is offline
     * (then "waiting for network" is the truth and the queue keeps it).
     */
    suspend fun sweepStale(maxAgeMs: Long = 60000L) {
        val online = _net.value.online
        val now = System.currentTimeMillis()
        val stale = withContext(Dispatchers.IO) {
            store.all().filter { m ->
                m.pending && !m.failed && ageMs(m.createdAt, now) > maxAgeMs &&
                    (online || m.state == "sent")
            }
        }
        if (stale.isEmpty()) return
        withContext(Dispatchers.IO) {
            for (m in stale) store.markFailed(m.id, "مفيش رد من السيرفر — دوس تعيد")
            publish()
        }
    }

    /**
     * Sends the server finished while the app was closed. The worker writes the reply row
     * itself, so nothing is lost; this only brings it into the phone's own database.
     */
    suspend fun recoverAnswered() = withContext(Dispatchers.IO) {
        val all = store.all()
        // A row the room already marks answered needs nothing asked about it. This used to read
        // quote_id, which is null on every row because it means a quotation, not a reply.
        val answered = all.filter { it.isOut && Answered.stateIsAnswered(it.state) }.map { it.id }.toSet()
        val now = System.currentTimeMillis()
        val waiting = all.filter { m ->
            m.direction == "out" && !m.deleted && !answered.contains(m.id) &&
                ageMs(m.createdAt, now) > 20_000L
        }
        // The newest five, not the oldest. A room keeps the rows nothing ever answered, so asking
        // about the first five asks the same dead questions for ever and the question just typed is
        // never among them: its answer sits on the server and is never tied to it. Run 48494272231
        // drew the answer on screen while the row it belonged to had no link at all.
        for (m in waiting.takeLast(5)) {
            // The id to ask about is the server's, never the phone's. A row this app wrote carries
            // "local-…", and the server has never seen that id: reply_status for it can only come
            // back empty, which is why a row the worker had already answered still read as
            // unanswered (main's correction, 12 Dec). refresh() has already stored the server row
            // that carries the same words, so ask about that one.
            val askedId = if (m.id.startsWith("local-")) {
                all.firstOrNull { r ->
                    !r.id.startsWith("local-") && r.isOut && r.body == m.body &&
                        closeEnough(r.createdAt, m.createdAt)
                }?.id
            } else {
                m.id
            } ?: continue
            val o = try {
                api.replyStatus(askedId)
            } catch (e: Exception) {
                continue
            }
            if (o.optString("state") != "done") continue
            val r = o.optJSONObject("reply") ?: continue
            val id = r.optString("id")
            if (id.isBlank()) continue
            store.upsert(
                Msg(
                    id = id,
                    direction = "in",
                    body = r.optString("body"),
                    createdAt = r.optString("created_at"),
                    state = "sent",
                    pending = false,
                    // The server row, not the local one: refresh() deletes the local row once the
                    // server's copy of the same words arrives, and a link to a deleted row is a
                    // link to nothing.
                    quoteId = askedId
                )
            )
        }
        publish()
    }

    private fun ageMs(iso: String?, now: Long): Long {
        val d = parseIso(iso) ?: return 0L
        return now - d.time
    }

    suspend fun streamText(
        text: String,
        model: String?,
        onDelta: (String) -> Unit,
        onDone: (String) -> Unit,
        onError: (String) -> Unit,
        onOpen: () -> Unit = {},
        onReplyId: (String) -> Unit = {}
    ) = withContext(Dispatchers.IO) {
        val b = activeBranch()
        val fork = b != "main"
        // "Instinct" is not a model behind the worker, it is the assistant itself. Sending it to
        // chat_stream picked whichever raw provider came first, which is why the app called
        // Instinct+ answered "I am not Instinct". Instinct's path is a message row and a reply
        // that arrives when it answers, so it goes through api/send and is waited for here.
        if (!fork && (model.isNullOrBlank() || model.equals("instinct", true))) {
            instinctSend(text, onDelta, onDone, onError, onOpen)
            return@withContext
        }
        // A fork sends the branch's own turns as history; the main chat sends none and the
        // worker reads the thread itself.
        val hist = if (fork) branchHistory(b) else null
        val acc = StringBuilder()
        if (fork) {
            // The server is told not to store anything, so both rows of the exchange are
            // written here, inside the branch, and the main chat never sees them.
            store.upsert(
                Msg(
                    id = "fork-u-" + UUID.randomUUID().toString(),
                    direction = "out",
                    body = text,
                    createdAt = nowIso(),
                    state = "sent",
                    branch = b
                )
            )
            publish()
        }
        try {
            api.streamChat(
                text, model,
                { d -> acc.append(d); onDelta(d) },
                { o ->
                    if (fork) {
                        val reply = o.optString("text").ifBlank { acc.toString() }
                        if (reply.isNotBlank()) {
                            store.upsert(
                                Msg(
                                    id = "fork-a-" + UUID.randomUUID().toString(),
                                    direction = "in",
                                    body = reply,
                                    createdAt = nowIso(),
                                    state = "sent",
                                    model = o.optString("model").ifBlank { null },
                                    branch = b
                                )
                            )
                            publish()
                        }
                    }
                    onReplyId(o.optString("reply_id")); onDone(o.optString("message_id"))
                },
                onError, onOpen,
                dialect = Prefs.dialect(appCtx), history = hist, fork = fork,
                clientNow = clientNowIso(),
                clientTz = TimeZone.getDefault().id,
                clientLocale = Prefs.lang(appCtx)
            )
        } catch (e: Exception) {
            onError(describe(e))
        }
    }

    /**
     * Sends to Instinct and waits for its answer. The row is written by the server, so a reply
     * that lands after this wait is still in the thread on the next refresh instead of lost.
     */
    private suspend fun instinctSend(
        text: String,
        onDelta: (String) -> Unit,
        onDone: (String) -> Unit,
        onError: (String) -> Unit,
        onOpen: () -> Unit
    ) {
        val started = System.currentTimeMillis()
        // His own words go on screen the moment he sends. The server writes the row and only
        // the reply brings it back, so waiting for that leaves the thread empty under a
        // "typing" line for the whole wait, which reads as a message that went nowhere.
        val local = Msg(
            id = "local-" + UUID.randomUUID().toString(),
            direction = "out",
            body = text,
            createdAt = nowIso(),
            state = "sending",
            pending = true
        )
        withContext(Dispatchers.IO) {
            store.upsert(local)
            publish()
        }
        val r = try {
            // Before the call, not after it: a send whose response never comes back logs nothing,
            // so a log that only records successes counts the sends that worked and hides the ones
            // that did not. Two rows of one message on screen with one logged send is what that
            // looks like from the outside (runs 48993559043 and 48995742121).
            android.util.Log.i("I+", "send attempt id=" + local.id + " client=" + local.id + " via=instinct")
            api.send(text, "instinct", null, local.id)
        } catch (e: Exception) {
            withContext(Dispatchers.IO) {
                if (isNetworkError(e)) store.markQueued(local.id, describe(e))
                else store.markFailed(local.id, describe(e))
                publish()
            }
            onError(describe(e))
            return
        }
        // The server's own row takes the local one's place, so the two are never both on screen.
        val msgObj = if (r.has("message") && !r.isNull("message")) r.optJSONObject("message") else null
        withContext(Dispatchers.IO) {
            if (msgObj != null) {
                store.delete(local.id)
                store.upsert(RelayApi.parse(msgObj))
            }
            publish()
        }
        val inline = r.optJSONObject("reply")?.optString("body").orEmpty()
        val mid = msgObj?.optString("id").orEmpty()
        if (inline.isNotBlank()) {
            onOpen(); onDelta(inline); onDone(mid)
            return
        }
        if (mid.isBlank()) {
            onError(r.optString("error").ifBlank { "السيرفر مردش على الرسالة" })
            return
        }
        onOpen()
        while (System.currentTimeMillis() - started < INSTINCT_WAIT_MS) {
            kotlinx.coroutines.delay(1500)
            val st = try {
                api.replyStatus(mid)
            } catch (e: Exception) {
                null
            } ?: continue
            if (st.optString("state") == "done") {
                val body = st.optJSONObject("reply")?.optString("body").orEmpty()
                if (body.isNotBlank()) {
                    onDelta(body); onDone(mid)
                    return
                }
            }
        }
        // Not an error he has to act on: the message is saved and the answer will land in the
        // thread whenever Instinct gets to it, so say that instead of pretending it failed.
        withContext(Dispatchers.IO) {
            if (msgObj == null) store.upsert(local.copy(state = "sent", pending = false))
            publish()
        }
        onError("استنيت Instinct دقيقتين ومردّش لسه. رسالتك محفوظة ووصلت، وردّه هينزل في المحادثة أول ما يجي.")
    }

    /** The turns a fork carries with it: its own rows, oldest first. */
    private fun branchHistory(b: String): List<Pair<String, String>> =
        store.branch(b).filter { !it.deleted && it.body.isNotBlank() && it.fileId == null }
            .map { (if (it.isOut) "user" else "assistant") to it.body }

    suspend fun send(text: String, quoteId: String? = null, onStage: ((String) -> Unit)? = null) {
        val body = text.trim()
        if (body.isEmpty()) return
        // Inside a fork the queue path would post to the server's thread, so a fork send always
        // goes through the branch stream instead.
        if (activeBranch() != "main") {
            streamText(body, Prefs.get(appCtx, "model.current", "instinct"), onDelta = {}, onDone = {}, onError = { e ->
                _net.value = _net.value.copy(error = e)
            })
            return
        }
        val local = Msg(
            id = "local-" + UUID.randomUUID().toString(),
            direction = "out",
            body = body,
            createdAt = nowIso(),
            // "sending", not "queued": the network callback flushes every queued row, and a row
            // that is on its way right now would go out a second time. A crash mid-send puts it
            // back in the queue through requeueStuck().
            state = "sending",
            pending = true,
            quoteId = quoteId
        )
        withContext(Dispatchers.IO) {
            store.upsert(local)
            publish()
        }
        deliver(local, onStage)
    }

    /**
     * A dead network keeps the row queued; a real HTTP rejection ends it as failed.
     * A server that is briefly out of room (5xx) or asking to slow down (429, 408) has not
     * rejected anything, so that row waits for the network and goes on its own too.
     */
    private fun isNetworkError(e: Exception): Boolean {
        val m = e.message ?: ""
        if (m.startsWith("HTTP ")) {
            val code = m.removePrefix("HTTP ").trim().takeWhile { it.isDigit() }.toIntOrNull() ?: 0
            return code >= 500 || code == 429 || code == 408
        }
        var c: Throwable? = e
        while (c != null) {
            if (c is java.net.UnknownHostException || c is java.net.ConnectException ||
                c is java.net.SocketException || c is java.net.SocketTimeoutException ||
                c is java.net.NoRouteToHostException
            ) return true
            c = c.cause
        }
        return e is java.io.IOException
    }

    private suspend fun deliver(m: Msg, onStage: ((String) -> Unit)? = null) {
        if (!inFlight.add(m.id)) return
        try {
        // A queued row has been attempted before, so the worker may already hold it: a timeout can
        // mean the message landed and only the answer was lost. Asking first is what keeps the
        // automatic flush from writing it twice when the network comes back.
        if (m.state == "queued" && alreadyOnServer(m.body, m.createdAt)) {
            android.util.Log.w("I+", "queued row " + m.id + " is already in the room, adopted instead of sent again")
            android.util.Log.i("I+", "dup blocked by=flush id=" + m.id)
            withContext(Dispatchers.IO) {
                store.delete(m.id)
                publish()
            }
            return
        }
        withContext(Dispatchers.IO) { store.claimed(m.id) }
        try {
            // The call is blocking and Android refuses network on the main thread. This path is
            // reached from the skin composers (vm.send) and from retry -> flush, both of which run on
            // the main dispatcher, so every send from Muse, LastChat and MiniChat threw
            // NetworkOnMainThreadException and was marked "not sent" without a packet leaving the
            // phone (run 48358400720, logcat: send failed | NetworkOnMainThreadException).
            // streamText wraps itself in IO, which is why the classic composer never showed this.
            android.util.Log.i("I+", "send attempt id=" + m.id + " client=" + m.id + " via=flush")
            val r = withContext(Dispatchers.IO) { api.send(m.body, null, m.quoteId, m.id) }
            onStage?.invoke("اتصال")
            withContext(Dispatchers.IO) {
                // Only a reply that carries the server's own row replaces the local one. A 200 with
                // no `message` used to delete the row and insert nothing, so the message the worker
                // had just accepted disappeared from the phone entirely (run 49019773146: SENDS
                // flush=3, STORE copies=0). The row stays and is marked sent instead, and refresh()
                // reconciles it with the room's copy when that copy arrives.
                if (r.has("message") && !r.isNull("message")) {
                    store.delete(m.id)
                    store.upsert(RelayApi.parse(r.getJSONObject("message")))
                } else {
                    android.util.Log.i("I+", "send took the row without returning it id=" + m.id)
                    store.markSent(m.id)
                }
                publish()
                _net.value = _net.value.copy(online = true, error = null)
            }
            onStage?.invoke("اتسجل")
        } catch (e: Exception) {
            val offline = isNetworkError(e)
            // A timeout can mean the server took the message and only the answer was lost.
            // Sending the same words again would put two identical replies in the chat.
            if (offline && alreadyOnServer(m.body)) {
                withContext(Dispatchers.IO) {
                    store.delete(m.id)
                    publish()
                }
                return
            }
            // The row keeps the reason for the UI, but nothing on the phone said it out loud, so a
            // walk that found a failed send could only report the state and not the cause. One line,
            // with the link redacted the way every other message that reaches a log is.
            // describe() answers the user ("حصلت مشكلة — جرّب تاني") and throws the real message away,
            // so a run that read this line learned nothing. The class, the message and the cause are
            // what name the refusal; the link inside them is redacted like everywhere else.
            val why = e.javaClass.simpleName + ": " + RelayLink.redact(e.message ?: "").take(1500) +
                (e.cause?.let { " <- " + it.javaClass.simpleName + ": " + RelayLink.redact(it.message ?: "").take(200) } ?: "")
            android.util.Log.w("I+", "send failed: " + RelayLink.redact(describe(e)).take(120) + " | " + why)
            onStage?.invoke("وقف: " + describe(e).take(80))
            withContext(Dispatchers.IO) {
                if (offline) store.markQueued(m.id, describe(e)) else store.markFailed(m.id, describe(e))
                publish()
                _net.value = if (offline) {
                    _net.value.copy(online = false, error = e.message)
                } else {
                    _net.value.copy(online = true, error = describe(e))
                }
            }
        }
        } finally {
            inFlight.remove(m.id)
        }
    }

    /** The change requests, and a new one. Both go through the worker the app already talks to. */
    suspend fun changeRequests(): List<RelayApi.ChangeRequest> =
        withContext(Dispatchers.IO) { api.changeRequests() }

    suspend fun requestChange(body: String): String? =
        withContext(Dispatchers.IO) { api.requestChange(body) }

    /** True when the body has at least one character a person can see (not just spaces or RTL marks). */
    private fun visibleText(body: String): Boolean =
        body.any { ch ->
            !ch.isWhitespace() && when (Character.getType(ch)) {
                Character.FORMAT.toInt(), Character.CONTROL.toInt(), Character.UNASSIGNED.toInt() -> false
                else -> true
            }
        }

    /** Did these exact words already land? Asked before a timed-out send is repeated. */
    /**
     * Whether the room already holds these words. With [near], the row must also have been created
     * within two minutes of that moment: the same message cannot be two minutes older than the
     * phone's copy of it, and the window keeps a deliberate repeat from being mistaken for it.
     */
    private suspend fun alreadyOnServer(body: String, near: String? = null): Boolean = withContext(Dispatchers.IO) {
        try {
            val local = parseIso(near)
            api.messages().any {
                if (!it.isOut || it.body.trim() != body.trim()) return@any false
                if (local == null) ageMs(it.createdAt, System.currentTimeMillis()) < 300_000L
                else {
                    val there = parseIso(it.createdAt) ?: return@any false
                    Math.abs(there.time - local.time) < 120_000L
                }
            }
        } catch (e: Exception) {
            false
        }
    }

    /**
     * A failure said in words he can act on, never a class name and a hostname, and always with the
     * side it happened on. "Something went wrong" reads as a server problem whatever the cause was,
     * and that is how a client-side exception sent a whole evening of looking at the worker.
     */
    private fun describe(e: Exception): String {
        // First, before the IOException branch below: an HTTP rejection is thrown as an IOException
        // too, and reporting "the connection cut" for a 401 the server sent would name the wrong
        // side again, which is the defect this whole function was rewritten to stop.
        val raw = e.message ?: ""
        if (raw.startsWith("HTTP ")) {
            // The worker's own body never reaches the screen. A row that read
            // `HTTP 400 {"error":"bad thread","detail":"this is a room, not a thread: the writer
            // writes one thread; name it with thread=<name>"}` (run 48972839914, the 360dp job at
            // 12:38) tells him the app is broken, in a language he does not read. The status still
            // has to be said, because a 401 and a 500 are not the same news. The body stays in the
            // log, where the line below this function already puts it with the link redacted.
            return httpSentence(raw)
        }
        var c: Throwable? = e
        while (c != null) {
            when (c) {
                is android.os.NetworkOnMainThreadException ->
                    return "غلطة في التطبيق: الإرسال اتعمل على الـmain thread — مش من السيرفر"
                is java.net.UnknownHostException -> return "مفيش نت — هيتبعت لوحده أول ما الشبكة ترجع"
                is java.net.ConnectException -> return "مش قادر أوصل للسيرفر — هجرّب تاني"
                is java.net.SocketTimeoutException -> return "السيرفر اتأخر — هجرّب تاني"
                is java.net.NoRouteToHostException -> return "مفيش طريق للشبكة دلوقتي"
                is java.net.SocketException -> return "الشبكة قطعت — هجرّب تاني"
                is java.io.IOException -> return "الاتصال قطع في النص — هيتبعت تاني"
            }
            c = c.cause
        }
        val msg = e.message ?: ""
        // An HTTP answer is the other side talking. Anything else here never reached it.
        return if (msg.startsWith("HTTP ")) httpSentence(msg) else "التطبيق ماعرفش يبعت — مش مشكلة سيرفر"
    }

    /**
     * Retry one failed message after the user taps it, then push the queue.
     *
     * A tap must not put the same words in the room twice. A timeout can mean the worker took the
     * message and only the answer was lost, and the tap that follows then wrote a second row: run
     * 48977276155's mini frame carried the same sentence at 13:08 and 13:09, each with its own
     * reply. So the retry asks the room first and adopts what is already there instead of sending.
     * The row it adopts is the one created around the time he typed, so a deliberate repeat of the
     * same short words later is not swallowed by this.
     */
    suspend fun retry(id: String) {
        val row = withContext(Dispatchers.IO) { store.all().firstOrNull { it.id == id } }
        // Asked more than once: the failing case is a send that never came back, so the worker may
        // be writing the row at the moment of the tap. Four copies of one message in run
        // 48989120418 came from exactly that window, so the retry gives the room three more
        // seconds before it decides the words are not there.
        var landed = false
        if (row != null) {
            for (attempt in 0 until 3) {
                if (alreadyOnServer(row.body, row.createdAt)) {
                    landed = true
                    break
                }
                if (attempt < 2) kotlinx.coroutines.delay(1000)
            }
        }
        if (row != null && landed) {
            android.util.Log.w("I+", "retry " + id + ": already in the room, adopted instead of sent again")
            android.util.Log.i("I+", "dup blocked by=retry id=" + id)
            withContext(Dispatchers.IO) {
                store.delete(id)
                publish()
            }
            refresh()
            return
        }
        withContext(Dispatchers.IO) { store.resetAttempts(id) }
        publish()
        flush()
    }

    suspend fun flush() {
        if (!flushing.compareAndSet(false, true)) return
        try {
            val queue = withContext(Dispatchers.IO) { store.queued() }
            for (m in queue) deliver(m)
        } finally {
            flushing.set(false)
        }
    }

    /** Uploads bytes the phone produced (camera, gallery, file picker, recorder) and refreshes. */
    suspend fun upload(
        kind: String,
        name: String,
        mime: String,
        bytes: ByteArray,
        caption: String = "",
        onProgress: (Int) -> Unit = {}
    ): String? =
        withContext(Dispatchers.IO) {
            try {
                val res = api.upload(kind, name, caption, bytes, mime, onProgress)
                // The worker hands back the row it just created. Draw it now instead of waiting for
                // the listing: api/messages has been measured not to return image rows at all, and a
                // picture he cannot see is the whole bug.
                res.optJSONObject("message")?.let { row ->
                    val m = com.thomas0maged.relay.data.RelayApi.parse(row)
                    if (m.id.isNotBlank()) store.upsert(m)
                }
                refresh()
                publish()
                null
            } catch (e: Exception) {
                describe(e)
            }
        }

    /** One image from one prompt, drawn by the worker and returned as bytes. */
    suspend fun draw(prompt: String): ByteArray = withContext(Dispatchers.IO) { api.drawImage(prompt) }

    suspend fun exportAll(): String = withContext(Dispatchers.IO) { api.raw("api/export_all") }

    suspend fun conversations(): List<Conv> = withContext(Dispatchers.IO) { api.conversations() }

    suspend fun probeWeb(): String = withContext(Dispatchers.IO) { api.probeWebSearch() }

    suspend fun webSearch(q: String): List<Hit> = withContext(Dispatchers.IO) { api.webSearch(q) }

    suspend fun pageText(url: String): org.json.JSONObject = withContext(Dispatchers.IO) { api.pageText(url) }

    suspend fun parseTime(text: String): org.json.JSONObject = withContext(Dispatchers.IO) { api.parseTime(text) }

    /** One incremental pull: applies changes and deletions, keeps next_since on the phone. */
    suspend fun syncOnce(): Int = withContext(Dispatchers.IO) {
        val since = Prefs.get(appCtx, "sync.since", "")
        if (since.isBlank()) {
            refresh()
            return@withContext 0
        }
        try {
            val r = api.syncSince(since)
            for (m in r.messages) store.upsert(m)
            for (id in r.deleted) store.delete(id)
            Prefs.put(appCtx, "sync.since", r.nextSince)
            publish()
            r.messages.size
        } catch (e: Exception) {
            0
        }
    }

    suspend fun searchAll(q: String): List<Found> = withContext(Dispatchers.IO) {
        val typed = q.trim()
        if (typed.isEmpty()) return@withContext emptyList()
        val asTyped = try { api.searchAll(typed) } catch (e: Exception) { emptyList() }
        if (asTyped.isNotEmpty()) return@withContext asTyped
        // A tashkeel or an alef form the archive does not carry makes every row miss, so ask once
        // more with the folded query before telling the user there is nothing.
        val folded = ArabicText.normalize(typed)
        if (folded.isEmpty() || folded == typed.lowercase()) return@withContext asTyped
        try { api.searchAll(folded) } catch (e: Exception) { asTyped }
    }

    /** Schedules a message and returns "id|send_at" on success, or "ERROR: reason" (never a fake id). */
    suspend fun scheduleWithId(body: String, atIso: String, model: String?): String = withContext(Dispatchers.IO) {
        try {
            val o = api.schedule(body, atIso, model)
            val id = o.optString("id", "")
            if (id.isEmpty()) "ERROR: السيرفر ما رجّعش id" else id + "|" + o.optString("send_at")
        } catch (e: Exception) {
            val m = e.message ?: ""
            "ERROR: " + when {
                m.contains("too_many") -> "20 تنبيه معلّق بالكتير"
                m.contains("bad") -> "الوقت أو النص مرفوض (20 ثانية على الأقل، 30 يوم بالكتير)"
                else -> describe(e)
            }
        }
    }

    suspend fun scheduledList(): List<Sched> = withContext(Dispatchers.IO) { api.scheduledList() }

    suspend fun cancelScheduled(id: String): String = withContext(Dispatchers.IO) {
        try {
            val o = api.cancelScheduled(id)
            if (o.optBoolean("canceled", false)) "اتلغى" else "السيرفر قال ملغيتش (يمكن اتبعتت خلاص)"
        } catch (e: Exception) {
            "فشل: " + describe(e)
        }
    }

    suspend fun scheduleServer(body: String, atIso: String, model: String?): String = withContext(Dispatchers.IO) {
        try {
            val o = api.schedule(body, atIso, model)
            "السيرفر جدولها · " + o.optString("send_at")
        } catch (e: Exception) {
            val m = e.message ?: ""
            when {
                m.contains("too_many") -> "السيرفر رفض: 20 تنبيه معلّق بالكتير"
                m.contains("bad") -> "السيرفر رفض الوقت أو النص"
                else -> "السيرفر: " + describe(e)
            }
        }
    }

    suspend fun pdfText(bytes: ByteArray): String = withContext(Dispatchers.IO) { api.pdfText(bytes) }

    fun fileUrl(id: String): String = api.fileUrl(id)

    /** Off the main thread: the worker call blocks, and a UI refresh runs every five seconds. */
    /** The full catalogue of models the worker can answer with. Null when it is unreachable. */
    suspend fun catalog(): Catalog? = withContext(Dispatchers.IO) {
        runCatching { CatalogParse.parse(api.raw("api/catalog")) }.getOrNull()
    }

    suspend fun uiDoc(): UiConfig? = withContext(Dispatchers.IO) {
        try {
            api.uiDoc()
        } catch (e: Exception) {
            null
        }
    }

    suspend fun search(q: String): List<Msg> = withContext(Dispatchers.IO) {
        try {
            api.search(q)
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Pulls one older page and keeps it in the local store. */
    open suspend fun older(): Int = withContext(Dispatchers.IO) {
        try {
            val local = store.all()
            val oldest = local.firstOrNull { !it.pending }?.createdAt ?: return@withContext 0
            val page = api.older(oldest, 30)
            for (m in page) store.upsert(m)
            publish()
            page.size
        } catch (e: Exception) {
            _net.value = _net.value.copy(error = describe(e))
            0
        }
    }

    suspend fun models(): List<Model> = withContext(Dispatchers.IO) {
        try {
            api.models()
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun projects(): List<Project> = withContext(Dispatchers.IO) {
        try {
            api.projects()
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun archives(): List<Archive> = withContext(Dispatchers.IO) {
        try {
            api.archives()
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Archives the current conversation. Returns a note for the screen: done, or the reason it did not. */
    suspend fun archive(project: String?): String = withContext(Dispatchers.IO) {
        try {
            api.archive(project)
            refresh()
            "اتأرشفت"
        } catch (e: Exception) {
            val m = e.message ?: e.javaClass.simpleName
            if (m.contains("409")) "مفيش محادثة تتأرشف لسه" else "فشل: " + m.take(120)
        }
    }

    suspend fun quota(): Quota? = withContext(Dispatchers.IO) {
        try {
            api.quota()
        } catch (e: Exception) {
            null
        }
    }

    suspend fun react(id: String, emoji: String) = act { api.react(id, emoji) }

    suspend fun pin(id: String, on: Boolean) = act { api.pin(id, on) }

    suspend fun edit(id: String, body: String) = act { api.edit(id, body) }

    suspend fun delete(id: String) = act { api.delete(id) }

    /** Removes rows the worker saved for an internal call, with no refresh in between. */
    suspend fun deleteQuiet(ids: List<String>) = withContext(Dispatchers.IO) {
        for (id in ids) {
            if (id.isBlank()) continue
            try {
                api.delete(id)
            } catch (e: Exception) {
            }
        }
    }

    /** Every message action reports the worker's own error instead of pretending it worked. */
    private suspend fun act(block: suspend () -> Unit) {
        try {
            block()
            refresh()
        } catch (e: Exception) {
            _net.value = _net.value.copy(error = describe(e))
        }
    }

    suspend fun markRead(ids: List<String>) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        try {
            api.markRead(ids)
        } catch (e: Exception) {
        }
    }

    /** The phone's own clock with its offset, for the worker to cross-check its own date against. */
    private fun clientNowIso(): String {
        val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US)
        f.timeZone = TimeZone.getDefault()
        return f.format(Date())
    }

    companion object {
        fun nowIso(): String {
            val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
            f.timeZone = TimeZone.getTimeZone("UTC")
            return f.format(Date())
        }

        private fun parseIso(iso: String?): Date? {
            if (iso == null || iso.length < 19) return null
            return try {
                val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
                f.timeZone = TimeZone.getTimeZone("UTC")
                f.parse(iso.substring(0, 19))
            } catch (e: Exception) {
                null
            }
        }

        private fun closeEnough(a: String?, b: String?, windowMs: Long = 10 * 60 * 1000L): Boolean {
            val da = parseIso(a) ?: return false
            val db = parseIso(b) ?: return false
            return Math.abs(da.time - db.time) < windowMs
        }
    }
}

/**
 * The status a person can act on, and never the worker's body: see the note in [Repo.describe].
 * Top-level and internal so a walk can read the sentence on the device instead of trusting that
 * the branch runs.
 */
internal fun httpSentence(raw: String): String {
    val code = raw.removePrefix("HTTP ").trim().takeWhile { it.isDigit() }.toIntOrNull()
    return when {
        code == 400 -> "السيرفر مش قابل الطلب ده دلوقتي — جرّب تاني"
        code == 401 || code == 403 -> "السيرفر رافض المفتاح — راجع المفتاح في الإعدادات"
        code == 404 -> "السيرفر مش لاقي الطلب ده"
        code == 409 -> "الطلب اتكرر — استنى شوية وجرّب"
        code == 413 -> "الطلب أكبر من المسموح"
        code == 429 -> "الطلبات كتير دلوقتي — استنى شوية وجرّب"
        code != null && code >= 500 -> "السيرفر وقع — جرّب تاني بعد شوية"
        else -> "السيرفر رفض الطلب — جرّب تاني"
    }
}

object Graph {
    @Volatile
    private var repo: Repo? = null

    fun repo(context: Context): Repo = repo ?: synchronized(this) {
        repo ?: Repo(context.applicationContext).also { repo = it }
    }
}

/**
 * Milliseconds for a timestamp the worker sent, ignoring the offset because everything it sends
 * is UTC. Zero when the string is not a timestamp, which reads as "no cutoff".
 */
fun isoMillis(stamp: String?): Long {
    if (stamp == null || stamp.length < 19) return 0L
    return try {
        val f = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
        f.timeZone = java.util.TimeZone.getTimeZone("UTC")
        f.parse(stamp.substring(0, 19))?.time ?: 0L
    } catch (e: Exception) {
        0L
    }
}

/** How long the screen waits for Instinct before it stops holding the send open. */
private const val INSTINCT_WAIT_MS = 120_000L
