package com.ekaai.callcanvas.design

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Upgrades a raw document by one schema version. */
fun interface SchemaMigration {
    fun migrate(document: JsonObject): JsonObject
}

class UnsupportedSchemaException(version: Int) : IllegalArgumentException("Unsupported design schema $version")

class DesignJson(
    /** Keyed by the version they upgrade from. */
    private val migrations: Map<Int, SchemaMigration> = MIGRATIONS,
    private val currentVersion: Int = DesignDocument.CURRENT_SCHEMA_VERSION,
) {
    fun encode(document: DesignDocument): String = json.encodeToString(DesignDocument.serializer(), document)

    /** Throws on malformed input or a schema newer than this app understands. */
    fun decode(text: String): DesignDocument {
        var raw = json.parseToJsonElement(text).jsonObject
        var version = raw["schemaVersion"]?.jsonPrimitive?.intOrNull ?: 1
        if (version > currentVersion) throw UnsupportedSchemaException(version)
        while (version < currentVersion) {
            val migration = migrations[version] ?: throw UnsupportedSchemaException(version)
            raw = migration.migrate(raw)
            version++
            raw = JsonObject(raw + ("schemaVersion" to JsonPrimitive(version)))
        }
        return json.decodeFromJsonElement(DesignDocument.serializer(), raw)
    }

    fun decodeOrNull(text: String): DesignDocument? = try {
        decode(text)
    } catch (_: Exception) {
        null
    }

    companion object {
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            classDiscriminator = "type"
            coerceInputValues = true
        }

        /** Add a migration here whenever [DesignDocument.CURRENT_SCHEMA_VERSION] is raised. */
        val MIGRATIONS: Map<Int, SchemaMigration> = emptyMap()

        val default = DesignJson()
    }
}
