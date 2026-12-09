package com.thomas0maged.relay

import com.thomas0maged.relay.data.MemoryIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ranking, on the cases that decide whether memory feels right: the article typed differently, one
 * rare word, and a query with a word that is not in the archive at all.
 */
class MemoryIndexTest {

    private fun index(vararg docs: Pair<String, String>): MemoryIndex {
        val i = MemoryIndex()
        for ((id, body) in docs) i.add(id, body)
        return i
    }

    @Test
    fun findsTheMessageWhenHeLeavesTheArticleOut() {
        val i = index(
            "1" to "المشروع نزل في الاسكندرية امبارح",
            "2" to "الطابور واقف على 4 صفوف"
        )
        assertEquals("1", i.search("اسكندريه", 1).first().id)
    }

    @Test
    fun findsItWhenHeTypesTheArticle() {
        val i = index(
            "1" to "سافرنا اسكندرية الصبح",
            "2" to "الطابور واقف على 4 صفوف"
        )
        assertEquals("1", i.search("الاسكندرية", 1).first().id)
    }

    @Test
    fun oneRareWordRanksItsOwnMessageFirst() {
        val i = index(
            "1" to "الملف اسمه دليل بكالوريا",
            "2" to "الطابور واقف",
            "3" to "النت خلص"
        )
        assertEquals("1", i.search("بكالوريا", 1).first().id)
    }

    @Test
    fun aWordThatIsNotInTheArchiveDoesNotStopTheMatch() {
        val i = index(
            "1" to "الملف اسمه دليل بكالوريا",
            "2" to "الطابور واقف"
        )
        assertEquals("1", i.search("بكالوريا زيبرا", 1).first().id)
    }

    @Test
    fun repeatedWordOutranksASingleMention() {
        val i = index(
            "1" to "المشروع المشروع المشروع اتأجل",
            "2" to "المشروع اتأجل"
        )
        assertEquals("1", i.search("المشروع", 1).first().id)
    }

    @Test
    fun respectsTheLimitAndCountsItsDocuments() {
        val i = MemoryIndex()
        for (n in 1..20) i.add("$n", "مشروع رقم $n")
        assertEquals(20, i.size)
        assertEquals(3, i.search("مشروع", 3).size)
    }

    @Test
    fun theExactFormBreaksTheTieStrippingCreated() {
        // Both strip to "مشروع", so the stripped field cannot tell them apart. The folded field
        // can, and the message that spelled it the way he asked for it comes first.
        val i = index("1" to "المشروع اتأجل", "2" to "مشروع تاني")
        assertEquals("1", i.search("المشروع", 1).first().id)
    }

    @Test
    fun anEmptyQueryFindsNothing() {
        val i = index("1" to "اي حاجة")
        assertTrue(i.search("", 5).isEmpty())
        assertTrue(i.search("   ", 5).isEmpty())
    }

    @Test
    fun anEmptyIndexFindsNothing() {
        assertTrue(MemoryIndex().search("اي حاجة", 5).isEmpty())
    }
}
