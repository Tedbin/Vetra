package dev.tedbin.vetra.feature.autofill

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutofillUrlMatcherM5DTest {

    @Test
    fun excludedPackagesAreRejected() {
        val excluded = setOf("com.bank.sensitive", "org.example.internal")
        assertTrue(AutofillUrlMatcher.isExcludedPackage("com.bank.sensitive", excluded))
        assertTrue(AutofillUrlMatcher.isExcludedPackage(" org.example.internal ", excluded))
        assertFalse(AutofillUrlMatcher.isExcludedPackage("com.github.android", excluded))
        assertFalse(AutofillUrlMatcher.isExcludedPackage(null, excluded))
    }

    @Test
    fun subdomainMatchToggleControlsSubdomainInheritance() {
        assertTrue(AutofillUrlMatcher.isDomainMatch("login.github.com", "https://github.com", allowSubdomains = true))
        assertFalse(AutofillUrlMatcher.isDomainMatch("login.github.com", "https://github.com", allowSubdomains = false))
        assertTrue(AutofillUrlMatcher.isDomainMatch("github.com", "https://github.com", allowSubdomains = false))
        // Still strictly unidirectional even when enabled
        assertFalse(AutofillUrlMatcher.isDomainMatch("github.com", "https://corp.github.com", allowSubdomains = true))
    }
}
