package com.ekaai.callcanvas.data

import android.content.Context
import com.ekaai.callcanvas.design.DesignDocument
import com.ekaai.callcanvas.design.DesignJson
import com.ekaai.callcanvas.design.DesignValidator
import com.ekaai.callcanvas.design.PresetLibrary
import java.util.UUID

/** Contact identity captured at assignment time. */
data class ContactRef(
    val lookupKey: String,
    val contactId: Long,
    val displayName: String,
    val normalizedNumbers: List<String>,
)

/**
 * Single entry point for designs and contact assignments. All methods block, call them off the main thread.
 * Presets are served from [PresetLibrary] and can never be overwritten or deleted.
 */
@Suppress("TooManyFunctions")
class DesignRepository(
    private val db: CallCanvasDatabase,
    private val json: DesignJson = DesignJson.default,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val designDao = db.designDao()
    private val assignmentDao = db.assignmentDao()
    private val cache = object : LinkedHashMap<String, DesignDocument>(CACHE_SIZE, LOAD_FACTOR, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DesignDocument>) = size > CACHE_SIZE
    }

    fun listDesigns(): List<DesignSummary> = designDao.listSummaries()

    fun presets(): List<DesignDocument> = PresetLibrary.all

    /** Returns null when the design does not exist or cannot be decoded. */
    fun getDesign(id: String): DesignDocument? {
        PresetLibrary.get(id)?.let { return it }
        cachedDesign(id)?.let { return it }
        val document = designDao.get(id)?.let { json.decodeOrNull(it.json) } ?: return null
        synchronized(cache) { cache[id] = document }
        return document
    }

    /** Cached copy, if it is still the latest saved version. */
    private fun cachedDesign(id: String): DesignDocument? = synchronized(cache) {
        cache[id]?.takeIf { designDao.getUpdatedAt(id) == it.updatedAt }
    }

    fun createBlank(name: String): DesignDocument {
        val now = clock()
        val document = DesignDocument(id = newId(), name = name, createdAt = now, updatedAt = now)
        return save(document)
    }

    /** Saves a user design. Saving with a preset id stores a new copy instead, so presets stay untouched. */
    fun save(document: DesignDocument): DesignDocument {
        val now = clock()
        val owned = if (PresetLibrary.isPreset(document.id)) {
            document.copy(id = newId(), sourcePresetId = document.id, createdAt = now)
        } else {
            document
        }
        val sanitized = DesignValidator().validate(owned).document
        val saved = sanitized.copy(
            createdAt = if (sanitized.createdAt == 0L) now else sanitized.createdAt,
            // Strictly increasing so the cache check sees every save.
            updatedAt = maxOf(now, (designDao.getUpdatedAt(sanitized.id) ?: 0L) + 1),
        )
        val entity = DesignEntity(
            id = saved.id,
            name = saved.name,
            schemaVersion = saved.schemaVersion,
            json = json.encode(saved),
            createdAt = saved.createdAt,
            updatedAt = saved.updatedAt,
            sourcePresetId = saved.sourcePresetId,
        )
        designDao.saveWithRefs(entity, saved.assetIds())
        synchronized(cache) { cache[saved.id] = saved }
        return saved
    }

    fun duplicate(id: String, name: String? = null): DesignDocument? {
        val source = getDesign(id) ?: return null
        val now = clock()
        val copy = source.copy(
            id = newId(),
            name = name ?: source.name,
            createdAt = now,
            updatedAt = now,
            sourcePresetId = if (PresetLibrary.isPreset(source.id)) source.id else source.sourcePresetId,
        )
        return save(copy)
    }

    fun rename(id: String, name: String): DesignDocument? {
        if (PresetLibrary.isPreset(id)) return null
        val design = getDesign(id) ?: return null
        return save(design.copy(name = name))
    }

    /** Deletes a user design together with its assignments, so no contact points at a missing design. */
    fun delete(id: String): Boolean {
        if (PresetLibrary.isPreset(id)) return false
        designDao.deleteWithAssignments(id)
        synchronized(cache) { cache.remove(id) }
        return true
    }

    fun exists(id: String) =
        if (PresetLibrary.isPreset(id)) PresetLibrary.get(id) != null else designDao.getUpdatedAt(id) != null

    fun assign(contact: ContactRef, designId: String): Boolean {
        if (!exists(designId)) return false
        assignmentDao.upsert(
            AssignmentEntity(
                lookupKey = contact.lookupKey,
                contactId = contact.contactId,
                displayName = contact.displayName,
                numbers = contact.normalizedNumbers.distinct().joinToString(AssignmentEntity.NUMBER_SEPARATOR),
                designId = designId,
                assignedAt = clock(),
            )
        )
        return true
    }

    fun unassign(lookupKey: String) = assignmentDao.delete(lookupKey)

    fun getAssignment(lookupKey: String) = assignmentDao.get(lookupKey)

    fun getAssignmentByContactId(contactId: Long) = assignmentDao.getByContactId(contactId)

    fun allAssignments() = assignmentDao.getAll()

    fun assignmentsForDesign(designId: String) = assignmentDao.forDesign(designId)

    fun assignmentCount(designId: String) = assignmentDao.countForDesign(designId)

    companion object {
        private const val CACHE_SIZE = 16
        private const val LOAD_FACTOR = 0.75f

        @Volatile
        private var instance: DesignRepository? = null

        fun get(context: Context): DesignRepository = instance ?: synchronized(this) {
            instance ?: DesignRepository(CallCanvasDatabase.get(context)).also { instance = it }
        }

        fun newId() = UUID.randomUUID().toString()
    }
}
