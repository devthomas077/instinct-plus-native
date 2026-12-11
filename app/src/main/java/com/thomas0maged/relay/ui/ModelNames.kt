package com.thomas0maged.relay.ui

/**
 * The name to draw for the model that wrote a reply.
 *
 * Three sources, in order: the label the worker sent with the reply itself (meta.label), the
 * worker's model catalogue, and nothing at all. The id is never a fallback, because an id is an
 * internal key: frame 37-skin-lastchat carried "gem:flashlite" over every reply, and that is not a
 * name a person can read. A key-shaped id with no label behind it is dropped, so the line either
 * says "Gemini Flash Lite" or says nothing.
 */
internal object ModelNames {
    @Volatile private var labels: Map<String, String> = emptyMap()

    fun remember(models: List<com.thomas0maged.relay.data.Model>) {
        labels = models.associate { it.id to it.label }
    }

    fun of(id: String?, label: String? = null): String {
        val named = label?.trim().orEmpty()
        if (named.isNotEmpty()) return named
        val key = id?.trim().orEmpty()
        if (key.isEmpty()) return ""
        val known = labels[key]
        if (!known.isNullOrBlank()) return known
        val keyShaped = key.any { it == ':' || it == '/' || it == '_' }
        return if (keyShaped) "" else key
    }
}
