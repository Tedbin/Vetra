package dev.tedbin.vetra.feature.autofill

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraTheme

/**
 * Lightweight modal picker / unlock host for Autofill authentication datasets.
 * Protected with `FLAG_SECURE` and `IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS`.
 */
class AutofillPickerActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        super.onCreate(savedInstanceState)
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS

        val targetDomain = intent.getStringExtra(EXTRA_WEB_DOMAIN)
            ?: intent.getStringExtra(EXTRA_PACKAGE_NAME)
            ?: "Requested App"

        setContent {
            VetraTheme {
                Surface {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "Vetra Autofill",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = "Unlock your vault to fill credentials for $targetDomain.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Button(
                            onClick = {
                                val launchIntent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                }
                                if (launchIntent != null) {
                                    startActivity(launchIntent)
                                }
                                setResult(RESULT_CANCELED)
                                finish()
                            },
                        ) {
                            Text("Open Vetra to Unlock")
                        }
                        OutlinedButton(
                            onClick = {
                                setResult(RESULT_CANCELED)
                                finish()
                            },
                        ) {
                            Text("Cancel")
                        }
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_PACKAGE_NAME = "vetra.autofill.extra.PACKAGE_NAME"
        const val EXTRA_WEB_DOMAIN = "vetra.autofill.extra.WEB_DOMAIN"
    }
}
