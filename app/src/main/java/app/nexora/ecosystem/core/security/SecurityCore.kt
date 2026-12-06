package app.nexora.ecosystem.core.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Pure-Kotlin boundary validators for untrusted file names, archive paths, and decompression limits.
 */
object SecurityValidator {
    const val DEFAULT_MAX_DECOMPRESSED_BYTES: Long = 32L * 1024L * 1024L

    fun validateFileName(rawName: String): ValidationResult {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) return ValidationResult.Rejected("Filename is blank")
        if (trimmed.length > 200) return ValidationResult.Rejected("Filename exceeds 200 characters")
        if (trimmed.contains('\u0000')) return ValidationResult.Rejected("Null byte in filename")
        if (trimmed.contains('/') || trimmed.contains('\\')) {
            return ValidationResult.Rejected("Path separator not allowed in filename")
        }
        if (trimmed == "." || trimmed == ".." || trimmed.contains("..")) {
            return ValidationResult.Rejected("Relative path traversal sequence rejected")
        }
        return ValidationResult.Valid(trimmed)
    }

    /**
     * Prevents Zip-Slip / path-traversal attacks when resolving archive entries against a destination root.
     */
    fun validateArchiveEntryPath(entryPath: String, targetRootDir: File): ValidationResult {
        if (entryPath.isBlank()) return ValidationResult.Rejected("Archive entry path is blank")
        if (entryPath.contains('\u0000')) return ValidationResult.Rejected("Null byte in archive entry")
        if (entryPath.startsWith("/") || entryPath.startsWith("\\")) {
            return ValidationResult.Rejected("Absolute archive entry path rejected")
        }
        val normalizedSlashes = entryPath.replace('\\', '/')
        val segments = normalizedSlashes.split('/')
        if (segments.any { it == ".." }) {
            return ValidationResult.Rejected("Parent traversal segment '..' rejected")
        }

        val canonicalRoot = targetRootDir.canonicalFile
        val resolved = File(canonicalRoot, normalizedSlashes).canonicalFile
        val rootPrefix = canonicalRoot.path.trimEnd(File.separatorChar) + File.separatorChar
        if (resolved.path != canonicalRoot.path && !resolved.path.startsWith(rootPrefix)) {
            return ValidationResult.Rejected("Resolved entry escapes extraction root")
        }
        return ValidationResult.Valid(normalizedSlashes)
    }

    fun validateDecompressionBudget(
        accumulatedBytes: Long,
        nextChunkBytes: Long,
        maxBytes: Long = DEFAULT_MAX_DECOMPRESSED_BYTES
    ): ValidationResult {
        if (accumulatedBytes < 0L || nextChunkBytes < 0L || maxBytes <= 0L) {
            return ValidationResult.Rejected("Invalid byte count parameters")
        }
        val total = accumulatedBytes + nextChunkBytes
        return if (total > maxBytes) {
            ValidationResult.Rejected("Decompression limit exceeded ($total > $maxBytes bytes)")
        } else {
            ValidationResult.Valid(total.toString())
        }
    }
}

/**
 * Android Keystore AES-256-GCM implementation.
 * Generates hardware/Keystore-managed keys on demand and never hardcodes keys or reuses GCM IVs.
 */
class AndroidKeystoreCryptoEngine : CryptoEngine {

    override fun isHardwareBackedAvailable(): Boolean {
        return runCatching {
            KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            true
        }.getOrDefault(false)
    }

    override fun encrypt(
        keyAlias: String,
        plaintext: ByteArray,
        associatedData: ByteArray?
    ): CryptoResult<EncryptedPayload> {
        if (keyAlias.isBlank()) return CryptoResult.Failure("Key alias must not be blank")
        return runCatching {
            val key = getOrCreateKey(keyAlias)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            // Let Android Keystore generate a fresh random 12-byte GCM IV on every call.
            cipher.init(Cipher.ENCRYPT_MODE, key)
            if (associatedData != null && associatedData.isNotEmpty()) {
                cipher.updateAAD(associatedData)
            }
            val ciphertext = cipher.doFinal(plaintext)
            EncryptedPayload(
                keyAlias = keyAlias,
                iv = cipher.iv.copyOf(),
                ciphertext = ciphertext,
                transformation = TRANSFORMATION
            )
        }.fold(
            onSuccess = { CryptoResult.Success(it) },
            onFailure = { CryptoResult.Failure("Keystore encryption failed: ${it.localizedMessage}", it) }
        )
    }

    override fun decrypt(
        payload: EncryptedPayload,
        associatedData: ByteArray?
    ): CryptoResult<ByteArray> {
        if (payload.iv.size != GCM_IV_LENGTH_BYTES) {
            return CryptoResult.Failure("Invalid GCM IV length (${payload.iv.size} bytes)")
        }
        return runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val key = ks.getKey(payload.keyAlias, null) as? SecretKey
                ?: throw IllegalStateException("Key '${payload.keyAlias}' not found in AndroidKeyStore")
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, payload.iv))
            if (associatedData != null && associatedData.isNotEmpty()) {
                cipher.updateAAD(associatedData)
            }
            cipher.doFinal(payload.ciphertext)
        }.fold(
            onSuccess = { CryptoResult.Success(it) },
            onFailure = { CryptoResult.Failure("Keystore decryption failed: ${it.localizedMessage}", it) }
        )
    }

    override fun deleteKey(keyAlias: String): Boolean {
        return runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (ks.containsAlias(keyAlias)) {
                ks.deleteEntry(keyAlias)
            }
            true
        }.getOrDefault(false)
    }

    private fun getOrCreateKey(alias: String): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_LENGTH_BYTES = 12
        private const val GCM_TAG_BITS = 128
        const val DIAGNOSTIC_SELF_TEST_ALIAS = "nexora_m1_selftest_key"
    }
}

/**
 * Records explicit user permission decisions for sensitive actions without logging secret payloads.
 */
class SecurityConfirmationGate(
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val scopedGrants = mutableSetOf<NexoraCapability>()
    private val _auditLog = MutableStateFlow<List<SecurityAuditEntry>>(emptyList())
    val auditLog: StateFlow<List<SecurityAuditEntry>> = _auditLog.asStateFlow()

    fun requiresConfirmation(capability: NexoraCapability): Boolean {
        if (!capability.isSensitive) return false
        return capability !in scopedGrants
    }

    fun recordDecision(
        capability: NexoraCapability,
        actionSummary: String,
        decision: PermissionDecision
    ): SecurityAuditEntry {
        if (decision == PermissionDecision.ALLOW_SCOPED) {
            scopedGrants.add(capability)
        }
        val entry = SecurityAuditEntry(
            id = "sec-${UUID.randomUUID().toString().take(8)}",
            timestampEpochMs = clockMs(),
            capability = capability,
            // Never log raw secrets; truncate and strip newlines
            actionSummary = actionSummary.replace("\n", " ").trim().take(120),
            decision = decision
        )
        _auditLog.value = (listOf(entry) + _auditLog.value).take(50)
        return entry
    }

    fun revokeScopedGrants() {
        scopedGrants.clear()
    }
}
