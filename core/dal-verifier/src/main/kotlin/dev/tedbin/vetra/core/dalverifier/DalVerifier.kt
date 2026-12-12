package dev.tedbin.vetra.core.dalverifier

/**
 * Digital Asset Links (assetlinks.json) verifier (network-allowlisted module).
 * Full HTTPS verification logic lands in M3 alongside :feature:passkey-hardware.
 */
interface DalVerifier {
    suspend fun verifyPackageOrigin(rpId: String, packageName: String, certSha256: String): Boolean
}
