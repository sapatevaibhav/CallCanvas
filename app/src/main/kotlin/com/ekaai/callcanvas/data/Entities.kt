package com.ekaai.callcanvas.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** User-owned design. The document itself is stored as JSON so the schema can evolve without table changes. */
@Entity(tableName = "designs")
data class DesignEntity(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(name = "schema_version") val schemaVersion: Int,
    val json: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "source_preset_id") val sourcePresetId: String?,
)

/**
 * One design per contact, keyed by the contact lookup key. [designId] may point at a preset, so there is no
 * foreign key; the repository removes assignments when a design is deleted.
 */
@Entity(tableName = "contact_assignments", indices = [Index("design_id")])
data class AssignmentEntity(
    @PrimaryKey @ColumnInfo(name = "lookup_key") val lookupKey: String,
    @ColumnInfo(name = "contact_id") val contactId: Long,
    @ColumnInfo(name = "display_name") val displayName: String,
    /** Normalised numbers joined by [NUMBER_SEPARATOR], used when the lookup key no longer resolves. */
    val numbers: String,
    @ColumnInfo(name = "design_id") val designId: String,
    @ColumnInfo(name = "assigned_at") val assignedAt: Long,
) {
    fun numberList() = numbers.split(NUMBER_SEPARATOR).filter { it.isNotEmpty() }

    companion object {
        const val NUMBER_SEPARATOR = "|"
    }
}

@Entity(tableName = "assets")
data class AssetEntity(
    @PrimaryKey val id: String,
    val kind: String,
    /** Relative to the app files directory. */
    @ColumnInfo(name = "relative_path") val relativePath: String,
    @ColumnInfo(name = "mime_type") val mimeType: String,
    val width: Int,
    val height: Int,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    val animated: Boolean,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(
    tableName = "design_asset_refs",
    primaryKeys = ["design_id", "asset_id"],
    foreignKeys = [
        ForeignKey(
            entity = DesignEntity::class,
            parentColumns = ["id"],
            childColumns = ["design_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("asset_id")],
)
data class DesignAssetRef(
    @ColumnInfo(name = "design_id") val designId: String,
    @ColumnInfo(name = "asset_id") val assetId: String,
)

data class DesignSummary(
    val id: String,
    val name: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "assignment_count") val assignmentCount: Int,
)
