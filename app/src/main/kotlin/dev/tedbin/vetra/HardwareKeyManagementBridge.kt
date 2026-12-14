package dev.tedbin.vetra

import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbManager
import android.nfc.NfcAdapter
import dev.tedbin.vetra.feature.passkey.HardwareKeyDeviceInfo
import dev.tedbin.vetra.feature.passkey.HardwareKeyManagementState
import dev.tedbin.vetra.feature.passkey.HardwarePinMode
import dev.tedbin.vetra.feature.passkey.HardwarePinPolicy
import dev.tedbin.vetra.feature.passkey.HardwareResidentCredentialSummary
import dev.tedbin.vetra.feature.passkeyhardware.CborCodec
import dev.tedbin.vetra.feature.passkeyhardware.CborValue
import dev.tedbin.vetra.feature.passkeyhardware.Ctap2ClientPinCrypto
import android.nfc.tech.IsoDep
import dev.tedbin.vetra.feature.passkeyhardware.Ctap2Extensions
import dev.tedbin.vetra.feature.passkeyhardware.Ctap2Protocol
import dev.tedbin.vetra.feature.passkeyhardware.NfcIsoDepCtapTransport
import dev.tedbin.vetra.feature.passkeyhardware.Ctap2Status
import dev.tedbin.vetra.feature.passkeyhardware.Ctap2Transport
import dev.tedbin.vetra.feature.passkeyhardware.HardwareTransportType
import dev.tedbin.vetra.feature.passkeyhardware.UsbHidCtapTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Arrays
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Active FIDO2/CTAP2 hardware security key management bridge connecting [PasskeyManagerScreen]
 * to `feature/passkey-hardware/` without modifying the passive Credential Provider flow.
 */
class HardwareKeyManagementBridge(private val appContext: Context) {
    private val _state = MutableStateFlow(HardwareKeyManagementState())
    val state: StateFlow<HardwareKeyManagementState> = _state.asStateFlow()

    suspend fun scanHardwareKey(transport: HardwareTransportType) {
        _state.update {
            it.copy(
                isScanning = true,
                activeTransport = transport,
                errorMessage = null,
                statusMessage = null,
            )
        }
        if (transport == HardwareTransportType.NFC) {
            val adapter = NfcAdapter.getDefaultAdapter(appContext)
            when {
                adapter == null -> _state.update {
                    it.copy(isScanning = false, errorMessage = "NFC hardware is not available on this device")
                }
                !adapter.isEnabled -> _state.update {
                    it.copy(isScanning = false, errorMessage = "Enable NFC in system settings and hold your security key near the device")
                }
                else -> _state.update {
                    it.copy(
                        isScanning = true,
                        activeTransport = HardwareTransportType.NFC,
                        statusMessage = "Hold your FIDO2 NFC security key to the back of the device to scan",
                        errorMessage = null,
                    )
                }
            }
            return
        }
        val result = withContext(Dispatchers.IO) {
            runCatching {
                withUsbCtapTransport { tx -> inspectDevice(tx) }
            }
        }
        result.onSuccess { info ->
            _state.update {
                it.copy(
                    isScanning = false,
                    deviceInfo = info,
                    statusMessage = "Connected (${info.transport.name}) · ${info.protocolVersions.joinToString(", ")}",
                    errorMessage = null,
                )
            }
        }.onFailure { err ->
            _state.update {
                it.copy(
                    isScanning = false,
                    errorMessage = err.message ?: "Unable to connect to hardware key",
                )
            }
        }
    }

    suspend fun scanNfcTag(isoDep: IsoDep) {
        _state.update { it.copy(isScanning = true, activeTransport = HardwareTransportType.NFC, errorMessage = null, statusMessage = null) }
        val res = withContext(Dispatchers.IO) {
            runCatching {
                NfcIsoDepCtapTransport(isoDep).use { tx ->
                    tx.connectAndSelectFido2()
                    inspectDevice(tx)
                }
            }
        }
        res.onSuccess { info ->
            _state.update { it.copy(isScanning = false, deviceInfo = info, statusMessage = "NFC hardware security key detected", errorMessage = null) }
        }.onFailure { err ->
            _state.update { it.copy(isScanning = false, errorMessage = err.message ?: "NFC hardware key scan failed") }
        }
    }

    suspend fun setPin(newPinChars: CharArray) {
        val copy = newPinChars.copyOf()
        Arrays.fill(newPinChars, '\u0000')
        try {
            val validation = HardwarePinPolicy.validate(HardwarePinMode.SET_PIN, null, copy, copy)
            if (validation != null) {
                _state.update { it.copy(errorMessage = "PIN validation failed: ${validation.name}") }
                return
            }
            _state.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    withUsbCtapTransport { tx ->
                        executeClientPinSetOrChange(tx, currentPin = null, newPin = copy)
                        inspectDevice(tx)
                    }
                }
            }
            res.onSuccess { updatedInfo ->
                _state.update {
                    it.copy(
                        isBusy = false,
                        deviceInfo = updatedInfo,
                        statusMessage = "Hardware key PIN set successfully",
                        errorMessage = null,
                    )
                }
            }.onFailure { err ->
                _state.update { it.copy(isBusy = false, errorMessage = err.message ?: "Set PIN failed") }
            }
        } finally {
            Arrays.fill(copy, '\u0000')
        }
    }

    suspend fun changePin(currentPinChars: CharArray, newPinChars: CharArray) {
        val curCopy = currentPinChars.copyOf()
        val newCopy = newPinChars.copyOf()
        Arrays.fill(currentPinChars, '\u0000')
        Arrays.fill(newPinChars, '\u0000')
        try {
            val validation = HardwarePinPolicy.validate(HardwarePinMode.CHANGE_PIN, curCopy, newCopy, newCopy)
            if (validation != null) {
                _state.update { it.copy(errorMessage = "PIN validation failed: ${validation.name}") }
                return
            }
            _state.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    withUsbCtapTransport { tx ->
                        executeClientPinSetOrChange(tx, currentPin = curCopy, newPin = newCopy)
                        inspectDevice(tx)
                    }
                }
            }
            res.onSuccess { updatedInfo ->
                _state.update {
                    it.copy(
                        isBusy = false,
                        deviceInfo = updatedInfo,
                        statusMessage = "Hardware key PIN updated successfully",
                        errorMessage = null,
                    )
                }
            }.onFailure { err ->
                _state.update { it.copy(isBusy = false, errorMessage = err.message ?: "Change PIN failed") }
            }
        } finally {
            Arrays.fill(curCopy, '\u0000')
            Arrays.fill(newCopy, '\u0000')
        }
    }

    suspend fun refreshResidentCredentials() {
        _state.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
        val res = withContext(Dispatchers.IO) {
            runCatching {
                withUsbCtapTransport { tx ->
                    val info = inspectDevice(tx)
                    if (!info.supportsResidentKey) {
                        error("Connected security key does not advertise resident key support")
                    }
                    val cmd = Ctap2Extensions.buildCredentialManagementCommand(
                        subCommand = Ctap2Extensions.SUBCMD_GET_CREDS_METADATA,
                    )
                    val resp = tx.transceiveCtap2(cmd)
                    when (resp.status) {
                        Ctap2Status.OK -> {
                            val meta = Ctap2Extensions.parseCredMgmtMetadata(resp)
                            val summaries = parseResidentSummaries(resp.payload)
                            Triple(info, summaries, "Refreshed (${meta.existingResidentCredentialsCount} resident / ${meta.maxPossibleRemainingResidentCredentialsCount} remaining)")
                        }
                        Ctap2Status.PIN_REQUIRED, Ctap2Status.PIN_AUTH_INVALID ->
                            error("Authenticator requires PIN verification before listing resident credentials")
                        else -> Triple(info, emptyList(), "Refreshed (0 resident credentials)")
                    }
                }
            }
        }
        res.onSuccess { (info, creds, msg) ->
            _state.update {
                it.copy(
                    isBusy = false,
                    deviceInfo = info,
                    residentCredentials = creds,
                    statusMessage = msg,
                )
            }
        }.onFailure { err ->
            _state.update { it.copy(isBusy = false, errorMessage = err.message ?: "Refresh failed") }
        }
    }

    private fun <T> withUsbCtapTransport(block: (Ctap2Transport) -> T): T {
        val usbManager = appContext.getSystemService(UsbManager::class.java)
            ?: error("USB host service unavailable")
        val fidoDevice = usbManager.deviceList.values.firstOrNull { dev ->
            (0 until dev.interfaceCount).any { idx ->
                dev.getInterface(idx).interfaceClass == UsbConstants.USB_CLASS_HID
            }
        } ?: error("No USB FIDO2 security key detected")
        if (!usbManager.hasPermission(fidoDevice)) {
            error("USB permission required for ${fidoDevice.productName ?: "security key"}")
        }
        val intf = (0 until fidoDevice.interfaceCount)
            .map { fidoDevice.getInterface(it) }
            .first { it.interfaceClass == UsbConstants.USB_CLASS_HID }
        var epIn = (0 until intf.endpointCount).map { intf.getEndpoint(it) }
            .firstOrNull { it.direction == UsbConstants.USB_DIR_IN }
            ?: error("USB HID IN endpoint missing")
        var epOut = (0 until intf.endpointCount).map { intf.getEndpoint(it) }
            .firstOrNull { it.direction == UsbConstants.USB_DIR_OUT }
            ?: error("USB HID OUT endpoint missing")
        val conn = usbManager.openDevice(fidoDevice) ?: error("Unable to open USB security key")
        check(conn.claimInterface(intf, true)) { "Unable to claim USB HID interface" }
        return try {
            UsbHidCtapTransport(conn, epIn, epOut).use { tx -> block(tx) }
        } finally {
            runCatching { conn.releaseInterface(intf) }
            runCatching { conn.close() }
        }
    }

    private fun inspectDevice(tx: Ctap2Transport): HardwareKeyDeviceInfo {
        val resp = tx.transceiveCtap2(byteArrayOf(Ctap2Protocol.CMD_GET_INFO))
        require(resp.status == Ctap2Status.OK) { "CTAP2 getInfo failed (${resp.status})" }
        val map = resp.payload as? CborValue.Map ?: error("Invalid getInfo CBOR payload")
        val versions = (map.findUnsignedKey(1) as? CborValue.Array)
            ?.items?.mapNotNull { (it as? CborValue.Text)?.value }.orEmpty()
        val aaguid = (map.findUnsignedKey(3) as? CborValue.Bytes)?.value
            ?.joinToString("") { "%02x".format(it) }.orEmpty()
        val options = map.findUnsignedKey(4) as? CborValue.Map
        val pinProtocols = (map.findUnsignedKey(6) as? CborValue.Array)
            ?.items?.mapNotNull { (it as? CborValue.Unsigned)?.value?.toInt() }.orEmpty()
        val fw = (map.findUnsignedKey(14) as? CborValue.Unsigned)?.value?.toString() ?: "—"
        val hasPin = (options?.findTextKey("clientPin") as? CborValue.Bool)?.value ?: false
        val retries = if (hasPin) queryPinRetries(tx) else null
        val caps = Ctap2Extensions.parseGetInfoCapabilities(resp)
        return HardwareKeyDeviceInfo(
            transport = tx.transportType,
            aaguidHex = aaguid,
            firmwareVersion = fw,
            protocolVersions = versions,
            pinProtocols = pinProtocols,
            pinRetriesRemaining = retries,
            hasClientPin = hasPin,
            supportsResidentKey = (options?.findTextKey("rk") as? CborValue.Bool)?.value ?: false,
            supportsUserVerification = (options?.findTextKey("uv") as? CborValue.Bool)?.value ?: false,
            supportsFido2 = versions.any { it.startsWith("FIDO_2_") },
            supportsHmacSecret = caps.supportsHmacSecret,
            supportsCredMgmt = caps.supportsCredMgmt,
        )
    }

    private fun queryPinRetries(tx: Ctap2Transport): Int? {
        val cmd = byteArrayOf(Ctap2Protocol.CMD_CLIENT_PIN) + CborCodec.encode(
            CborValue.Map(
                listOf(
                    CborValue.Unsigned(1) to CborValue.Unsigned(Ctap2Protocol.PIN_PROTOCOL_V1.toLong()),
                    CborValue.Unsigned(2) to CborValue.Unsigned(0x01L), // getRetries
                ),
            ),
        )
        val resp = tx.transceiveCtap2(cmd)
        if (resp.status != Ctap2Status.OK) return null
        val map = resp.payload as? CborValue.Map ?: return null
        return (map.findUnsignedKey(3) as? CborValue.Unsigned)?.value?.toInt()
    }

    private fun executeClientPinSetOrChange(
        tx: Ctap2Transport,
        currentPin: CharArray?,
        newPin: CharArray,
    ) {
        val kaCmd = byteArrayOf(Ctap2Protocol.CMD_CLIENT_PIN) + CborCodec.encode(
            CborValue.Map(
                listOf(
                    CborValue.Unsigned(1) to CborValue.Unsigned(Ctap2Protocol.PIN_PROTOCOL_V1.toLong()),
                    CborValue.Unsigned(2) to CborValue.Unsigned(Ctap2Protocol.PIN_SUBCMD_GET_KEY_AGREEMENT),
                ),
            ),
        )
        val kaResp = tx.transceiveCtap2(kaCmd)
        require(kaResp.status == Ctap2Status.OK) { "Key agreement failed (${kaResp.status})" }
        val peerCose = ((kaResp.payload as? CborValue.Map)?.findUnsignedKey(1) as? CborValue.Map)
            ?: error("Missing authenticator COSE key")
        val agreement = Ctap2ClientPinCrypto.computeSharedSecret(peerCose)
        val newPinPadded = padPinTo64Utf8Bytes(newPin)
        val newPinEnc = aes256CbcEncryptZeroIv(agreement.sharedSecret, newPinPadded)
        var pinHashEnc: ByteArray? = null
        try {
            val entries = mutableListOf<Pair<CborValue, CborValue>>(
                CborValue.Unsigned(1) to CborValue.Unsigned(Ctap2Protocol.PIN_PROTOCOL_V1.toLong()),
                CborValue.Unsigned(2) to CborValue.Unsigned(if (currentPin == null) 0x03L else 0x04L),
                CborValue.Unsigned(3) to agreement.platformCoseKey,
                CborValue.Unsigned(5) to CborValue.Bytes(newPinEnc),
            )
            val authData = if (currentPin != null) {
                val hashEnc = Ctap2ClientPinCrypto.encryptPinHashV1(agreement.sharedSecret, currentPin)
                pinHashEnc = hashEnc
                entries += CborValue.Unsigned(6) to CborValue.Bytes(hashEnc)
                newPinEnc + hashEnc
            } else {
                newPinEnc
            }
            val pinAuth = hmacSha256Trunc16(agreement.sharedSecret, authData)
            entries += CborValue.Unsigned(4) to CborValue.Bytes(pinAuth)
            val resp = tx.transceiveCtap2(byteArrayOf(Ctap2Protocol.CMD_CLIENT_PIN) + CborCodec.encode(CborValue.Map(entries)))
            require(resp.status == Ctap2Status.OK) { "ClientPIN operation failed (${resp.status})" }
        } finally {
            agreement.zeroize()
            Arrays.fill(newPinPadded, 0.toByte())
            if (pinHashEnc != null) Arrays.fill(pinHashEnc, 0.toByte())
        }
    }

    private fun parseResidentSummaries(payload: CborValue?): List<HardwareResidentCredentialSummary> {
        val map = payload as? CborValue.Map ?: return emptyList()
        val rp = (map.findUnsignedKey(3) as? CborValue.Map)
        val rpId = (rp?.findTextKey("id") as? CborValue.Text)?.value ?: return emptyList()
        val rpName = (rp.findTextKey("name") as? CborValue.Text)?.value
        val user = map.findUnsignedKey(6) as? CborValue.Map
        val userName = (user?.findTextKey("name") as? CborValue.Text)?.value ?: "—"
        val userDisplay = (user?.findTextKey("displayName") as? CborValue.Text)?.value
        val credDesc = map.findUnsignedKey(7) as? CborValue.Map
        val credIdHex = (credDesc?.findTextKey("id") as? CborValue.Bytes)?.value
            ?.take(6)?.joinToString("") { "%02x".format(it) }.orEmpty()
        return listOf(HardwareResidentCredentialSummary(rpId, rpName, userName, userDisplay, credIdHex))
    }

    private fun padPinTo64Utf8Bytes(pinChars: CharArray): ByteArray {
        val bb = StandardCharsets.UTF_8.encode(CharBuffer.wrap(pinChars))
        val raw = ByteArray(bb.remaining())
        bb.get(raw)
        if (bb.hasArray()) Arrays.fill(bb.array(), 0.toByte())
        val padded = ByteArray(64)
        System.arraycopy(raw, 0, padded, 0, minOf(raw.size, 63))
        Arrays.fill(raw, 0.toByte())
        return padded
    }

    private fun aes256CbcEncryptZeroIv(key32: ByteArray, plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key32, "AES"), IvParameterSpec(ByteArray(16)))
        return cipher.doFinal(plaintext)
    }

    private fun hmacSha256Trunc16(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data).copyOf(16)
    }

    private fun CborValue.Map.findUnsignedKey(key: Long): CborValue? =
        entries.firstOrNull { (k, _) -> k is CborValue.Unsigned && k.value == key }?.second

    private fun CborValue.Map.findTextKey(key: String): CborValue? =
        entries.firstOrNull { (k, _) -> k is CborValue.Text && k.value == key }?.second
}
