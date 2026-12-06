package com.thomas0maged.relay

import com.thomas0maged.relay.data.Project
import com.thomas0maged.relay.data.projectLabel
import org.junit.Assert.assertEquals
import org.junit.Test

class ProjectTest {
    private val projects = listOf(
        Project("relay", "Instinct+", true),
        Project("study-buddy", "Study Buddy", false),
        Project("quiet", "Quiet one", null)
    )

    @Test
    fun keyBecomesItsName() {
        assertEquals("Instinct+", projectLabel("relay", projects))
        assertEquals("Study Buddy", projectLabel("study-buddy", projects))
    }

    @Test
    fun unknownKeyStaysReadable() {
        assertEquals("new-thing", projectLabel("new-thing", projects))
    }

    @Test
    fun noTagMeansEmpty() {
        assertEquals("", projectLabel(null, projects))
        assertEquals("", projectLabel("", projects))
    }
}
