package dev.tedbin.vetra.feature.dedup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

@Immutable
data class DedupUiState(
    val clusters: List<DuplicateCluster> = emptyList(),
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

sealed interface DedupEvent {
    data object Rescan : DedupEvent
    data class KeepPrimaryAndRecycleOthers(
        val clusterId: String,
        val primaryEntryUuid: String,
    ) : DedupEvent
}

@Composable
fun DedupPresenter(
    handle: VaultHandle,
    events: Flow<DedupEvent>,
    onPersistMutation: suspend () -> Unit = {},
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
): DedupUiState {
    var clusters by remember(handle) { mutableStateOf<List<DuplicateCluster>>(emptyList()) }
    var isBusy by remember(handle) { mutableStateOf(false) }
    var statusMessage by remember(handle) { mutableStateOf<String?>(null) }
    var errorMessage by remember(handle) { mutableStateOf<String?>(null) }
    var scanTick by remember(handle) { mutableStateOf(0) }

    LaunchedEffect(handle, scanTick) {
        if (handle.isLocked()) {
            clusters = emptyList()
            return@LaunchedEffect
        }
        runCatching {
            clusters = withContext(ioDispatcher) { VaultDedupAnalyzer.analyze(handle) }
            errorMessage = null
        }.onFailure { err ->
            errorMessage = err.message ?: "Deduplication scan failed"
        }
    }

    LaunchedEffect(handle, events) {
        events.collect { event ->
            when (event) {
                DedupEvent.Rescan -> scanTick += 1
                is DedupEvent.KeepPrimaryAndRecycleOthers -> {
                    val cluster = clusters.firstOrNull { it.id == event.clusterId } ?: return@collect
                    isBusy = true
                    runCatching {
                        val toRecycle = cluster.entries.filterNot { it.uuid == event.primaryEntryUuid }
                        withContext(ioDispatcher) {
                            toRecycle.forEach { entry ->
                                handle.deleteEntry(entry.uuid, permanent = false)
                            }
                        }
                        onPersistMutation()
                        statusMessage = "Moved ${toRecycle.size} duplicate(s) to Recycle Bin"
                        errorMessage = null
                        scanTick += 1
                    }.onFailure { err ->
                        errorMessage = err.message ?: "Failed to recycle duplicates"
                    }
                    isBusy = false
                }
            }
        }
    }

    return DedupUiState(
        clusters = clusters,
        isBusy = isBusy,
        statusMessage = statusMessage,
        errorMessage = errorMessage,
    )
}

@Composable
fun DedupScreen(
    state: DedupUiState,
    onEvent: (DedupEvent) -> Unit,
    onOpenEntry: (String) -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            OutlinedButton(onClick = onBackClick) { Text("Back") }
            OutlinedButton(
                enabled = !state.isBusy,
                onClick = { onEvent(DedupEvent.Rescan) },
            ) { Text("Rescan") }
        }
        Text(
            text = "Duplicates & Password Reuse",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        state.statusMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        state.errorMessage?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (state.clusters.isEmpty()) {
            Text("No duplicate entries or reused passwords detected.", style = MaterialTheme.typography.bodyMedium)
            return@Column
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(state.clusters, key = { it.id }) { cluster ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(cluster.label, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = if (cluster.reason == DuplicateReason.REUSED_PASSWORD) {
                                "Reused password across ${cluster.entries.size} accounts"
                            } else {
                                "Duplicate site + username (${cluster.entries.size} entries)"
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                        cluster.entries.forEach { entry ->
                            OutlinedButton(
                                onClick = { onOpenEntry(entry.uuid) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("${entry.title} — ${entry.subtitle}")
                            }
                        }
                        if (cluster.reason == DuplicateReason.SAME_SITE_AND_USERNAME && cluster.entries.size > 1) {
                            val newest = cluster.entries.first()
                            Button(
                                enabled = !state.isBusy,
                                onClick = {
                                    onEvent(
                                        DedupEvent.KeepPrimaryAndRecycleOthers(
                                            clusterId = cluster.id,
                                            primaryEntryUuid = newest.uuid,
                                        ),
                                    )
                                },
                            ) {
                                Text("Keep Newest & Recycle Others")
                            }
                        }
                    }
                }
            }
        }
    }
}
