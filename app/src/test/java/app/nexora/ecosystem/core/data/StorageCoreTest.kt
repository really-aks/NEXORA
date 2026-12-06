package app.nexora.ecosystem.core.data

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageCoreTest {

    @Test
    fun migrationPlannerBuildsOrderedChainAndRejectsGapsOrDowngrades() {
        val m1To2 = SchemaMigration(1, 2, "Add tags column", listOf("ALTER TABLE file_metadata ADD COLUMN extra TEXT"))
        val m2To3 = SchemaMigration(2, 3, "Add index", listOf("CREATE INDEX idx_extra ON file_metadata(extra)"))

        val fullPlan = SchemaMigrationPlanner.plan(1, 3, listOf(m2To3, m1To2))
        assertTrue(fullPlan is StorageResult.Success)
        assertEquals(listOf(1, 2), (fullPlan as StorageResult.Success).data.map { it.fromVersion })

        val noopPlan = SchemaMigrationPlanner.plan(2, 2, listOf(m1To2))
        assertTrue(noopPlan is StorageResult.Success)
        assertTrue((noopPlan as StorageResult.Success).data.isEmpty())

        val gapPlan = SchemaMigrationPlanner.plan(1, 3, listOf(m1To2))
        assertTrue(gapPlan is StorageResult.Error)
        assertEquals(StorageErrorCode.MIGRATION_FAILURE, (gapPlan as StorageResult.Error).code)

        val downgradePlan = SchemaMigrationPlanner.plan(3, 1, listOf(m1To2, m2To3))
        assertTrue(downgradePlan is StorageResult.Error)
    }

    @Test
    fun fileMetadataRepositoryValidatesPersistsSearchesAndDeletes() = runTest {
        val repo = InMemoryFileMetadataRepository()

        val invalid = FileMetadataRecord(
            id = "bad-1",
            uriString = "content://test/1",
            displayName = "../escape.pdf",
            mimeType = "application/pdf",
            sizeBytes = 100L,
            lastModifiedEpochMs = 1_000L,
            addedEpochMs = 1_000L
        )
        val invalidRes = repo.upsert(invalid)
        assertTrue(invalidRes is StorageResult.Error)
        assertEquals(StorageErrorCode.INVALID_INPUT, (invalidRes as StorageResult.Error).code)

        val valid = FileMetadataRecord(
            id = "ok-1",
            uriString = "content://test/notes.md",
            displayName = "chemistry_notes.md",
            mimeType = "text/markdown",
            sizeBytes = 4096L,
            lastModifiedEpochMs = 2_000L,
            addedEpochMs = 2_000L,
            studioTag = "documents"
        )
        assertTrue(repo.upsert(valid) is StorageResult.Success)
        assertEquals(1, (repo.count() as StorageResult.Success).data)

        val found = repo.search("chemistry") as StorageResult.Success
        assertEquals(1, found.data.size)
        assertEquals("chemistry_notes.md", found.data.first().displayName)

        assertTrue(repo.deleteById("ok-1") is StorageResult.Success)
        assertTrue(repo.deleteById("ok-1") is StorageResult.Error)
        assertEquals(0, (repo.count() as StorageResult.Success).data)
    }
}
