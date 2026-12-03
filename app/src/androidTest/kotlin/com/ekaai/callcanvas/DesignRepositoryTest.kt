package com.ekaai.callcanvas

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ekaai.callcanvas.data.CallCanvasDatabase
import com.ekaai.callcanvas.data.ContactRef
import com.ekaai.callcanvas.data.DesignRepository
import com.ekaai.callcanvas.design.Background
import com.ekaai.callcanvas.design.DesignElement
import com.ekaai.callcanvas.design.ElementContent
import com.ekaai.callcanvas.design.Frame
import com.ekaai.callcanvas.design.PresetLibrary
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DesignRepositoryTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var db: CallCanvasDatabase
    private lateinit var repository: DesignRepository
    private var now = 1_000L

    private val alice = ContactRef("key-alice", 1, "Alice", listOf("+447700900123"))
    private val bob = ContactRef("key-bob", 2, "Bob", listOf("+447700900456"))

    @get:Rule
    val migrationHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        CallCanvasDatabase::class.java,
    )

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, CallCanvasDatabase::class.java).build()
        repository = DesignRepository(db, clock = { now++ })
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun createSaveAndReload() {
        val created = repository.createBlank("Mine")
        val image = DesignElement("img", Frame(0f, 0f, 0.5f, 0.2f), ElementContent.Image("asset-1"))
        val saved = repository.save(created.copy(elements = created.elements + image, background = Background.Solid(7)))
        assertTrue(saved.updatedAt > created.updatedAt)

        // A fresh repository reads from the database, not the cache.
        val reloaded = DesignRepository(db).getDesign(saved.id)!!
        assertEquals(saved, reloaded)
        assertEquals(1, repository.listDesigns().size)
    }

    @Test
    fun savingAPresetCreatesACopyAndKeepsThePreset() {
        val preset = PresetLibrary.get(PresetLibrary.CLASSIC)!!
        val copy = repository.save(preset.copy(name = "Changed"))
        assertNotEquals(preset.id, copy.id)
        assertEquals(PresetLibrary.CLASSIC, copy.sourcePresetId)
        assertEquals("Classic", repository.getDesign(PresetLibrary.CLASSIC)!!.name)
        assertFalse(repository.delete(PresetLibrary.CLASSIC))
        assertNull(repository.rename(PresetLibrary.CLASSIC, "x"))
    }

    @Test
    fun duplicateCreatesIndependentDesign() {
        val original = repository.createBlank("A")
        val copy = repository.duplicate(original.id, "A copy")!!
        assertNotEquals(original.id, copy.id)
        repository.rename(copy.id, "Renamed")
        assertEquals("A", repository.getDesign(original.id)!!.name)
        assertEquals(2, repository.listDesigns().size)
    }

    @Test
    fun assignmentsPersistAndCanBeReplacedOrRemoved() {
        val a = repository.createBlank("A")
        val b = repository.createBlank("B")
        assertTrue(repository.assign(alice, a.id))
        assertEquals(a.id, repository.getAssignment("key-alice")!!.designId)
        assertTrue(repository.assign(alice, b.id))
        assertEquals(b.id, repository.getAssignment("key-alice")!!.designId)
        assertEquals(listOf("+447700900123"), repository.getAssignment("key-alice")!!.numberList())
        repository.unassign("key-alice")
        assertNull(repository.getAssignment("key-alice"))
        assertFalse(repository.assign(alice, "does-not-exist"))
    }

    @Test
    fun oneDesignSharedByManyContacts() {
        val shared = repository.createBlank("Shared")
        repository.assign(alice, shared.id)
        repository.assign(bob, shared.id)
        assertEquals(2, repository.assignmentCount(shared.id))
        assertEquals(2, repository.listDesigns().single().assignmentCount)
        repository.save(shared.copy(name = "Edited"))
        assertEquals("Edited", repository.getDesign(repository.getAssignment("key-bob")!!.designId)!!.name)
    }

    @Test
    fun presetsCanBeAssignedDirectly() {
        assertTrue(repository.assign(alice, PresetLibrary.SLIDE))
        assertEquals(PresetLibrary.SLIDE, repository.getAssignment("key-alice")!!.designId)
    }

    @Test
    fun deletingADesignRemovesItsAssignments() {
        val design = repository.createBlank("Gone")
        repository.assign(alice, design.id)
        repository.assign(bob, design.id)
        assertTrue(repository.delete(design.id))
        assertNull(repository.getDesign(design.id))
        assertNull(repository.getAssignment("key-alice"))
        assertTrue(repository.allAssignments().isEmpty())
    }

    @Test
    fun assetReferencesAreTracked() {
        val design = repository.createBlank("Refs")
        val withImage = design.copy(
            elements = design.elements + DesignElement("i", Frame(0f, 0f, 0.3f, 0.1f), ElementContent.Image("asset-x")),
            background = Background.Image("asset-bg"),
        )
        repository.save(withImage)
        val dao = db.assetDao()
        assertEquals(1, dao.refCount("asset-x"))
        assertEquals(1, dao.refCount("asset-bg"))
        val copy = repository.duplicate(design.id)!!
        assertEquals(2, dao.refCount("asset-x"))
        repository.save(withImage.copy(elements = design.elements, background = Background.Solid()))
        assertEquals(1, dao.refCount("asset-x"))
        repository.delete(copy.id)
        assertEquals(0, dao.refCount("asset-x"))
    }

    @Test
    fun corruptRowDoesNotCrash() {
        val design = repository.createBlank("Corrupt")
        db.openHelper.writableDatabase.execSQL("UPDATE designs SET json = '{broken' WHERE id = ?", arrayOf(design.id))
        assertNull(DesignRepository(db).getDesign(design.id))
    }

    @Test
    fun cachedRetrievalIsFast() {
        val design = repository.createBlank("Fast")
        repository.getDesign(design.id)
        val start = System.nanoTime()
        repeat(100) { assertNotNull(repository.getDesign(design.id)) }
        val perCallMs = (System.nanoTime() - start) / 100 / 1_000_000.0
        assertTrue("cached retrieval took $perCallMs ms", perCallMs < 100)
    }

    @Test
    fun schemaVersion1CreatesFromExportedSchema() {
        migrationHelper.createDatabase(TEST_DB, 1).close()
        Room.databaseBuilder(context, CallCanvasDatabase::class.java, TEST_DB)
            .addMigrations(*CallCanvasDatabase.MIGRATIONS)
            .build()
            .apply { openHelper.writableDatabase; close() }
        context.deleteDatabase(TEST_DB)
    }

    companion object {
        private const val TEST_DB = "callcanvas-migration-test.db"
    }
}
