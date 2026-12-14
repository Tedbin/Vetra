package dev.tedbin.vetra.feature.vault

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.tedbin.vetra.core.model.CustomFieldMeta
import dev.tedbin.vetra.core.model.EntryDraft
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.VaultTemplateContract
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
    VaultTemplateContract.TEMPLATE_TYPE_KEY,
)

internal fun reservedCustomFieldKeysFor(
    kind: EntryKind,
    templateSubtype: String? = null,
): Set<String> = when {
    kind == EntryKind.BankCard -> ALWAYS_RESERVED_CUSTOM_FIELD_KEYS + VaultTemplateContract.BANK_CARD_KEYS
    kind == EntryKind.IdentityDoc -> ALWAYS_RESERVED_CUSTOM_FIELD_KEYS + VaultTemplateContract.IDENTITY_DOC_KEYS
    kind == EntryKind.SecureNote -> ALWAYS_RESERVED_CUSTOM_FIELD_KEYS + VaultTemplateContract.SECURE_NOTE_KEYS
    templateSubtype == VaultTemplateContract.TEMPLATE_SSH -> ALWAYS_RESERVED_CUSTOM_FIELD_KEYS + VaultTemplateContract.SSH_KEYS
    templateSubtype == VaultTemplateContract.TEMPLATE_WIFI -> ALWAYS_RESERVED_CUSTOM_FIELD_KEYS + VaultTemplateContract.WIFI_KEYS
    else -> ALWAYS_RESERVED_CUSTOM_FIELD_KEYS
}

internal fun filterEditableCustomFields(
    fields: List<Pair<String, String>>,
    kind: EntryKind,
    templateSubtype: String? = null,
): List<Pair<String, String>> {
    val reserved = reservedCustomFieldKeysFor(kind, templateSubtype)
    return fields.filter { (key, _) ->
        key !in reserved &&
            !VaultTemplateContract.isKp2aUrlKey(key) &&
            !key.equals(VaultTemplateContract.LEGACY_WEB_DOMAIN_KEY, ignoreCase = true)
    }
}

/**
 * Extracts extra URLs and Android app package names from standard `KP2A_URL_*` fields
 * plus read-only compatibility for legacy `WebDomain`.
 */
internal fun extractAndroidAppsAndExtraUrls(
    customFields: List<CustomFieldMeta>,
): Pair<List<String>, List<String>> {
    val extraUrls = LinkedHashSet<String>()
    val androidPackages = LinkedHashSet<String>()
    customFields
        .filter { !it.isProtected && !it.plainValue.isNullOrBlank() }
        .forEach { field ->
            val value = field.plainValue!!.trim()
            when {
                VaultTemplateContract.isKp2aUrlKey(field.key) -> {
                    val pkg = VaultTemplateContract.parseAndroidPackageName(value)
                    if (pkg != null) androidPackages += pkg else extraUrls += value
                }
                field.key.equals(VaultTemplateContract.LEGACY_WEB_DOMAIN_KEY, ignoreCase = true) -> {
                    value.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.forEach { domain ->
                        extraUrls += domain
                    }
                }
            }
        }
    return extraUrls.toList() to androidPackages.toList()
}

/**
 * Serializes extra URLs (beyond primary URLs) and Android app packages into standard `KP2A_URL_1..N`
 * KDBX custom fields (never writing deprecated `WebDomain`).
 */
internal fun buildKp2aUrlCustomFields(
    extraUrls: List<String>,
    androidPackages: List<String>,
): Map<String, String> {
    val combined = LinkedHashSet<String>()
    extraUrls.map { it.trim() }.filter { it.isNotEmpty() }.forEach { combined += it }
    androidPackages
        .map { VaultTemplateContract.formatAndroidAppUri(it) }
        .filter { it.isNotEmpty() }
        .forEach { combined += it }
    val out = LinkedHashMap<String, String>(combined.size)
    combined.forEachIndexed { idx, uri ->
        out[VaultTemplateContract.kp2aUrlKey(idx + 1)] = uri
    }
    return out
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
    val templateSubtype: String? = null,
    val customExpiryEpochSec: Long? = null,
    val androidAppsMultiline: String = "",
    val docExpiryDate: String = "",
    val sshHost: String = "",
    val sshPort: String = "",
    val sshPublicKey: String = "",
    val wifiSsid: String = "",
    val wifiSecurity: String = "",
    val wifiHidden: Boolean = false,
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
