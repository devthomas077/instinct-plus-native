package com.thomas0maged.relay

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.thomas0maged.relay.data.AgentLoop
import com.thomas0maged.relay.data.Turn
import com.thomas0maged.relay.data.Perf
import com.thomas0maged.relay.data.AgentResult
import com.thomas0maged.relay.data.AgentStep
import com.thomas0maged.relay.data.EFFORT_NORMAL
import com.thomas0maged.relay.data.JsSandbox
import com.thomas0maged.relay.data.SqlSandbox
import com.thomas0maged.relay.data.Model
import com.thomas0maged.relay.data.withEffort
import com.thomas0maged.relay.data.Catalog
import com.thomas0maged.relay.data.Msg
import com.thomas0maged.relay.data.NetState
import com.thomas0maged.relay.data.Prefs
import com.thomas0maged.relay.data.Quota
import com.thomas0maged.relay.data.Repo
import com.thomas0maged.relay.data.TaskStore
import com.thomas0maged.relay.voice.Recorder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class ChatViewModel(private val repo: Repo, private val context: Context) : ViewModel() {

    val messages: StateFlow<List<Msg>> = repo.messages

    /** Ids already reported as read, so api/read is not called again for the same row. */
    private val markedIds = java.util.Collections.synchronizedSet(HashSet<String>())
    val net: StateFlow<NetState> = repo.net

    private val _uploadProgress = MutableStateFlow<Int?>(null)
    val uploadProgress: StateFlow<Int?> = _uploadProgress

    private val _draft = MutableStateFlow("")
    val draft: StateFlow<String> = _draft

    private val _lang = MutableStateFlow("ar")
    val lang: StateFlow<String> = _lang

    /** Model menu: the list comes from the worker, the pick is remembered on the phone. */
    private val _models = MutableStateFlow<List<Model>>(emptyList())
    val models: StateFlow<List<Model>> = _models

    private val _model = MutableStateFlow(Prefs.get(context, "model.current", "instinct"))
    val model: StateFlow<String> = _model

    /** The message the user long-pressed, and the one they chose to reply to. */
    private val _selected = MutableStateFlow<Msg?>(null)
    val selected: StateFlow<Msg?> = _selected

    private val _replyTo = MutableStateFlow<Msg?>(null)
    val replyTo: StateFlow<Msg?> = _replyTo

    fun select(m: Msg?) { _selected.value = m }

    fun reply(m: Msg?) { _replyTo.value = m }

    fun loadModels() {
        viewModelScope.launch { _models.value = repo.models() }
    }

    /** The worker's full catalogue, read when the model sheet opens. */
    private val _catalog = MutableStateFlow<Catalog?>(null)
    val catalog: StateFlow<Catalog?> = _catalog

    fun loadCatalog() {
        viewModelScope.launch { _catalog.value = repo.catalog() ?: _catalog.value }
    }
    /** Daily quota per provider, loaded when the model sheet opens. */
    private val _quota = MutableStateFlow<Quota?>(null)
    val quota: StateFlow<Quota?> = _quota

    fun loadQuota() {
        viewModelScope.launch { _quota.value = repo.quota() }
    }

    /** Last upload failure, shown to the user instead of a silent no-op. */
    private val _uploadError = MutableStateFlow<String?>(null)
    val uploadError: StateFlow<String?> = _uploadError

    fun clearUploadError() { _uploadError.value = null }

    fun uploadFromUri(uri: android.net.Uri, kind: String) {
        viewModelScope.launch {
            _uploadError.value = null
            val resolver = context.contentResolver
            val name = queryName(uri) ?: (kind + "-" + System.currentTimeMillis())
            val mime = resolver.getType(uri) ?: "application/octet-stream"
            val bytes = try {
                resolver.openInputStream(uri)?.use { it.readBytes() }
            } catch (e: Exception) {
                null
            }
            if (bytes == null) {
                _uploadError.value = "read: " + uri.toString().take(60)
                return@launch
            }
            _uploadProgress.value = 0
            _uploadError.value = repo.upload(kind, name, mime, bytes, _draft.value.trim()) { p ->
                _uploadProgress.value = p
            }
            _uploadProgress.value = null
            if (_uploadError.value == null) {
                _draft.value = ""
                if (Prefs.get(context, "mode", "chat") == "task") {
                    val asText = readableText(name, mime, bytes)
                    TaskStore.current(context)?.let { t ->
                        TaskStore.update(
                            context,
                            t.copy(files = t.files + name, fileTexts = t.fileTexts + asText)
                        )
                    }
                }
            }
        }
    }

    private val _drawing = MutableStateFlow(false)
    val drawing: StateFlow<Boolean> = _drawing

    /**
     * Draws one image from his words and posts it into the thread the same way an upload lands:
     * one request, one image, no percentage anywhere.
     */
    fun drawImage(prompt: String) {
        if (_drawing.value) return
        val p = prompt.trim()
        if (p.isEmpty()) return
        viewModelScope.launch {
            _drawing.value = true
            _uploadError.value = null
            val bytes = try {
                repo.draw(p)
            } catch (e: Exception) {
                _uploadError.value = "الرسم: " + (e.message ?: e.javaClass.simpleName)
                null
            }
            if (bytes != null) {
                _uploadError.value = repo.upload(
                    "image",
                    "draw-" + System.currentTimeMillis() + ".jpg",
                    "image/jpeg",
                    bytes,
                    (if (_lang.value == "ar") "رسمة: " else "Drawing: ") + p
                )
            }
            _drawing.value = false
        }
    }

    fun fileUrl(id: String): String = repo.fileUrl(id)

    /**
     * What a file says, when it says anything as plain text. Binary files are stored with an empty
     * text so the agent is told plainly that it cannot read them instead of getting rubbish.
     */
    private fun readableText(name: String, mime: String, bytes: ByteArray): String {
        if (bytes.isEmpty() || bytes.size > 400_000) return ""
        val textual = mime.startsWith("text/") || mime.contains("json") || mime.contains("xml") ||
            mime.contains("csv") || name.endsWith(".txt", true) || name.endsWith(".md", true) ||
            name.endsWith(".kt", true) || name.endsWith(".json", true) || name.endsWith(".csv", true)
        if (!textual) return ""
        return try {
            val s = String(bytes, Charsets.UTF_8)
            val bad = s.count { it == '\uFFFD' }
            if (bad > s.length / 20) "" else s.take(200_000)
        } catch (e: Exception) {
            ""
        }
    }

    /** First tap starts recording, second tap stops and uploads what was recorded. */
    fun recordVoice() {
        if (!Recorder.state.value.active) {
            if (Recorder.start(context)) {
                _uploadError.value = null
                // The recorder closes the note itself once he has been quiet for a while, and the
                // stop path below is what it calls: same upload, no extra tap.
                Recorder.onAutoStop = { recordVoice() }
            } else {
                _uploadError.value = "record: " + (Recorder.state.value.error ?: "mic")
            }
            return
        }
        Recorder.onAutoStop = null
        val f = Recorder.stopAndTake()
        if (f == null) {
            _uploadError.value = Recorder.state.value.error
            return
        }
        viewModelScope.launch {
            val bytes = try { f.readBytes() } catch (e: Exception) { null }
            f.delete()
            if (bytes == null) {
                _uploadError.value = "read: voice"
                return@launch
            }
            _uploadProgress.value = 0
            _uploadError.value = repo.upload("audio", "voice.m4a", "audio/mp4", bytes, _draft.value.trim()) { p ->
                _uploadProgress.value = p
            }
            _uploadProgress.value = null
            if (_uploadError.value == null) _draft.value = ""
        }
    }

    private fun queryName(uri: android.net.Uri): String? = try {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val i = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (i >= 0 && c.moveToFirst()) c.getString(i) else null
        }
    } catch (e: Exception) {
        null
    }

    private val _results = MutableStateFlow<List<Msg>>(emptyList())
    val results: StateFlow<List<Msg>> = _results

    fun search(q: String) {
        if (q.trim().length < 2) {
            _results.value = emptyList()
            return
        }
        viewModelScope.launch { _results.value = repo.search(q.trim()) }
    }

    fun clearSearch() { _results.value = emptyList() }

    fun loadOlder() = viewModelScope.launch { repo.older() }

    /**
     * The chat reached its top. WhatsApp loads the page above by itself there, and so does this:
     * a conversation with hundreds of rows opens at the bottom, so a row at the very top would
     * never be seen. The guard is the point: while one page is in flight, further arrivals at the
     * top ask for nothing, so one scroll cannot queue the same page three times.
     */
    fun reachedTop() {
        if (olderInFlight) return
        olderInFlight = true
        _olderRequests.value = _olderRequests.value + 1
        viewModelScope.launch {
            try {
                repo.older()
            } catch (e: Exception) {
                // Offline, the phone holds what it holds; the row at the top stays as the way to ask.
            } finally {
                olderInFlight = false
            }
        }
    }

    private val _olderRequests = MutableStateFlow(0)

    /** Pages asked for by reaching the top. Read by the test that keeps the guard honest. */
    val olderRequests: StateFlow<Int> = _olderRequests
    private var olderInFlight = false

    /** Normal / Balanced / Deep, remembered on the phone like the model pick. */
    private val _effort = MutableStateFlow(Prefs.get(context, "effort", EFFORT_NORMAL))
    val effort: StateFlow<String> = _effort

    fun showUploadError(msg: String) {
        _uploadError.value = msg
    }

    fun setEffort(level: String) {
        _effort.value = level
        Prefs.put(context, "effort", level)
    }

    private val _branch = MutableStateFlow(repo.activeBranch())
    val branch: StateFlow<String> = _branch

    /** Fork the chat at [m] into its own branch and open it. */
    fun fork(m: Msg) = viewModelScope.launch {
        repo.forkFrom(m.id)
        _branch.value = repo.activeBranch()
        _selected.value = null
    }

    /** The same fork, awaited, so the screen can say how many messages came with it. */
    suspend fun forkNow(m: Msg): Int {
        val n = repo.forkFrom(m.id)
        _branch.value = repo.activeBranch()
        _selected.value = null
        return n
    }

    /** Back to the chat the forks were cut from. */
    fun leaveBranch() = viewModelScope.launch {
        repo.switchBranch("main")
        _branch.value = "main"
    }

    fun selectModel(id: String) {
        _model.value = id
        Prefs.put(context, "model.current", id)
    }

    fun react(id: String, emoji: String) = viewModelScope.launch { repo.react(id, emoji); _selected.value = null }
    fun pin(m: Msg) = viewModelScope.launch { repo.pin(m.id, !m.pinned); _selected.value = null }
    fun edit(id: String, body: String) = viewModelScope.launch { repo.edit(id, body); _selected.value = null }
    fun delete(id: String) = viewModelScope.launch { repo.delete(id); _selected.value = null }

    /**
     * Everything at or before this moment belongs to a conversation that was archived. The chat
     * hides those rows and the archive screen still shows them; nothing is deleted from the
     * worker or from the phone.
     */
    private val _archiveCutoff = MutableStateFlow(0L)
    val archiveCutoff: StateFlow<Long> = _archiveCutoff

    init {
        // The phone says what it is, once, so he is never asked for his model or his RAM.
        com.thomas0maged.relay.data.Device.pingOnce(context)
        viewModelScope.launch {
            repo.messages.collect { list ->
                val fresh = list.filter { !it.isOut && it.id.isNotBlank() && markedIds.add(it.id) }.map { it.id }
                if (fresh.isNotEmpty()) repo.markRead(fresh)
            }
        }
        refreshArchiveCutoff()
        viewModelScope.launch {
            repo.loadLocal()
            // A reply the worker wrote while the app was closed is still on the server. Without
            // this the phone keeps showing the question alone and the answer is thrown away.
            repo.recoverAnswered()
            repo.flush()
            while (true) {
                repo.refresh()
                delay(4000)
            }
        }
        // Incremental pull every 20 seconds: picks up edits and deletions, not just new rows,
        // and picks up a reply that landed while the screen was showing nothing.
        viewModelScope.launch {
            delay(20000)
            while (true) {
                repo.syncOnce()
                repo.recoverAnswered()
                delay(20000)
            }
        }
    }

    suspend fun exportJson(): String = repo.exportAll()

    /** Used by the plan screen: sends one line of an approved plan. */
    suspend fun sendText(text: String) = repo.send(withEffort(text, _effort.value))

    suspend fun changeRequests(): List<com.thomas0maged.relay.data.RelayApi.ChangeRequest> = repo.changeRequests()

    suspend fun requestChange(body: String): String? = repo.requestChange(body)

    // The assistant thread: his words go to the person who builds the app, and the answer comes
    // back as the row's note. Nothing on this path reaches a model.
    private val _assistantRows =
        MutableStateFlow<List<com.thomas0maged.relay.data.RelayApi.ChangeRequest>>(emptyList())
    val assistantRows: StateFlow<List<com.thomas0maged.relay.data.RelayApi.ChangeRequest>> = _assistantRows
    private var lastNote = ""

    /** Reads the thread. The first read only remembers where it was, so old notes stay quiet. */
    fun pollAssistant(notify: Boolean = true) {
        viewModelScope.launch {
            val rows = try {
                repo.changeRequests()
            } catch (e: Exception) {
                return@launch
            }
            _assistantRows.value = rows
            if (!notify) return@launch
            val newest = rows.lastOrNull { it.note.isNotBlank() } ?: return@launch
            val key = newest.id + "|" + newest.note
            if (lastNote.isNotEmpty() && key != lastNote) {
                com.thomas0maged.relay.push.Notify.message(context, "المساعد", newest.note, newest.id)
            }
            lastNote = key
        }
    }

    fun sendAssistant(text: String) {
        val t = text.trim()
        if (t.isBlank()) return
        viewModelScope.launch {
            repo.requestChange(t)
            pollAssistant(notify = false)
        }
    }

    suspend fun conversations(): List<com.thomas0maged.relay.data.Conv> = repo.conversations()
    suspend fun projects(): List<com.thomas0maged.relay.data.Project> = repo.projects()

    suspend fun archives(): List<com.thomas0maged.relay.data.Archive> = repo.archives()

    fun refreshArchiveCutoff() = viewModelScope.launch {
        val list = try { repo.archives() } catch (e: Exception) { emptyList() }
        _archiveCutoff.value = list.mapNotNull { com.thomas0maged.relay.data.isoMillis(it.endedAt) }
            .maxOrNull() ?: 0L
    }

    suspend fun archive(project: String?): String {
        val note = repo.archive(project)
        // A fresh archive moves the line, so the chat drops the rows that are now history.
        refreshArchiveCutoff()
        return note
    }

    suspend fun probeWeb(): String = repo.probeWeb()

    suspend fun webSearch(q: String): List<com.thomas0maged.relay.data.Hit> = repo.webSearch(q)

    suspend fun pageText(url: String): org.json.JSONObject = repo.pageText(url)

    suspend fun parseTime(text: String): org.json.JSONObject = repo.parseTime(text)

    suspend fun searchAll(q: String): List<com.thomas0maged.relay.data.Found> = repo.searchAll(q)

    /** The archive, read through the worker. Empty on failure so the chat never breaks. */
    suspend fun archiveSearch(q: String): List<com.thomas0maged.relay.data.ArcHit> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                com.thomas0maged.relay.data.Nest.search(q)
            } catch (e: Exception) {
                emptyList()
            }
        }

    suspend fun archiveTopics(): List<com.thomas0maged.relay.data.ArcTopic> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                com.thomas0maged.relay.data.Nest.topics().second
            } catch (e: Exception) {
                emptyList()
            }
        }

    suspend fun archiveTopic(id: String, before: String): com.thomas0maged.relay.data.ArcTopicPage? =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                com.thomas0maged.relay.data.Nest.topic(id, before)
            } catch (e: Exception) {
                null
            }
        }

    suspend fun archiveAll(before: String): Pair<List<com.thomas0maged.relay.data.ArcMsg>, Boolean>? =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                com.thomas0maged.relay.data.Nest.all(before)
            } catch (e: Exception) {
                null
            }
        }

    suspend fun archiveDrive(): Pair<String, List<com.thomas0maged.relay.data.ArcDoc>>? =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                com.thomas0maged.relay.data.Nest.drive()
            } catch (e: Exception) {
                null
            }
        }

    suspend fun archiveFiles(): List<com.thomas0maged.relay.data.ArcFile>? =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                com.thomas0maged.relay.data.Nest.files()
            } catch (e: Exception) {
                null
            }
        }

    suspend fun archiveExport(topicId: String): String =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.thomas0maged.relay.data.Nest.exportMarkdown(topicId)
        }

    suspend fun scheduledList(): List<com.thomas0maged.relay.data.Sched> = repo.scheduledList()

    suspend fun cancelScheduled(id: String): String = repo.cancelScheduled(id)

    suspend fun scheduleTask(body: String, atIso: String): String =
        repo.scheduleWithId(body, atIso, _model.value)

    suspend fun scheduleServer(body: String, atIso: String): String =
        repo.scheduleServer(body, atIso, _model.value)

    suspend fun pdfText(bytes: ByteArray): String = repo.pdfText(bytes)

    /** Live chrome document: last good copy stays until a newer version arrives. */
    private val _ui = MutableStateFlow(com.thomas0maged.relay.data.UiConfig())
    val ui: StateFlow<com.thomas0maged.relay.data.UiConfig> = _ui

    suspend fun refreshUi() {
        repo.sweepStale()
        val fresh = repo.uiDoc() ?: return
        if (fresh.version != _ui.value.version) _ui.value = fresh
    }

    // ---- the agent loop -------------------------------------------------------------------

    private val _agentSteps = MutableStateFlow<List<AgentStep>>(emptyList())
    val agentSteps: StateFlow<List<AgentStep>> = _agentSteps

    private val _agentRunning = MutableStateFlow(false)
    val agentRunning: StateFlow<Boolean> = _agentRunning

    /** What the loop ended with: the final answer, or the plain reason it stopped. */
    private val _agentEnd = MutableStateFlow<String?>(null)
    val agentEnd: StateFlow<String?> = _agentEnd

    @Volatile private var agentStop = false

    fun stopAgent() {
        agentStop = true
    }

    /** One model call on the existing stream endpoint, collected into one string. */
    /** One answer from one named model, for the team chain. */
    suspend fun askModel(modelId: String, prompt: String): String {
        val sb = StringBuilder()
        val done = CompletableDeferred<String>()
        repo.streamText(
            text = prompt,
            model = modelId,
            onDelta = { d -> sb.append(d) },
            onDone = { _ -> if (!done.isCompleted) done.complete(sb.toString()) },
            onError = { e -> if (!done.isCompleted) done.completeExceptionally(IllegalStateException(e)) }
        )
        val out = withTimeoutOrNull(180_000) { done.await() }
        if (out == null) throw IllegalStateException("الموديل ما خلصش في 3 دقايق")
        return out
    }

    /**
     * Why a role cannot run right now: its provider's daily allowance is used up. The chain reports
     * the role instead of quietly asking the same voice twice. Empty means the model can run.
     */
    fun blockedReason(modelId: String): String {
        val q = _quota.value ?: return ""
        val alias = when (modelId.substringBefore(":")) {
            "groq" -> "groq"
            "gem" -> "gemini"
            "or" -> "openrouter"
            "wai" -> "wai"
            "coh" -> "cohere"
            else -> return ""
        }
        val p = q.providers.firstOrNull { it.id == alias } ?: return ""
        return if (p.cap > 0 && p.used >= p.cap) {
            com.thomas0maged.relay.data.providerName(alias) + ": الكوتة خلصت النهاردة"
        } else ""
    }

    private suspend fun askOnce(prompt: String): String {
        val sb = StringBuilder()
        val done = CompletableDeferred<String>()
        var userRow = ""
        var replyRow = ""
        repo.streamText(
            text = prompt,
            model = _model.value,
            onDelta = { d -> sb.append(d) },
            onDone = { id -> userRow = id; if (!done.isCompleted) done.complete(sb.toString()) },
            onError = { e -> if (!done.isCompleted) done.completeExceptionally(IllegalStateException(e)) },
            onReplyId = { id -> replyRow = id }
        )
        val out = withTimeoutOrNull(180_000) { done.await() }
        // The agent prompt and the JSON envelope are internal. The worker saves every row it
        // answers, so both rows are removed here: they must never sit in his conversation.
        repo.deleteQuiet(listOf(userRow, replyRow))
        if (out == null) throw IllegalStateException("الموديل ما خلصش في 3 دقايق")
        return out
    }

    /** Each tool gets its own wall clock; a timeout is returned as the observation, not thrown. */
    private suspend fun timed(block: suspend () -> String): String =
        withTimeoutOrNull(20_000) {
            try {
                block()
            } catch (e: Throwable) {
                "ERROR: " + (e.message ?: e.javaClass.simpleName)
            }
        } ?: "ERROR: timeout بعد 20 ثانية"

    private suspend fun agentTools(): Map<String, suspend (String) -> String> {
        val tools = LinkedHashMap<String, suspend (String) -> String>()
        tools["run_js"] = { code -> timed { JsSandbox.run(code) } }
        tools["run_sql"] = { sql -> timed { SqlSandbox.run(sql) } }
        tools["read_file"] = { input ->
            timed {
                val name = input.trim().trim('"')
                val t = TaskStore.current(context)
                val i = t?.files?.indexOfFirst { it.equals(name, true) || it.endsWith("/" + name) } ?: -1
                when {
                    t == null -> "ERROR: مفيش مهمة مفتوحة"
                    i < 0 -> "ERROR: مفيش ملف بالاسم ده في المهمة. الموجود: " + t.files.joinToString(", ")
                    else -> {
                        val txt = t.fileTexts.getOrNull(i).orEmpty()
                        if (txt.isBlank()) "ERROR: الملف ده مش نص، مش قادر أقراه"
                        else txt.take(4000)
                    }
                }
            }
        }
        tools["web_search"] = { q ->
            timed {
                val hits = repo.webSearch(q)
                if (hits.isEmpty()) "مفيش نتايج"
                else hits.take(6).joinToString("\n") { it.title + " — " + it.url + "\n" + it.snippet }
            }
        }
        tools["save_memory"] = { note ->
            timed {
                val t = TaskStore.current(context)
                if (t == null) "ERROR: مفيش مهمة مفتوحة"
                else {
                    TaskStore.update(context, t.copy(notes = t.notes + note))
                    "اتحفظت في ذاكرة المهمة"
                }
            }
        }
        tools["schedule"] = { input ->
            timed {
                val o = try { org.json.JSONObject(input) } catch (e: Exception) { null }
                val at = o?.optString("at", "").orEmpty()
                val body = o?.optString("body", "").orEmpty()
                if (at.isBlank() || body.isBlank()) "ERROR: input لازم يكون JSON فيه at (ISO) و body"
                else {
                    val r = repo.scheduleWithId(body, at, _model.value)
                    if (r.startsWith("ERROR")) r
                    else {
                        val id = r.substringBefore("|")
                        TaskStore.current(context)?.let { t -> TaskStore.update(context, t.copy(schedIds = t.schedIds + id)) }
                        "scheduled id=" + id + " send_at=" + r.substringAfter("|")
                    }
                }
            }
        }
        // The public APIs from dispatch-tools.json, one tool per row, named api_<id>. Nothing else
        // in the loop changes: it already offers every name in this map and prints its description.
        dispatchRegistry()?.let { dispatch -> tools.putAll(dispatch.tools()) }
        return tools
    }

    /** Parsed once per process: 111 KB of JSON is not worth re-reading on every question. */
    private var dispatch: com.thomas0maged.relay.data.dispatch.DispatchRegistry? = null

    private suspend fun dispatchRegistry(): com.thomas0maged.relay.data.dispatch.DispatchRegistry? {
        dispatch?.let { return it }
        // Off the main thread: 111 KB of JSON parsed on the frame that starts the answer would be
        // a visible stall, and he can feel those.
        val loaded = try {
            withContext(Dispatchers.IO) {
                val json = context.assets
                    .open(com.thomas0maged.relay.data.dispatch.DispatchRegistry.ASSET)
                    .use { it.readBytes().toString(Charsets.UTF_8) }
                com.thomas0maged.relay.data.dispatch.DispatchRegistry.fromJson(json)
            }
        } catch (e: Throwable) {
            // A missing or unreadable file must not take the agent down with it: no dispatch tools
            // is the app exactly as it was before this was added.
            null
        }
        dispatch = loaded
        return loaded
    }

    private val agentToolHelp = mapOf(
        "run_js" to "run JavaScript (Duktape) on the phone and return the value of the last expression. input = the code",
        "run_sql" to "run one SQL statement on a throwaway in-memory SQLite database and return rows. input = the SQL",
        "read_file" to "read the text of a file attached to the open task. input = the file name",
        "web_search" to "search the web and return titles, URLs and snippets. input = the query",
        "schedule" to "schedule a message to be sent later. input = JSON {\"at\":\"<ISO time, 20s to 30 days ahead>\",\"body\":\"<text>\"}",
        "save_memory" to "append a note to the open task's memory so it is there later. input = the note"
    )

    /** Runs the agent loop on a question: model -> tool -> observation -> model, up to 8 steps. */
    fun runAgent(question: String) {
        val q = question.trim()
        if (q.isBlank() || _agentRunning.value) return
        agentStop = false
        _agentEnd.value = null
        _agentSteps.value = emptyList()
        _agentRunning.value = true
        viewModelScope.launch {
            val tools = agentTools()
            val loop = AgentLoop(
                ask = { prompt -> askOnce(prompt) },
                tools = tools,
                descriptions = (agentToolHelp + (dispatchRegistry()?.descriptions() ?: emptyMap<String, String>()))
                    .filterKeys { it in tools.keys },
                // The answer comes back in the language the app is showing him.
                replyLanguage = lang.value
            )
            val result = try {
                val history = repo.messages.value
                    .filter { !it.deleted && it.body.isNotBlank() }
                    .map { Turn(fromUser = it.direction == "in", text = it.body) }
                loop.run(q, { agentStop }, { step -> _agentSteps.value = _agentSteps.value + step }, history)
            } catch (e: Throwable) {
                AgentResult.Stopped("وقفت بخطأ: " + (e.message ?: e.javaClass.simpleName), _agentSteps.value)
            }
            _agentEnd.value = when (result) {
                is AgentResult.Final -> result.text
                is AgentResult.Stopped -> result.reason
            }
            _agentRunning.value = false
            viewModelScope.launch { repo.refresh() }
        }
    }

    fun onDraft(value: String) {
        _draft.value = value
    }

    /** Live text of the reply being streamed; null when nothing is streaming. */
    private val _streaming = MutableStateFlow<String?>(null)
    val streaming: StateFlow<String?> = _streaming

    private val _streamError = MutableStateFlow<String?>(null)
    val streamError: StateFlow<String?> = _streamError

    fun clearStreamError() { _streamError.value = null }

    private var lastSent: String? = null
    private var streamJob: kotlinx.coroutines.Job? = null

    /** The stop button: the live answer stops growing here, and the saved row is read back. */
    fun stopStreaming() {
        streamJob?.cancel()
        streamJob = null
        _streaming.value = null
        viewModelScope.launch { repo.refresh() }
    }

    fun sendStreaming() {
        // What he typed is what gets sent, except that a name he put between colons is the emoji he
        // meant. Done here so every send path that starts from the box gets the same text.
        val text = com.thomas0maged.relay.ui.expandShortcodes(_draft.value.trim())
        if (text.isBlank()) return
        // A new message starts a new turn: the last agent answer stops hanging over the chat.
        _agentEnd.value = null
        _agentSteps.value = emptyList()
        if (_streaming.value != null) return
        if (_replyTo.value != null) {
            send()
            return
        }
        _draft.value = ""
        lastSent = text
        _streamError.value = null
        _streaming.value = ""
        val p = Perf(context, "send")
        p.stage("دوس")
        streamJob = viewModelScope.launch {
            var first = true
            var got = 0
            repo.streamText(
                text = text,
                model = _model.value,
                onOpen = { p.stage("اتصال بالسيرفر") },
                onDelta = { d ->
                    if (first) {
                        first = false
                        p.stage("أول حرف")
                    }
                    got += d.length
                    _streaming.value = (_streaming.value ?: "") + d
                },
                onDone = { _ ->
                    p.stage("آخر حرف", got.toString() + " حرف")
                    _streaming.value = null
                    viewModelScope.launch {
                        repo.refresh()
                        p.stage("ظهر في القائمة")
                    }
                },
                onError = { e ->
                    _streaming.value = null
                    _streamError.value = e
                    p.note("وقف: " + e.take(80))
                    viewModelScope.launch { repo.refresh() }
                }
            )
        }
    }

    fun send() {
        val text = _draft.value
        if (text.isBlank()) return
        lastSent = text
        _draft.value = ""
        val quote = _replyTo.value?.id
        _replyTo.value = null
        val p = Perf(context, "queue")
        p.stage("دوس")
        viewModelScope.launch {
            repo.send(withEffort(text, _effort.value), quote) { st -> p.stage(st) }
            p.stage("خلص")
        }
    }

    fun retry(id: String) {
        // One line, so a walk can tell "the tap never reached the handler" from "the handler sent it
        // and the server refused again": run 48349276096 could not tell those two apart.
        android.util.Log.w("I+", "retry tapped: " + id)
        viewModelScope.launch {
            repo.retry(id)
            repo.refresh()
        }
    }

    /** A server row that ended without a reply goes out again as a fresh send. */
    fun resend(body: String) {
        if (body.isBlank()) return
        lastSent = body
        val p = Perf(context, "resend")
        p.stage("دوس")
        viewModelScope.launch {
            repo.send(withEffort(body, _effort.value), null) { st -> p.stage(st) }
            p.stage("خلص")
        }
    }

    /** Retry for the streaming path: the same text he last sent. */
    fun retryLast() {
        val t = lastSent ?: return
        if (_streaming.value != null) return
        _draft.value = t
        sendStreaming()
    }

    fun retryNow() {
        viewModelScope.launch {
            repo.flush()
            repo.refresh()
        }
    }

    /**
     * English is a look for the current session only. Thomas is Arabic-first and this is his
     * own app, so nothing is written down: an update or a reinstall always comes back Arabic.
     */
    fun toggleLang() {
        _lang.value = if (_lang.value == "ar") "en" else "ar"
    }

    companion object {
        fun factory(repo: Repo, context: Context): ViewModelProvider.Factory = viewModelFactory {
            initializer { ChatViewModel(repo, context.applicationContext) }
        }
    }
}
