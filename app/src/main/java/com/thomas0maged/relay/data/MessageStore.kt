package com.thomas0maged.relay.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class MessageStore(context: Context) : SQLiteOpenHelper(context, "relay.db", null, 6) {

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
                "branch TEXT NOT NULL DEFAULT 'main'," +
                // The search form of the body: the folded word and the folded word with its
                // article and prefix letters off, one field each. Written on every insert so the
                // local memory index reads short strings instead of folding the archive on each
                // launch. See ArabicSearch.index.
                "norm TEXT NOT NULL DEFAULT ''" +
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
        // The local memory index searches `norm`, not the raw body. Rows written before this
        // column existed are filled in the background by backfillSearchForms().
        if (oldVersion < 6) db.execSQL("ALTER TABLE messages ADD COLUMN norm TEXT NOT NULL DEFAULT ''")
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
            if (n > 0) invalidateMemory()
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
    }

    fun claimed(id: String) {
        val v = ContentValues()
        v.put("state", "sending")
        writableDatabase.update("messages", v, "id = ?", arrayOf(id))
    }

    private fun read(sql: String, args: Array<String>?): List<Msg> {
        val out = ArrayList<Msg>()
        readableDatabase.rawQuery(sql, args).use { c ->
            while (c.moveToNext()) {
                out.add(
                    Msg(
                        id = c.getString(0),
                        direction = c.getString(1),
                        body = c.getString(2) ?: "",
                        createdAt = if (c.isNull(3)) null else c.getString(3),
                        state = if (c.isNull(4)) null else c.getString(4),
                        pending = c.getInt(5) == 1,
                        failed = c.getInt(6) == 1,
                        deleted = c.getInt(7) == 1,
                        pinned = c.getInt(8) == 1,
                        fileId = if (c.isNull(9)) null else c.getString(9),
                        quoteId = if (c.isNull(10)) null else c.getString(10),
                        reactions = if (c.isNull(11)) null else c.getString(11),
                        error = if (c.isNull(12)) null else c.getString(12),
                        fileKind = if (c.isNull(13)) null else c.getString(13),
                        fileName = if (c.isNull(14)) null else c.getString(14),
                        fileSize = c.getLong(15),
                        // By name, not by position: the column sits in a different place on a
                        // fresh install and on an upgraded one, and a wrong index read the file
                        // size as the model ("ردّ بـ 0").
                        model = c.getColumnIndex("model").let { i ->
                            if (i < 0 || c.isNull(i)) null else c.getString(i)
                        },
                        branch = c.getColumnIndex("branch").let { i ->
                            if (i < 0 || c.isNull(i)) "main" else c.getString(i)
                        }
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
        invalidateMemory()
    }

    /** A tap on a failed message is a fresh start: the attempt budget resets so it can go out again. */
    fun resetAttempts(id: String) {
        val v = ContentValues()
        v.put("state", "queued")
        v.put("failed", 0)
        v.putNull("error")
        writableDatabase.update("messages", v, "id = ?", arrayOf(id))
        writableDatabase.execSQL("UPDATE messages SET attempts = 0 WHERE id = ?", arrayOf(id))
    }

    fun delete(id: String) {
        writableDatabase.delete("messages", "id = ?", arrayOf(id))
        invalidateMemory()
    }

    fun markFailed(id: String, reason: String? = null) {
        val v = ContentValues()
        v.put("failed", 1)
        v.put("pending", 1)
        v.put("state", "failed")
        v.put("error", reason)
        writableDatabase.update("messages", v, "id = ?", arrayOf(id))
        writableDatabase.execSQL("UPDATE messages SET attempts = attempts + 1 WHERE id = ?", arrayOf(id))
    }

    /** A row that was claimed and never finished (the app died mid-send) goes back to the queue once. */
    /** A row interrupted mid-send never got an answer, so it goes back in the queue. */
    fun requeueStuck() {
        val v = ContentValues()
        v.put("state", "queued")
        writableDatabase.update("messages", v, "pending = 1 AND state = 'sending'", null)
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
        put("branch", m.branch)
        put("norm", ArabicSearch.index(m.body).ifEmpty { " " })
    }

    // ── local memory ────────────────────────────────────────────────────────────────────────────
    //
    // BM25 over the archive, on device, no server and no model. It is what makes the app answer
    // "what did we decide about the drain" from the messages themselves. The index lives in RAM
    // and is rebuilt after any write; the folded text lives in the `norm` column so a rebuild is a
    // scan of short strings rather than a re-fold of the archive.
    //
    // Measured on 5,757 real messages: 96% recall@10 when the article or a conjunction is typed
    // differently, 100% on a single rare word, 33% on a paraphrase. The last number is the honest
    // ceiling of keyword search and the reason an embedder is a separate decision, not a defect.

    private class Snapshot(val index: MemoryIndex, val rows: Map<String, Msg>)

    private val snapshotLock = Any()

    @Volatile
    private var snapshot: Snapshot? = null

    @Volatile
    private var backfilled = false

    /** The index and the rows it points at, built once per write. */
    private fun snapshot(): Snapshot {
        synchronized(snapshotLock) {
            snapshot?.let { return it }
            fillMissingSearchForms()

            val rows = all()
            val forms = HashMap<String, String>(rows.size)
            readableDatabase.rawQuery("SELECT id, norm FROM messages", null).use { c ->
                while (c.moveToNext()) {
                    val form = if (c.isNull(1)) "" else c.getString(1)
                    if (form.isNotEmpty()) forms[c.getString(0)] = form
                }
            }

            val index = MemoryIndex()
            val byId = HashMap<String, Msg>(rows.size)
            for (row in rows) {
                if (row.body.isBlank()) continue
                // A row whose column is still empty is folded here rather than skipped, so recall
                // is correct before the backfill has run.
                val form = forms[row.id] ?: ArabicSearch.index(row.body)
                if (form.isEmpty()) continue
                index.addIndexed(row.id, form)
                byId[row.id] = row
            }
            return Snapshot(index, byId).also { snapshot = it }
        }
    }

    /**
     * Drops the index so the next search rebuilds it. Called after every write.
     *
     * Deliberately lock-free: this runs inside a write transaction in [fork], and taking the build
     * lock there could wait on a rebuild that is itself waiting on the database.
     */
    fun invalidateMemory() {
        snapshot = null
    }

    /**
     * Fills `norm` for rows that predate the column. Runs at most once per process, from the first
     * search, in batches, and only when something is actually missing.
     */
    fun backfillSearchForms(batch: Int = 500): Int {
        val db = writableDatabase
        var done = 0
        while (true) {
            val rows = ArrayList<Pair<String, String>>()
            db.rawQuery(
                "SELECT id, body FROM messages WHERE norm = '' AND body <> '' LIMIT $batch", null
            ).use { c ->
                while (c.moveToNext()) rows.add(c.getString(0) to (c.getString(1) ?: ""))
            }
            if (rows.isEmpty()) break
            db.beginTransaction()
            try {
                for ((id, body) in rows) {
                    val v = ContentValues()
                    // A body with nothing searchable in it (an emoji alone, say) folds to "".
                    // Storing a single space instead keeps it out of the next batch: an empty
                    // value would be picked up again for ever.
                    v.put("norm", ArabicSearch.index(body).ifEmpty { " " })
                    db.update("messages", v, "id = ?", arrayOf(id))
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            done += rows.size
            if (rows.size < batch) break
        }
        return done
    }

    private fun fillMissingSearchForms() {
        if (backfilled) return
        backfilled = true
        try {
            val missing = readableDatabase.rawQuery(
                "SELECT 1 FROM messages WHERE norm = '' AND body <> '' LIMIT 1", null
            ).use { it.moveToFirst() }
            if (missing) {
                backfillSearchForms()
            }
        } catch (e: Exception) {
            // A backfill that cannot run must not break search: the index falls back to folding
            // the body in memory, which gives the same ranking, just slower.
        }
    }

    /** The messages most relevant to [query], best first, with their scores. */
    fun search(query: String, k: Int = 8): List<Pair<Msg, Double>> {
        val snap = snapshot()
        val hits = snap.index.search(query, k)
        if (hits.isEmpty()) return emptyList()
        val out = ArrayList<Pair<Msg, Double>>(hits.size)
        for (hit in hits) {
            val row = snap.rows[hit.id] ?: continue
            out.add(row to hit.score)
        }
        return out
    }

    /** The messages most relevant to [query], best first. What the reply path prepends. */
    fun recall(query: String, k: Int = 8): List<Msg> = search(query, k).map { it.first }
}
