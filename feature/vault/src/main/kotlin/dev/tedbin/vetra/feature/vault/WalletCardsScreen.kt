package dev.tedbin.vetra.feature.vault

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraBottomDockClearance
import dev.tedbin.vetra.core.designsystem.VetraConnectedGroupHeader
import dev.tedbin.vetra.core.designsystem.VetraGlassFab
import dev.tedbin.vetra.core.designsystem.VetraGlassOverlayScaffold
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraScreenRecordingBanner
import dev.tedbin.vetra.core.designsystem.VetraSearchableGlassTopBar
import dev.tedbin.vetra.core.designsystem.VetraSpacing
import dev.tedbin.vetra.core.designsystem.VetraTopBarTokens
import dev.tedbin.vetra.core.designsystem.rememberVetraGlassState
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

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
    showBackButton: Boolean = true,
    glassState: VetraGlassState = rememberVetraGlassState(),
    modifier: Modifier = Modifier,
) {
    val isReadOnly = remember(handle) { handle.isReadOnlyLegacyKdbx3() }
    val listState = rememberLazyListState()
    var selectedCategory by remember { mutableStateOf(WalletCardCategory.ALL) }
    var showFilterMenu by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var isSearchExpanded by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }
    var cards by remember { mutableStateOf<List<EntryDetail>>(emptyList()) }
    var localPhotos by remember(handle) { mutableStateOf<Map<String, ByteArray>>(emptyMap()) }
    var expandedStacks by remember { mutableStateOf<Set<String>>(emptySet()) }
    var isIdentityStackExpanded by remember { mutableStateOf(false) }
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

    val filteredCards = remember(cards, selectedCategory, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        cards.filter { detail ->
            val matchesCategory = when (selectedCategory) {
                WalletCardCategory.ALL -> true
                WalletCardCategory.BILLING_ADDRESSES ->
                    classifyWalletCardCategory(detail.summary) == WalletCardCategory.BILLING_ADDRESSES ||
                        detail.plainFieldAny("CardBillingAddress", "Billing Address").isNotBlank()
                else -> classifyWalletCardCategory(detail.summary) == selectedCategory
            }
            val matchesQuery = q.isEmpty() ||
                detail.summary.title.lowercase(Locale.ROOT).contains(q) ||
                detail.plainFieldAny("CardBank", "Bank Name").lowercase(Locale.ROOT).contains(q) ||
                detail.plainFieldAny("CardBrand", "Brand").lowercase(Locale.ROOT).contains(q) ||
                detail.plainFieldAny("CardHolder", "Card Holder", "DocFullName").lowercase(Locale.ROOT).contains(q) ||
                detail.plainFieldAny("CardBillingAddress", "Billing Address").lowercase(Locale.ROOT).contains(q)
            matchesCategory && matchesQuery
        }
    }
    val heroCards = remember(filteredCards) { filteredCards.filter { it.summary.kind != EntryKind.IdentityDoc } }
    val heroStacks = remember(heroCards) {
        heroCards.groupBy { detail ->
            detail.plainFieldAny("CardBank", "Bank Name")
                .trim()
                .ifBlank { detail.summary.title.trim() }
                .lowercase(Locale.ROOT)
        }.entries.toList()
    }
    val identityDocs = remember(filteredCards) { filteredCards.filter { it.summary.kind == EntryKind.IdentityDoc } }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val dockClearance = LocalVetraBottomDockClearance.current
    val topContentPadding = statusBarTop + VetraTopBarTokens.ContentHeight + 8.dp
    val effectiveBottomClearance = maxOf(dockClearance, navBarBottom)
    val bottomContentPadding = effectiveBottomClearance + 80.dp
    val createTargetKind = if (selectedCategory == WalletCardCategory.IDENTITY_DOC) EntryKind.IdentityDoc else EntryKind.BankCard

    VetraGlassOverlayScaffold(
        glassState = glassState,
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        topBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                VetraSearchableGlassTopBar(
                    glassState = glassState,
                    title = stringResource(R.string.wallet_cards_title),
                    badgeCount = filteredCards.size,
                    searchQuery = searchQuery,
                    isSearchExpanded = isSearchExpanded,
                    onSearchExpandedChange = { isSearchExpanded = it },
                    onSearchQueryChange = { searchQuery = it },
                    searchPlaceholder = stringResource(R.string.vault_search_hint),
                    searchContentDescription = stringResource(R.string.vault_search_hint),
                    clearSearchContentDescription = stringResource(R.string.vault_clear_search),
                    scrolled = listState.canScrollBackward,
                    navigationIcon = if (showBackButton) {
                        {
                            IconButton(
                                onClick = onBackClick,
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(
                                    imageVector = VetraIcons.Back,
                                    contentDescription = stringResource(R.string.detail_back),
                                    modifier = Modifier.size(VetraIconSize.Action),
                                )
                            }
                        }
                    } else null,
                    actions = {
                        Box {
                            IconButton(
                                onClick = { showFilterMenu = true },
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(
                                    imageVector = VetraIcons.MoreVert,
                                    contentDescription = stringResource(R.string.wallet_filter_category),
                                    modifier = Modifier.size(VetraIconSize.Action),
                                )
                            }
                            DropdownMenu(
                                expanded = showFilterMenu,
                                onDismissRequest = { showFilterMenu = false },
                            ) {
                                WalletCardCategory.entries.forEach { category ->
                                    val isSelected = selectedCategory == category
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = stringResource(category.labelRes),
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                            )
                                        },
                                        trailingIcon = if (isSelected) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        } else null,
                                        onClick = {
                                            selectedCategory = category
                                            showFilterMenu = false
                                        },
                                    )
                                }
                            }
                        }
                    },
                )
                VetraScreenRecordingBanner(
                    visible = isScreenRecordingActive,
                    message = stringResource(R.string.wallet_screen_recording_banner),
                )
            }
        },
        floatingActionButton = {
            if (!isReadOnly) {
                VetraGlassFab(
                    glassState = glassState,
                    onClick = { onCreateEntry(createTargetKind) },
                    expanded = false,
                    icon = {
                        Icon(
                            imageVector = VetraIcons.Add,
                            contentDescription = stringResource(R.string.edit_new_entry),
                        )
                    },
                    modifier = Modifier.padding(bottom = effectiveBottomClearance),
                )
            }
        },
    ) {
        when {
            isLoading -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topContentPadding, bottom = bottomContentPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            else -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = VetraM3eTokens.ListHorizontalPadding,
                    end = VetraM3eTokens.ListHorizontalPadding,
                    top = topContentPadding,
                    bottom = bottomContentPadding,
                ),
                verticalArrangement = Arrangement.spacedBy(VetraSpacing.CardGap),
            ) {
                if (selectedCategory != WalletCardCategory.ALL) {
                    item(key = "wallet_active_filter_chip") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            InputChip(
                                selected = true,
                                onClick = { selectedCategory = WalletCardCategory.ALL },
                                label = { Text(stringResource(selectedCategory.labelRes)) },
                                trailingIcon = {
                                    Icon(
                                        imageVector = VetraIcons.Close,
                                        contentDescription = stringResource(R.string.wallet_clear_filter),
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                            )
                        }
                    }
                }

                if (filteredCards.isEmpty()) {
                    item(key = "wallet_empty_state") {
                        val isExtensionSlot = selectedCategory in setOf(
                            WalletCardCategory.BILLING_ADDRESSES,
                            WalletCardCategory.MEMBERSHIP,
                            WalletCardCategory.LOYALTY,
                            WalletCardCategory.BOARDING_PASS,
                        )
                        WalletEmptyState(
                            isExtensionSlot = isExtensionSlot,
                            canCreate = !isReadOnly && searchQuery.isBlank(),
                            onCreate = { onCreateEntry(createTargetKind) },
                        )
                    }
                } else {
                    items(heroStacks, key = { it.key }) { (stackKey, groupCards) ->
                        val isExpanded = stackKey in expandedStacks || groupCards.size == 1
                        val importFor: (String) -> (() -> Unit)? = { uuid ->
                            if (isReadOnly) {
                                null
                            } else if (onImportCardPhoto != null) {
                                { onImportCardPhoto(uuid) }
                            } else {
                                {
                                    pendingPhotoTargetUuid = uuid
                                    imagePickerLauncher.launch("image/*")
                                }
                            }
                        }
                        if (!isExpanded && groupCards.size > 1) {
                            val cover = groupCards.first()
                            WalletStackCard(
                                cover = cover,
                                cardCount = groupCards.size,
                                photoBytes = localPhotos[cover.summary.uuid],
                                isScreenRecordingActive = isScreenRecordingActive,
                                onOpenDetail = { onOpenEntry(cover.summary.uuid) },
                                onToggleExpand = { expandedStacks = expandedStacks + stackKey },
                                onImportPhotoClick = importFor(cover.summary.uuid),
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(VetraSpacing.CardGap)) {
                                groupCards.forEachIndexed { idx, detail ->
                                    WalletHeroCardFace(
                                        detail = detail,
                                        photoBytes = localPhotos[detail.summary.uuid],
                                        isScreenRecordingActive = isScreenRecordingActive,
                                        onOpenDetail = { onOpenEntry(detail.summary.uuid) },
                                        onImportPhotoClick = importFor(detail.summary.uuid),
                                        stackBadgeCount = if (groupCards.size > 1 && idx == 0) groupCards.size else null,
                                        onToggleStack = if (groupCards.size > 1 && idx == 0) {
                                            { expandedStacks = expandedStacks - stackKey }
                                        } else {
                                            null
                                        },
                                    )
                                }
                            }
                        }
                    }
                    if (identityDocs.isNotEmpty()) {
                        item(key = "wallet_identity_section") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                VetraConnectedGroupHeader(title = stringResource(R.string.wallet_category_identity))
                                if (identityDocs.size > 1 && !isIdentityStackExpanded) {
                                    WalletIdentityStackCard(
                                        cover = identityDocs.first(),
                                        count = identityDocs.size,
                                        isScreenRecordingActive = isScreenRecordingActive,
                                        onClick = { isIdentityStackExpanded = true },
                                    )
                                } else {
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
                    }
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
