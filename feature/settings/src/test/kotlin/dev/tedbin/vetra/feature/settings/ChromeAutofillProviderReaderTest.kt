package dev.tedbin.vetra.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChromeAutofillProviderReaderTest {

    @Test
    fun parsesChrome137ThirdPartyAutofillStateBitCorrectly() {
        assertEquals(
            ChromeThirdPartyAutofillStatus.ENABLED,
            ChromeAutofillProviderReader.parseThirdPartyState(1),
        )
        assertEquals(
            ChromeThirdPartyAutofillStatus.DISABLED,
            ChromeAutofillProviderReader.parseThirdPartyState(0),
        )
        assertEquals(
            ChromeThirdPartyAutofillStatus.UNAVAILABLE,
            ChromeAutofillProviderReader.parseThirdPartyState(null),
        )
        assertEquals(
            ChromeThirdPartyAutofillStatus.UNAVAILABLE,
            ChromeAutofillProviderReader.parseThirdPartyState(2),
        )
    }

    @Test
    fun buildsExpectedContentProviderUriForChromeChannels() {
        assertEquals(
            "content://com.android.chrome.AutofillThirdPartyModeContentProvider/autofill_third_party_mode",
            ChromeAutofillProviderReader.buildProviderUriString("com.android.chrome"),
        )
        assertTrue("com.android.chrome" in ChromeAutofillProviderReader.CHROME_PACKAGES)
        assertTrue("com.chrome.beta" in ChromeAutofillProviderReader.CHROME_PACKAGES)
        assertTrue("org.cromite.cromite" in ChromeAutofillProviderReader.CHROME_PACKAGES)
    }
}
