package com.thomas0maged.relay.data

import kotlin.math.ln

/**
 * An in-memory BM25 index over the local messages, so a question can pull the few messages that
 * matter out of thousands without a server and without a vector model.
 *
 * Why not SQLite's FTS: Android ships FTS4 reliably and FTS5 only on some builds, FTS4 has no
 * bm25() function, and its tokeniser folds none of the Arabic spellings (measured: "محمد" does not
 * match "مُحَمَّد" with remove_diacritics 2, and "مرحبا" does not match "مرحـــبا"). Once the text
 * is folded by [ArabicSearch], an in-memory index over the same tokens is the whole job, and it can
 * be unit-tested on the JVM without a device.
 *
 * Two fields, because one of them alone is a trade the numbers do not support:
 *
 *  - `stripped`: folded, article and prefix letters off. This is what carries the article/prefix
 *    recall, 96% where an exact index gets 56%.
 *  - `folded`: the folded word as typed, unstripped. Cheap insurance for the single rare word that
 *    stripping merges with a commoner word: 100% with it, 92% without.
 *
 * A query runs through both and the scores are summed, the folded field weighted at 0.25. Rank
 * fusion was measured and rejected: fusing two ranked lists by position scored 82% on the prefix
 * set, because a folded hit at rank 1 outvotes a stripped hit at rank 2. A weighted sum keeps the
 * stripped ranking in charge and lets the folded field only add. Measured on 5,757 real messages,
 * recall@10: 99% literal, 99% respelled, 96% article/prefix, 100% single rare word, 33% paraphrase.
 *
 * Layout is compact on purpose: a term-id dictionary, and postings as parallel IntArrays of row and
 * term frequency, with a per-row length. Nothing per row is a map and no posting is a boxed
 * Integer, which is the difference between ~10 MB and ~50 MB of heap on a 5,757-message archive.
 */
class MemoryIndex(private val k1: Double = 1.2, private val b: Double = 0.75) {

    data class Scored(val id: String, val score: Double)

    /** Weight on the unfolded field. 0.25 sits on a plateau: 0.15 to 0.4 all score the same. */
    private val foldedWeight = 0.25

    private val ids = ArrayList<String>()
    private val strippedField = Field()
    private val foldedField = Field()

    val size: Int get() = ids.size

    val averageLength: Double get() = strippedField.averageLength

    /** Index one message from its raw body. */
    fun add(id: String, body: String) = addIndexed(id, ArabicSearch.index(body))

    /** Index one message from its stored search form, as [ArabicSearch.index] writes it. */
    fun addIndexed(id: String, indexed: String) {
        if (indexed.isEmpty()) return
        val parts = indexed.split(ArabicSearch.FIELD_SEPARATOR)
        val stripped = parts[0].split(' ').filter { it.isNotEmpty() }
        val folded = (parts.getOrNull(1) ?: parts[0]).split(' ').filter { it.isNotEmpty() }
        if (stripped.isEmpty() && folded.isEmpty()) return
        ids.add(id)
        strippedField.add(stripped)
        foldedField.add(folded)
    }

    /** The [k] messages that best match [query], best first. Empty query, empty result. */
    fun search(query: String, k: Int = 10): List<Scored> {
        if (ids.isEmpty() || k <= 0) return emptyList()
        val stripped = ArabicSearch.tokens(query)
        val folded = ArabicSearch.folded(query)
        if (stripped.isEmpty() && folded.isEmpty()) return emptyList()

        // One score array for both fields, and the rows that were touched, in the order they were.
        // A row that scores zero has not been touched, so the check below also dedupes.
        val scores = DoubleArray(ids.size)
        val touched = IntList()
        strippedField.score(stripped, k1, b, 1.0, scores, touched)
        foldedField.score(folded, k1, b, foldedWeight, scores, touched)
        if (touched.size == 0) return emptyList()

        val order = IntArray(touched.size) { touched.data[it] }
        val sorted = order.sortedWith(compareByDescending<Int> { scores[it] }.thenBy { it })
        return sorted.take(k).map { Scored(ids[it], scores[it]) }
    }

    /** One BM25 field: a term dictionary and, per term, the rows it appears in and how often. */
    private class Field {
        private val termId = HashMap<String, Int>()
        private val df = IntList()
        private val postRows = ArrayList<IntList>()
        private val postTfs = ArrayList<IntList>()
        private val rowLength = IntList()
        private var totalLength = 0L

        val averageLength: Double
            get() = if (rowLength.size == 0) 0.0 else totalLength.toDouble() / rowLength.size

        fun add(terms: List<String>) {
            val row = rowLength.size
            rowLength.add(terms.size)
            totalLength += terms.size

            val tf = HashMap<String, Int>(terms.size)
            for (t in terms) tf[t] = (tf[t] ?: 0) + 1
            for ((term, count) in tf) {
                val id = termId[term] ?: run {
                    val newId = df.size
                    termId[term] = newId
                    df.add(0)
                    postRows.add(IntList(4))
                    postTfs.add(IntList(4))
                    newId
                }
                postRows[id].add(row)
                postTfs[id].add(count)
                df.data[id] = df.data[id] + 1
            }
        }

        /** OR semantics: any term may match, and adds its own share to the row's score. */
        fun score(
            terms: List<String>,
            k1: Double,
            b: Double,
            weight: Double,
            scores: DoubleArray,
            touched: IntList
        ) {
            if (rowLength.size == 0 || weight <= 0.0) return
            val avg = averageLength
            if (avg <= 0.0) return
            val n = rowLength.size
            for (term in terms) {
                val id = termId[term] ?: continue
                val d = df.data[id].toDouble()
                val idf = ln(1.0 + (n - d + 0.5) / (d + 0.5))
                val rows = postRows[id]
                val tfs = postTfs[id]
                for (i in 0 until rows.size) {
                    val row = rows.data[i]
                    val f = tfs.data[i].toDouble()
                    val dl = rowLength.data[row].toDouble()
                    val gain = weight * idf * (f * (k1 + 1.0)) / (f + k1 * (1.0 - b + b * dl / avg))
                    if (scores[row] == 0.0) touched.add(row)
                    scores[row] += gain
                }
            }
        }
    }

    /** A growable IntArray. The point of the whole file is to keep Integers out of the heap. */
    private class IntList(capacity: Int = 4) {
        var data = IntArray(if (capacity < 1) 4 else capacity)
        var size = 0
            private set

        fun add(value: Int) {
            if (size == data.size) data = data.copyOf(maxOf(8, data.size + (data.size shr 1)))
            data[size] = value
            size++
        }
    }
}
