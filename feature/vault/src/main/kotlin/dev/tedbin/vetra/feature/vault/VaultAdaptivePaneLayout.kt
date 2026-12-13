package dev.tedbin.vetra.feature.vault

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled

@Composable
fun VaultAdaptivePaneLayout(
    hasDetail: Boolean,
    listPane: @Composable (isTwoPane: Boolean) -> Unit,
    detailPane: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = isVetraReducedMotionEnabled
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isTwoPane = maxWidth >= 840.dp
        if (isTwoPane) {
            Row(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(0.42f).fillMaxHeight()) { listPane(true) }
                VerticalDivider(modifier = Modifier.fillMaxHeight().padding(vertical = 8.dp))
                Box(modifier = Modifier.weight(0.58f).fillMaxHeight()) { detailPane() }
            }
        } else {
            AnimatedContent(
                targetState = hasDetail,
                transitionSpec = {
                    val dur = if (reducedMotion) 0 else VetraMotionTokens.SHARED_AXIS_DURATION_MS
                    if (targetState) {
                        (slideInHorizontally(tween(dur)) { it / 6 } + fadeIn(tween(dur))) togetherWith
                            (slideOutHorizontally(tween(dur)) { -it / 8 } + fadeOut(tween(dur)))
                    } else {
                        (slideInHorizontally(tween(dur)) { -it / 6 } + fadeIn(tween(dur))) togetherWith
                            (slideOutHorizontally(tween(dur)) { it / 8 } + fadeOut(tween(dur)))
                    }
                },
                label = "vault_adaptive_pane",
            ) { showDetail ->
                if (showDetail) {
                    detailPane()
                } else {
                    listPane(false)
                }
            }
        }
    }
}
