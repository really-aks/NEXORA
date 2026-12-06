package app.nexora.ecosystem.core.security

enum class NexoraCapability(val label: String, val isSensitive: Boolean) {
    LOCAL_STORAGE_READ("Read selected files", false),
    LOCAL_STORAGE_WRITE("Write or export files", true),
    BIOMETRIC_AUTH("Biometric authentication", true),
    CAMERA_TORCH("Device flashlight", false),
    LOCAL_NETWORK_SERVER("Local Wi-Fi service", true),
    DEVICE_ACCESSIBILITY("Accessibility actions", true),
    PRIVILEGED_BRIDGE("Privileged ADB bridge", true)
}

enum class PermissionDecision {
    ALLOW_ONCE,
    ALLOW_SCOPED,
    DENY
}

data class EncryptedPayload(
    val keyAlias: String,
    val iv: ByteArray,
    val ciphertext: ByteArray,
    val transformation: String = "AES/GCM/NoPadding"
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EncryptedPayload) return false
        return keyAlias == other.keyAlias &&
            iv.contentEquals(other.iv) &&
            ciphertext.contentEquals(other.ciphertext) &&
            transformation == other.transformation
    }

    override fun hashCode(): Int {
        var result = keyAlias.hashCode()
        result = 31 * result + iv.contentHashCode()
        result = 31 * result + ciphertext.contentHashCode()
        result = 31 * result + transformation.hashCode()
        return result
    }
}

sealed interface CryptoResult<out T> {
    data class Success<T>(val data: T) : CryptoResult<T>
    data class Failure(val reason: String, val cause: Throwable? = null) : CryptoResult<Nothing>
}

interface CryptoEngine {
    fun isHardwareBackedAvailable(): Boolean
    fun encrypt(keyAlias: String, plaintext: ByteArray, associatedData: ByteArray? = null): CryptoResult<EncryptedPayload>
    fun decrypt(payload: EncryptedPayload, associatedData: ByteArray? = null): CryptoResult<ByteArray>
    fun deleteKey(keyAlias: String): Boolean
}

data class SecurityAuditEntry(
    val id: String,
    val timestampEpochMs: Long,
    val capability: NexoraCapability,
    val actionSummary: String,
    val decision: PermissionDecision
)

sealed interface ValidationResult {
    data class Valid(val normalized: String) : ValidationResult
    data class Rejected(val reason: String) : ValidationResult
}
