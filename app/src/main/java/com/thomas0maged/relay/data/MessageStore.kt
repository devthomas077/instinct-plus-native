package com.thomas0maged.relay.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class MessageStore(context: Context) : SQLiteOpenHelper(context, "relay.db", null, 7) {

    companion object {
        /**
         * Bumped on every write, so anything that draws from the store can follow it instead of
         * asking. The chat used to redraw only when Repo called publish() after one of its own
         * writes, so a row written by anyone else sat in the table and never reached the screen:
         * run 48806018275's gaveUp walk printed "question in store=true, on screen=false", which
         * reads to a person as "I asked and nothing happened".
         *
         * Process-wide on purpose: the same file is opened by more than one helper (the walk opens
         * its own), and the screen has to hear about all of them.
         */
        private val _changes = MutableStateFlow(0L)
        val changes: StateFlow<Long> = _changes
        internal fun noteChange() {
            _changes.value = _changes.value + 1
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE messages(" +
                "id TEXT PRIMARY KEY," +
                "direction TEXT NOT NULL," +
                "body TEXT NOT NULL DEFAULT ''," +
                "created_at TEXT," +
                "state TEXT," +
                "pending INTEGER NOT NULL DEFAULT 0," +
                "failed INTEGER NOT NULL DEFAULT 0," +
                "deleted INTEGER NOT NULL DEFAULT 0," +
                "pinned INTEGER NOT NULL DEFAULT 0," +
                "file_id TEXT," +
                "quote_id TEXT," +
                "reactions TEXT," +
                "attempts INTEGER NOT NULL DEFAULT 0," +
                "error TEXT," +
                "file_kind TEXT," +
                "file_name TEXT," +
                "file_size INTEGER NOT NULL DEFAULT 0," +
                "model TEXT," +
                "model_label TEXT," +
                "branch TEXT NOT NULL DEFAULT 'main'," +
                "meta_failed INTEGER NOT NULL DEFAULT 0" +
                ")"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE messages ADD COLUMN error TEXT")
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE messages ADD COLUMN file_kind TEXT")
            db.execSQL("ALTER TABLE messages ADD COLUMN file_name TEXT")
            db.execSQL("ALTER TABLE messages ADD COLUMN file_size INTEGER NOT NULL DEFAULT 0")
        }
        // meta.model from the worker: the reply keeps the name of the model that wrote it.
        if (oldVersion < 4) db.execSQL("ALTER TABLE messages ADD COLUMN model TEXT")
        // A fork lives beside the chat it came from, in the same table, tagged with its branch.
        if (oldVersion < 5) db.execSQL("ALTER TABLE messages ADD COLUMN branch TEXT NOT NULL DEFAULT 'main'")
        // The worker marks a turn it gave up on with meta.failed; the chat needs to know which
        // incoming rows are that marker rather than an answer.
        if (oldVersion < 6) db.execSQL("ALTER TABLE messages ADD COLUMN meta_failed INTEGER NOT NULL DEFAULT 0")
        // meta.label from the worker: the human name of the model that wrote the reply. Without
        // it the chat can only draw the id, and an id is an internal key ("gem:flashlite"), not
        // a name. Frame 37-skin-lastchat showed that key over every reply.
        if (oldVersion < 7) db.execSQL("ALTER TABLE messages ADD COLUMN model_label TEXT")
    }

    /**
     * The columns read() asks for by name. A name that is not there reads as null, which looks like
     * a message with no reason rather than a broken schema, so the check at open says which one is
     * missing instead of letting a blank through.
     */
    private val expected = listOf(
        "id", "direction", "body", "created_at", "state", "pending", "failed", "deleted", "pinned",
        "file_id", "quote_id", "reactions", "error", "file_kind", "file_name", "file_size", "model", "branch",
        "meta_failed", "model_label"
    )

    override fun onOpen(db: SQLiteDatabase) {
        super.onOpen(db)
        val have = HashSet<String>()
        db.rawQuery("PRAGMA table_info(messages)", null).use { c ->
            val nameAt = c.getColumnIndex("name")
            while (c.moveToNext()) if (nameAt >= 0) have.add(c.getString(nameAt))
        }
        val missing = expected.filter { it !in have }
        if (missing.isNotEmpty()) {
            val why = "relay.db messages is missing " + missing.joinToString(", ") + "; the app reads them by name"
            android.util.Log.w("I+", why)
            error(why)
        }
    }

    fun all(): List<Msg> = read("SELECT * FROM messages ORDER BY created_at ASC, rowid ASC", null)

    /** One branch, oldest first. A fork lives beside the chat it came from, never inside it. */
    fun branch(id: String): List<Msg> =
        read("SELECT * FROM messages WHERE branch = ? ORDER BY created_at ASC, rowid ASC", arrayOf(id))

    /**
     * Copies every row up to and including [fromId] into a new branch, so a "what if" can be
     * tried without the main chat ever seeing the dead end. Pure copy: the source is untouched.
     * Returns how many rows were copied, 0 when the message is not there.
     */
    fun fork(fromId: String, branch: String, from: String = "main"): Int {
        val rows = branch(from)
        val cut = rows.indexOfFirst { it.id == fromId }
        if (cut < 0) return 0
        val db = writableDatabase
        db.beginTransaction()
        try {
            var n = 0
            for (m in rows.subList(0, cut + 1)) {
                val v = values(m)
                v.put("id", "fork-" + java.util.UUID.randomUUID().toString())
                v.put("branch", branch)
                v.put("pending", 0)
                v.put("failed", 0)
                v.put("state", "sent")
                db.insert("messages", null, v)
                n++
            }
            db.setTransactionSuccessful()
            return n
        } finally {
            db.endTransaction()
        }
    }

    fun queued(): List<Msg> =
        read("SELECT * FROM messages WHERE pending = 1 AND state = 'queued' AND attempts < 5 ORDER BY created_at ASC", null)

    /** Network failure: the row stays in the queue with the reason kept for the screen. */
    fun markQueued(id: String, reason: String? = null) {
        val v = ContentValues()
        v.put("failed", 0)
        v.put("pending", 1)
        v.put("state", "queued")
        v.put("error", reason)
        writableDatabase.update("messages", v, "id = ?", arrayOf(id))
        writableDatabase.execSQL("UPDATE messages SET attempts = attempts + 1 WHERE id = ?", arrayOf(id))
        noteChange()
    }

    /**
     * The worker took the row but did not send its copy back. The row stays, out of the queue and
     * on the screen: deleting it and waiting for a copy that never comes is how a message the
     * server accepted vanished from the phone (run 49019773146: three sends, all of them the
     * queue's own, and an empty store afterwards).
     */
    fun markSent(id: String) {
        val v = ContentValues()
        v.put("pending", 0)
        v.put("failed", 0)
        v.put("state", "sent")
        v.put("error", null as String?)
        writableDatabase.update("messages", v, "id = ?", arrayOf(id))
        noteChange()
    }

    fun claimed(id: String) {
        val v = ContentValues()
        v.put("state", "sending")
        writableDatabase.update("messages", v, "id = ?", arrayOf(id))
    }

    private fun read(sql: String, args: Array<String>?): List<Msg> {
        val out = ArrayList<Msg>()
        readableDatabase.rawQuery(sql, args).use { c ->
            // Every column by name. The table gained columns over five schema versions, and a
            // position that is right on a fresh install is wrong on an upgraded one: that is how
            // the reason for a failed send came out as the attempt count ("1") while file_kind
            // held the reason. A name costs one lookup per row and cannot slide.
            fun text(name: String): String? = c.getColumnIndex(name).let { i ->
                if (i < 0 || c.isNull(i)) null else c.getString(i)
            }
            fun flag(name: String): Boolean = c.getColumnIndex(name).let { i -> i >= 0 && c.getInt(i) == 1 }
            while (c.moveToNext()) {
                out.add(
                    Msg(
                        id = text("id") ?: "",
                        direction = text("direction") ?: "",
                        body = text("body") ?: "",
                        createdAt = text("created_at"),
                        state = text("state"),
                        pending = flag("pending"),
                        failed = flag("failed"),
                        deleted = flag("deleted"),
                        pinned = flag("pinned"),
                        fileId = text("file_id"),
                        quoteId = text("quote_id"),
                        reactions = text("reactions"),
                        error = text("error"),
                        fileKind = text("file_kind"),
                        fileName = text("file_name"),
                        fileSize = c.getColumnIndex("file_size").let { i -> if (i < 0) 0L else c.getLong(i) },
                        model = text("model"),
                        modelLabel = text("model_label"),
                        metaFailed = flag("meta_failed"),
                        branch = text("branch") ?: "main"
                    )
                )
            }
        }
        // A machine instruction stored as if he had typed it never reaches the screen, and neither
        // does the answer that came back to it. The rows are kept, not deleted: the store just
        // stops handing them out. See PromptRows.kt.
        return visibleRows(out)
    }

    fun upsert(m: Msg) {
        writableDatabase.insertWithOnConflict("messages", null, values(m), SQLiteDatabase.CONFLICT_REPLACE)
        noteChange()
    }

    /** A tap on a failed message is a fresh start: the attempt budget resets so it can go out again. */
    fun resetAttempts(id: String) {
        val v = ContentValues()
        v.put("state", "queued")
        v.put("failed", 0)
        v.putNull("error")
        writableDatabase.update("messages", v, "id = ?", arrayOf(id))
        writableDatabase.execSQL("UPDATE messages SET attempts = 0 WHERE id = ?", arrayOf(id))
        noteChange()
    }

    fun delete(id: String) {
        writableDatabase.delete("messages", "id = ?", arrayOf(id))
        noteChange()
    }

    fun markFailed(id: String, reason: String? = null) {
        val v = ContentValues()
        v.put("failed", 1)
        v.put("pending", 1)
        v.put("state", "failed")
        v.put("error", reason)
        writableDatabase.update("messages", v, "id = ?", arrayOf(id))
        writableDatabase.execSQL("UPDATE messages SET attempts = attempts + 1 WHERE id = ?", arrayOf(id))
        noteChange()
    }

    /** A row that was claimed and never finished (the app died mid-send) goes back to the queue once. */
    /** A row interrupted mid-send never got an answer, so it goes back in the queue. */
    fun requeueStuck() {
        val v = ContentValues()
        v.put("state", "queued")
        writableDatabase.update("messages", v, "pending = 1 AND state = 'sending'", null)
        noteChange()
    }

    private fun values(m: Msg) = ContentValues().apply {
        put("id", m.id)
        put("direction", m.direction)
        put("body", m.body)
        put("created_at", m.createdAt)
        put("state", m.state)
        put("pending", if (m.pending) 1 else 0)
        put("failed", if (m.failed) 1 else 0)
        put("deleted", if (m.deleted) 1 else 0)
        put("pinned", if (m.pinned) 1 else 0)
        put("file_id", m.fileId)
        put("quote_id", m.quoteId)
        put("reactions", m.reactions)
        put("error", m.error)
        put("file_kind", m.fileKind)
        put("file_name", m.fileName)
        put("file_size", m.fileSize)
        put("model", m.model)
        put("model_label", m.modelLabel)
        put("branch", m.branch)
        put("meta_failed", if (m.metaFailed) 1 else 0)
    }
}
