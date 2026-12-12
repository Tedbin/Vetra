package dev.tedbin.vetra.feature.passkey

import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.nfc.Tag
import android.nfc.tech.IsoDep
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.provider.CallingAppInfo
import androidx.credentials.provider.ProviderCreateCredentialRequest
import androidx.credentials.provider.ProviderGetCredentialRequest
import dev.tedbin.vetra.core.model.PasskeyAssertionResult
import dev.tedbin.vetra.core.model.PasskeyRegistrationResult
import dev.tedbin.vetra.feature.passkeyhardware.Ctap2HardwareClient
import dev.tedbin.vetra.feature.passkeyhardware.Ctap2Protocol
import dev.tedbin.vetra.feature.passkeyhardware.Ctap2Transport
import dev.tedbin.vetra.feature.passkeyhardware.NfcIsoDepCtapTransport
import dev.tedbin.vetra.feature.passkeyhardware.UsbHidCtapTransport
import java.util.Base64

internal sealed interface HardwareFidoOutcome {
    data class CreateResponse(val responseJson: String) : HardwareFidoOutcome
    data class GetResponse(val responseJson: String) : HardwareFidoOutcome
    data class ProbeInfo(val summary: String) : HardwareFidoOutcome
}

/**
 * Blocking USB HID / NFC ISO-DEP CTAP2 hardware key execution helpers (always call on Dispatchers.IO).
 * Executes real CTAP2 `makeCredential`, `getAssertion`, and PIN Protocol 1 verification.
 */
internal object HardwareFidoProbe {

    private val b64UrlEncoder = Base64.getUrlEncoder().withoutPadding()
    private val b64UrlDecoder = Base64.getUrlDecoder()

    fun findFidoHidInterface(device: UsbDevice): UsbInterface? {
        for (i in 0 until device.interfaceCount) {
            val intf = device.getInterface(i)
            if (intf.interfaceClass == UsbConstants.USB_CLASS_HID) return intf
        }
        return null
    }

    fun <T> withUsbTransport(context: Context, device: UsbDevice, block: (Ctap2Transport) -> T): Result<T> = runCatching {
        val usbManager = context.getSystemService(UsbManager::class.java) ?: error("USB service unavailable")
        val hidInterface = findFidoHidInterface(device) ?: error("Device has no FIDO2 HID interface")
        var epIn: UsbEndpoint? = null
        var epOut: UsbEndpoint? = null
        for (i in 0 until hidInterface.endpointCount) {
            val ep = hidInterface.getEndpoint(i)
            if (ep.type == UsbConstants.USB_ENDPOINT_XFER_INT) {
                if (ep.direction == UsbConstants.USB_DIR_IN) epIn = ep
                if (ep.direction == UsbConstants.USB_DIR_OUT) epOut = ep
            }
        }
        if (epIn == null || epOut == null) error("FIDO2 HID endpoints unavailable")
        val conn = usbManager.openDevice(device) ?: error("Unable to open USB security key")
        try {
            conn.claimInterface(hidInterface, true)
            UsbHidCtapTransport(conn, epIn, epOut).use(block)
        } finally {
            runCatching { conn.releaseInterface(hidInterface) }
            runCatching { conn.close() }
        }
    }

    fun <T> withNfcTransport(tag: Tag, block: (Ctap2Transport) -> T): Result<T> = runCatching {
        val isoDep = IsoDep.get(tag) ?: error("Tag does not support ISO-DEP")
        NfcIsoDepCtapTransport(isoDep).use { transport ->
            transport.connectAndSelectFido2()
            block(transport)
        }
    }

    suspend fun runHardwareRequest(
        context: Context,
        mode: String,
        usbDevice: UsbDevice?,
        nfcTag: Tag?,
        providerCreateReq: ProviderCreateCredentialRequest?,
        providerGetReq: ProviderGetCredentialRequest?,
        fallbackCredentialIdB64Url: String?,
        pinChars: CharArray?,
        verifyOrigin: suspend (CallingAppInfo, String) -> ResolvedPasskeyOrigin,
    ): HardwareFidoOutcome {
        fun <T> onTransport(block: (Ctap2Transport) -> T): T = when {
            usbDevice != null -> withUsbTransport(context, usbDevice, block).getOrThrow()
            nfcTag != null -> withNfcTransport(nfcTag, block).getOrThrow()
            else -> error("No hardware transport available")
        }
        return when {
            mode == CredentialHardwareHostActivity.MODE_CREATE && providerCreateReq != null -> {
                val createReq = providerCreateReq.callingRequest as? CreatePublicKeyCredentialRequest
                    ?: error("Invalid hardware create request")
                val parsed = PasskeyWebAuthnBuilder.parseCreateRequest(createReq.requestJson)
                    ?: error("Malformed WebAuthn registration request")
                val resolved = verifyOrigin(providerCreateReq.callingAppInfo, parsed.rpId)
                if (resolved !is ResolvedPasskeyOrigin.Valid) {
                    error((resolved as ResolvedPasskeyOrigin.Rejected).reason)
                }
                val clientDataJson = PasskeyWebAuthnBuilder.buildClientDataJson("webauthn.create", parsed.challenge, resolved.origin)
                val clientDataHash = createReq.clientDataHash ?: PasskeyWebAuthnBuilder.sha256(clientDataJson)
                val responseJson = onTransport { transport ->
                    val reg = executeMakeCredential(
                        transport = transport,
                        clientDataHash = clientDataHash,
                        rpId = resolved.normalizedRpId,
                        rpName = parsed.rpName,
                        userId = parsed.userHandle,
                        userName = parsed.userName,
                        userDisplayName = parsed.userDisplayName,
                        excludeCredentialIdsB64Url = parsed.excludeCredentialIds,
                        pinChars = pinChars,
                    )
                    PasskeyWebAuthnBuilder.buildCreateRegistrationResponseJson(clientDataJson, reg)
                }
                HardwareFidoOutcome.CreateResponse(responseJson)
            }
            mode == CredentialHardwareHostActivity.MODE_ASSERT && providerGetReq != null -> {
                val option = providerGetReq.credentialOptions.filterIsInstance<GetPublicKeyCredentialOption>().firstOrNull()
                    ?: error("Invalid hardware get request")
                val parsed = PasskeyWebAuthnBuilder.parseGetRequest(option.requestJson)
                    ?: error("Malformed WebAuthn assertion request")
                val resolved = verifyOrigin(providerGetReq.callingAppInfo, parsed.rpId)
                if (resolved !is ResolvedPasskeyOrigin.Valid) {
                    error((resolved as ResolvedPasskeyOrigin.Rejected).reason)
                }
                val clientDataJson = PasskeyWebAuthnBuilder.buildClientDataJson("webauthn.get", parsed.challenge, resolved.origin)
                val clientDataHash = option.clientDataHash ?: PasskeyWebAuthnBuilder.sha256(clientDataJson)
                val responseJson = onTransport { transport ->
                    val (credId, assertion) = executeGetAssertion(
                        transport = transport,
                        rpId = resolved.normalizedRpId,
                        clientDataHash = clientDataHash,
                        allowCredentialIdsB64Url = parsed.allowCredentialIds,
                        fallbackCredentialIdB64Url = fallbackCredentialIdB64Url,
                        pinChars = pinChars,
                    )
                    PasskeyWebAuthnBuilder.buildGetAssertionResponseJson(credId, clientDataJson, assertion)
                }
                HardwareFidoOutcome.GetResponse(responseJson)
            }
            else -> {
                val info = onTransport { transport ->
                    val resp = transport.transceiveCtap2(Ctap2Protocol.buildGetInfoCommand())
                    "FIDO2 Key ready (status=${resp.status})"
                }
                HardwareFidoOutcome.ProbeInfo(info)
            }
        }
    }

    fun executeMakeCredential(
        transport: Ctap2Transport,
        clientDataHash: ByteArray,
        rpId: String,
        rpName: String,
        userId: ByteArray,
        userName: String,
        userDisplayName: String,
        excludeCredentialIdsB64Url: List<String> = emptyList(),
        pinChars: CharArray?,
    ): PasskeyRegistrationResult {
        val excludeIds = excludeCredentialIdsB64Url.mapNotNull { encoded ->
            runCatching {
                b64UrlDecoder.decode(encoded.trim().replace('+', '-').replace('/', '_').trimEnd('='))
            }.getOrNull()
        }
        val res = Ctap2HardwareClient(transport).makeCredential(
            clientDataHash = clientDataHash,
            rpId = rpId,
            rpName = rpName,
            userId = userId,
            userName = userName,
            userDisplayName = userDisplayName,
            excludeCredentialIds = excludeIds,
            pinChars = pinChars,
        )
        return PasskeyRegistrationResult(
            entryUuid = "",
            credentialIdB64Url = b64UrlEncoder.encodeToString(res.credentialId),
            authenticatorData = res.authenticatorData,
            attestationObject = res.attestationObjectCbor,
            cosePublicKey = ByteArray(0),
        )
    }

    fun executeGetAssertion(
        transport: Ctap2Transport,
        rpId: String,
        clientDataHash: ByteArray,
        allowCredentialIdsB64Url: List<String>,
        fallbackCredentialIdB64Url: String?,
        pinChars: CharArray?,
    ): Pair<String, PasskeyAssertionResult> {
        val allowIds = allowCredentialIdsB64Url.mapNotNull { encoded ->
            runCatching {
                b64UrlDecoder.decode(encoded.trim().replace('+', '-').replace('/', '_').trimEnd('='))
            }.getOrNull()
        }
        val res = Ctap2HardwareClient(transport).getAssertion(
            rpId = rpId,
            clientDataHash = clientDataHash,
            allowCredentialIds = allowIds,
            pinChars = pinChars,
        )
        val credIdB64 = res.credentialId?.let { b64UrlEncoder.encodeToString(it) }
            ?: fallbackCredentialIdB64Url
            ?: allowCredentialIdsB64Url.firstOrNull()
            ?: error("Hardware key did not return credentialId")
        val assertion = PasskeyAssertionResult(
            authenticatorData = res.authenticatorData,
            signature = res.signature,
            userHandle = res.userId,
        )
        return credIdB64 to assertion
    }
}
