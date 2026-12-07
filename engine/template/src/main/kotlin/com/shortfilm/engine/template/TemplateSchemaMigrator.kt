package com.shortfilm.engine.template

import com.shortfilm.core.common.AppResult

/**
 * Migration explicite des schémas JSON de templates entre versions supportées.
 */
object TemplateSchemaMigrator {

    const val MIN_SCHEMA_VERSION = 1
    const val CURRENT_SCHEMA_VERSION = 3

    fun migrateToLatest(dto: TemplateJsonDto): AppResult<TemplateJsonDto> {
        if (dto.schemaVersion < MIN_SCHEMA_VERSION || dto.schemaVersion > CURRENT_SCHEMA_VERSION) {
            return AppResult.Error(
                "Unsupported schemaVersion=${dto.schemaVersion} (supported: $MIN_SCHEMA_VERSION..$CURRENT_SCHEMA_VERSION)"
            )
        }
        val upgraded = if (dto.schemaVersion < CURRENT_SCHEMA_VERSION) {
            dto.copy(schemaVersion = CURRENT_SCHEMA_VERSION)
        } else {
            dto
        }
        return AppResult.Success(upgraded)
    }
}
