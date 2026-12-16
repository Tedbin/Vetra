package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraFilterPill

internal enum class SheetGeneratorMode(val labelRes: Int) {
    PASSWORD(R.string.gen_monica_sheet_mode_password),
    PASSPHRASE(R.string.gen_monica_sheet_mode_passphrase),
    PIN(R.string.gen_monica_sheet_mode_pin),
    USERNAME_ALIAS(R.string.gen_monica_sheet_mode_alias),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GeneratorSheetModeControls(
    sheetMode: SheetGeneratorMode,
    prefs: GeneratorPrefsState,
    onUpdatePrefs: (GeneratorPrefsState, Boolean) -> Unit,
) {
    when (sheetMode) {
        SheetGeneratorMode.PASSWORD -> {
            MonicaIntegerSliderWithInput(
                label = stringResource(R.string.gen_length, prefs.pwLength),
                value = prefs.pwLength,
                valueRange = 4..128,
                onValueChange = { onUpdatePrefs(prefs.copy(pwLength = it), false) },
                onValueChangeFinished = { onUpdatePrefs(prefs, true) },
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MonicaGeneratorToggleRow(
                    badge = "AZ",
                    title = stringResource(R.string.gen_monica_toggle_upper),
                    checked = prefs.pwUpper,
                    onCheckedChange = { next ->
                        if (next || prefs.pwLower || prefs.pwDigits || prefs.pwSymbols) {
                            onUpdatePrefs(prefs.copy(pwUpper = next), true)
                        }
                    },
                )
                MonicaGeneratorToggleRow(
                    badge = "az",
                    title = stringResource(R.string.gen_monica_toggle_lower),
                    checked = prefs.pwLower,
                    onCheckedChange = { next ->
                        if (next || prefs.pwUpper || prefs.pwDigits || prefs.pwSymbols) {
                            onUpdatePrefs(prefs.copy(pwLower = next), true)
                        }
                    },
                )
                MonicaGeneratorToggleRow(
                    badge = "09",
                    title = stringResource(R.string.gen_monica_toggle_digits),
                    checked = prefs.pwDigits,
                    onCheckedChange = { next ->
                        if (next || prefs.pwUpper || prefs.pwLower || prefs.pwSymbols) {
                            onUpdatePrefs(prefs.copy(pwDigits = next), true)
                        }
                    },
                )
                MonicaGeneratorToggleRow(
                    badge = "#!",
                    title = stringResource(R.string.gen_monica_toggle_symbols),
                    checked = prefs.pwSymbols,
                    onCheckedChange = { next ->
                        if (next || prefs.pwUpper || prefs.pwLower || prefs.pwDigits) {
                            onUpdatePrefs(prefs.copy(pwSymbols = next), true)
                        }
                    },
                )
                MonicaGeneratorToggleRow(
                    badge = "0O",
                    title = stringResource(R.string.gen_monica_exclude_similar),
                    checked = prefs.pwExcludeSimilar,
                    onCheckedChange = { onUpdatePrefs(prefs.copy(pwExcludeSimilar = it), true) },
                )
                MonicaGeneratorToggleRow(
                    badge = "{}",
                    title = stringResource(R.string.gen_monica_exclude_ambiguous_chars),
                    checked = prefs.pwExcludeAmbiguous,
                    enabled = prefs.pwSymbols,
                    onCheckedChange = { onUpdatePrefs(prefs.copy(pwExcludeAmbiguous = it), true) },
                )
            }
            MonicaIntegerSliderWithInput(
                label = stringResource(R.string.generator_min_digits),
                value = prefs.pwMinDigits,
                valueRange = 0..12,
                enabled = prefs.pwDigits,
                onValueChange = { onUpdatePrefs(prefs.copy(pwMinDigits = it), false) },
                onValueChangeFinished = { onUpdatePrefs(prefs, true) },
            )
            MonicaIntegerSliderWithInput(
                label = stringResource(R.string.generator_min_symbols),
                value = prefs.pwMinSymbols,
                valueRange = 0..12,
                enabled = prefs.pwSymbols,
                onValueChange = { onUpdatePrefs(prefs.copy(pwMinSymbols = it), false) },
                onValueChangeFinished = { onUpdatePrefs(prefs, true) },
            )
        }

        SheetGeneratorMode.PASSPHRASE -> {
            val spaceLabel = stringResource(R.string.gen_sep_space)
            MonicaIntegerSliderWithInput(
                label = stringResource(R.string.gen_words_count, prefs.phraseWords),
                value = prefs.phraseWords,
                valueRange = 1..20,
                onValueChange = { onUpdatePrefs(prefs.copy(phraseWords = it), false) },
                onValueChangeFinished = { onUpdatePrefs(prefs, true) },
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("-" to "-", "_" to "_", "." to ".", " " to spaceLabel).forEach { (sep, label) ->
                    VetraFilterPill(
                        label = label,
                        selected = prefs.phraseSeparator == sep,
                        onClick = { onUpdatePrefs(prefs.copy(phraseSeparator = sep), true) },
                    )
                }
            }
            MonicaGeneratorToggleRow(
                badge = "Aa",
                title = stringResource(R.string.gen_capitalize),
                checked = prefs.phraseCapitalize,
                onCheckedChange = { onUpdatePrefs(prefs.copy(phraseCapitalize = it), true) },
            )
            MonicaGeneratorToggleRow(
                badge = "09",
                title = stringResource(R.string.gen_include_number),
                checked = prefs.phraseIncludeNumber,
                onCheckedChange = { onUpdatePrefs(prefs.copy(phraseIncludeNumber = it), true) },
            )
        }

        SheetGeneratorMode.PIN -> {
            MonicaIntegerSliderWithInput(
                label = stringResource(R.string.gen_length, prefs.pinLength),
                value = prefs.pinLength,
                valueRange = 4..16,
                onValueChange = { onUpdatePrefs(prefs.copy(pinLength = it), false) },
                onValueChangeFinished = { onUpdatePrefs(prefs, true) },
            )
        }

        SheetGeneratorMode.USERNAME_ALIAS -> {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                VetraFilterPill(
                    label = stringResource(R.string.gen_monica_submode_username),
                    selected = prefs.aliasSubMode == UsernameAliasSubMode.RANDOM_USERNAME,
                    onClick = { onUpdatePrefs(prefs.copy(aliasSubMode = UsernameAliasSubMode.RANDOM_USERNAME), true) },
                )
                VetraFilterPill(
                    label = stringResource(R.string.gen_monica_submode_email_alias),
                    selected = prefs.aliasSubMode == UsernameAliasSubMode.EMAIL_PLUS_ALIAS,
                    onClick = { onUpdatePrefs(prefs.copy(aliasSubMode = UsernameAliasSubMode.EMAIL_PLUS_ALIAS), true) },
                )
            }
            if (prefs.aliasSubMode == UsernameAliasSubMode.RANDOM_USERNAME) {
                MonicaIntegerSliderWithInput(
                    label = stringResource(R.string.gen_length, prefs.usernameLength),
                    value = prefs.usernameLength,
                    valueRange = 4..32,
                    onValueChange = { onUpdatePrefs(prefs.copy(usernameLength = it), false) },
                    onValueChangeFinished = { onUpdatePrefs(prefs, true) },
                )
                MonicaGeneratorToggleRow(
                    badge = "09",
                    title = stringResource(R.string.generator_digits),
                    checked = prefs.usernameIncludeDigits,
                    onCheckedChange = { onUpdatePrefs(prefs.copy(usernameIncludeDigits = it), true) },
                )
            } else {
                OutlinedTextField(
                    value = prefs.aliasBaseEmail,
                    onValueChange = { onUpdatePrefs(prefs.copy(aliasBaseEmail = it.take(96)), true) },
                    label = { Text(stringResource(R.string.gen_monica_base_email_label)) },
                    placeholder = { Text(stringResource(R.string.gen_monica_base_email_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                MonicaIntegerSliderWithInput(
                    label = stringResource(R.string.gen_monica_alias_tag_length, prefs.aliasTagLength),
                    value = prefs.aliasTagLength,
                    valueRange = 4..16,
                    onValueChange = { onUpdatePrefs(prefs.copy(aliasTagLength = it), false) },
                    onValueChangeFinished = { onUpdatePrefs(prefs, true) },
                )
            }
        }
    }
}
