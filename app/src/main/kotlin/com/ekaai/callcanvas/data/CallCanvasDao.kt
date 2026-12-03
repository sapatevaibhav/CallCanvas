package com.ekaai.callcanvas.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert

@Dao
interface DesignDao {
    @Query(
        """SELECT d.id, d.name, d.updated_at,
           (SELECT COUNT(*) FROM contact_assignments a WHERE a.design_id = d.id) AS assignment_count
           FROM designs d ORDER BY d.updated_at DESC"""
    )
    fun listSummaries(): List<DesignSummary>

    @Query("SELECT * FROM designs WHERE id = :id")
    fun get(id: String): DesignEntity?

    @Query("SELECT updated_at FROM designs WHERE id = :id")
    fun getUpdatedAt(id: String): Long?

    @Upsert
    fun upsert(design: DesignEntity)

    @Query("DELETE FROM designs WHERE id = :id")
    fun delete(id: String)

    @Query("DELETE FROM design_asset_refs WHERE design_id = :designId")
    fun clearRefs(designId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertRefs(refs: List<DesignAssetRef>)

    @Transaction
    fun saveWithRefs(design: DesignEntity, assetIds: Collection<String>) {
        upsert(design)
        clearRefs(design.id)
        insertRefs(assetIds.map { DesignAssetRef(design.id, it) })
    }

    @Transaction
    fun deleteWithAssignments(id: String) {
        deleteAssignmentsForDesign(id)
        delete(id)
    }

    @Query("DELETE FROM contact_assignments WHERE design_id = :designId")
    fun deleteAssignmentsForDesign(designId: String)
}

@Dao
interface AssignmentDao {
    @Query("SELECT * FROM contact_assignments WHERE lookup_key = :lookupKey")
    fun get(lookupKey: String): AssignmentEntity?

    @Query("SELECT * FROM contact_assignments WHERE contact_id = :contactId LIMIT 1")
    fun getByContactId(contactId: Long): AssignmentEntity?

    @Query("SELECT * FROM contact_assignments")
    fun getAll(): List<AssignmentEntity>

    @Query("SELECT * FROM contact_assignments WHERE design_id = :designId ORDER BY display_name")
    fun forDesign(designId: String): List<AssignmentEntity>

    @Query("SELECT COUNT(*) FROM contact_assignments WHERE design_id = :designId")
    fun countForDesign(designId: String): Int

    @Upsert
    fun upsert(assignment: AssignmentEntity)

    @Query("DELETE FROM contact_assignments WHERE lookup_key = :lookupKey")
    fun delete(lookupKey: String)
}

@Dao
interface AssetDao {
    @Query("SELECT * FROM assets WHERE id = :id")
    fun get(id: String): AssetEntity?

    @Query("SELECT * FROM assets ORDER BY created_at DESC")
    fun getAll(): List<AssetEntity>

    @Query("SELECT * FROM assets WHERE kind = :kind ORDER BY created_at DESC")
    fun getByKind(kind: String): List<AssetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(asset: AssetEntity)

    @Query("DELETE FROM assets WHERE id = :id")
    fun delete(id: String)

    @Query("SELECT COUNT(*) FROM design_asset_refs WHERE asset_id = :assetId")
    fun refCount(assetId: String): Int

    /** Assets no saved design references and older than [olderThan]. */
    @Query("SELECT * FROM assets WHERE created_at < :olderThan AND id NOT IN (SELECT asset_id FROM design_asset_refs)")
    fun unreferenced(olderThan: Long): List<AssetEntity>
}
