package com.thomas0maged.relay.data

import org.json.JSONObject

/**
 * The worker's model catalogue: everything it can actually answer with, grouped by provider,
 * with the flags the page shows. The picker reads this instead of a short hardcoded list.
 */
data class CatalogModel(
    val id: String,
    val provider: String,
    val model: String,
    val label: String,
    /** strong / weak / unknown, as the worker rates it for Arabic. */
    val arabic: String = "unknown",
    val free: Boolean = false,
    val keyless: Boolean = false,
    /** Context window when the worker publishes one; null means it does not know. */
    val ctx: Int? = null,
    val rateMs: Int = 0,
    val verifiedOk: Boolean = true,
    /** When the worker last checked it, ISO-8601 UTC. Empty when it never has. */
    val lastVerified: String = ""
)

data class CatalogProvider(
    val id: String,
    val name: String,
    val kind: String = "",
    val keyless: Boolean = false,
    val free: Boolean = false,
    val count: Int = 0
)

data class Catalog(
    val count: Int = 0,
    val models: List<CatalogModel> = emptyList(),
    val providers: List<CatalogProvider> = emptyList()
) {
    fun byProvider(): List<Pair<CatalogProvider, List<CatalogModel>>> =
        providers.map { p -> p to models.filter { it.provider == p.id } }
            .filter { it.second.isNotEmpty() }
}

object CatalogParse {
    fun parse(text: String): Catalog {
        val o = JSONObject(text)
        val models = ArrayList<CatalogModel>()
        val arr = o.optJSONArray("models") ?: org.json.JSONArray()
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            models.add(
                CatalogModel(
                    id = m.optString("id"),
                    provider = m.optString("provider"),
                    model = m.optString("model"),
                    label = m.optString("label").ifBlank { m.optString("id") },
                    arabic = m.optString("arabic", "unknown").ifBlank { "unknown" },
                    free = m.optBoolean("free", false),
                    keyless = m.optBoolean("keyless", false),
                    ctx = if (m.isNull("ctx")) null else m.optInt("ctx"),
                    rateMs = m.optInt("rate_ms", 0),
                    verifiedOk = m.optBoolean("verified_ok", true),
                    lastVerified = m.optString("last_verified", "")
                )
            )
        }
        val provs = ArrayList<CatalogProvider>()
        val parr = o.optJSONArray("providers") ?: org.json.JSONArray()
        for (i in 0 until parr.length()) {
            val p = parr.optJSONObject(i) ?: continue
            provs.add(
                CatalogProvider(
                    id = p.optString("id"),
                    name = p.optString("name").ifBlank { p.optString("id") },
                    kind = p.optString("kind"),
                    keyless = p.optBoolean("keyless", false),
                    free = p.optBoolean("free", false),
                    count = p.optInt("models", p.optInt("count", 0))
                )
            )
        }
        return Catalog(o.optInt("count", models.size), models, provs)
    }
}
