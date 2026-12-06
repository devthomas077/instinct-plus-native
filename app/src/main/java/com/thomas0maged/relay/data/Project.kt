package com.thomas0maged.relay.data

/** A worker project as api/projects returns it. up is null when the worker did not say. */
data class Project(val key: String, val name: String, val up: Boolean?)

/** One archived conversation, with the project tag it was filed under. */
data class Archive(
    val id: String,
    val title: String,
    val endedAt: String,
    val msgCount: Int,
    val project: String?
)

/** Name for a project key, falling back to the key itself. */
fun projectLabel(key: String?, projects: List<Project>): String {
    if (key.isNullOrBlank()) return ""
    return projects.firstOrNull { it.key == key }?.name ?: key
}
