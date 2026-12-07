package com.thomas0maged.relay.ui

/**
 * The worker names every skill's icon the way the web names it ("L:spell-check", the lucide
 * set). The app carries those 77 glyphs as a subset font, so the same name draws the same
 * picture here without shipping an icon library.
 */
object SkillIcons {

    private val CODES = mapOf(
        "activity" to 0xE038,
        "archive" to 0xE041,
        "arrow-right-left" to 0xE417,
        "audio-lines" to 0xE55A,
        "book-open" to 0xE05F,
        "book-open-check" to 0xE381,
        "brain" to 0xE3C6,
        "bug" to 0xE20C,
        "calculator" to 0xE1BC,
        "calendar-days" to 0xE2B9,
        "calendar-range" to 0xE2BD,
        "clipboard-list" to 0xE086,
        "code" to 0xE093,
        "database" to 0xE0AD,
        "divide" to 0xE0B0,
        "dumbbell" to 0xE3A1,
        "expand" to 0xE21A,
        "file-bar-chart" to 0xE312,
        "file-search" to 0xE0CB,
        "file-spreadsheet" to 0xE326,
        "file-text" to 0xE0CC,
        "filter" to 0xE0DC,
        "flask-conical" to 0xE0D5,
        "folder-git-2" to 0xE40A,
        "folder-search" to 0xE339,
        "gift" to 0xE0E1,
        "git-compare" to 0xE359,
        "git-pull-request" to 0xE0E5,
        "globe" to 0xE0E8,
        "globe-lock" to 0xE5CD,
        "hand" to 0xE1D7,
        "heart-handshake" to 0xE2D7,
        "image" to 0xE0F6,
        "languages" to 0xE0FE,
        "lightbulb" to 0xE1C2,
        "link" to 0xE102,
        "list" to 0xE106,
        "list-checks" to 0xE1D0,
        "list-ordered" to 0xE1D1,
        "list-todo" to 0xE4C3,
        "luggage" to 0xE2CA,
        "megaphone" to 0xE235,
        "message-circle-reply" to 0xE569,
        "message-square-code" to 0xE56C,
        "message-square-text" to 0xE575,
        "messages-square" to 0xE40D,
        "notebook-pen" to 0xE596,
        "party-popper" to 0xE343,
        "piggy-bank" to 0xE13A,
        "plane" to 0xE1DE,
        "puzzle" to 0xE29C,
        "regex" to 0xE1FC,
        "reply" to 0xE22A,
        "scale" to 0xE212,
        "scan-text" to 0xE538,
        "scroll-text" to 0xE45F,
        "search" to 0xE151,
        "send" to 0xE152,
        "shield-alert" to 0xE1FE,
        "shield-check" to 0xE1FF,
        "shrink" to 0xE220,
        "sliders-horizontal" to 0xE29A,
        "spell-check" to 0xE49A,
        "square-pen" to 0xE172,
        "stethoscope" to 0xE2F1,
        "table" to 0xE17D,
        "table-2" to 0xE2F9,
        "tag" to 0xE17F,
        "tags" to 0xE35C,
        "test-tube" to 0xE405,
        "triangle-alert" to 0xE193,
        "user-round-search" to 0xE578,
        "utensils" to 0xE2F6,
        "video" to 0xE1A5,
        "wallet" to 0xE204,
        "wand-sparkles" to 0xE357,
        "workflow" to 0xE425,
    )

    /** The glyph for a name like "L:spell-check", or the puzzle piece when it is unknown. */
    fun glyph(icon: String): String {
        val name = icon.substringAfter(':', icon)
        val code = CODES[name] ?: CODES["puzzle"] ?: return ""
        return String(Character.toChars(code))
    }
}
