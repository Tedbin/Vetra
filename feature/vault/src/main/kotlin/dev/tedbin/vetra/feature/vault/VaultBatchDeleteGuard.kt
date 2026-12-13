package dev.tedbin.vetra.feature.vault

import androidx.compose.runtime.Immutable
import dev.tedbin.vetra.core.session.toZeroizableUtf8Bytes
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

@Immutable
data class PendingUndoTrash(
    val entryUuid: String,
    val entryTitle: String,
)

enum class BatchDeleteAuthErrorReason {
    PASSWORD_REQUIRED,
    INVALID_PASSWORD,
    VERIFICATION_FAILED,
}

@Immutable
data class BatchDeletePartialProgress(
    val processed: Int,
    val total: Int,
    val detail: String? = null,
)

internal sealed interface GuardedBatchDeleteOutcome {
    data class Success(val count: Int) : GuardedBatchDeleteOutcome
    data class AuthFailed(val reason: BatchDeleteAuthErrorReason) : GuardedBatchDeleteOutcome
    data class PartialFailure(val progress: BatchDeletePartialProgress) : GuardedBatchDeleteOutcome
}

internal suspend fun executeGuardedBatchDelete(
    handle: VaultHandle,
    entryUuids: List<String>,
    permanent: Boolean,
    masterPasswordChars: CharArray?,
    onVerifyMasterPassword: (suspend (ByteArray) -> Boolean)?,
    onPersistMutation: suspend () -> Unit,
    ioDispatcher: CoroutineDispatcher,
): GuardedBatchDeleteOutcome {
    var pwBytes: ByteArray? = null
    try {
        if (onVerifyMasterPassword != null) {
            if (masterPasswordChars == null || masterPasswordChars.isEmpty()) {
                return GuardedBatchDeleteOutcome.AuthFailed(BatchDeleteAuthErrorReason.PASSWORD_REQUIRED)
            }
            pwBytes = masterPasswordChars.toZeroizableUtf8Bytes()
            val verified = runCatching { onVerifyMasterPassword(pwBytes) }.getOrElse {
                return GuardedBatchDeleteOutcome.AuthFailed(BatchDeleteAuthErrorReason.VERIFICATION_FAILED)
            }
            if (!verified) {
                return GuardedBatchDeleteOutcome.AuthFailed(BatchDeleteAuthErrorReason.INVALID_PASSWORD)
            }
        }
        var processed = 0
        try {
            withContext(ioDispatcher) {
                for (uuid in entryUuids) {
                    handle.deleteEntry(uuid, permanent)
                    processed += 1
                }
            }
            onPersistMutation()
            return GuardedBatchDeleteOutcome.Success(processed)
        } catch (t: Throwable) {
            if (processed > 0) runCatching { onPersistMutation() }
            return GuardedBatchDeleteOutcome.PartialFailure(
                BatchDeletePartialProgress(processed = processed, total = entryUuids.size, detail = t.message),
            )
        }
    } finally {
        pwBytes?.fill(0)
        masterPasswordChars?.fill('\u0000')
    }
}
