package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

internal const val EXPIRY_OPTION_NEVER = 0
internal const val EXPIRY_OPTION_CUSTOM_DATE = -1

private val EXPIRY_ISO_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ISO_LOCAL_DATE.withZone(ZoneOffset.UTC)

internal fun formatExpiryDateIso(epochSec: Long): String =
    EXPIRY_ISO_FORMATTER.format(Instant.ofEpochSecond(epochSec))

/**
 * Resolves `(expires, expiryTimeEpochSec)` for saving an entry.
 * Ordinary logins default to `Never expires` (`expiryDaysOption == 0`, `customExpiryEpochSec == null`).
 */
internal fun resolveEntryExpiry(
    expiryDaysOption: Int,
    customExpiryEpochSec: Long?,
    nowEpochSec: Long = System.currentTimeMillis() / 1000L,
): Pair<Boolean, Long?> = when {
    expiryDaysOption == EXPIRY_OPTION_NEVER -> false to null
    expiryDaysOption == EXPIRY_OPTION_CUSTOM_DATE && customExpiryEpochSec != null -> true to customExpiryEpochSec
    expiryDaysOption > 0 -> true to (nowEpochSec + expiryDaysOption.toLong() * 86_400L)
    else -> false to null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EntryExpiryPickerDialog(
    initialExpiryEpochSec: Long?,
    onSelectDateEpochSec: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptics = rememberVetraHaptics()
    val defaultMillis = initialExpiryEpochSec?.times(1000L)
        ?: (System.currentTimeMillis() + 30L * 86_400_000L)
    val pickerState = rememberDatePickerState(initialSelectedDateMillis = defaultMillis)

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val millis = pickerState.selectedDateMillis
                    if (millis != null) {
                        haptics.confirm()
                        onSelectDateEpochSec(millis / 1000L)
                    }
                    onDismiss()
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.edit_expiry_picker_confirm))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.edit_cancel))
            }
        },
    ) {
        DatePicker(state = pickerState)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EntryExpirySelectorRow(
    expiryDaysOption: Int,
    onSelectExpiryDays: (Int) -> Unit,
    customExpiryEpochSec: Long? = null,
    onOpenCustomDatePicker: (() -> Unit)? = null,
) {
    val haptics = rememberVetraHaptics()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.edit_expiry_label), style = MaterialTheme.typography.labelMedium)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listOf(
                EXPIRY_OPTION_NEVER to R.string.edit_expiry_never,
                30 to R.string.edit_expiry_30d,
                90 to R.string.edit_expiry_90d,
                365 to R.string.edit_expiry_365d,
            ).forEach { (days, resId) ->
                FilterChip(
                    selected = expiryDaysOption == days,
                    onClick = { haptics.segmentTick(); onSelectExpiryDays(days) },
                    label = { Text(stringResource(resId)) },
                )
            }
            if (onOpenCustomDatePicker != null) {
                val customLabel = if (expiryDaysOption == EXPIRY_OPTION_CUSTOM_DATE && customExpiryEpochSec != null) {
                    stringResource(R.string.edit_expiry_custom_selected, formatExpiryDateIso(customExpiryEpochSec))
                } else {
                    stringResource(R.string.edit_expiry_custom_date)
                }
                FilterChip(
                    selected = expiryDaysOption == EXPIRY_OPTION_CUSTOM_DATE,
                    onClick = { haptics.segmentTick(); onOpenCustomDatePicker() },
                    label = { Text(customLabel) },
                )
            }
        }
    }
}
