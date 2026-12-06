package com.shortfilm.core.database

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
}
