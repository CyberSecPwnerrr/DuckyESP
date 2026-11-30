package com.duckyesp.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckyesp.app.data.ScriptRepository
import com.duckyesp.app.data.db.AppDatabase
import com.duckyesp.app.domain.layout.KeyboardLayout
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScriptRepositoryInstrumentedTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: ScriptRepository
    private var now = 1000L

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = ScriptRepository(db.scriptDao()) { now++ }
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun createAndReadBack() = runBlocking {
        val created = repo.create("Hello", KeyboardLayout.DE, 20, "STRING hi\n")
        val loaded = repo.get(created.id)
        assertNotNull(loaded)
        assertEquals("Hello", loaded!!.name)
        assertEquals(KeyboardLayout.DE, loaded.layout)
        assertEquals(20, loaded.typingDelayMs)
    }

    @Test
    fun duplicateNamesGetCounter() = runBlocking {
        repo.create("Same", KeyboardLayout.EN, 10)
        val second = repo.create("Same", KeyboardLayout.EN, 10)
        assertEquals("Same 2", second.name)
    }

    @Test
    fun saveUpdatesTimestampAndContent() = runBlocking {
        val created = repo.create("A", KeyboardLayout.EN, 10, "ENTER\n")
        val saved = repo.save(created.copy(content = "TAB\n"))
        assertTrue(saved.updatedAt > created.updatedAt)
        assertEquals("TAB\n", repo.get(created.id)!!.content)
    }

    @Test
    fun deleteRemovesRow() = runBlocking {
        val created = repo.create("A", KeyboardLayout.EN, 10)
        repo.delete(created.id)
        assertNull(repo.get(created.id))
        assertTrue(repo.observeAll().first().isEmpty())
    }

    @Test
    fun importExportRoundTrip() = runBlocking {
        val created = repo.create("Round", KeyboardLayout.DE, 30, "STRING ü\n")
        val text = repo.export(created)
        val imported = repo.import(text, "other.duckyesp", KeyboardLayout.EN, 10)
        assertEquals(KeyboardLayout.DE, imported.layout)
        assertEquals(30, imported.typingDelayMs)
        assertEquals("STRING ü\n", imported.content)
    }
}
