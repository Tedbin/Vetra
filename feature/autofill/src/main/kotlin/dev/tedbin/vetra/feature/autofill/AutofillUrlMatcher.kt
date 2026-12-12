package dev.tedbin.vetra.feature.autofill

import dev.tedbin.vetra.core.model.EntrySummary
import java.net.URI

/**
 * Pure `java.net.URI` URL & domain matcher for Autofill.
 *
 * Security & architecture invariants:
 * - Zero OkHttp or third-party network library dependency.
 * - Rejects suffix spoofing (e.g. `evilgithub.com` never matches `github.com`).
 * - Enforces Binder 1MB safety cap by bounding returned datasets to [MAX_AUTOFILL_DATASETS].
 */
object AutofillUrlMatcher {
    const val MAX_AUTOFILL_DATASETS: Int = 12

    fun isSelfPackage(requestPackageName: String?, ownPackageName: String): Boolean =
        !requestPackageName.isNullOrBlank() && requestPackageName == ownPackageName

    fun extractNormalizedHost(rawUrlOrDomain: String?): String? {
        val raw = rawUrlOrDomain?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val candidate = if (raw.contains("://")) raw else "https://$raw"
        val uri = runCatching { URI(candidate) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase()
        if (scheme != null && scheme != "https" && scheme != "http" && scheme != "androidapp") {
            return null
        }
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return null
        return host.takeIf { it.isNotEmpty() && !it.contains(' ') }
    }

    fun isDomainMatch(targetDomain: String, entryUrl: String): Boolean {
        val target = extractNormalizedHost(targetDomain) ?: return false
        val entryHost = extractNormalizedHost(entryUrl) ?: return false
        if (target == entryHost) return true
        // Allow subdomain matching only on dot boundary, never suffix spoofing
        return target.endsWith(".$entryHost") || entryHost.endsWith(".$target")
    }

    fun isAndroidAppMatch(packageName: String, entryUrl: String): Boolean {
        val trimmed = entryUrl.trim()
        if (!trimmed.startsWith("androidapp://", ignoreCase = true)) return false
        val pkg = trimmed.removePrefix("androidapp://").substringBefore('/').trim()
        return pkg.equals(packageName, ignoreCase = false)
    }

    fun filterAndCapMatches(
        entries: List<EntrySummary>,
        packageName: String?,
        webDomain: String?,
        maxResults: Int = MAX_AUTOFILL_DATASETS,
    ): List<EntrySummary> {
        val cap = maxResults.coerceIn(1, MAX_AUTOFILL_DATASETS)
        val normalizedDomain = extractNormalizedHost(webDomain)
        val pkg = packageName?.trim()?.takeIf { it.isNotEmpty() }
        if (normalizedDomain == null && pkg == null) return emptyList()

        return entries
            .asSequence()
            .filter { entry ->
                entry.urls.any { url ->
                    (normalizedDomain != null && isDomainMatch(normalizedDomain, url)) ||
                        (pkg != null && isAndroidAppMatch(pkg, url))
                }
            }
            .take(cap)
            .toList()
    }
}
