package dev.tedbin.vetra.feature.autofill

import dev.tedbin.vetra.core.dalverifier.PublicSuffixGuard
import dev.tedbin.vetra.core.model.EntrySummary
import java.net.URI

/**
 * Pure `java.net.URI` URL & domain matcher for Autofill.
 *
 * Security & architecture invariants:
 * - Zero OkHttp or third-party network library dependency.
 * - Rejects `androidapp://` confusion in web host extraction (only `https`/`http` or bare hosts).
 * - Rejects public suffixes (e.g., `co.uk`, `github.io`) and suffix spoofing (`evilgithub.com`).
 * - Enforces unidirectional subdomain matching (`target == entryHost || target.endsWith(".$entryHost")`):
 *   a credential scoped to a specific subdomain (`corp.example.com`) is never auto-filled into
 *   its parent domain (`example.com`), and subdomain matching can be disabled via user preference.
 * - Enforces Binder 1MB safety cap by bounding returned datasets to [MAX_AUTOFILL_DATASETS].
 */
object AutofillUrlMatcher {
    const val MAX_AUTOFILL_DATASETS: Int = 12

    fun isSelfPackage(requestPackageName: String?, ownPackageName: String): Boolean =
        !requestPackageName.isNullOrBlank() && requestPackageName == ownPackageName

    fun isExcludedPackage(requestPackageName: String?, excludedPackages: Set<String>): Boolean {
        val pkg = requestPackageName?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        return excludedPackages.any { it.trim() == pkg }
    }

    fun extractNormalizedHost(rawUrlOrDomain: String?): String? {
        val raw = rawUrlOrDomain?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val candidate = if (raw.contains("://")) raw else "https://$raw"
        val uri = runCatching { URI(candidate) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase()
        if (scheme != "https" && scheme != "http") {
            return null
        }
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return null
        if (host.isEmpty() || host.contains(' ') || !host.contains('.')) return null
        if (host.all { it.isDigit() || it == '.' }) return null
        return host
    }

    fun isDomainMatch(
        targetDomain: String,
        entryUrl: String,
        allowSubdomains: Boolean = true,
    ): Boolean {
        val target = extractNormalizedHost(targetDomain) ?: return false
        val entryHost = extractNormalizedHost(entryUrl) ?: return false
        if (PublicSuffixGuard.isPublicSuffix(target) || PublicSuffixGuard.isPublicSuffix(entryHost)) {
            return false
        }
        if (target == entryHost) return true
        if (!allowSubdomains) return false
        // Strictly unidirectional: target subdomain may match entry's registered parent domain,
        // never allowing a parent domain to pull credentials scoped to a child subdomain.
        return target.endsWith(".$entryHost")
    }

    fun isAndroidAppMatch(packageName: String, entryUrl: String): Boolean {
        val trimmed = entryUrl.trim()
        if (!trimmed.startsWith("androidapp://", ignoreCase = true)) return false
        val pkg = trimmed.substring("androidapp://".length).substringBefore('/').trim()
        return pkg.equals(packageName, ignoreCase = false)
    }

    fun filterAndCapMatches(
        entries: List<EntrySummary>,
        packageName: String?,
        webDomain: String?,
        maxResults: Int = MAX_AUTOFILL_DATASETS,
        allowSubdomains: Boolean = true,
    ): List<EntrySummary> {
        val cap = maxResults.coerceIn(1, MAX_AUTOFILL_DATASETS)
        val normalizedDomain = extractNormalizedHost(webDomain)
            ?.takeUnless { PublicSuffixGuard.isPublicSuffix(it) }
        val pkg = packageName?.trim()?.takeIf { it.isNotEmpty() }
        if (normalizedDomain == null && pkg == null) return emptyList()

        return entries
            .asSequence()
            .filter { entry ->
                entry.urls.any { url ->
                    (normalizedDomain != null && isDomainMatch(normalizedDomain, url, allowSubdomains)) ||
                        (pkg != null && isAndroidAppMatch(pkg, url))
                }
            }
            .take(cap)
            .toList()
    }
}
