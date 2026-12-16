package dev.tedbin.vetra.feature.vault

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraFilterPill

@Composable
internal fun PasswordParametersSection(
    prefs: GeneratorPrefsState,
    onUpdate: (GeneratorPrefsState, Boolean) -> Unit,
) {
    var symbolRulesExpanded by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MonicaGeneratorGroupCard(title = stringResource(R.string.generator_settings_password)) {
            MonicaIntegerSliderWithInput(
                label = stringResource(R.string.gen_length, prefs.pwLength),
                value = prefs.pwLength,
                valueRange = 4..128,
                onValueChange = { onUpdate(prefs.copy(pwLength = it), false) },
                onValueChangeFinished = { onUpdate(prefs, true) },
            )
            MonicaGeneratorToggleRow(
                badge = "AZ",
                title = stringResource(R.string.generator_uppercase),
                checked = prefs.pwUpper,
                onCheckedChange = { next ->
                    if (next || prefs.pwLower || prefs.pwDigits || prefs.pwSymbols) {
                        onUpdate(prefs.copy(pwUpper = next), true)
                    }
                },
            )
            MonicaGeneratorToggleRow(
                badge = "az",
                title = stringResource(R.string.generator_lowercase),
                checked = prefs.pwLower,
                onCheckedChange = { next ->
                    if (next || prefs.pwUpper || prefs.pwDigits || prefs.pwSymbols) {
                        onUpdate(prefs.copy(pwLower = next), true)
                    }
                },
            )
            MonicaGeneratorToggleRow(
                badge = "09",
                title = stringResource(R.string.generator_digits),
                checked = prefs.pwDigits,
                onCheckedChange = { next ->
                    if (next || prefs.pwUpper || prefs.pwLower || prefs.pwSymbols) {
                        onUpdate(prefs.copy(pwDigits = next), true)
                    }
                },
            )
            MonicaGeneratorToggleRow(
                badge = "#!",
                title = stringResource(R.string.generator_symbols),
                checked = prefs.pwSymbols,
                onCheckedChange = { next ->
                    if (next || prefs.pwUpper || prefs.pwLower || prefs.pwDigits) {
                        onUpdate(prefs.copy(pwSymbols = next), true)
                    }
                },
            )
            MonicaGeneratorToggleRow(
                badge = "0O",
                title = stringResource(R.string.gen_monica_exclude_similar),
                checked = prefs.pwExcludeSimilar,
                onCheckedChange = { onUpdate(prefs.copy(pwExcludeSimilar = it), true) },
            )
            MonicaGeneratorToggleRow(
                badge = "{}",
                title = stringResource(R.string.gen_monica_exclude_ambiguous_chars),
                checked = prefs.pwExcludeAmbiguous,
                enabled = prefs.pwSymbols,
                onCheckedChange = { onUpdate(prefs.copy(pwExcludeAmbiguous = it), true) },
            )
        }

        MonicaGeneratorGroupCard(title = stringResource(R.string.generator_min_rules_title)) {
            MonicaIntegerSliderWithInput(
                label = stringResource(R.string.gen_monica_min_uppercase),
                value = prefs.pwMinUpper,
                valueRange = 0..12,
                enabled = prefs.pwUpper,
                onValueChange = { onUpdate(prefs.copy(pwMinUpper = it), false) },
                onValueChangeFinished = { onUpdate(prefs, true) },
            )
            MonicaIntegerSliderWithInput(
                label = stringResource(R.string.gen_monica_min_lowercase),
                value = prefs.pwMinLower,
                valueRange = 0..12,
                enabled = prefs.pwLower,
                onValueChange = { onUpdate(prefs.copy(pwMinLower = it), false) },
                onValueChangeFinished = { onUpdate(prefs, true) },
            )
            MonicaIntegerSliderWithInput(
                label = stringResource(R.string.generator_min_digits),
                value = prefs.pwMinDigits,
                valueRange = 0..12,
                enabled = prefs.pwDigits,
                onValueChange = { onUpdate(prefs.copy(pwMinDigits = it), false) },
                onValueChangeFinished = { onUpdate(prefs, true) },
            )
            MonicaIntegerSliderWithInput(
                label = stringResource(R.string.generator_min_symbols),
                value = prefs.pwMinSymbols,
                valueRange = 0..12,
                enabled = prefs.pwSymbols,
                onValueChange = { onUpdate(prefs.copy(pwMinSymbols = it), false) },
                onValueChangeFinished = { onUpdate(prefs, true) },
            )
        }

        if (prefs.pwSymbols) {
            MonicaGeneratorGroupCard(
                title = stringResource(R.string.gen_monica_symbol_rules_title),
                trailingHeader = {
                    IconButton(
                        onClick = { symbolRulesExpanded = !symbolRulesExpanded },
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            imageVector = if (symbolRulesExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = stringResource(R.string.gen_monica_symbol_rules_toggle),
                        )
                    }
                },
            ) {
                AnimatedVisibility(visible = symbolRulesExpanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = prefs.pwCustomSymbols,
                            onValueChange = { onUpdate(prefs.copy(pwCustomSymbols = it.take(40)), true) },
                            label = { Text(stringResource(R.string.gen_monica_custom_symbols_label)) },
                            placeholder = { Text(stringResource(R.string.gen_monica_custom_symbols_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = prefs.pwExcludedSymbols,
                            onValueChange = { onUpdate(prefs.copy(pwExcludedSymbols = it.take(40)), true) },
                            label = { Text(stringResource(R.string.gen_monica_excluded_symbols_label)) },
                            placeholder = { Text(stringResource(R.string.gen_monica_excluded_symbols_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MemorableParametersSection(
    prefs: GeneratorPrefsState,
    onUpdate: (GeneratorPrefsState, Boolean) -> Unit,
) {
    val noneLabel = stringResource(R.string.gen_monica_separator_none)
    val spaceLabel = stringResource(R.string.gen_sep_space)
    MonicaGeneratorGroupCard(title = stringResource(R.string.gen_monica_settings_memorable)) {
        MonicaIntegerSliderWithInput(
            label = stringResource(R.string.gen_words_count, prefs.memorableWords),
            value = prefs.memorableWords,
            valueRange = 2..8,
            onValueChange = { onUpdate(prefs.copy(memorableWords = it), false) },
            onValueChangeFinished = { onUpdate(prefs, true) },
        )
        Text(
            text = stringResource(R.string.gen_monica_separator_label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("-" to "-", "_" to "_", "." to ".", " " to spaceLabel, "" to noneLabel).forEach { (sep, label) ->
                VetraFilterPill(
                    label = label,
                    selected = prefs.memorableSeparator == sep,
                    onClick = { onUpdate(prefs.copy(memorableSeparator = sep), true) },
                )
            }
        }
        MonicaGeneratorToggleRow(
            badge = "Aa",
            title = stringResource(R.string.gen_capitalize),
            checked = prefs.memorableCapitalize,
            onCheckedChange = { onUpdate(prefs.copy(memorableCapitalize = it), true) },
        )
        MonicaGeneratorToggleRow(
            badge = "09",
            title = stringResource(R.string.gen_include_number),
            checked = prefs.memorableIncludeDigits,
            onCheckedChange = { onUpdate(prefs.copy(memorableIncludeDigits = it), true) },
        )
        MonicaGeneratorToggleRow(
            badge = "#!",
            title = stringResource(R.string.gen_monica_include_symbol),
            checked = prefs.memorableIncludeSymbol,
            onCheckedChange = { onUpdate(prefs.copy(memorableIncludeSymbol = it), true) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PassphraseParametersSection(
    prefs: GeneratorPrefsState,
    onUpdate: (GeneratorPrefsState, Boolean) -> Unit,
) {
    val spaceLabel = stringResource(R.string.gen_sep_space)
    MonicaGeneratorGroupCard(title = stringResource(R.string.generator_settings_passphrase)) {
        MonicaIntegerSliderWithInput(
            label = stringResource(R.string.gen_words_count, prefs.phraseWords),
            value = prefs.phraseWords,
            valueRange = 1..20,
            onValueChange = { onUpdate(prefs.copy(phraseWords = it), false) },
            onValueChangeFinished = { onUpdate(prefs, true) },
        )
        Text(
            text = stringResource(R.string.gen_monica_separator_label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("-" to "-", "_" to "_", "." to ".", " " to spaceLabel).forEach { (sep, label) ->
                VetraFilterPill(
                    label = label,
                    selected = prefs.phraseSeparator == sep,
                    onClick = { onUpdate(prefs.copy(phraseSeparator = sep), true) },
                )
            }
        }
        OutlinedTextField(
            value = prefs.phraseSeparator,
            onValueChange = { onUpdate(prefs.copy(phraseSeparator = it.take(4)), true) },
            label = { Text(stringResource(R.string.gen_monica_custom_separator_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = prefs.phraseFixedWord,
            onValueChange = { onUpdate(prefs.copy(phraseFixedWord = it.take(24)), true) },
            label = { Text(stringResource(R.string.gen_monica_fixed_word_label)) },
            placeholder = { Text(stringResource(R.string.gen_monica_fixed_word_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        MonicaGeneratorToggleRow(
            badge = "Aa",
            title = stringResource(R.string.gen_capitalize),
            checked = prefs.phraseCapitalize,
            onCheckedChange = { onUpdate(prefs.copy(phraseCapitalize = it), true) },
        )
        MonicaGeneratorToggleRow(
            badge = "09",
            title = stringResource(R.string.gen_include_number),
            checked = prefs.phraseIncludeNumber,
            onCheckedChange = { onUpdate(prefs.copy(phraseIncludeNumber = it), true) },
        )
    }
}

@Composable
internal fun PinParametersSection(
    prefs: GeneratorPrefsState,
    onUpdate: (GeneratorPrefsState, Boolean) -> Unit,
) {
    MonicaGeneratorGroupCard(title = stringResource(R.string.generator_settings_pin)) {
        MonicaIntegerSliderWithInput(
            label = stringResource(R.string.gen_length, prefs.pinLength),
            value = prefs.pinLength,
            valueRange = 4..16,
            onValueChange = { onUpdate(prefs.copy(pinLength = it), false) },
            onValueChangeFinished = { onUpdate(prefs, true) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UsernameAliasParametersSection(
    prefs: GeneratorPrefsState,
    onUpdate: (GeneratorPrefsState, Boolean) -> Unit,
) {
    MonicaGeneratorGroupCard(title = stringResource(R.string.gen_monica_settings_username_alias)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            VetraFilterPill(
                label = stringResource(R.string.gen_monica_submode_username),
                selected = prefs.aliasSubMode == UsernameAliasSubMode.RANDOM_USERNAME,
                onClick = { onUpdate(prefs.copy(aliasSubMode = UsernameAliasSubMode.RANDOM_USERNAME), true) },
            )
            VetraFilterPill(
                label = stringResource(R.string.gen_monica_submode_email_alias),
                selected = prefs.aliasSubMode == UsernameAliasSubMode.EMAIL_PLUS_ALIAS,
                onClick = { onUpdate(prefs.copy(aliasSubMode = UsernameAliasSubMode.EMAIL_PLUS_ALIAS), true) },
            )
        }
        if (prefs.aliasSubMode == UsernameAliasSubMode.RANDOM_USERNAME) {
            MonicaIntegerSliderWithInput(
                label = stringResource(R.string.gen_length, prefs.usernameLength),
                value = prefs.usernameLength,
                valueRange = 4..32,
                onValueChange = { onUpdate(prefs.copy(usernameLength = it), false) },
                onValueChangeFinished = { onUpdate(prefs, true) },
            )
            OutlinedTextField(
                value = prefs.usernamePrefix,
                onValueChange = { onUpdate(prefs.copy(usernamePrefix = it.take(16)), true) },
                label = { Text(stringResource(R.string.gen_monica_username_prefix_label)) },
                placeholder = { Text(stringResource(R.string.gen_monica_username_prefix_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            MonicaGeneratorToggleRow(
                badge = "09",
                title = stringResource(R.string.generator_digits),
                checked = prefs.usernameIncludeDigits,
                onCheckedChange = { onUpdate(prefs.copy(usernameIncludeDigits = it), true) },
            )
            MonicaGeneratorToggleRow(
                badge = "Aa",
                title = stringResource(R.string.gen_capitalize),
                checked = prefs.usernameCapitalize,
                onCheckedChange = { onUpdate(prefs.copy(usernameCapitalize = it), true) },
            )
        } else {
            OutlinedTextField(
                value = prefs.aliasBaseEmail,
                onValueChange = { onUpdate(prefs.copy(aliasBaseEmail = it.take(96)), true) },
                label = { Text(stringResource(R.string.gen_monica_base_email_label)) },
                placeholder = { Text(stringResource(R.string.gen_monica_base_email_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            MonicaIntegerSliderWithInput(
                label = stringResource(R.string.gen_monica_alias_tag_length, prefs.aliasTagLength),
                value = prefs.aliasTagLength,
                valueRange = 4..16,
                onValueChange = { onUpdate(prefs.copy(aliasTagLength = it), false) },
                onValueChangeFinished = { onUpdate(prefs, true) },
            )
            Text(
                text = stringResource(R.string.gen_monica_alias_local_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SshKeyParametersSection(
    prefs: GeneratorPrefsState,
    isGenerating: Boolean,
    sshOutput: LocalSshKeyPairOutput?,
    isScreenRecordingActive: Boolean,
    onSelectAlgorithm: (SshKeyAlgorithm) -> Unit,
    onCopyBlock: (String, String) -> Unit,
) {
    val publicKeyLabel = stringResource(R.string.generator_ssh_public_key)
    val fingerprintLabel = stringResource(R.string.gen_monica_ssh_fingerprint_label)
    val privateKeyLabel = stringResource(R.string.generator_ssh_private_key)

    MonicaGeneratorGroupCard(title = stringResource(R.string.generator_settings_ssh_key)) {
        Text(
            text = stringResource(R.string.gen_monica_ssh_key_type_label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SshKeyAlgorithm.entries.forEach { algo ->
                VetraFilterPill(
                    label = stringResource(algo.labelRes),
                    selected = prefs.sshAlgorithm == algo,
                    onClick = { onSelectAlgorithm(algo) },
                )
            }
        }
        Text(
            text = stringResource(R.string.gen_monica_ssh_local_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (isGenerating) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(vertical = 8.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp)
                Text(
                    text = stringResource(R.string.gen_monica_ssh_generating, stringResource(prefs.sshAlgorithm.labelRes)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            sshOutput?.let { kp ->
                GeneratorCopyableKeyBlock(
                    title = publicKeyLabel,
                    value = kp.publicKeyOpenSsh,
                    onCopy = { onCopyBlock(publicKeyLabel, it) },
                )
                GeneratorCopyableKeyBlock(
                    title = fingerprintLabel,
                    value = kp.fingerprintSha256,
                    onCopy = { onCopyBlock(fingerprintLabel, it) },
                )
                GeneratorCopyableKeyBlock(
                    title = privateKeyLabel,
                    value = kp.privateKeyPem,
                    isMasked = isScreenRecordingActive,
                    onCopy = { onCopyBlock(privateKeyLabel, it) },
                )
            }
        }
    }
}
