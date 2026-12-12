package dev.tedbin.vetra.core.session

import dev.tedbin.vetra.core.vaultapi.VaultHandle
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

/**
 * Session-bound opaque attachment URI registry backing `VetraAttachmentProvider`.
 *
 * Security invariants:
 * - Each granted URI uses a fresh 256-bit cryptographically random opaque token bound to
 *   the current unlocked session epoch.
 * - Locking the vault calls [invalidateAll], immediately revoking all outstanding tokens
 *   and returning the set of granted URI paths so the app can invoke `revokeUriPermission`.
 */
class AttachmentTokenRegistry {
    data class Grant(
        val token: String,
        val entryUuid: String,
        val attachmentName: String,
        val mimeType: String,
        val handle: VaultHandle,
        val sizeBytes: Long? = null,
    )

    private val grants = ConcurrentHashMap<String, Grant>()
    private val random = SecureRandom()

    fun issueGrant(
        entryUuid: String,
        attachmentName: String,
        mimeType: String,
        handle: VaultHandle,
        sizeBytes: Long? = null,
    ): Grant {
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        val grant = Grant(
            token = token,
            entryUuid = entryUuid,
            attachmentName = attachmentName,
            mimeType = mimeType,
            handle = handle,
            sizeBytes = sizeBytes,
        )
        grants[token] = grant
        return grant
    }

    fun resolve(token: String): Grant? {
        val grant = grants[token] ?: return null
        if (grant.handle.isLocked()) {
            grants.remove(token)
            return null
        }
        return grant
    }

    fun invalidateAll(): List<String> {
        val tokens = grants.keys.toList()
        grants.clear()
        return tokens
    }
}
