package dev.tedbin.vetra.core.iconloader

/**
 * Local installed icon pack + optional Favicon loader (network-allowlisted module).
 */
interface IconLoader {
    suspend fun resolveIconUri(domainOrPackage: String): String?
}
