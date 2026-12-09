package com.thomas0maged.relay

import androidx.test.core.app.ApplicationProvider
import com.thomas0maged.relay.data.MessageStore
import com.thomas0maged.relay.data.Msg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The store side of local memory: the column is written on insert, old rows are filled once, and a
 * deleted message stops coming back.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MessageMemoryTest {

    private fun store() = MessageStore(ApplicationProvider.getApplicationContext())

    private fun msg(id: String, body: String, out: Boolean = false) = Msg(
        id = id,
        direction = if (out) "out" else "in",
        body = body,
        createdAt = "2026-12-05T10:00:00Z",
        state = "sent"
    )

    @Test
    fun recallFindsTheMessageWhenHeTypesTheArticle() {
        val s = store()
        s.upsert(msg("a", "سافرنا اسكندرية الصبح"))
        s.upsert(msg("b", "الطابور واقف على 4 صفوف"))
        assertEquals("a", s.recall("الاسكندرية", 1).first().id)
    }

    @Test
    fun recallFindsItWhenHeLeavesTheArticleOut() {
        val s = store()
        s.upsert(msg("a", "الطابور واقف على 4 صفوف"))
        s.upsert(msg("b", "المشروع نزل في الاسكندرية امبارح"))
        assertEquals("b", s.recall("اسكندريه", 1).first().id)
    }

    @Test
    fun theSearchFormIsWrittenOnInsert() {
        val s = store()
        s.upsert(msg("a", "والاسكندرية"))
        val form = s.readableDatabase
            .rawQuery("SELECT norm FROM messages WHERE id = 'a'", null)
            .use { if (it.moveToFirst()) it.getString(0) else "" }
        assertEquals("اسكندريه | والاسكندريه", form)
    }

    @Test
    fun anOldRowWithNoSearchFormIsFilledOnceAndStillSearchable() {
        val s = store()
        s.upsert(msg("a", "بالتليفون كلمني"))
        // Simulate a row written before the column existed.
        s.writableDatabase.execSQL("UPDATE messages SET norm = '' WHERE id = 'a'")
        assertTrue(s.backfillSearchForms() >= 1)
        assertEquals(0, s.backfillSearchForms())
        assertEquals("a", s.recall("تليفون", 1).first().id)
    }

    @Test
    fun aDeletedMessageStopsBeingRecalled() {
        val s = store()
        s.upsert(msg("a", "الملف اسمه دليل بكالوريا"))
        s.delete("a")
        assertTrue(s.recall("بكالوريا", 5).isEmpty())
    }

    @Test
    fun aWriteInvalidatesTheIndex() {
        val s = store()
        s.upsert(msg("a", "الملف اسمه دليل بكالوريا"))
        assertEquals("a", s.recall("بكالوريا", 1).first().id)
        s.upsert(msg("b", "بكالوريا التانية في ملف تاني"))
        // The new row is in the rebuilt index, not only in the one built before it.
        assertTrue(s.recall("بكالوريا", 5).any { it.id == "b" })
    }
}
