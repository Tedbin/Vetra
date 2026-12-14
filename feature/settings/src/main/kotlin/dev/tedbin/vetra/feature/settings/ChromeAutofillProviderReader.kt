package dev.tedbin.vetra.feature.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraIconBadge
import dev.tedbin.vetra.core.designsystem.VetraSegmentedCard

enum class ChromeThirdPartyAutofillStatus {
    ENABLED,
    DISABLED,
    UNAVAILABLE,
}

@Immutable
data class ChromeAutofillDiagnostic(
    val packageName: String?,
    val status: ChromeThirdPartyAutofillStatus,
    val rawStateValue: Int? = null,
)

/**
 * Direct reader for Chrome 137+ `AutofillThirdPartyModeContentProvider` state bit (`0` = built-in
 * Chrome autofill, `1` = third-party autofill services enabled) and `ACTION_APPLICATION_PREFERENCES`
 * deep-link builder.
 */
object ChromeAutofillProviderReader {
    const val PROVIDER_AUTHORITY_SUFFIX = ".AutofillThirdPartyModeContentProvider"
    const val PROVIDER_PATH = "autofill_third_party_mode"
    const val COLUMN_STATE = "autofill_third_party_state"

    val CHROME_PACKAGES: List<String> = listOf(
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.chrome.canary",
        "org.cromite.cromite",
    )

    fun buildProviderUriString(packageName: String): String =
        "content://$packageName$PROVIDER_AUTHORITY_SUFFIX/$PROVIDER_PATH"

    fun parseThirdPartyState(rawValue: Int?): ChromeThirdPartyAutofillStatus = when (rawValue) {
        1 -> ChromeThirdPartyAutofillStatus.ENABLED
        0 -> ChromeThirdPartyAutofillStatus.DISABLED
        else -> ChromeThirdPartyAutofillStatus.UNAVAILABLE
    }

    fun buildChromeAutofillPreferencesIntent(packageName: String): Intent =
        Intent(Intent.ACTION_APPLICATION_PREFERENCES).apply {
            setPackage(packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun buildChromeAppDetailsFallbackIntent(packageName: String): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun inspectInstalledChromeAutofill(context: Context): ChromeAutofillDiagnostic {
        val pm = context.packageManager
        for (pkg in CHROME_PACKAGES) {
            val installed = runCatching { pm.getPackageInfo(pkg, 0) != null }.getOrDefault(false)
            if (!installed) continue
            val rawState = queryThirdPartyState(context, pkg)
            val status = parseThirdPartyState(rawState)
            if (status != ChromeThirdPartyAutofillStatus.UNAVAILABLE) {
                return ChromeAutofillDiagnostic(
                    packageName = pkg,
                    status = status,
                    rawStateValue = rawState,
                )
            }
        }
        return ChromeAutofillDiagnostic(
            packageName = null,
            status = ChromeThirdPartyAutofillStatus.UNAVAILABLE,
            rawStateValue = null,
        )
    }

    private fun queryThirdPartyState(context: Context, packageName: String): Int? = runCatching {
        val uri = Uri.parse(buildProviderUriString(packageName))
        context.contentResolver.query(uri, arrayOf(COLUMN_STATE), null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val colIdx = cursor.getColumnIndex(COLUMN_STATE).takeIf { it >= 0 } ?: 0
            if (cursor.isNull(colIdx)) null else cursor.getInt(colIdx)
        }
    }.getOrNull()
}

@Composable
internal fun ChromeThirdPartyAutofillGuideCard(
    chromePackageName: String,
    onOpenChromePreferences: () -> Unit,
    modifier: Modifier = Modifier,
) {
    VetraSegmentedCard(index = 0, count = 1, modifier = modifier) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VetraIconBadge(icon = VetraActionIcons.Warning)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Chrome 137+ 第三方自动填充未开启",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = "检测到 $chromePackageName 仍使用内置填充（状态位 0），请前往浏览器设置切换为「使用第三方自动填充服务」。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = onOpenChromePreferences,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("直达 Chrome 自动填充设置")
            }
        }
    }
}
