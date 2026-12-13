package dev.tedbin.vetra.feature.vault

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.tedbin.vetra.core.model.EntryDraft
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.session.toZeroizableUtf8Bytes
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

private val MONICA_METADATA_KEYS = setOf(
    "MonicaItemType",
    "MonicaItemData",
    "MonicaItemNotes",
    "MonicaIsFavorite",
)

private val ALWAYS_RESERVED_CUSTOM_FIELD_KEYS = MONICA_METADATA_KEYS + setOf(
    VETRA_BLOCK_ORDER_KEY,
)

private val BANK_CARD_RESERVED_KEYS = setOf(
    "CardNumber",
    "CardHolder",
    "CardExpiry",
    "CardCvv",
    "CardPin",
    "CardBrand",
    "CardBank",
    "CardBillingAddress",
    "Card Number",
    "Card Holder",
    "Expiry Month",
    "Expiry Year",
    "Card Expiry",
    "Card CVV",
    "CVV",
    "PIN",
    "Bank Name",
    "Brand",
    "Billing Address",
)

private val IDENTITY_DOC_RESERVED_KEYS = setOf(
    "DocType",
    "DocFullName",
    "DocNumber",
    "DocIssuingCountry",
    "DocIssuingAuthority",
    "DocIssueDate",
    "DocBirthDate",
)

private val SECURE_NOTE_RESERVED_KEYS = setOf(
    "VETRA_NOTE_FORMAT",
)

internal fun reservedCustomFieldKeysFor(kind: EntryKind): Set<String> = when (kind) {
    EntryKind.BankCard -> ALWAYS_RESERVED_CUSTOM_FIELD_KEYS + BANK_CARD_RESERVED_KEYS
    EntryKind.IdentityDoc -> ALWAYS_RESERVED_CUSTOM_FIELD_KEYS + IDENTITY_DOC_RESERVED_KEYS
    EntryKind.SecureNote -> ALWAYS_RESERVED_CUSTOM_FIELD_KEYS + SECURE_NOTE_RESERVED_KEYS
    else -> ALWAYS_RESERVED_CUSTOM_FIELD_KEYS
}

internal fun filterEditableCustomFields(
    fields: List<Pair<String, String>>,
    kind: EntryKind,
): List<Pair<String, String>> {
    val reserved = reservedCustomFieldKeysFor(kind)
    return fields.filter { (key, _) -> key !in reserved }
}

internal data class EntryEditFormSnapshot(
    val kind: EntryKind,
    val groupUuid: String,
    val isFavorite: Boolean,
    val iconKey: String?,
    val expiryDaysOption: Int,
    val title: String,
    val username: String,
    val urlsMultiline: String,
    val tagsCsv: String,
    val notes: String,
    val noteMarkdown: Boolean,
    val clearExistingTotp: Boolean,
    val cardHolder: String,
    val cardExpiry: String,
    val cardBrand: String,
    val cardBank: String,
    val cardBilling: String,
    val docType: String,
    val fullName: String,
    val issuingCountry: String,
    val issuingAuthority: String,
    val issueDate: String,
    val birthDate: String,
    val customFields: List<Pair<String, String>>,
    val newFieldKey: String = "",
    val newFieldValue: String = "",
    val hasPendingSecretInput: Boolean = false,
    val blockOrder: List<EntryContentBlock> = defaultEntryBlockOrder(kind),
)

internal fun hasUnsavedEntryChanges(
    initial: EntryEditFormSnapshot,
    current: EntryEditFormSnapshot,
): Boolean = initial != current || current.hasPendingSecretInput

@Immutable
data class EntryEditUiState(
    val isSaving: Boolean = false,
    val savedEntryUuid: String? = null,
    val errorMessage: String? = null,
)

sealed interface EntryEditEvent {
    data class Save(
        val existingEntryUuid: String?,
        val groupUuid: String,
        val kind: EntryKind,
        val title: String,
        val username: String,
        val passwordChars: CharArray?,
        val totpUriChars: CharArray?,
        val urls: List<String>,
        val tags: List<String>,
        val notes: String,
        val isFavorite: Boolean,
        val iconKey: String? = null,
        val plainCustomFields: Map<String, String> = emptyMap(),
        val protectedCustomFieldsChars: Map<String, CharArray> = emptyMap(),
        val preserveUnlistedProtectedFields: Boolean = true,
        val expires: Boolean = false,
        val expiryTimeEpochSec: Long? = null,
    ) : EntryEditEvent
}

/**
 * Molecule presenter for creating or editing a vault entry via foreground write-through.
 * Immediately zeroizes password/TOTP/protected custom field buffers in `finally` after passing to Rust.
 */
@Composable
fun EntryEditPresenter(
    handle: VaultHandle,
    events: Flow<EntryEditEvent>,
    onPersistMutation: suspend () -> Unit = {},
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
): EntryEditUiState {
    var isSaving by remember(handle) { mutableStateOf(false) }
    var savedEntryUuid by remember(handle) { mutableStateOf<String?>(null) }
    var errorMessage by remember(handle) { mutableStateOf<String?>(null) }

    LaunchedEffect(handle, events) {
        events.collect { event ->
            when (event) {
                is EntryEditEvent.Save -> {
                    if (handle.isLocked()) {
                        errorMessage = "Vault is locked"
                        event.passwordChars?.fill('\u0000')
                        event.totpUriChars?.fill('\u0000')
                        event.protectedCustomFieldsChars.values.forEach { it.fill('\u0000') }
                        return@collect
                    }
                    if (event.title.isBlank()) {
                        errorMessage = "Title cannot be empty"
                        event.passwordChars?.fill('\u0000')
                        event.totpUriChars?.fill('\u0000')
                        event.protectedCustomFieldsChars.values.forEach { it.fill('\u0000') }
                        return@collect
                    }
                    isSaving = true
                    var pwBytes: ByteArray? = null
                    var totpBytes: ByteArray? = null
                    val protectedBytes = LinkedHashMap<String, ByteArray>()
                    try {
                        pwBytes = event.passwordChars?.toZeroizableUtf8Bytes()
                        totpBytes = event.totpUriChars?.toZeroizableUtf8Bytes()
                        event.protectedCustomFieldsChars.forEach { (key, chars) ->
                            protectedBytes[key] = chars.toZeroizableUtf8Bytes()
                        }
                        val draft = EntryDraft(
                            groupUuid = event.groupUuid,
                            kind = event.kind,
                            title = event.title.trim(),
                            username = event.username,
                            passwordUtf8 = pwBytes,
                            totpUriUtf8 = totpBytes,
                            urls = event.urls.filter { it.isNotBlank() },
                            tags = event.tags.filter { it.isNotBlank() },
                            notes = event.notes,
                            isFavorite = event.isFavorite,
                            iconKey = event.iconKey,
                            plainCustomFields = event.plainCustomFields,
                            protectedCustomFieldsUtf8 = protectedBytes,
                            preserveUnlistedProtectedFields = event.preserveUnlistedProtectedFields,
                            expires = event.expires,
                            expiryTimeEpochSec = event.expiryTimeEpochSec,
                        )
                        val resultUuid = withContext(ioDispatcher) {
                            if (event.existingEntryUuid == null) {
                                handle.createEntry(draft)
                            } else {
                                handle.updateEntry(event.existingEntryUuid, draft)
                                event.existingEntryUuid
                            }
                        }
                        onPersistMutation()
                        savedEntryUuid = resultUuid
                        errorMessage = null
                    } catch (t: Throwable) {
                        errorMessage = t.message ?: "Failed to save entry"
                    } finally {
                        pwBytes?.fill(0)
                        totpBytes?.fill(0)
                        protectedBytes.values.forEach { it.fill(0) }
                        event.passwordChars?.fill('\u0000')
                        event.totpUriChars?.fill('\u0000')
                        event.protectedCustomFieldsChars.values.forEach { it.fill('\u0000') }
                        isSaving = false
                    }
                }
            }
        }
    }

    return EntryEditUiState(
        isSaving = isSaving,
        savedEntryUuid = savedEntryUuid,
        errorMessage = errorMessage,
    )
}
