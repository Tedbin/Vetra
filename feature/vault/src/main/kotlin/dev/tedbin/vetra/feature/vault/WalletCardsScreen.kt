package dev.tedbin.vetra.feature.vault

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraConnectedGroupHeader
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraScreenRecordingBanner
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBarsPadding

@Composable
fun WalletCardsScreen(
    handle: VaultHandle,
    onOpenEntry: (String) -> Unit,
    onCreateEntry: (EntryKind) -> Unit,
    onBackClick: () -> Unit,
    onImportCardPhoto: ((String) -> Unit)? = null,
    onSaveCardPhoto: (entryUuid: String, jpegBytes: ByteArray) -> Unit = { _, _ -> },
    cardPhotoProvider: (entryUuid: String) -> ByteArray? = { null },
    isScreenRecordingActive: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val isReadOnly = remember(handle) { handle.isReadOnlyLegacyKdbx3() }
    var selectedCategory by remember { mutableStateOf(WalletCardCategory.ALL) }
    var isLoading by remember { mutableStateOf(true) }
    var cards by remember { mutableStateOf<List<EntryDetail>>(emptyList()) }
    var localPhotos by remember(handle) { mutableStateOf<Map<String, ByteArray>>(emptyMap()) }
    var pendingPhotoTargetUuid by remember { mutableStateOf<String?>(null) }
    var pendingCropUri by remember { mutableStateOf<Uri?>(null) }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null && pendingPhotoTargetUuid != null) {
            pendingCropUri = uri
        } else {
            pendingPhotoTargetUuid = null
        }
    }

    LaunchedEffect(handle) {
        isLoading = true
        val (loadedCards, loadedPhotos) = withContext(Dispatchers.IO) {
            if (handle.isLocked()) {
                emptyList<EntryDetail>() to emptyMap<String, ByteArray>()
            } else {
                val bankSummaries = runCatching { handle.listEntries(kindFilter = EntryKind.BankCard) }.getOrDefault(emptyList())
                val docSummaries = runCatching { handle.listEntries(kindFilter = EntryKind.IdentityDoc) }.getOrDefault(emptyList())
                val details = (bankSummaries + docSummaries)
                    .distinctBy { it.uuid }
                    .sortedWith(compareByDescending<EntrySummary> { it.isFavorite }.thenBy { it.title.lowercase() })
                    .mapNotNull { s -> runCatching { handle.getEntryDetail(s.uuid) }.getOrNull() }
                val photos = LinkedHashMap<String, ByteArray>()
                for (detail in details) {
                    val provided = runCatching { cardPhotoProvider(detail.summary.uuid) }.getOrNull()
                    if (provided != null && provided.isNotEmpty()) {
                        photos[detail.summary.uuid] = provided
                    } else if (detail.attachments.any { it.name == CARD_FRONT_PHOTO_ATTACHMENT }) {
                        val bytes = readAttachmentBytesViaPipe(handle, detail.summary.uuid, CARD_FRONT_PHOTO_ATTACHMENT)
                        if (bytes != null && bytes.isNotEmpty()) photos[detail.summary.uuid] = bytes
                    }
                }
                details to photos
            }
        }
        cards = loadedCards
        localPhotos = loadedPhotos
        isLoading = false
    }

    val filteredCards = remember(cards, selectedCategory) {
        if (selectedCategory == WalletCardCategory.ALL) cards
        else cards.filter { classifyWalletCardCategory(it.summary) == selectedCategory }
    }
    val heroCards = remember(filteredCards) { filteredCards.filter { it.summary.kind != EntryKind.IdentityDoc } }
    val identityDocs = remember(filteredCards) { filteredCards.filter { it.summary.kind == EntryKind.IdentityDoc } }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column(modifier = Modifier.fillMaxWidth().statusBarsPadding()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IconButton(
                            onClick = onBackClick,
                            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                        ) { Icon(VetraIcons.Back, contentDescription = null) }
                        Column {
                            Text(stringResource(R.string.wallet_cards_title), style = MaterialTheme.typography.titleLarge)
                            Text(
                                text = stringResource(R.string.wallet_card_count, filteredCards.size),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (!isReadOnly) {
                        IconButton(
                            onClick = {
                                onCreateEntry(
                                    if (selectedCategory == WalletCardCategory.IDENTITY_DOC) EntryKind.IdentityDoc else EntryKind.BankCard,
                                )
                            },
                            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                        ) { Icon(VetraIcons.Add, contentDescription = stringResource(R.string.edit_new_entry)) }
                    }
                }
                VetraScreenRecordingBanner(
                    visible = isScreenRecordingActive,
                    message = stringResource(R.string.wallet_screen_recording_banner),
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = VetraM3eTokens.ListHorizontalPadding),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WalletCardCategory.entries.forEach { category ->
                    FilterChip(
                        selected = selectedCategory == category,
                        onClick = { selectedCategory = category },
                        label = { Text(stringResource(category.labelRes)) },
                    )
                }
            }

            when {
                isLoading -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                filteredCards.isEmpty() -> {
                    val isExtensionSlot = selectedCategory in setOf(
                        WalletCardCategory.MEMBERSHIP,
                        WalletCardCategory.LOYALTY,
                        WalletCardCategory.BOARDING_PASS,
                    )
                    WalletEmptyState(
                        isExtensionSlot = isExtensionSlot,
                        canCreate = !isReadOnly,
                        onCreate = {
                            onCreateEntry(
                                if (selectedCategory == WalletCardCategory.IDENTITY_DOC) EntryKind.IdentityDoc else EntryKind.BankCard,
                            )
                        },
                        modifier = Modifier.padding(horizontal = VetraM3eTokens.ListHorizontalPadding),
                    )
                }
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = VetraM3eTokens.ListHorizontalPadding, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(heroCards, key = { it.summary.uuid }) { detail ->
                        val importPhotoAction: (() -> Unit)? = if (isReadOnly) {
                            null
                        } else if (onImportCardPhoto != null) {
                            { onImportCardPhoto(detail.summary.uuid) }
                        } else {
                            {
                                pendingPhotoTargetUuid = detail.summary.uuid
                                imagePickerLauncher.launch("image/*")
                            }
                        }
                        WalletHeroCardFace(
                            detail = detail,
                            photoBytes = localPhotos[detail.summary.uuid],
                            isScreenRecordingActive = isScreenRecordingActive,
                            onOpenDetail = { onOpenEntry(detail.summary.uuid) },
                            onImportPhotoClick = importPhotoAction,
                        )
                    }
                    if (identityDocs.isNotEmpty()) {
                        item(key = "wallet_identity_section") {
                            Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
                                VetraConnectedGroupHeader(title = stringResource(R.string.wallet_category_identity))
                                identityDocs.forEachIndexed { index, doc ->
                                    WalletIdentityDocCard(
                                        detail = doc,
                                        index = index,
                                        count = identityDocs.size,
                                        isScreenRecordingActive = isScreenRecordingActive,
                                        onClick = { onOpenEntry(doc.summary.uuid) },
                                    )
                                }
                            }
                        }
                    }
                    item { Spacer(modifier = Modifier.navigationBarsPadding().height(24.dp)) }
                }
            }
        }
    }

    val cropUri = pendingCropUri
    val targetUuid = pendingPhotoTargetUuid
    if (cropUri != null && targetUuid != null && !isReadOnly) {
        CardPhotoCropDialog(
            imageUri = cropUri,
            onDismiss = {
                pendingCropUri = null
                pendingPhotoTargetUuid = null
            },
            onCroppedJpegReady = { jpegBytes ->
                localPhotos = localPhotos + (targetUuid to jpegBytes)
                onSaveCardPhoto(targetUuid, jpegBytes)
                pendingCropUri = null
                pendingPhotoTargetUuid = null
            },
        )
    }
}
