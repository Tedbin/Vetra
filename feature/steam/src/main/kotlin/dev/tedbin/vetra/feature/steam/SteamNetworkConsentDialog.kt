package dev.tedbin.vetra.feature.steam

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource

sealed interface PendingSteamNetworkAction {
    val targetHost: String

    data object AlignTime : PendingSteamNetworkAction {
        override val targetHost: String = SteamTimeAligner.STEAM_API_HOST
    }

    data object RefreshConfirmations : PendingSteamNetworkAction {
        override val targetHost: String = SteamConfirmationsClient.STEAM_COMMUNITY_HOST
    }

    data class RespondConfirmation(
        val item: SteamConfirmationItem,
        val allow: Boolean,
    ) : PendingSteamNetworkAction {
        override val targetHost: String = SteamConfirmationsClient.STEAM_COMMUNITY_HOST
    }

    data class RespondBatchConfirmations(
        val items: List<SteamConfirmationItem>,
        val allow: Boolean,
    ) : PendingSteamNetworkAction {
        override val targetHost: String = SteamConfirmationsClient.STEAM_COMMUNITY_HOST
    }
}

@Composable
fun SteamNetworkConsentDialog(
    action: PendingSteamNetworkAction?,
    onDismiss: () -> Unit,
    onConfirm: (PendingSteamNetworkAction) -> Unit,
) {
    if (action == null) return

    val title = when (action) {
        PendingSteamNetworkAction.AlignTime -> stringResource(R.string.steam_consent_align_title)
        PendingSteamNetworkAction.RefreshConfirmations -> stringResource(R.string.steam_consent_conf_title)
        is PendingSteamNetworkAction.RespondConfirmation ->
            stringResource(if (action.allow) R.string.steam_consent_allow_title else R.string.steam_consent_reject_title)
        is PendingSteamNetworkAction.RespondBatchConfirmations ->
            stringResource(
                if (action.allow) R.string.steam_consent_batch_allow_title else R.string.steam_consent_batch_reject_title,
                action.items.size,
            )
    }
    val message = when (action) {
        PendingSteamNetworkAction.AlignTime ->
            stringResource(R.string.steam_consent_align_body, action.targetHost)
        PendingSteamNetworkAction.RefreshConfirmations ->
            stringResource(R.string.steam_consent_conf_body, action.targetHost)
        is PendingSteamNetworkAction.RespondConfirmation ->
            stringResource(
                if (action.allow) R.string.steam_consent_allow_body else R.string.steam_consent_reject_body,
                action.item.headline,
                action.targetHost,
            )
        is PendingSteamNetworkAction.RespondBatchConfirmations ->
            stringResource(
                if (action.allow) R.string.steam_consent_batch_allow_body else R.string.steam_consent_batch_reject_body,
                action.items.size,
                action.targetHost,
            )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    onConfirm(action)
                },
            ) {
                Text(stringResource(R.string.steam_consent_confirm), maxLines = 1)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.steam_cancel), maxLines = 1)
            }
        },
    )
}
