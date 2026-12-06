package com.thomas0maged.relay.data

import android.database.sqlite.SQLiteDatabase

/**
 * Runs one SQL statement on the phone's own SQLite, in a throwaway in-memory database,
 * and returns what it gives back. Nothing touches the app's stored messages.
 */
object SqlSandbox {
    private const val MAX_ROWS = 200

    fun run(sql: String): String {
        val q = sql.trim().trimEnd(';')
        if (q.isBlank()) return "مفيش كود"
        val db = try {
            SQLiteDatabase.create(null)
        } catch (e: Throwable) {
            return "خطأ: " + (e.message ?: e.javaClass.simpleName)
        }
        return try {
            val head = q.lowercase()
            if (head.startsWith("select") || head.startsWith("pragma") || head.startsWith("with")) {
                db.rawQuery(q, null).use { c ->
                    val cols = c.columnNames
                    val sb = StringBuilder()
                    sb.append(cols.joinToString(" | "))
                    var n = 0
                    while (c.moveToNext() && n < MAX_ROWS) {
                        sb.append('\n')
                        for (i in cols.indices) {
                            if (i > 0) sb.append(" | ")
                            sb.append(c.getString(i) ?: "null")
                        }
                        n++
                    }
                    if (n == 0) "مفيش صفوف" else sb.toString()
                }
            } else {
                db.execSQL(q)
                "تم"
            }
        } catch (e: Throwable) {
            "خطأ: " + (e.message ?: e.javaClass.simpleName)
        } finally {
            try {
                db.close()
            } catch (e: Throwable) {
            }
        }
    }
}
