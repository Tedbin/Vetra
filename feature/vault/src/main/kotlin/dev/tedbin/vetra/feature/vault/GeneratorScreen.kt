package dev.tedbin.vetra.feature.vault

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraBottomDockClearance
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraFilterPill
import dev.tedbin.vetra.core.designsystem.VetraGlassFab
import dev.tedbin.vetra.core.designsystem.VetraGlassOverlayScaffold
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSimpleGlassTopBar
import dev.tedbin.vetra.core.designsystem.VetraTopBarTokens
import dev.tedbin.vetra.core.designsystem.rememberVetraGlassState
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import kotlinx.coroutines.launch

/**
 * Standalone Monica-parity Generator screen supporting Password, Passphrase, PIN, Symbol,
 * local offline Ed25519 SSH Keypair, and local deterministic OpenPGP Key Info generation.
 */
@Composable
fun GeneratorScreen(
    onBackClick: (() -> Unit)? = null,
    onCopySensitive: ((label: String, secret: String) -> Unit)? = null,
    onSaveToVault: ((String) -> Unit)? = null,
    initialMode: GeneratorMode = GeneratorMode.PASSWORD,
    glassState: VetraGlassState = rememberVetraGlassState(),
    modifier: Modifier = Modifier,
) {
    val haptics = rememberVetraHaptics()
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val copiedMsg = stringResource(R.string.generator_copied_snackbar)
    val sshPublicKeyLabel = stringResource(R.string.generator_ssh_public_key)
    val sshPrivateKeyLabel = stringResource(R.string.generator_ssh_private_key)
    val gpgKeyIdLabel = stringResource(R.string.generator_gpg_key_id)
    val gpgFingerprintLabel = stringResource(R.string.generator_gpg_fingerprint)
    val gpgPassphraseLabel = stringResource(R.string.generator_gpg_passphrase)
    val historyLabel = stringResource(R.string.generator_history_title)

    var selectedMode by remember(initialMode) { mutableStateOf(initialMode) }
    var showHistorySheet by remember { mutableStateOf(false) }
    val sessionHistory = remember { mutableStateListOf<GeneratorHistoryItem>() }
    var refreshSpinTarget by remember { mutableFloatStateOf(0f) }
    val refreshRotation by animateFloatAsState(
        targetValue = refreshSpinTarget,
        animationSpec = tween(durationMillis = 360),
        label = "generator_refresh_spin",
    )

    // Password options
    var pwLength by remember { mutableIntStateOf(20) }
    var pwUpper by remember { mutableStateOf(true) }
    var pwLower by remember { mutableStateOf(true) }
    var pwDigits by remember { mutableStateOf(true) }
    var pwSymbols by remember { mutableStateOf(true) }
    var pwExcludeAmbiguous by remember { mutableStateOf(false) }
    var pwMinDigits by remember { mutableIntStateOf(2) }
    var pwMinSymbols by remember { mutableIntStateOf(2) }

    // Passphrase options
    var phraseWords by remember { mutableIntStateOf(5) }
    var phraseSeparator by remember { mutableStateOf("-") }
    var phraseCapitalize by remember { mutableStateOf(true) }
    var phraseIncludeNumber by remember { mutableStateOf(true) }

    // PIN & Symbol options
    var pinLength by remember { mutableIntStateOf(6) }
    var symbolLength by remember { mutableIntStateOf(16) }

    // Outputs
    var currentResult by remember { mutableStateOf("") }
    var sshOutput by remember { mutableStateOf<LocalSshKeyPairOutput?>(null) }
    var gpgOutput by remember { mutableStateOf<LocalGpgKeyOutput?>(null) }

    fun recordHistory(mode: GeneratorMode, value: String) {
        if (value.isBlank()) return
        sessionHistory.add(0, GeneratorHistoryItem(mode = mode, value = value))
        if (sessionHistory.size > 30) sessionHistory.removeAt(sessionHistory.lastIndex)
    }

    fun regenerate(record: Boolean = true) {
        when (selectedMode) {
            GeneratorMode.PASSWORD -> {
                currentResult = generatePasswordWithMinRules(
                    length = pwLength,
                    includeUppercase = pwUpper,
                    includeLowercase = pwLower,
                    includeDigits = pwDigits,
                    includeSymbols = pwSymbols,
                    excludeAmbiguous = pwExcludeAmbiguous,
                    minDigits = pwMinDigits,
                    minSymbols = pwMinSymbols,
                )
            }
            GeneratorMode.PASSPHRASE -> {
                currentResult = generatePassphraseValue(
                    wordCount = phraseWords,
                    separator = phraseSeparator,
                    capitalize = phraseCapitalize,
                    includeNumber = phraseIncludeNumber,
                )
            }
            GeneratorMode.PIN -> {
                currentResult = generatePinValue(pinLength)
            }
            GeneratorMode.SYMBOL -> {
                currentResult = generateSymbolValue(symbolLength)
            }
            GeneratorMode.SSH_KEY -> {
                val kp = generateLocalSshKeyPair()
                sshOutput = kp
                currentResult = kp.publicKeyOpenSsh
            }
            GeneratorMode.GPG_KEY -> {
                val gpg = generateLocalGpgKeyInfo()
                gpgOutput = gpg
                currentResult = gpg.passphrase
            }
        }
        if (record) recordHistory(selectedMode, currentResult)
    }

    fun copyValue(label: String, value: String) {
        if (value.isBlank()) return
        haptics.confirm()
        if (onCopySensitive != null) {
            onCopySensitive(label, value)
        } else {
            clipboard.setText(AnnotatedString(value))
        }
        scope.launch { snackbarHostState.showSnackbar(copiedMsg) }
    }

    LaunchedEffect(selectedMode) {
        regenerate(record = true)
    }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val dockClearance = LocalVetraBottomDockClearance.current
    val effectiveBottomClearance = maxOf(dockClearance, navBarBottom)
    val topContentPadding = statusBarTop + VetraTopBarTokens.ContentHeight + 8.dp

    VetraGlassOverlayScaffold(
        glassState = glassState,
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        topBar = {
            VetraSimpleGlassTopBar(
                glassState = glassState,
                title = stringResource(R.string.generator_screen_title),
                scrolled = scrollState.value > 0,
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
                    regenerate(record = true)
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
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    top = topContentPadding,
                    bottom = effectiveBottomClearance + 96.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(GeneratorMode.entries, key = { it.name }) { mode ->
                    VetraFilterPill(
                        label = stringResource(mode.labelRes),
                        selected = selectedMode == mode,
                        onClick = {
                            haptics.segmentTick()
                            selectedMode = mode
                        },
                    )
                }
            }

            val selectedModeLabel = stringResource(selectedMode.labelRes)
            GeneratorResultCard(
                mode = selectedMode,
                primaryValue = currentResult,
                onCopy = { copyValue(selectedModeLabel, currentResult) },
                onSaveToVault = onSaveToVault?.let { save -> { save(currentResult) } },
            )

            when (selectedMode) {
                GeneratorMode.PASSWORD -> {
                    MonicaIntegerSliderWithInput(
                        label = stringResource(R.string.gen_length, pwLength),
                        value = pwLength,
                        valueRange = 8..64,
                        onValueChange = { pwLength = it },
                        onValueChangeFinished = { regenerate(record = false) },
                    )
                    MonicaGeneratorToggleRow("AZ", stringResource(R.string.generator_uppercase), pwUpper, onCheckedChange = { pwUpper = it; regenerate(record = false) })
                    MonicaGeneratorToggleRow("az", stringResource(R.string.generator_lowercase), pwLower, onCheckedChange = { pwLower = it; regenerate(record = false) })
                    MonicaGeneratorToggleRow("09", stringResource(R.string.generator_digits), pwDigits, onCheckedChange = { pwDigits = it; regenerate(record = false) })
                    MonicaGeneratorToggleRow("#!", stringResource(R.string.generator_symbols), pwSymbols, onCheckedChange = { pwSymbols = it; regenerate(record = false) })
                    MonicaGeneratorToggleRow("≠", stringResource(R.string.generator_exclude_ambiguous), pwExcludeAmbiguous, onCheckedChange = { pwExcludeAmbiguous = it; regenerate(record = false) })

                    Text(
                        text = stringResource(R.string.generator_min_rules_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    MonicaIntegerSliderWithInput(
                        label = stringResource(R.string.generator_min_digits),
                        value = pwMinDigits,
                        valueRange = 0..8,
                        enabled = pwDigits,
                        onValueChange = { pwMinDigits = it },
                        onValueChangeFinished = { regenerate(record = false) },
                    )
                    MonicaIntegerSliderWithInput(
                        label = stringResource(R.string.generator_min_symbols),
                        value = pwMinSymbols,
                        valueRange = 0..8,
                        enabled = pwSymbols,
                        onValueChange = { pwMinSymbols = it },
                        onValueChangeFinished = { regenerate(record = false) },
                    )
                }

                GeneratorMode.PASSPHRASE -> {
                    MonicaIntegerSliderWithInput(
                        label = stringResource(R.string.gen_words_count, phraseWords),
                        value = phraseWords,
                        valueRange = 3..10,
                        onValueChange = { phraseWords = it },
                        onValueChangeFinished = { regenerate(record = false) },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("-" to "-", "_" to "_", "." to ".", " " to "␣").forEach { (sep, label) ->
                            VetraFilterPill(
                                label = label,
                                selected = phraseSeparator == sep,
                                onClick = { phraseSeparator = sep; regenerate(record = false) },
                            )
                        }
                    }
                    MonicaGeneratorToggleRow("Aa", stringResource(R.string.gen_capitalize), phraseCapitalize, onCheckedChange = { phraseCapitalize = it; regenerate(record = false) })
                    MonicaGeneratorToggleRow("09", stringResource(R.string.gen_include_number), phraseIncludeNumber, onCheckedChange = { phraseIncludeNumber = it; regenerate(record = false) })
                }

                GeneratorMode.PIN -> {
                    MonicaIntegerSliderWithInput(
                        label = stringResource(R.string.generator_pin_length),
                        value = pinLength,
                        valueRange = 4..12,
                        onValueChange = { pinLength = it },
                        onValueChangeFinished = { regenerate(record = false) },
                    )
                }

                GeneratorMode.SYMBOL -> {
                    MonicaIntegerSliderWithInput(
                        label = stringResource(R.string.generator_symbol_length),
                        value = symbolLength,
                        valueRange = 8..48,
                        onValueChange = { symbolLength = it },
                        onValueChangeFinished = { regenerate(record = false) },
                    )
                }

                GeneratorMode.SSH_KEY -> {
                    Text(
                        text = stringResource(R.string.generator_ssh_key_info),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    sshOutput?.let { kp ->
                        GeneratorCopyableKeyBlock(
                            title = sshPublicKeyLabel,
                            value = kp.publicKeyOpenSsh,
                            onCopy = { copyValue(sshPublicKeyLabel, it) },
                        )
                        GeneratorCopyableKeyBlock(
                            title = sshPrivateKeyLabel,
                            value = kp.privateKeyPem,
                            onCopy = { copyValue(sshPrivateKeyLabel, it) },
                        )
                    }
                }

                GeneratorMode.GPG_KEY -> {
                    Text(
                        text = stringResource(R.string.generator_gpg_key_info),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    gpgOutput?.let { gpg ->
                        GeneratorCopyableKeyBlock(
                            title = gpgKeyIdLabel,
                            value = gpg.keyId,
                            onCopy = { copyValue(gpgKeyIdLabel, it) },
                        )
                        GeneratorCopyableKeyBlock(
                            title = gpgFingerprintLabel,
                            value = gpg.fingerprintHex,
                            onCopy = { copyValue(gpgFingerprintLabel, it) },
                        )
                        GeneratorCopyableKeyBlock(
                            title = gpgPassphraseLabel,
                            value = gpg.passphrase,
                            onCopy = { copyValue(gpgPassphraseLabel, it) },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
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
            onCopyItem = { value ->
                copyValue(historyLabel, value)
                showHistorySheet = false
            },
            onClearHistory = { sessionHistory.clear() },
            onDismiss = { showHistorySheet = false },
        )
    }
}
