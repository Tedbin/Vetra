package dev.tedbin.vetra.feature.vault

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraBottomDockClearance
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraGlassFab
import dev.tedbin.vetra.core.designsystem.VetraGlassOverlayScaffold
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSimpleGlassTopBar
import dev.tedbin.vetra.core.designsystem.VetraTopBarTokens
import dev.tedbin.vetra.core.designsystem.rememberVetraGlassState
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Standalone Monica-parity Generator screen supporting 6 100%-offline local modes:
 * Password, Memorable Password, Passphrase, PIN, Username & Local RFC 5233 Email Alias,
 * and genuine OpenSSH Ed25519 / RSA (2048/3072/4096) Key Pairs.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GeneratorScreen(
    onBackClick: (() -> Unit)? = null,
    onCopySensitive: ((label: String, secret: String) -> Unit)? = null,
    onSaveToVault: ((String) -> Unit)? = null,
    initialMode: GeneratorMode = GeneratorMode.PASSWORD,
    glassState: VetraGlassState = rememberVetraGlassState(),
    onSaveAsUsername: ((String) -> Unit)? = null,
    isScreenRecordingActive: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = rememberVetraHaptics()
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val copiedMsg = stringResource(R.string.generator_copied_snackbar)
    val historyLabel = stringResource(R.string.generator_history_title)

    var prefs by remember {
        val loaded = GeneratorPreferencesStore.load(context)
        mutableStateOf(
            if (initialMode != GeneratorMode.PASSWORD) loaded.copy(selectedMode = initialMode) else loaded,
        )
    }
    var showHistorySheet by remember { mutableStateOf(false) }
    val sessionHistory = remember { mutableStateListOf<GeneratorHistoryItem>() }
    var refreshSpinTarget by remember { mutableFloatStateOf(0f) }
    val refreshRotation by animateFloatAsState(
        targetValue = refreshSpinTarget,
        animationSpec = tween(durationMillis = 360),
        label = "generator_refresh_spin",
    )

    var currentResult by remember { mutableStateOf("") }
    var sshOutput by remember { mutableStateOf<LocalSshKeyPairOutput?>(null) }
    var isGeneratingSsh by remember { mutableStateOf(false) }
    var sshJob by remember { mutableStateOf<Job?>(null) }

    val isScrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 12 }
    }
    val isStickyCompact by remember {
        derivedStateOf { listState.firstVisibleItemIndex >= 1 || listState.firstVisibleItemScrollOffset > 72 }
    }

    fun recordHistory(mode: GeneratorMode, value: String) {
        if (value.isBlank()) return
        sessionHistory.add(0, GeneratorHistoryItem(mode = mode, value = value))
        if (sessionHistory.size > 40) sessionHistory.removeAt(sessionHistory.lastIndex)
    }

    fun markHistoryCopied(value: String) {
        val idx = sessionHistory.indexOfFirst { it.value == value }
        if (idx >= 0 && !sessionHistory[idx].wasCopied) {
            sessionHistory[idx] = sessionHistory[idx].copy(wasCopied = true)
        }
    }

    fun regenerate(state: GeneratorPrefsState = prefs, record: Boolean = true) {
        sshJob?.cancel()
        if (state.selectedMode == GeneratorMode.SSH_KEY) {
            isGeneratingSsh = true
            sshJob = scope.launch {
                val kp = generateLocalSshKeyPair(algorithm = state.sshAlgorithm)
                sshOutput = kp
                currentResult = kp.publicKeyOpenSsh
                isGeneratingSsh = false
                if (record) recordHistory(GeneratorMode.SSH_KEY, kp.publicKeyOpenSsh)
            }
            return
        }
        isGeneratingSsh = false
        currentResult = when (state.selectedMode) {
            GeneratorMode.PASSWORD -> generatePasswordWithMinRules(
                length = state.pwLength,
                includeUppercase = state.pwUpper,
                includeLowercase = state.pwLower,
                includeDigits = state.pwDigits,
                includeSymbols = state.pwSymbols,
                excludeSimilar = state.pwExcludeSimilar,
                excludeAmbiguous = state.pwExcludeAmbiguous,
                minUppercase = state.pwMinUpper,
                minLowercase = state.pwMinLower,
                minDigits = state.pwMinDigits,
                minSymbols = state.pwMinSymbols,
                customSymbols = state.pwCustomSymbols,
                excludedSymbols = state.pwExcludedSymbols,
            )

            GeneratorMode.MEMORABLE -> generateMemorablePasswordValue(
                wordCount = state.memorableWords,
                separator = state.memorableSeparator,
                capitalize = state.memorableCapitalize,
                includeDigits = state.memorableIncludeDigits,
                includeSymbol = state.memorableIncludeSymbol,
            )

            GeneratorMode.PASSPHRASE -> generatePassphraseValue(
                wordCount = state.phraseWords,
                separator = state.phraseSeparator,
                capitalize = state.phraseCapitalize,
                includeNumber = state.phraseIncludeNumber,
                fixedWord = state.phraseFixedWord,
            )

            GeneratorMode.PIN -> generatePinValue(state.pinLength)

            GeneratorMode.USERNAME_ALIAS -> generateUsernameOrAliasValue(
                subMode = state.aliasSubMode,
                usernameLength = state.usernameLength,
                usernameIncludeDigits = state.usernameIncludeDigits,
                usernameCapitalize = state.usernameCapitalize,
                usernamePrefix = state.usernamePrefix,
                baseEmail = state.aliasBaseEmail,
                aliasTagLength = state.aliasTagLength,
            )

            GeneratorMode.SSH_KEY -> currentResult
        }
        if (record) recordHistory(state.selectedMode, currentResult)
    }

    fun updatePrefs(next: GeneratorPrefsState, shouldRegenerate: Boolean) {
        prefs = next
        GeneratorPreferencesStore.save(context, next)
        if (shouldRegenerate) regenerate(state = next, record = false)
    }

    fun copyValue(label: String, value: String) {
        if (value.isBlank()) return
        haptics.confirm()
        if (onCopySensitive != null) {
            onCopySensitive(label, value)
        } else {
            @Suppress("DEPRECATION")
            clipboard.setText(AnnotatedString(value))
        }
        markHistoryCopied(value)
        scope.launch { snackbarHostState.showSnackbar(copiedMsg) }
    }

    LaunchedEffect(prefs.selectedMode) {
        regenerate(state = prefs, record = true)
    }

    // Security invariant: clear in-memory secrets/history when leaving screen or on lock
    DisposableEffect(Unit) {
        onDispose {
            sshJob?.cancel()
            currentResult = ""
            sshOutput = null
            sessionHistory.clear()
        }
    }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val dockClearance = LocalVetraBottomDockClearance.current
    val effectiveBottomClearance = maxOf(dockClearance, navBarBottom)
    val topContentPadding = statusBarTop + VetraTopBarTokens.ContentHeight + 8.dp
    val selectedModeLabel = stringResource(prefs.selectedMode.labelRes)

    VetraGlassOverlayScaffold(
        glassState = glassState,
        modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        topBar = {
            VetraSimpleGlassTopBar(
                glassState = glassState,
                title = stringResource(R.string.generator_screen_title),
                scrolled = isScrolled,
                navigationIcon = onBackClick?.let { back ->
                    {
                        IconButton(
                            onClick = back,
                            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(
                                imageVector = VetraIcons.Back,
                                contentDescription = stringResource(R.string.detail_back),
                                modifier = Modifier.size(VetraIconSize.Action),
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showHistorySheet = true },
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            imageVector = VetraExtraIcons.History,
                            contentDescription = stringResource(R.string.generator_history_action),
                            modifier = Modifier.size(VetraIconSize.Action),
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            VetraGlassFab(
                glassState = glassState,
                onClick = {
                    haptics.segmentTick()
                    refreshSpinTarget += 360f
                    regenerate(state = prefs, record = true)
                },
                expanded = false,
                icon = {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = stringResource(R.string.generator_regenerate),
                        modifier = Modifier.rotate(refreshRotation),
                    )
                },
                modifier = Modifier.padding(bottom = effectiveBottomClearance),
            )
        },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = topContentPadding,
                    bottom = effectiveBottomClearance + 96.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item(key = "mode_selector") {
                    GeneratorModeSplitButton(
                        selectedMode = prefs.selectedMode,
                        onRegenerate = {
                            haptics.segmentTick()
                            refreshSpinTarget += 360f
                            regenerate(state = prefs, record = true)
                        },
                        onSelectMode = { mode ->
                            haptics.segmentTick()
                            val next = prefs.copy(selectedMode = mode)
                            prefs = next
                            GeneratorPreferencesStore.save(context, next)
                        },
                    )
                }

                stickyHeader(key = "sticky_result_card") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.background)
                            .padding(vertical = 4.dp),
                    ) {
                        GeneratorResultCard(
                            mode = prefs.selectedMode,
                            primaryValue = currentResult,
                            compact = isStickyCompact,
                            isScreenRecordingActive = isScreenRecordingActive,
                            isGeneratingSsh = isGeneratingSsh,
                            sshOutput = sshOutput,
                            onCopy = { copyValue(selectedModeLabel, currentResult) },
                            onSaveAsPassword = onSaveToVault?.let { save -> { save(currentResult) } },
                            onSaveAsUsername = (onSaveAsUsername ?: onSaveToVault)?.let { save ->
                                { save(currentResult) }
                            },
                        )
                    }
                }

                item(key = "parameters_${prefs.selectedMode.name}") {
                    when (prefs.selectedMode) {
                        GeneratorMode.PASSWORD -> PasswordParametersSection(prefs = prefs, onUpdate = ::updatePrefs)
                        GeneratorMode.MEMORABLE -> MemorableParametersSection(prefs = prefs, onUpdate = ::updatePrefs)
                        GeneratorMode.PASSPHRASE -> PassphraseParametersSection(prefs = prefs, onUpdate = ::updatePrefs)
                        GeneratorMode.PIN -> PinParametersSection(prefs = prefs, onUpdate = ::updatePrefs)
                        GeneratorMode.USERNAME_ALIAS -> UsernameAliasParametersSection(prefs = prefs, onUpdate = ::updatePrefs)
                        GeneratorMode.SSH_KEY -> SshKeyParametersSection(
                            prefs = prefs,
                            isGenerating = isGeneratingSsh,
                            sshOutput = sshOutput,
                            isScreenRecordingActive = isScreenRecordingActive,
                            onSelectAlgorithm = { algo ->
                                val next = prefs.copy(sshAlgorithm = algo)
                                prefs = next
                                GeneratorPreferencesStore.save(context, next)
                                regenerate(state = next, record = true)
                            },
                            onCopyBlock = ::copyValue,
                        )
                    }
                }

                item(key = "bottom_spacer") {
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = effectiveBottomClearance + 8.dp, start = 16.dp, end = 16.dp),
            )
        }
    }

    if (showHistorySheet) {
        GeneratorHistorySheet(
            history = sessionHistory,
            isScreenRecordingActive = isScreenRecordingActive,
            onCopyItem = { item ->
                copyValue(historyLabel, item.value)
            },
            onSaveItemToVault = onSaveToVault?.let { save ->
                { item ->
                    showHistorySheet = false
                    save(item.value)
                }
            },
            onDeleteItem = { item -> sessionHistory.removeAll { it.id == item.id } },
            onClearHistory = { sessionHistory.clear() },
            onDismiss = { showHistorySheet = false },
        )
    }
}
