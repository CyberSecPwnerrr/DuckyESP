package com.duckyesp.app.domain

import com.duckyesp.app.domain.layout.KeyboardLayout
import com.duckyesp.app.domain.model.Script
import com.duckyesp.app.domain.model.ScriptFilter
import com.duckyesp.app.domain.model.ScriptFolder
import com.duckyesp.app.domain.model.ScriptListing
import com.duckyesp.app.domain.model.ScriptSort
import org.junit.Assert.assertEquals
import org.junit.Test

class ScriptListingTest {
    private fun script(id: Long, name: String, favorite: Boolean = false, folder: Long? = null, updated: Long = id) =
        Script(id, name, "ENTER\n", KeyboardLayout.EN, 10, favorite, id, updated, folder)

    private val folders = listOf(ScriptFolder(1, "Pranks", 0), ScriptFolder(2, "Admin", 0))
    private val scripts = listOf(
        script(1, "Alpha", favorite = true, folder = 1),
        script(2, "Beta", folder = 1),
        script(3, "Gamma", favorite = true),
        script(4, "Delta", folder = 99),
        script(5, "Epsilon", folder = 2)
    )
    private val ids = folders.map { it.id }.toSet()

    private fun names(filter: ScriptFilter, query: String = "") =
        ScriptListing.filterAndSort(scripts, query, ScriptSort.NAME, filter, ids).map { it.name }

    @Test
    fun filtersByFolderFavoriteAndUnfiled() {
        assertEquals(listOf("Alpha", "Beta", "Delta", "Epsilon", "Gamma"), names(ScriptFilter.All))
        assertEquals(listOf("Alpha", "Beta"), names(ScriptFilter.InFolder(1)))
        assertEquals(listOf("Epsilon"), names(ScriptFilter.InFolder(2)))
        assertEquals(listOf("Alpha", "Gamma"), names(ScriptFilter.Favorites))
        assertEquals(listOf("Delta", "Gamma"), names(ScriptFilter.Unfiled))
    }

    @Test
    fun searchIsScopedToTheFilter() {
        assertEquals(listOf("Beta"), names(ScriptFilter.InFolder(1), "bet"))
        assertEquals(emptyList<String>(), names(ScriptFilter.InFolder(2), "bet"))
    }

    @Test
    fun summariesCountPerFolderSortedByName() {
        val summaries = ScriptListing.summaries(folders, scripts)
        assertEquals(listOf("Admin", "Pranks"), summaries.map { it.folder.name })
        assertEquals(listOf(1, 2), summaries.map { it.count })
    }

    @Test
    fun uniqueNamesAvoidClashes() {
        assertEquals("Pranks 2", ScriptListing.uniqueName("Pranks", listOf("pranks")))
        assertEquals("Pranks 3", ScriptListing.uniqueName("Pranks", listOf("Pranks", "Pranks 2")))
        assertEquals("New folder", ScriptListing.sanitizeName("  ", "New folder"))
    }
}
