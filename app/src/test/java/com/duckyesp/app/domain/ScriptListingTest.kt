package com.duckyesp.app.domain

import com.duckyesp.app.domain.layout.KeyboardLayout
import com.duckyesp.app.domain.model.Script
import com.duckyesp.app.domain.model.ScriptListing
import com.duckyesp.app.domain.model.ScriptSort
import org.junit.Assert.assertEquals
import org.junit.Test

class ScriptListingTest {
    private fun script(id: Long, name: String, content: String = "", fav: Boolean = false, created: Long = id, updated: Long = id) =
        Script(id, name, content, KeyboardLayout.EN, 10, fav, created, updated)

    private val sample = listOf(
        script(1, "Zeta", "STRING hello", updated = 10),
        script(2, "alpha", "DELAY 5", fav = true, updated = 30),
        script(3, "Mid", "ENTER", updated = 20)
    )

    @Test
    fun sortByModifiedDescending() {
        assertEquals(listOf(2L, 3L, 1L), ScriptListing.filterAndSort(sample, "", ScriptSort.MODIFIED).map { it.id })
    }

    @Test
    fun sortByNameIgnoresCase() {
        assertEquals(listOf("alpha", "Mid", "Zeta"), ScriptListing.filterAndSort(sample, "", ScriptSort.NAME).map { it.name })
    }

    @Test
    fun favoritesFirst() {
        assertEquals(2L, ScriptListing.filterAndSort(sample, "", ScriptSort.FAVORITES).first().id)
    }

    @Test
    fun queryMatchesNameAndContent() {
        assertEquals(listOf(1L), ScriptListing.filterAndSort(sample, "HELLO", ScriptSort.NAME).map { it.id })
        assertEquals(listOf(2L), ScriptListing.filterAndSort(sample, "alp", ScriptSort.NAME).map { it.id })
    }

    @Test
    fun uniqueNameAppendsCounter() {
        assertEquals("Test", ScriptListing.uniqueName("Test", emptyList()))
        assertEquals("Test 2", ScriptListing.uniqueName("Test", listOf("test")))
        assertEquals("Test 3", ScriptListing.uniqueName("Test", listOf("Test", "Test 2")))
    }

    @Test
    fun sanitizeNameCollapsesNewlinesAndFallsBack() {
        assertEquals("a b", ScriptListing.sanitizeName("a\nb"))
        assertEquals("Untitled script", ScriptListing.sanitizeName("   "))
        assertEquals(60, ScriptListing.sanitizeName("x".repeat(100)).length)
    }
}
