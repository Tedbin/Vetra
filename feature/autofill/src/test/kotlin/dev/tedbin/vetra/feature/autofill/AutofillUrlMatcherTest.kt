package dev.tedbin.vetra.feature.autofill

import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutofillUrlMatcherTest {

    @Test
    fun matchesExactAndSubdomainWhileRejectingSuffixSpoof() {
        assertTrue(AutofillUrlMatcher.isDomainMatch("github.com", "https://github.com/login"))
        assertTrue(AutofillUrlMatcher.isDomainMatch("gist.github.com", "https://github.com"))
        assertFalse(AutofillUrlMatcher.isDomainMatch("evilgithub.com", "https://github.com"))
        assertFalse(AutofillUrlMatcher.isDomainMatch("github.com", "javascript:alert(1)"))
    }

    @Test
    fun detectsSelfPackageAndCapsMatchesAtTwelveForBinderLimit() {
        assertTrue(AutofillUrlMatcher.isSelfPackage("dev.tedbin.vetra", "dev.tedbin.vetra"))
        assertFalse(AutofillUrlMatcher.isSelfPackage("com.example.app", "dev.tedbin.vetra"))

        val entries = (1..25).map { idx ->
            EntrySummary(
                uuid = "e-$idx",
                groupUuid = "g-1",
                kind = EntryKind.Login,
                title = "Account $idx",
                subtitle = "user$idx",
                urls = listOf("https://accounts.example.com"),
                tags = emptyList(),
                isFavorite = false,
                hasTotp = false,
                hasPasskey = false,
                hasAttachments = false,
                iconKey = null,
                updatedAtEpochSec = 1_700_000_000L + idx,
            )
        }
        val matched = AutofillUrlMatcher.filterAndCapMatches(
            entries = entries,
            packageName = null,
            webDomain = "example.com",
            maxResults = 99,
        )
        assertEquals(AutofillUrlMatcher.MAX_AUTOFILL_DATASETS, matched.size)
    }

    @Test
    fun classifiesPasswordUsernameAndOtpFields() {
        assertEquals(
            AutofillFieldKind.PASSWORD,
            AutofillFieldClassifier.classifyHintsAndMetadata(
                autofillHints = null,
                hintText = "Enter password",
                idEntry = "et_pass",
                inputType = 0,
                htmlName = null,
                htmlType = "password",
            ),
        )
        assertEquals(
            AutofillFieldKind.OTP,
            AutofillFieldClassifier.classifyHintsAndMetadata(
                autofillHints = arrayOf("2faAppOTPCode"),
                hintText = null,
                idEntry = null,
                inputType = 0,
                htmlName = null,
                htmlType = null,
            ),
        )
    }
}
