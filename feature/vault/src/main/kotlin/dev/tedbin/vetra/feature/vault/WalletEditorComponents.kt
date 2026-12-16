package dev.tedbin.vetra.feature.vault

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraEmvChipVector
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.VetraTactileCardSurface
import java.util.Locale

private val EDITOR_FIELD_SHAPE = RoundedCornerShape(14.dp)

internal fun formatMonthYearExpiryInput(raw: String): String {
    val digits = raw.filter { it.isDigit() }.take(4)
    return when {
        digits.length <= 2 -> digits
        else -> "${digits.substring(0, 2)}/${digits.substring(2)}"
    }
}

internal fun resolveDocNumberHintRes(docType: String): Int {
    val norm = docType.trim().lowercase(Locale.ROOT)
    return when {
        "passport" in norm || "护照" in norm -> R.string.wallet_doc_number_hint_passport
        "driver" in norm || "license" in norm || "licence" in norm || "驾" in norm -> R.string.wallet_doc_number_hint_driver
        "social" in norm || "ssn" in norm || "社保" in norm -> R.string.wallet_doc_number_hint_ssn
        "id" in norm || "national" in norm || "identity" in norm || "身份" in norm -> R.string.wallet_doc_number_hint_id
        else -> R.string.wallet_doc_number_hint_other
    }
}

@Composable
internal fun BankCardEditorFacePreview(
    bank: String,
    brand: String,
    holder: String,
    expiry: String,
    groupedDigits: String,
    cardPhotoBytes: ByteArray?,
    isScreenRecordingActive: Boolean,
    enabled: Boolean,
    onCustomizeCardFace: (() -> Unit)?,
) {
    val digitsOnly = remember(groupedDigits) { groupedDigits.filter { it.isDigit() } }
    val networkBrand = remember(brand, digitsOnly) { detectCardBrand(brand, digitsOnly) }
    val maskedNumber = when {
        isScreenRecordingActive -> "•••• •••• •••• ••••"
        digitsOnly.length >= 4 -> "•••• •••• •••• ${digitsOnly.takeLast(4)}"
        else -> "•••• •••• •••• ••••"
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        VetraTactileCardSurface(
            gradientColors = listOf(networkBrand.startColor, networkBrand.endColor),
            cornerRadius = 18.dp,
            contentPadding = 16.dp,
            backgroundContent = if (cardPhotoBytes != null && cardPhotoBytes.isNotEmpty()) {
                { CardPhotoBackgroundLayer(photoBytes = cardPhotoBytes, isScreenRecordingActive = isScreenRecordingActive) }
            } else {
                null
            },
        ) {
            Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = bank.ifBlank { stringResource(R.string.wallet_card_face_preview) },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(shape = RoundedCornerShape(6.dp), color = Color.White.copy(alpha = 0.2f)) {
                        Text(
                            text = brand.ifBlank { networkBrand.displayName }.uppercase(Locale.ROOT),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    VetraEmvChipVector(width = 32.dp, height = 24.dp)
                    VetraForceLtr {
                        Text(
                            text = maskedNumber,
                            style = VetraSecretTypography.cardNumberMono,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text(
                        text = holder.ifBlank { stringResource(R.string.card_holder) },
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.86f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    VetraForceLtr {
                        Text(
                            text = expiry.ifBlank { "--/--" },
                            style = VetraSecretTypography.otpInline,
                            color = Color.White,
                        )
                    }
                }
            }
        }
        if (onCustomizeCardFace != null) {
            val desc = stringResource(R.string.wallet_customize_card_face_desc)
            FilledTonalButton(
                enabled = enabled,
                onClick = onCustomizeCardFace,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = desc },
            ) {
                Icon(VetraIcons.Palette, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.wallet_customize_card_face), modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BankCardTypeDropdown(
    selectedType: String,
    onSelectType: (String) -> Unit,
    enabled: Boolean,
) {
    val options = listOf(
        stringResource(R.string.wallet_card_type_debit),
        stringResource(R.string.wallet_card_type_credit),
        stringResource(R.string.wallet_card_type_prepaid),
        stringResource(R.string.wallet_card_type_other),
    )
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (enabled) expanded = !expanded },
    ) {
        OutlinedTextField(
            value = selectedType,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            singleLine = true,
            label = { Text(stringResource(R.string.wallet_card_type_label)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            shape = EDITOR_FIELD_SHAPE,
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = enabled),
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        onSelectType(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
internal fun BankCardCollapsibleBillingAddress(
    cardBilling: String,
    onCardBillingChange: (String) -> Unit,
    enabled: Boolean,
) {
    val initialLines = remember(cardBilling) {
        val raw = cardBilling.trim()
        if (raw.contains('\n')) raw.lines() else raw.split(',').map { it.trim() }
    }
    var expanded by remember { mutableStateOf(cardBilling.isNotBlank()) }
    var street by remember(cardBilling) { mutableStateOf(initialLines.getOrNull(0).orEmpty()) }
    var city by remember(cardBilling) { mutableStateOf(initialLines.getOrNull(1).orEmpty()) }
    var state by remember(cardBilling) { mutableStateOf(initialLines.getOrNull(2).orEmpty()) }
    var postal by remember(cardBilling) { mutableStateOf(initialLines.getOrNull(3).orEmpty()) }
    var country by remember(cardBilling) { mutableStateOf(initialLines.getOrNull(4).orEmpty()) }

    fun emitJoined() {
        val joined = listOf(street, city, state, postal, country)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
        onCardBillingChange(joined)
    }

    val focus = LocalFocusManager.current
    val nextOpts = KeyboardOptions(imeAction = ImeAction.Next)
    val nextActs = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) })
    val toggleDesc = stringResource(R.string.wallet_expand_billing_desc)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            shape = EDITOR_FIELD_SHAPE,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .semantics { contentDescription = toggleDesc }
                .clickable(enabled = enabled, role = Role.Button) { expanded = !expanded },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.wallet_billing_address_toggle),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Icon(
                    imageVector = if (expanded) VetraExtraIcons.ExpandLess else VetraExtraIcons.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = street,
                    onValueChange = { street = it; emitJoined() },
                    label = { Text(stringResource(R.string.wallet_billing_street)) },
                    singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
                    shape = EDITOR_FIELD_SHAPE, modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = city,
                        onValueChange = { city = it; emitJoined() },
                        label = { Text(stringResource(R.string.wallet_billing_city)) },
                        singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
                        shape = EDITOR_FIELD_SHAPE, modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
                    )
                    OutlinedTextField(
                        value = state,
                        onValueChange = { state = it; emitJoined() },
                        label = { Text(stringResource(R.string.wallet_billing_state)) },
                        singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
                        shape = EDITOR_FIELD_SHAPE, modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = postal,
                        onValueChange = { postal = it; emitJoined() },
                        label = { Text(stringResource(R.string.wallet_billing_postal)) },
                        singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
                        shape = EDITOR_FIELD_SHAPE, modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
                    )
                    OutlinedTextField(
                        value = country,
                        onValueChange = { country = it; emitJoined() },
                        label = { Text(stringResource(R.string.wallet_billing_country)) },
                        singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
                        shape = EDITOR_FIELD_SHAPE, modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IdentityDocTypeDropdown(
    docType: String,
    onDocTypeChange: (String) -> Unit,
    enabled: Boolean,
) {
    val presets = listOf(
        stringResource(R.string.wallet_doc_type_id_card),
        stringResource(R.string.wallet_doc_type_passport),
        stringResource(R.string.wallet_doc_type_driver_license),
        stringResource(R.string.wallet_doc_type_social_security),
        stringResource(R.string.wallet_doc_type_other),
    )
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (enabled) expanded = !expanded },
    ) {
        OutlinedTextField(
            value = docType,
            onValueChange = onDocTypeChange,
            enabled = enabled,
            singleLine = true,
            label = { Text(stringResource(R.string.id_doc_type)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            shape = EDITOR_FIELD_SHAPE,
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable, enabled = enabled)
                .bringIntoViewOnFocus(),
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            presets.forEach { preset ->
                DropdownMenuItem(
                    text = { Text(preset) },
                    onClick = {
                        onDocTypeChange(preset)
                        expanded = false
                    },
                )
            }
        }
    }
}
