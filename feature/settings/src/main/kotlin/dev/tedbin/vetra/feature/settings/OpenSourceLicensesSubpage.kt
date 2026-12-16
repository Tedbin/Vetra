package dev.tedbin.vetra.feature.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraAmbientBackdrop
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraSegmentedCard
import dev.tedbin.vetra.core.designsystem.VetraSimpleGlassTopBar
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.designsystem.VetraTopBarTokens
import dev.tedbin.vetra.core.designsystem.rememberVetraGlassState
import dev.tedbin.vetra.core.designsystem.vetraGlassScrollSource

@Immutable
internal data class VetraOssDependency(
    val id: String,
    @param:StringRes val nameRes: Int,
    @param:StringRes val categoryRes: Int,
    @param:StringRes val licenseRes: Int,
    @param:StringRes val licenseTextRes: Int,
)

internal val VETRA_OSS_DEPENDENCIES: List<VetraOssDependency> = listOf(
    VetraOssDependency("compose", R.string.settings_oss_lib_compose, R.string.subpage_oss_cat_ui, R.string.settings_oss_license_apache2, R.string.subpage_oss_text_apache2),
    VetraOssDependency("kotlin", R.string.settings_oss_lib_kotlin, R.string.subpage_oss_cat_language, R.string.settings_oss_license_apache2, R.string.subpage_oss_text_apache2),
    VetraOssDependency("androidx", R.string.settings_oss_lib_androidx, R.string.subpage_oss_cat_android, R.string.settings_oss_license_apache2, R.string.subpage_oss_text_apache2),
    VetraOssDependency("argon2_rustcrypto", R.string.subpage_oss_lib_argon2_rustcrypto, R.string.subpage_oss_cat_crypto, R.string.subpage_oss_license_mit_apache2, R.string.subpage_oss_text_mit_apache2),
    VetraOssDependency("uniffi", R.string.subpage_oss_lib_uniffi, R.string.subpage_oss_cat_ffi, R.string.subpage_oss_license_mpl2, R.string.subpage_oss_text_mpl2),
    VetraOssDependency("jna", R.string.subpage_oss_lib_jna, R.string.subpage_oss_cat_ffi, R.string.subpage_oss_license_apache2_lgpl, R.string.subpage_oss_text_apache2_lgpl),
    VetraOssDependency("zxing_camerax", R.string.settings_oss_lib_zxing, R.string.subpage_oss_cat_qr, R.string.settings_oss_license_apache2, R.string.subpage_oss_text_apache2),
    VetraOssDependency("bouncycastle", R.string.settings_oss_lib_bouncycastle, R.string.subpage_oss_cat_crypto, R.string.settings_oss_license_mit, R.string.subpage_oss_text_mit),
    VetraOssDependency("molecule", R.string.subpage_oss_lib_molecule, R.string.subpage_oss_cat_architecture, R.string.settings_oss_license_apache2, R.string.subpage_oss_text_apache2),
    VetraOssDependency("monica", R.string.settings_oss_lib_monica, R.string.subpage_oss_cat_design, R.string.settings_oss_license_gpl3, R.string.subpage_oss_text_gpl3),
)

@Composable
internal fun OpenSourceLicensesSubpage(
    onBackClick: () -> Unit,
    glassState: VetraGlassState = rememberVetraGlassState(),
    modifier: Modifier = Modifier,
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedDependency by remember { mutableStateOf<VetraOssDependency?>(null) }

    BackHandler {
        if (selectedDependency != null) {
            selectedDependency = null
        } else {
            onBackClick()
        }
    }

    val density = LocalDensity.current
    val scrollState = rememberScrollState()
    val statusBarTop = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
    var measuredTopBarHeightPx by remember { mutableIntStateOf(0) }
    val topBarHeightDp = if (measuredTopBarHeightPx > 0) {
        with(density) { measuredTopBarHeightPx.toDp() }
    } else {
        statusBarTop + VetraTopBarTokens.ContentHeight * density.fontScale.coerceAtLeast(1f)
    }

    val resolvedEntries = VETRA_OSS_DEPENDENCIES.map { dep ->
        Triple(dep, stringResource(dep.nameRes), stringResource(dep.licenseRes))
    }
    val trimmedQuery = searchQuery.trim()
    val filteredEntries = remember(resolvedEntries, trimmedQuery) {
        if (trimmedQuery.isEmpty()) {
            resolvedEntries
        } else {
            resolvedEntries.filter { (_, name, license) ->
                name.contains(trimmedQuery, ignoreCase = true) || license.contains(trimmedQuery, ignoreCase = true)
            }
        }
    }

    val activeDetail = selectedDependency
    val topBarTitle = if (activeDetail != null) {
        stringResource(R.string.subpage_oss_detail_title)
    } else {
        stringResource(R.string.settings_oss_licenses_title)
    }

    VetraAmbientBackdrop(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .vetraGlassScrollSource(glassState)
                    .imePadding()
                    .verticalScroll(scrollState)
                    .padding(horizontal = VetraM3eTokens.ListHorizontalPadding),
                verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.SectionVerticalSpacing),
            ) {
                Spacer(modifier = Modifier.height(topBarHeightDp + 4.dp))

                if (activeDetail != null) {
                    VetraSegmentedCard(index = 0, count = 1) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(stringResource(activeDetail.nameRes), style = MaterialTheme.typography.titleMedium)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                VetraStatusPill(
                                    text = stringResource(activeDetail.licenseRes),
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                VetraStatusPill(
                                    text = stringResource(activeDetail.categoryRes),
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = stringResource(activeDetail.licenseTextRes),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    Text(
                        text = stringResource(R.string.settings_oss_licenses_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text(stringResource(R.string.subpage_oss_search_hint)) },
                        leadingIcon = { Icon(VetraIcons.Search, contentDescription = null, modifier = Modifier.size(VetraIconSize.InlineStatus)) },
                        trailingIcon = if (searchQuery.isNotEmpty()) {
                            {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(
                                        imageVector = VetraIcons.Close,
                                        contentDescription = stringResource(R.string.subpage_oss_search_clear),
                                        modifier = Modifier.size(VetraIconSize.InlineStatus),
                                    )
                                }
                            }
                        } else null,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (filteredEntries.isEmpty()) {
                        Text(
                            text = stringResource(R.string.subpage_oss_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
                            filteredEntries.forEachIndexed { idx, (dep, name, license) ->
                                VetraSegmentedCard(
                                    index = idx,
                                    count = filteredEntries.size,
                                    onClick = { selectedDependency = dep },
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                text = stringResource(dep.categoryRes),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        VetraStatusPill(
                                            text = license,
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Icon(
                                            imageVector = VetraIcons.ChevronRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(VetraIconSize.InlineStatus),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.navigationBarsPadding().height(20.dp))
            }

            VetraSimpleGlassTopBar(
                glassState = glassState,
                title = topBarTitle,
                scrolled = scrollState.value > 0,
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (selectedDependency != null) selectedDependency = null else onBackClick()
                        },
                    ) {
                        Icon(
                            imageVector = VetraIcons.Back,
                            contentDescription = stringResource(R.string.settings_back),
                            modifier = Modifier.size(VetraIconSize.Action),
                        )
                    }
                },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .onSizeChanged { measuredTopBarHeightPx = it.height },
            )
        }
    }
}
