package com.shortfilm.core.database

import androidx.room.EntityUpsertAdapter
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

class ShortFilmDatabaseMigrationSpecTest {

    private fun locateSchemaFile(version: Int): File {
        val relative = "schemas/com.shortfilm.core.database.ShortFilmDatabase/$version.json"
        val candidates = listOf(
            File(relative),
            File("core/database/$relative")
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Schema v$version not found at: ${candidates.joinToString { it.absolutePath }}")
    }

    @Test
    fun `MIGRATION_1_2 covers every added nullable column between exported schema v1 and v2`() {
        val v1Json = locateSchemaFile(1).readText()
        val v2Json = locateSchemaFile(2).readText()

        assertThat(ShortFilmDatabase.MIGRATION_1_2.startVersion).isEqualTo(1)
        assertThat(ShortFilmDatabase.MIGRATION_1_2.endVersion).isEqualTo(2)

        assertThat(ShortFilmDatabase.MIGRATION_1_2_STATEMENTS).containsExactly(
            "ALTER TABLE render_jobs ADD COLUMN optionsJson TEXT",
            "ALTER TABLE render_jobs ADD COLUMN tempFilePath TEXT",
            "ALTER TABLE render_jobs ADD COLUMN startedAtEpochMs INTEGER",
            "ALTER TABLE render_jobs ADD COLUMN finishedAtEpochMs INTEGER"
        ).inOrder()

        listOf("optionsJson", "tempFilePath", "startedAtEpochMs", "finishedAtEpochMs").forEach { col ->
            assertThat(v1Json).doesNotContain("\"$col\"")
            assertThat(v2Json).contains("\"$col\"")
        }
    }

    private fun extractTableSection(schemaJson: String, tableName: String): String {
        val marker = "\"tableName\": \"$tableName\""
        val start = schemaJson.indexOf(marker)
        require(start >= 0) { "Table $tableName not found in schema JSON" }
        val nextTable = schemaJson.indexOf("\"tableName\":", start + marker.length)
        return if (nextTable >= 0) schemaJson.substring(start, nextTable) else schemaJson.substring(start)
    }

    @Test
    fun `MIGRATION_2_3 covers thumbnailUri and previewVideoUri between exported schema v2 and v3`() {
        val v2TemplatesSection = extractTableSection(locateSchemaFile(2).readText(), "templates")
        val v3TemplatesSection = extractTableSection(locateSchemaFile(3).readText(), "templates")

        assertThat(ShortFilmDatabase.MIGRATION_2_3.startVersion).isEqualTo(2)
        assertThat(ShortFilmDatabase.MIGRATION_2_3.endVersion).isEqualTo(3)

        assertThat(ShortFilmDatabase.MIGRATION_2_3_STATEMENTS).containsExactly(
            "ALTER TABLE templates ADD COLUMN thumbnailUri TEXT",
            "ALTER TABLE templates ADD COLUMN previewVideoUri TEXT"
        ).inOrder()

        listOf("thumbnailUri", "previewVideoUri").forEach { col ->
            assertThat(v2TemplatesSection).doesNotContain("\"$col\"")
            assertThat(v3TemplatesSection).contains("\"$col\"")
        }
    }

    @Test
    fun `TemplateDao upsertTemplate uses Room EntityUpsertAdapter to avoid FK RESTRICT deletes`() {
        val implClass = Class.forName("com.shortfilm.core.database.dao.TemplateDao_Impl")
        val hasUpsertAdapter = implClass.declaredFields.any {
            it.type == EntityUpsertAdapter::class.java
        }
        assertThat(hasUpsertAdapter).isTrue()
    }
}
