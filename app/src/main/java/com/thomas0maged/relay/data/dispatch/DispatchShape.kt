package com.thomas0maged.relay.data.dispatch

import org.json.JSONArray
import org.json.JSONObject

/**
 * Turns a provider's response into something a prompt can carry.
 *
 * A public API answers a machine, not a chat: 200 KB of breed records, 20 KB of bank holidays, an
 * XML document indented one element per line. Put in raw, one call can fill the context window and
 * the answer that was supposed to follow never arrives. So every body is trimmed here, once.
 *
 * The trim keeps the shape: a JSON object stays valid JSON, the list that made it big loses its
 * tail instead of its braces, and a `_dispatch_trimmed` key says which list was cut and by how
 * much. A model that reads a truncated fragment cannot tell a partial answer from a complete one;
 * a model that reads `{"kept":12,"dropped":35}` can say what it did not see.
 */
object DispatchShape {

    /** What one observation may cost the prompt. Roughly 1.5k tokens. */
    const val MAX_CHARS = 6000

    /** A list longer than this is a menu, not an answer; the model picks from the first few. */
    const val MAX_ITEMS = 10

    fun shape(body: String, returns: String, maxChars: Int = MAX_CHARS): String {
        val text = body.trim()
        if (text.isEmpty()) return "(the server returned an empty body)"
        return if (returns.equals("xml", true) || text.startsWith("<")) {
            xml(text, maxChars)
        } else {
            json(text, maxChars)
        }
    }

    /** XML keeps its elements and loses its indentation and comments; a prompt pays for neither. */
    private fun xml(text: String, max: Int): String {
        val flat = text
            .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), " ")
            .replace(Regex(">\\s+<"), "><")
            .replace(Regex("\\s+"), " ")
            .trim()
        return cut(flat, max)
    }

    private fun json(text: String, max: Int): String {
        if (!text.startsWith("{") && !text.startsWith("[")) return cut(text, max)
        return try {
            if (text.startsWith("{")) objectOf(JSONObject(text), max) else arrayOf(JSONArray(text), max)
        } catch (e: Exception) {
            // Not JSON after all (an HTML error page, a plain number): trim it as text.
            cut(text, max)
        }
    }

    /**
     * A top-level array is a list to choose from. Past [MAX_ITEMS] items, or past the size budget,
     * it is wrapped so the count survives the cut: the model can say "one of 47" instead of
     * believing it saw everything.
     */
    private fun arrayOf(arr: JSONArray, max: Int): String {
        var text = arr.toString()
        if (arr.length() <= MAX_ITEMS && text.length <= max) return text
        var keep = minOf(arr.length(), MAX_ITEMS)
        while (keep > 1) {
            val wrapped = wrap(arr, keep)
            if (wrapped.length <= max) return wrapped
            keep -= maxOf(1, keep / 4)
        }
        return cut(wrap(arr, 1), max)
    }

    private fun wrap(arr: JSONArray, keep: Int): String {
        val items = JSONArray()
        for (i in 0 until minOf(keep, arr.length())) items.put(arr.get(i))
        return JSONObject()
            .put("total_items", arr.length())
            .put("showing", items.length())
            .put("items", items)
            .toString()
    }

    /**
     * A top-level object is one record with lists inside it. The longest list anywhere in the tree
     * is what makes it large, so that list gives way: its tail is dropped until the object fits,
     * and `_dispatch_trimmed` records the path, how many were kept and how many were dropped.
     * Looking deeper than the first level matters: gov.uk's bank holidays keep their lists one
     * level down, under each division, and a first-level-only rule would have cut the JSON in half.
     */
    private fun objectOf(o: JSONObject, max: Int): String {
        var text = o.toString()
        var rounds = 0
        while (text.length > max && rounds < 8) {
            rounds++
            val hit = longestArray(o, emptyList(), 0) ?: break
            val (path, size) = hit
            val arr = arrayAt(o, path) ?: break
            if (arr.length() <= 1 || size <= 0) break
            val ratio = max.toDouble() / text.length.toDouble()
            val next = Math.floor(arr.length() * ratio * 0.9).toInt()
            val keep = if (next >= arr.length()) arr.length() - 1 else maxOf(1, next)
            val small = JSONArray()
            for (i in 0 until keep) small.put(arr.get(i))
            putArray(o, path, small)
            o.put(
                "_dispatch_trimmed",
                JSONObject()
                    .put("path", path.joinToString(".") { it.toString() })
                    .put("kept", keep)
                    .put("dropped", arr.length() - keep)
            )
            text = o.toString()
        }
        if (text.length > max && o.has("_dispatch_trimmed")) {
            // Even one record can be larger than the budget (a breed record is 7 KB on its own),
            // and then the only thing left is a hard cut. The note goes in front of the fragment
            // rather than inside it, because a cut can take the inside away and leave the model
            // reading a sample as if it were the list.
            val note = o.getJSONObject("_dispatch_trimmed")
            val total = note.optInt("kept") + note.optInt("dropped")
            val head = "[trimmed " + note.optString("path") + ": kept " + note.optInt("kept") +
                " of " + total + "] "
            return head + cut(text, max - head.length)
        }
        return if (text.length <= max) text else cut(text, max)
    }

    /** The longest array in the tree, as a path of keys and indices, with its serialized size. */
    private fun longestArray(node: Any?, path: List<Any>, depth: Int): Pair<List<Any>, Int>? {
        if (depth > 4) return null
        var best: Pair<List<Any>, Int>? = null
        when (node) {
            is JSONArray -> {
                val here = path to node.toString().length
                best = here
                for (i in 0 until minOf(node.length(), 20)) {
                    val deeper = longestArray(node.opt(i), path + i, depth + 1)
                    if (deeper != null && deeper.second > (best?.second ?: 0)) best = deeper
                }
            }
            is JSONObject -> {
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val deeper = longestArray(node.opt(k), path + k, depth + 1)
                    if (deeper != null && deeper.second > (best?.second ?: 0)) best = deeper
                }
            }
        }
        return best
    }

    private fun arrayAt(root: JSONObject, path: List<Any>): JSONArray? {
        var node: Any = root
        for (step in path) {
            node = when (node) {
                is JSONObject -> node.opt(step as String) ?: return null
                is JSONArray -> node.opt(step as Int) ?: return null
                else -> return null
            }
        }
        return node as? JSONArray
    }

    private fun putArray(root: JSONObject, path: List<Any>, value: JSONArray): Boolean {
        if (path.isEmpty()) return false
        var node: Any = root
        for (i in 0 until path.size - 1) {
            node = when (node) {
                is JSONObject -> node.opt(path[i] as String) ?: return false
                is JSONArray -> node.opt(path[i] as Int) ?: return false
                else -> return false
            }
        }
        val last = path.last()
        when (node) {
            is JSONObject -> node.put(last as String, value)
            is JSONArray -> node.put(last as Int, value)
            else -> return false
        }
        return true
    }

    private fun cut(text: String, max: Int): String {
        if (text.length <= max) return text
        return text.substring(0, max) + "...[truncated: showing " + max + " of " + text.length + " chars]"
    }
}
