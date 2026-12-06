package app.nexora.ecosystem.core.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SecurityValidatorTest {

    @Test
    fun rejectsMaliciousFilenamesAndAllowsSafeNames() {
        assertTrue(SecurityValidator.validateFileName("report_2026.pdf") is ValidationResult.Valid)
        assertTrue(SecurityValidator.validateFileName("") is ValidationResult.Rejected)
        assertTrue(SecurityValidator.validateFileName("../secret.txt") is ValidationResult.Rejected)
        assertTrue(SecurityValidator.validateFileName("sub/file.txt") is ValidationResult.Rejected)
        assertTrue(SecurityValidator.validateFileName("bad\\name.txt") is ValidationResult.Rejected)
        assertTrue(SecurityValidator.validateFileName("null\u0000byte.txt") is ValidationResult.Rejected)
    }

    @Test
    fun blocksZipSlipArchivePathTraversal() {
        val root = File(System.getProperty("java.io.tmpdir"), "nexora_extract_test")

        assertTrue(SecurityValidator.validateArchiveEntryPath("docs/chapter1.md", root) is ValidationResult.Valid)
        assertTrue(SecurityValidator.validateArchiveEntryPath("../../etc/passwd", root) is ValidationResult.Rejected)
        assertTrue(SecurityValidator.validateArchiveEntryPath("/etc/shadow", root) is ValidationResult.Rejected)
        assertTrue(SecurityValidator.validateArchiveEntryPath("docs/../../escape.sh", root) is ValidationResult.Rejected)
        assertTrue(SecurityValidator.validateArchiveEntryPath("nested\\..\\..\\evil.apk", root) is ValidationResult.Rejected)
    }

    @Test
    fun enforcesDecompressionBombBudget() {
        val max = 1024L * 1024L
        assertTrue(SecurityValidator.validateDecompressionBudget(500_000L, 500_000L, max) is ValidationResult.Valid)
        assertTrue(SecurityValidator.validateDecompressionBudget(900_000L, 200_000L, max) is ValidationResult.Rejected)
    }

    @Test
    fun confirmationGateRespectsScopedGrantsAndRevocation() {
        val gate = SecurityConfirmationGate(clockMs = { 5_000L })

        assertFalse(gate.requiresConfirmation(NexoraCapability.LOCAL_STORAGE_READ))
        assertTrue(gate.requiresConfirmation(NexoraCapability.LOCAL_NETWORK_SERVER))

        gate.recordDecision(
            capability = NexoraCapability.LOCAL_NETWORK_SERVER,
            actionSummary = "Start local test endpoint",
            decision = PermissionDecision.ALLOW_SCOPED
        )
        assertFalse(gate.requiresConfirmation(NexoraCapability.LOCAL_NETWORK_SERVER))
        assertEquals(1, gate.auditLog.value.size)

        gate.revokeScopedGrants()
        assertTrue(gate.requiresConfirmation(NexoraCapability.LOCAL_NETWORK_SERVER))
    }
}
