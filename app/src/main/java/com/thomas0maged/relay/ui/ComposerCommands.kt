package com.thomas0maged.relay.ui

/**
 * The "/" menu for the composer: the same things the + sheet offers, reachable by typing.
 *
 * Pure Kotlin with no Compose import, so the matching rules are unit-tested on the JVM. The
 * composer only has to show [matches] while the draft starts with "/" and call the action when a
 * row is tapped; nothing here sends anything by itself.
 *
 * The actions are the ones the + sheet already has (image, file, voice, image-to-text, skills), so
 * this adds reach, not new behaviour.
 */
enum class ComposerAction { IMAGE, FILE, VOICE, VISION, SKILLS }

data class ComposerCommand(
    val name: String,
    val action: ComposerAction,
    val labelAr: String,
    val labelEn: String,
    val aliases: List<String> = emptyList(),
)

object ComposerCommands {

    val all = listOf(
        ComposerCommand("image", ComposerAction.IMAGE, "صورة", "Image", listOf("img", "pic", "صوره")),
        ComposerCommand("file", ComposerAction.FILE, "ملف", "File", listOf("doc", "ملف")),
        ComposerCommand("voice", ComposerAction.VOICE, "صوت", "Voice", listOf("mic", "record")),
        ComposerCommand("text", ComposerAction.VISION, "صورة لنص", "Image to text", listOf("ocr", "vision")),
        ComposerCommand("skill", ComposerAction.SKILLS, "مهارة", "Skill", listOf("skills", "مهارات")),
    )

    /**
     * The rows to show for this draft, best match first, or nothing when the draft is not a
     * command. [includeSkills] mirrors the SKILLS flag: when the app has skills off, "/skill" must
     * not offer an action that is not there. A command is only live while it is the first word and still has no space: once the
     * user types "/image please", the menu closes and the text stays as written.
     */
    fun matches(draft: String, includeSkills: Boolean = true): List<ComposerCommand> {
        val query = query(draft) ?: return emptyList()
        val pool = if (includeSkills) all else all.filter { it.action != ComposerAction.SKILLS }
        if (query.isEmpty()) return pool
        val q = query.lowercase()
        val starts = pool.filter { it.name.startsWith(q) || it.aliases.any { a -> a.lowercase().startsWith(q) } }
        if (starts.isNotEmpty()) return starts
        return pool.filter { it.name.contains(q) || it.aliases.any { a -> a.lowercase().contains(q) } }
    }

    /** The text after the "/" while the draft is still a bare command, or null when it is not one. */
    fun query(draft: String): String? {
        if (!draft.startsWith("/")) return null
        val rest = draft.substring(1)
        if (rest.any { it.isWhitespace() }) return null
        return rest
    }

    /** The command a finished draft names exactly, if any, so "/file" alone means "open the picker". */
    fun exact(draft: String): ComposerCommand? {
        val q = query(draft)?.lowercase() ?: return null
        if (q.isEmpty()) return null
        return all.firstOrNull { it.name == q || it.aliases.any { a -> a.lowercase() == q } }
    }

    /**
     * What the box should hold after a row is tapped: the command word goes away, because every
     * action opens a picker or a sheet and the pick carries the meaning. Ordinary text is left
     * exactly as it was.
     */
    fun draftAfterPick(draft: String): String = if (query(draft) == null) draft else ""
}
