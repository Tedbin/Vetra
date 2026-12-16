use aes::Aes256;
use aes_gcm::aead::{Aead, KeyInit as AeadKeyInit};
use aes_gcm::{Aes256Gcm, Nonce};
use base64::Engine;
use base64::engine::general_purpose::{
    STANDARD as BASE64_STD, STANDARD_NO_PAD as BASE64_STD_NO_PAD, URL_SAFE as BASE64_URL,
    URL_SAFE_NO_PAD as BASE64_URL_NO_PAD,
};
use cbc::Decryptor;
use cipher::block_padding::Pkcs7;
use cipher::{BlockModeDecrypt, KeyIvInit};
use hmac::{Hmac, KeyInit as MacKeyInit, Mac};
use serde::{Deserialize, Serialize};
use sha1::Sha1;
use sha2::Sha256;
use zeroize::{Zeroize, Zeroizing};

use crate::CryptoError;

type Aes256CbcDec = Decryptor<Aes256>;

const SDA_PBKDF2_ITERATIONS: u32 = 50_000;
const MONICA_DEFAULT_PBKDF2_ITERATIONS: u32 = 100_000;

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct SteamMaSession {
    #[serde(rename = "SteamID", default)]
    pub steam_id: Option<serde_json::Value>,
    #[serde(rename = "AccessToken", default)]
    pub access_token: Option<String>,
    #[serde(rename = "RefreshToken", default)]
    pub refresh_token: Option<String>,
    #[serde(rename = "SessionID", default)]
    pub session_id: Option<String>,
    #[serde(flatten, default)]
    pub extra: serde_json::Map<String, serde_json::Value>,
}

impl SteamMaSession {
    pub fn steam_id_string(&self) -> Option<String> {
        if let Some(id) = json_value_to_non_empty_string(self.steam_id.as_ref()) {
            return Some(id);
        }
        for key in ["steamid", "steam_id", "SteamId", "steamID", "steam64", "steam_id64", "steamID64", "SteamID64"] {
            if let Some(id) = json_value_to_non_empty_string(self.extra.get(key)) {
                return Some(id);
            }
        }
        for key in ["SteamLoginSecure", "steamLoginSecure", "steam_login_secure"] {
            if let Some(raw) = json_value_to_non_empty_string(self.extra.get(key))
                && let Some(id) = extract_steam_id_from_login_secure(&raw)
            {
                return Some(id);
            }
        }
        None
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SteamMaFile {
    pub shared_secret: String,
    #[serde(default)]
    pub serial_number: String,
    #[serde(default)]
    pub revocation_code: String,
    #[serde(default)]
    pub uri: String,
    #[serde(default)]
    pub server_time: Option<serde_json::Value>,
    #[serde(default)]
    pub account_name: String,
    #[serde(default)]
    pub token_gid: String,
    #[serde(default)]
    pub identity_secret: String,
    #[serde(default)]
    pub secret_1: String,
    #[serde(default)]
    pub status: i64,
    #[serde(default)]
    pub device_id: String,
    #[serde(default)]
    pub fully_enrolled: bool,
    #[serde(rename = "Session", default)]
    pub session: Option<SteamMaSession>,
    #[serde(flatten, default)]
    pub extra: serde_json::Map<String, serde_json::Value>,
}

impl Drop for SteamMaSession {
    fn drop(&mut self) {
        if let Some(ref mut v) = self.access_token { v.zeroize(); }
        if let Some(ref mut v) = self.refresh_token { v.zeroize(); }
        if let Some(ref mut v) = self.session_id { v.zeroize(); }
    }
}

impl SteamMaFile {
    /// Resolves SteamID64 from `Session` or top-level alias keys (`steamid`, `SteamID`, etc.).
    pub fn steam_id_string(&self) -> Option<String> {
        if let Some(id) = self.session.as_ref().and_then(SteamMaSession::steam_id_string) {
            return Some(id);
        }
        for key in ["steamid", "steam_id", "SteamID", "SteamId", "steamID", "steam64", "steam_id64", "steamID64", "SteamID64"] {
            if let Some(id) = json_value_to_non_empty_string(self.extra.get(key)) {
                return Some(id);
            }
        }
        for key in ["SteamLoginSecure", "steamLoginSecure", "steam_login_secure"] {
            if let Some(raw) = json_value_to_non_empty_string(self.extra.get(key))
                && let Some(id) = extract_steam_id_from_login_secure(&raw)
            {
                return Some(id);
            }
        }
        None
    }
}

fn json_value_to_non_empty_string(val: Option<&serde_json::Value>) -> Option<String> {
    match val {
        Some(serde_json::Value::String(s)) => {
            let trimmed = s.trim();
            if trimmed.is_empty() { None } else { Some(trimmed.to_owned()) }
        }
        Some(serde_json::Value::Number(n)) => Some(n.to_string()),
        _ => None,
    }
}

fn extract_steam_id_from_login_secure(raw: &str) -> Option<String> {
    let decoded = percent_decode_ascii(raw.trim());
    let prefix = decoded.split("||").next()?.trim();
    if prefix.len() >= 15 && prefix.chars().all(|c| c.is_ascii_digit()) {
        Some(prefix.to_owned())
    } else {
        None
    }
}

fn strip_utf8_bom_and_trim(raw: &str) -> &str {
    raw.trim_start_matches('\u{feff}').trim()
}

fn remove_ci_string(map: &mut serde_json::Map<String, serde_json::Value>, keys: &[&str]) -> String {
    for &key in keys {
        if let Some(val) = map.remove(key) {
            if let Some(s) = json_value_to_non_empty_string(Some(&val)) {
                return s;
            }
        }
    }
    String::new()
}

fn parse_session_object(obj: serde_json::Map<String, serde_json::Value>) -> SteamMaSession {
    let mut extra = obj;
    let steam_id = ["SteamID", "steamid", "steam_id", "SteamId", "steamID"]
        .iter()
        .find_map(|k| extra.remove(*k))
        .filter(|v| !v.is_null());
    let access_token = ["AccessToken", "access_token", "accessToken"]
        .iter()
        .find_map(|k| extra.remove(*k).and_then(|v| json_value_to_non_empty_string(Some(&v))));
    let refresh_token = ["RefreshToken", "refresh_token", "refreshToken"]
        .iter()
        .find_map(|k| extra.remove(*k).and_then(|v| json_value_to_non_empty_string(Some(&v))));
    let session_id = ["SessionID", "session_id", "sessionId", "SessionId"]
        .iter()
        .find_map(|k| extra.remove(*k).and_then(|v| json_value_to_non_empty_string(Some(&v))));
    SteamMaSession {
        steam_id,
        access_token,
        refresh_token,
        session_id,
        extra,
    }
}

/// Resilient JSON parser for plaintext SDA/SteamTools/Monica `.maFile` objects.
/// Tolerates explicit `null` values, UTF-8 BOM, camelCase/snake_case/PascalCase aliases,
/// lowercase `session`, string/integer `status` & `fully_enrolled`, and `uri`-embedded secrets.
fn parse_plaintext_mafile_json(trimmed: &str) -> Option<SteamMaFile> {
    let value: serde_json::Value = serde_json::from_str(trimmed).ok()?;
    let serde_json::Value::Object(mut map) = value else {
        return None;
    };

    let mut shared_secret = remove_ci_string(&mut map, &["shared_secret", "sharedSecret", "SharedSecret"]);
    let serial_number = remove_ci_string(&mut map, &["serial_number", "serialNumber", "SerialNumber"]);
    let revocation_code = remove_ci_string(&mut map, &["revocation_code", "revocationCode", "RevocationCode"]);
    let uri = remove_ci_string(&mut map, &["uri", "URI", "otp_uri", "otpUri"]);
    let server_time = map.remove("server_time").or_else(|| map.remove("serverTime")).filter(|v| !v.is_null());
    let account_name = remove_ci_string(&mut map, &["account_name", "accountName", "AccountName", "username", "name"]);
    let token_gid = remove_ci_string(&mut map, &["token_gid", "tokenGid", "TokenGID"]);
    let identity_secret = remove_ci_string(&mut map, &["identity_secret", "identitySecret", "IdentitySecret"]);
    let secret_1 = remove_ci_string(&mut map, &["secret_1", "secret1", "Secret1"]);
    let device_id = remove_ci_string(&mut map, &["device_id", "deviceId", "DeviceID", "DeviceId"]);

    let status = match map.remove("status").or_else(|| map.remove("Status")) {
        Some(serde_json::Value::Number(n)) => n.as_i64().unwrap_or(0),
        Some(serde_json::Value::String(s)) => s.trim().parse::<i64>().unwrap_or(0),
        _ => 0,
    };
    let fully_enrolled = match map.remove("fully_enrolled").or_else(|| map.remove("fullyEnrolled")) {
        Some(serde_json::Value::Bool(b)) => b,
        Some(serde_json::Value::Number(n)) => n.as_i64().unwrap_or(0) != 0,
        Some(serde_json::Value::String(s)) => {
            let low = s.trim().to_ascii_lowercase();
            low == "true" || low == "1"
        }
        _ => false,
    };
    let session = match map.remove("Session").or_else(|| map.remove("session")) {
        Some(serde_json::Value::Object(sess_map)) => Some(parse_session_object(sess_map)),
        _ => None,
    };

    if shared_secret.trim().is_empty() && !uri.trim().is_empty() {
        if let Some(raw_bytes) = parse_steam_uri_secret(&uri) {
            shared_secret = BASE64_STD.encode(raw_bytes.as_slice());
        }
    }
    if shared_secret.trim().is_empty() {
        return None;
    }

    Some(SteamMaFile {
        shared_secret,
        serial_number,
        revocation_code,
        uri,
        server_time,
        account_name,
        token_gid,
        identity_secret,
        secret_1,
        status,
        device_id,
        fully_enrolled,
        session,
        extra: map,
    })
}

impl Drop for SteamMaFile {
    fn drop(&mut self) {
        self.shared_secret.zeroize();
        self.identity_secret.zeroize();
        self.revocation_code.zeroize();
        self.secret_1.zeroize();
        self.uri.zeroize();
        self.token_gid.zeroize();
    }
}

#[derive(Debug, Deserialize)]
struct SdaManifest {
    #[serde(default)]
    entries: Vec<SdaManifestEntry>,
}

#[derive(Debug, Deserialize)]
struct SdaManifestEntry {
    encryption_iv: Option<String>,
    encryption_salt: Option<String>,
}

#[derive(Debug, Deserialize)]
struct MonicaEncryptedMaFileEnvelope {
    #[serde(default)]
    encrypted: bool,
    #[serde(default)]
    kdf: Option<String>,
    #[serde(default)]
    cipher: Option<String>,
    #[serde(default)]
    iterations: Option<u32>,
    salt: String,
    #[serde(alias = "nonce")]
    iv: String,
    #[serde(alias = "data")]
    ciphertext: String,
}

/// Returns `true` when `payload` is an encrypted Monica JSON `.maFile` envelope
/// or an encrypted SDA Base64 AES-256-CBC `.maFile` attachment.
pub fn is_encrypted_mafile_payload(payload: &[u8]) -> bool {
    let Ok(raw_str) = std::str::from_utf8(payload) else {
        return false;
    };
    let trimmed = strip_utf8_bom_and_trim(raw_str);
    if trimmed.is_empty() {
        return false;
    }
    if trimmed.starts_with('{') {
        if parse_plaintext_mafile_json(trimmed).is_some() {
            return false;
        }
        return serde_json::from_str::<MonicaEncryptedMaFileEnvelope>(trimmed)
            .is_ok_and(|env| env.encrypted || !env.ciphertext.trim().is_empty());
    }
    let compact: String = trimmed.chars().filter(|c| !c.is_ascii_whitespace()).collect();
    BASE64_STD
        .decode(compact.as_bytes())
        .is_ok_and(|ct| ct.len() >= 16 && ct.len().is_multiple_of(16))
}

/// Parses a Steam `.maFile` across all three supported formats:
/// 1. Plaintext SDA `.maFile` JSON
/// 2. Encrypted SDA `.maFile` (Base64 AES-256-CBC + PBKDF2-HMAC-SHA1 50,000 iters) with `manifest.json`
/// 3. Legacy Monica (`no-bitwarden`) encrypted `.maFile` JSON envelope (PBKDF2-HMAC-SHA256 + AES-256-GCM/CBC)
pub fn parse_steam_mafile(
    payload_utf8: &[u8],
    passphrase_utf8: Option<&[u8]>,
    sda_manifest_json_utf8: Option<&[u8]>,
) -> Result<SteamMaFile, CryptoError> {
    let raw_str = std::str::from_utf8(payload_utf8)
        .map_err(|_| CryptoError::InvalidMaFile("payload is not valid UTF-8".to_owned()))?;
    let trimmed = strip_utf8_bom_and_trim(raw_str);

    if trimmed.is_empty() {
        return Err(CryptoError::InvalidMaFile("empty maFile payload".to_owned()));
    }

    // Format 1: Plaintext SDA / SteamTools / Monica JSON
    if trimmed.starts_with('{') {
        if let Some(mut plain) = parse_plaintext_mafile_json(trimmed) {
            validate_mafile(&mut plain)?;
            return Ok(plain);
        }

        // Format 3: Legacy Monica encrypted JSON envelope
        if let Ok(env) = serde_json::from_str::<MonicaEncryptedMaFileEnvelope>(trimmed) {
            if !env.encrypted && env.ciphertext.is_empty() {
                return Err(CryptoError::InvalidMaFile(
                    "invalid encrypted Monica maFile envelope".to_owned(),
                ));
            }
            let passphrase = passphrase_utf8.filter(|p| !p.is_empty()).ok_or_else(|| {
                CryptoError::InvalidMaFile("passphrase required for encrypted maFile".to_owned())
            })?;
            let plaintext = decrypt_monica_envelope(&env, passphrase)?;
            let plain_str = std::str::from_utf8(&plaintext).map_err(|_| {
                CryptoError::InvalidMaFile("decrypted Monica maFile is not valid UTF-8".to_owned())
            })?;
            let plain_trimmed = strip_utf8_bom_and_trim(plain_str);
            let mut parsed = parse_plaintext_mafile_json(plain_trimmed).ok_or_else(|| {
                CryptoError::InvalidMaFile("invalid decrypted Monica maFile JSON".to_owned())
            })?;
            validate_mafile(&mut parsed)?;
            return Ok(parsed);
        }

        return Err(CryptoError::InvalidMaFile(
            "unrecognized JSON maFile format".to_owned(),
        ));
    }

    // Format 2: Encrypted SDA .maFile (Base64 AES-256-CBC) + manifest.json
    let passphrase = passphrase_utf8.filter(|p| !p.is_empty()).ok_or_else(|| {
        CryptoError::InvalidMaFile("passphrase required for encrypted SDA maFile".to_owned())
    })?;
    let manifest_bytes = sda_manifest_json_utf8.ok_or_else(|| {
        CryptoError::InvalidMaFile("manifest.json required for encrypted SDA maFile".to_owned())
    })?;
    let manifest: SdaManifest = serde_json::from_slice(manifest_bytes).map_err(|e| {
        CryptoError::InvalidMaFile(format!("invalid SDA manifest.json: {e}"))
    })?;
    let compact_ct: String = trimmed.chars().filter(|c| !c.is_ascii_whitespace()).collect();
    let ciphertext = BASE64_STD.decode(compact_ct.as_bytes()).map_err(|e| {
        CryptoError::InvalidMaFile(format!("invalid Base64 in encrypted SDA maFile: {e}"))
    })?;

    const MAX_SDA_MANIFEST_ENTRIES: usize = 32;
    if manifest.entries.len() > MAX_SDA_MANIFEST_ENTRIES {
        return Err(CryptoError::InvalidMaFile(
            "SDA manifest exceeds maximum supported entries".to_owned(),
        ));
    }
    for entry in &manifest.entries {
        let (Some(iv_b64), Some(salt_b64)) = (&entry.encryption_iv, &entry.encryption_salt) else {
            continue;
        };
        let Ok(iv) = BASE64_STD.decode(iv_b64.trim()) else {
            continue;
        };
        let Ok(salt) = BASE64_STD.decode(salt_b64.trim()) else {
            continue;
        };
        if iv.len() != 16 {
            continue;
        }
        let key = pbkdf2_hmac_sha1(passphrase, &salt, SDA_PBKDF2_ITERATIONS, 32);
        let mut buf = Zeroizing::new(ciphertext.clone());
        let Ok(dec) = Aes256CbcDec::new_from_slices(&key, &iv) else {
            continue;
        };
        if let Ok(plain) = dec.decrypt_padded::<Pkcs7>(&mut buf)
            && let Ok(plain_str) = std::str::from_utf8(plain)
            && let Some(mut parsed) = parse_plaintext_mafile_json(strip_utf8_bom_and_trim(plain_str))
            && validate_mafile(&mut parsed).is_ok()
        {
            return Ok(parsed);
        }
    }

    Err(CryptoError::InvalidMaFile(
        "failed to decrypt SDA maFile with provided passphrase and manifest".to_owned(),
    ))
}

fn decrypt_monica_envelope(
    env: &MonicaEncryptedMaFileEnvelope,
    passphrase: &[u8],
) -> Result<Zeroizing<Vec<u8>>, CryptoError> {
    let salt = BASE64_STD
        .decode(env.salt.trim())
        .map_err(|_| CryptoError::InvalidMaFile("invalid salt base64".to_owned()))?;
    let iv = BASE64_STD
        .decode(env.iv.trim())
        .map_err(|_| CryptoError::InvalidMaFile("invalid iv/nonce base64".to_owned()))?;
    let ciphertext = BASE64_STD
        .decode(env.ciphertext.trim())
        .map_err(|_| CryptoError::InvalidMaFile("invalid ciphertext base64".to_owned()))?;

    let iterations = env.iterations.unwrap_or(MONICA_DEFAULT_PBKDF2_ITERATIONS).clamp(1, 2_000_000);
    let key = match env.kdf.as_deref().map(str::to_ascii_uppercase).as_deref() {
        Some("PBKDF2-HMAC-SHA1") | Some("PBKDF2WITHHMACSHA1") => {
            pbkdf2_hmac_sha1(passphrase, &salt, iterations, 32)
        }
        _ => pbkdf2_hmac_sha256(passphrase, &salt, iterations, 32),
    };

    let use_cbc = env
        .cipher
        .as_deref()
        .is_some_and(|c| c.to_ascii_uppercase().contains("CBC"))
        || iv.len() == 16;

    if use_cbc {
        if iv.len() != 16 {
            return Err(CryptoError::InvalidMaFile("invalid CBC IV length".to_owned()));
        }
        let mut buf = Zeroizing::new(ciphertext);
        let dec = Aes256CbcDec::new_from_slices(&key, &iv)
            .map_err(|_| CryptoError::InvalidMaFile("AES-CBC init failed".to_owned()))?;
        let plain = dec
            .decrypt_padded::<Pkcs7>(&mut buf)
            .map_err(|_| CryptoError::InvalidMaFile("incorrect passphrase or corrupted maFile".to_owned()))?;
        Ok(Zeroizing::new(plain.to_vec()))
    } else {
        if iv.len() != 12 {
            return Err(CryptoError::InvalidMaFile("invalid GCM nonce length".to_owned()));
        }
        let cipher = Aes256Gcm::new_from_slice(&key)
            .map_err(|_| CryptoError::InvalidMaFile("AES-GCM init failed".to_owned()))?;
        let nonce = Nonce::try_from(iv.as_slice())
            .map_err(|_| CryptoError::InvalidMaFile("invalid GCM nonce".to_owned()))?;
        let plain = cipher
            .decrypt(&nonce, ciphertext.as_slice())
            .map_err(|_| CryptoError::InvalidMaFile("incorrect passphrase or corrupted maFile".to_owned()))?;
        Ok(Zeroizing::new(plain))
    }
}

fn percent_decode_ascii(input: &str) -> Zeroizing<String> {
    let bytes = input.as_bytes();
    let mut out = Zeroizing::new(String::with_capacity(input.len()));
    let mut i = 0usize;
    while i < bytes.len() {
        if bytes[i] == b'%' && i + 2 < bytes.len() {
            let hi = (bytes[i + 1] as char).to_digit(16);
            let lo = (bytes[i + 2] as char).to_digit(16);
            if let (Some(h), Some(l)) = (hi, lo) {
                let decoded = ((h << 4) | l) as u8;
                if decoded.is_ascii() {
                    out.push(decoded as char);
                    i += 3;
                    continue;
                }
            }
        }
        out.push(bytes[i] as char);
        i += 1;
    }
    out
}

/// Decodes a Steam `shared_secret` or `identity_secret` in Base64, safely handling
/// literal `/`, JSON-escaped `\/`, URL-encoded `%2F`/`%2B`/`%3D`, whitespace, unpadded,
/// and URL-safe Base64 variants.
pub fn decode_steam_secret_bytes(raw: &str) -> Result<Zeroizing<Vec<u8>>, CryptoError> {
    let decoded_pct = percent_decode_ascii(raw.trim());
    let unescaped = Zeroizing::new(decoded_pct.replace("\\/", "/"));
    let compact = Zeroizing::new(
        unescaped
            .chars()
            .filter(|c| !c.is_ascii_whitespace())
            .collect::<String>(),
    );
    if compact.is_empty() {
        return Err(CryptoError::InvalidMaFile("empty steam secret".to_owned()));
    }
    let decoded = BASE64_STD
        .decode(compact.as_bytes())
        .or_else(|_| BASE64_STD_NO_PAD.decode(compact.as_bytes()))
        .or_else(|_| BASE64_URL.decode(compact.as_bytes()))
        .or_else(|_| BASE64_URL_NO_PAD.decode(compact.as_bytes()))
        .map_err(|_| CryptoError::InvalidMaFile("invalid steam secret Base64".to_owned()))?;
    if decoded.is_empty() {
        return Err(CryptoError::InvalidMaFile("empty steam secret".to_owned()));
    }
    Ok(Zeroizing::new(decoded))
}

/// Normalizes a Steam Base64 secret into canonical padded Standard Base64 (preserving `/`).
pub fn normalize_steam_base64(raw: &str) -> Result<Zeroizing<String>, CryptoError> {
    let bytes = decode_steam_secret_bytes(raw)?;
    Ok(Zeroizing::new(BASE64_STD.encode(bytes.as_slice())))
}

/// Extracts and decodes the raw secret bytes from a Bitwarden `steam://...` URI or a
/// KeePassXC `otpauth://totp/...?secret=...&encoder=steam` URI, supporting both Base32
/// and Base64 (including `/`, `%2F`, `+`, `=`).
pub fn parse_steam_uri_secret(raw_uri: &str) -> Option<Zeroizing<Vec<u8>>> {
    let trimmed = raw_uri.trim();
    let lower = trimmed.to_ascii_lowercase();
    let raw_secret = if lower.starts_with("steam://") {
        let rest = &trimmed[8..];
        if let Some((_, query)) = rest.split_once('?') {
            extract_query_param(query, "secret")?
        } else {
            rest.trim()
        }
    } else if lower.starts_with("otpauth://")
        && (lower.contains("encoder=steam") || lower.contains("algorithm=steam"))
    {
        let (_, query) = trimmed.split_once('?')?;
        extract_query_param(query, "secret")?
    } else {
        return None;
    };

    let pct_decoded = percent_decode_ascii(raw_secret.trim());
    let has_base64_markers = pct_decoded.contains('/')
        || pct_decoded.contains('+')
        || pct_decoded.contains('-')
        || pct_decoded.contains('_')
        || pct_decoded.chars().any(|c| c.is_ascii_lowercase());

    if has_base64_markers
        && let Ok(bytes) = decode_steam_secret_bytes(pct_decoded.as_str())
    {
        return Some(bytes);
    }
    if let Ok(bytes) = crate::totp::decode_base32(pct_decoded.as_str())
        && !bytes.is_empty()
    {
        return Some(bytes);
    }
    decode_steam_secret_bytes(pct_decoded.as_str()).ok()
}

fn extract_query_param<'a>(query: &'a str, key: &str) -> Option<&'a str> {
    for pair in query.split('&') {
        if let Some((k, v)) = pair.split_once('=')
            && k.trim().eq_ignore_ascii_case(key)
        {
            let v_trimmed = v.trim();
            if !v_trimmed.is_empty() {
                return Some(v_trimmed);
            }
        }
    }
    None
}

fn validate_mafile(ma: &mut SteamMaFile) -> Result<(), CryptoError> {
    let canonical_shared = normalize_steam_base64(&ma.shared_secret)
        .map_err(|_| CryptoError::InvalidMaFile("shared_secret is not valid Base64".to_owned()))?;
    ma.shared_secret = canonical_shared.to_string();
    if !ma.identity_secret.trim().is_empty() {
        let canonical_identity = normalize_steam_base64(&ma.identity_secret).map_err(|_| {
            CryptoError::InvalidMaFile("identity_secret is not valid Base64".to_owned())
        })?;
        ma.identity_secret = canonical_identity.to_string();
    }
    Ok(())
}

/// Serializes a `SteamMaFile` into standard plaintext SDA JSON bytes wrapped in `Zeroizing`.
pub fn export_steam_mafile(ma: &SteamMaFile) -> Result<Zeroizing<Vec<u8>>, CryptoError> {
    let json = serde_json::to_vec_pretty(ma)
        .map_err(|e| CryptoError::Crypto(format!("serialize maFile failed: {e}")))?;
    Ok(Zeroizing::new(json))
}

/// Computes Steam Mobile Authenticator confirmation hash:
/// `Base64(HMAC-SHA1(key = Base64Decode(identity_secret), msg = be_u64(aligned_time) || tag))`.
pub fn compute_steam_confirmation_hash(
    identity_secret_b64: &str,
    tag: &str,
    aligned_steam_time_sec: i64,
) -> Result<String, CryptoError> {
    let secret = decode_steam_secret_bytes(identity_secret_b64)
        .map_err(|_| CryptoError::InvalidMaFile("invalid identity_secret base64".to_owned()))?;
    if secret.is_empty() {
        return Err(CryptoError::InvalidMaFile("missing identity_secret".to_owned()));
    }
    let time_u64 = u64::try_from(aligned_steam_time_sec.max(0)).unwrap_or(0);
    let mut mac = <Hmac<Sha1> as MacKeyInit>::new_from_slice(&secret)
        .map_err(|_| CryptoError::Crypto("invalid HMAC-SHA1 key".to_owned()))?;
    mac.update(&time_u64.to_be_bytes());
    mac.update(tag.as_bytes());
    let digest = mac.finalize().into_bytes();
    Ok(BASE64_STD.encode(digest))
}

/// Computes Steam mobile login approval signature:
/// `HMAC-SHA256(key = Base64Decode(shared_secret), msg = challenge_payload)`.
pub fn sign_steam_login_approval(
    shared_secret_b64: &str,
    challenge_payload: &[u8],
) -> Result<Vec<u8>, CryptoError> {
    let secret = decode_steam_secret_bytes(shared_secret_b64)
        .map_err(|_| CryptoError::InvalidMaFile("invalid shared_secret base64".to_owned()))?;
    if secret.is_empty() {
        return Err(CryptoError::InvalidMaFile("missing shared_secret".to_owned()));
    }
    let mut mac = <Hmac<Sha256> as MacKeyInit>::new_from_slice(&secret)
        .map_err(|_| CryptoError::Crypto("invalid HMAC-SHA256 key".to_owned()))?;
    mac.update(challenge_payload);
    Ok(mac.finalize().into_bytes().to_vec())
}

/// RFC 2898 PBKDF2-HMAC-SHA1.
pub fn pbkdf2_hmac_sha1(
    password: &[u8],
    salt: &[u8],
    iterations: u32,
    dk_len: usize,
) -> Zeroizing<Vec<u8>> {
    pbkdf2_generic::<Hmac<Sha1>, 20>(password, salt, iterations, dk_len)
}

/// RFC 2898 PBKDF2-HMAC-SHA256.
pub fn pbkdf2_hmac_sha256(
    password: &[u8],
    salt: &[u8],
    iterations: u32,
    dk_len: usize,
) -> Zeroizing<Vec<u8>> {
    pbkdf2_generic::<Hmac<Sha256>, 32>(password, salt, iterations, dk_len)
}

fn pbkdf2_generic<M, const HLEN: usize>(
    password: &[u8],
    salt: &[u8],
    iterations: u32,
    dk_len: usize,
) -> Zeroizing<Vec<u8>>
where
    M: Mac + MacKeyInit + Clone,
{
    let mut out = Zeroizing::new(Vec::with_capacity(dk_len));
    let Ok(base_mac) = M::new_from_slice(password) else {
        return out;
    };
    let blocks = dk_len.div_ceil(HLEN);
    for block_idx in 1..=blocks {
        let mut mac = base_mac.clone();
        mac.update(salt);
        mac.update(&(block_idx as u32).to_be_bytes());
        let first = Zeroizing::new(mac.finalize().into_bytes());
        let mut u = Zeroizing::new([0u8; HLEN]);
        let mut t = Zeroizing::new([0u8; HLEN]);
        u.copy_from_slice(first.as_slice());
        t.copy_from_slice(first.as_slice());

        for _ in 1..iterations {
            let mut iter_mac = base_mac.clone();
            iter_mac.update(u.as_slice());
            let next = Zeroizing::new(iter_mac.finalize().into_bytes());
            u.copy_from_slice(next.as_slice());
            for (dst, src) in t.iter_mut().zip(u.iter()) {
                *dst ^= *src;
            }
        }
        let needed = (dk_len - out.len()).min(HLEN);
        out.extend_from_slice(&t[..needed]);
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;
    use cbc::Encryptor;
    use cipher::BlockModeEncrypt;

    type Aes256CbcEnc = Encryptor<Aes256>;

    #[test]
    fn parses_plaintext_sda_mafile() {
        let raw = br#"{
            "shared_secret": "MTIzNDU2Nzg5MDEyMzQ1Njc4OTA=",
            "identity_secret": "YWJjZGVmZ2hpamtsbW5vcHFyc3Q=",
            "account_name": "gaben",
            "device_id": "android:12345678-1234-1234-1234-1234567890ab",
            "Session": { "SteamID": 76561197960287930 }
        }"#;
        let parsed = parse_steam_mafile(raw, None, None).unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(parsed.account_name, "gaben");
        assert_eq!(
            parsed.session.as_ref().and_then(SteamMaSession::steam_id_string),
            Some("76561197960287930".to_owned())
        );
    }

    #[test]
    fn parses_encrypted_sda_mafile_with_manifest() {
        let plain = br#"{"shared_secret":"MTIzNDU2Nzg5MDEyMzQ1Njc4OTA=","identity_secret":"YWJjZGVmZ2hpamtsbW5vcHFyc3Q=","account_name":"sda_user","device_id":"android:abc"}"#;
        let salt = [0x11u8; 8];
        let iv = [0x22u8; 16];
        let passphrase = b"sda-passkey-123";
        let key = pbkdf2_hmac_sha1(passphrase, &salt, SDA_PBKDF2_ITERATIONS, 32);

        let enc = Aes256CbcEnc::new_from_slices(&key, &iv).unwrap_or_else(|e| panic!("{e}"));
        let ct = enc.encrypt_padded_vec::<Pkcs7>(plain);
        let ct_b64 = BASE64_STD.encode(ct);

        let manifest = format!(
            r#"{{"encrypted":true,"entries":[{{"encryption_iv":"{}","encryption_salt":"{}"}}]}}"#,
            BASE64_STD.encode(iv),
            BASE64_STD.encode(salt)
        );
        let parsed = parse_steam_mafile(ct_b64.as_bytes(), Some(passphrase), Some(manifest.as_bytes()))
            .unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(parsed.account_name, "sda_user");
    }

    #[test]
    fn parses_legacy_monica_encrypted_mafile() {
        let plain = br#"{"shared_secret":"MTIzNDU2Nzg5MDEyMzQ1Njc4OTA=","account_name":"monica_user","device_id":"android:monica"}"#;
        let salt = [0x33u8; 16];
        let nonce_bytes = [0x44u8; 12];
        let passphrase = b"monica-export-pass";
        let key = pbkdf2_hmac_sha256(passphrase, &salt, 10_000, 32);
        let cipher = Aes256Gcm::new_from_slice(&key).unwrap_or_else(|e| panic!("{e}"));
        let nonce = Nonce::try_from(nonce_bytes.as_slice()).unwrap_or_else(|e| panic!("{e}"));
        let ct = cipher.encrypt(&nonce, plain.as_slice()).unwrap_or_else(|e| panic!("{e}"));

        let envelope = format!(
            r#"{{"encrypted":true,"kdf":"PBKDF2-HMAC-SHA256","cipher":"AES-256-GCM","iterations":10000,"salt":"{}","nonce":"{}","ciphertext":"{}"}}"#,
            BASE64_STD.encode(salt),
            BASE64_STD.encode(nonce_bytes),
            BASE64_STD.encode(ct)
        );
        let parsed = parse_steam_mafile(envelope.as_bytes(), Some(passphrase), None)
            .unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(parsed.account_name, "monica_user");
    }

    #[test]
    fn computes_steam_confirmation_hash_and_login_signature() {
        let hash = compute_steam_confirmation_hash("YWJjZGVmZ2hpamtsbW5vcHFyc3Q=", "conf", 1_700_000_000)
            .unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(BASE64_STD.decode(&hash).map(|v| v.len()), Ok(20));

        let sig = sign_steam_login_approval("MTIzNDU2Nzg5MDEyMzQ1Njc4OTA=", b"steam-challenge")
            .unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(sig.len(), 32);
    }

    #[test]
    fn preserves_extra_fields_and_detects_encrypted_mafile_payloads() {
        let raw = br#"{
            "shared_secret": "MTIzNDU2Nzg5MDEyMzQ1Njc4OTA=",
            "account_name": "gaben",
            "monica_display_name": "Main Steam",
            "Session": { "SteamID": "76561197960287930", "SteamLoginSecure": "76561197960287930%7C%7Ctok" }
        }"#;
        assert!(!is_encrypted_mafile_payload(raw));
        let parsed = parse_steam_mafile(raw, None, None).unwrap_or_else(|e| panic!("{e}"));
        let exported = export_steam_mafile(&parsed).unwrap_or_else(|e| panic!("{e}"));
        let text = std::str::from_utf8(&exported).unwrap_or_else(|e| panic!("{e}"));
        assert!(text.contains("monica_display_name"));
        assert!(text.contains("SteamLoginSecure"));

        let monica_enc = br#"{"encrypted":true,"salt":"AAAA","iv":"BBBB","ciphertext":"CCCC"}"#;
        assert!(is_encrypted_mafile_payload(monica_enc));
        let sda_enc = BASE64_STD.encode([0xABu8; 32]);
        assert!(is_encrypted_mafile_payload(sda_enc.as_bytes()));
    }

    #[test]
    fn handles_slash_and_escaped_variants_in_shared_secret_and_steam_uris() {
        let raw_b64 = "cnOgv/KdpLoP6Nbh0GMkXkPXALQ=";
        let expected_bytes = BASE64_STD.decode(raw_b64).unwrap_or_else(|e| panic!("{e}"));

        let json_literal = br#"{"shared_secret":"cnOgv/KdpLoP6Nbh0GMkXkPXALQ=","account_name":"slash_user"}"#;
        let parsed_lit = parse_steam_mafile(json_literal, None, None).unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(parsed_lit.shared_secret, raw_b64);

        let json_escaped = br#"{"shared_secret":"cnOgv\/KdpLoP6Nbh0GMkXkPXALQ=","account_name":"escaped_user"}"#;
        let parsed_esc = parse_steam_mafile(json_escaped, None, None).unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(parsed_esc.shared_secret, raw_b64);

        let decoded_pct = decode_steam_secret_bytes("cnOgv%2FKdpLoP6Nbh0GMkXkPXALQ%3D")
            .unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(decoded_pct.as_slice(), expected_bytes.as_slice());

        let uri_b64 = parse_steam_uri_secret("steam://cnOgv/KdpLoP6Nbh0GMkXkPXALQ=")
            .unwrap_or_else(|| panic!("expected Some for steam:// base64"));
        assert_eq!(uri_b64.as_slice(), expected_bytes.as_slice());

        let uri_pct = parse_steam_uri_secret("steam://cnOgv%2FKdpLoP6Nbh0GMkXkPXALQ%3D")
            .unwrap_or_else(|| panic!("expected Some for steam:// pct"));
        assert_eq!(uri_pct.as_slice(), expected_bytes.as_slice());

        let otpauth_pct = parse_steam_uri_secret(
            "otpauth://totp/Steam:u?secret=cnOgv%2FKdpLoP6Nbh0GMkXkPXALQ%3D&issuer=Steam&encoder=steam",
        )
        .unwrap_or_else(|| panic!("expected Some for otpauth encoder=steam"));
        assert_eq!(otpauth_pct.as_slice(), expected_bytes.as_slice());
    }

    #[test]
    fn parses_real_world_mafile_with_nulls_bom_lowercase_session_and_top_level_steamid() {
        let bom_null_json = "\u{feff}{\
            \"shared_secret\": \"MTIzNDU2Nzg5MDEyMzQ1Njc4OTA=\",\
            \"serial_number\": null,\
            \"revocation_code\": null,\
            \"uri\": null,\
            \"server_time\": null,\
            \"account_name\": \"gaben\",\
            \"token_gid\": null,\
            \"identity_secret\": null,\
            \"secret_1\": null,\
            \"status\": null,\
            \"device_id\": null,\
            \"fully_enrolled\": null,\
            \"steamid\": 76561197960287930,\
            \"session\": null\
        }";
        assert!(!is_encrypted_mafile_payload(bom_null_json.as_bytes()));
        let parsed = parse_steam_mafile(bom_null_json.as_bytes(), None, None)
            .unwrap_or_else(|e| panic!("BOM+null maFile should parse: {e}"));
        assert_eq!(parsed.account_name, "gaben");
        assert_eq!(parsed.steam_id_string().as_deref(), Some("76561197960287930"));

        let camel_json = br#"{
            "sharedSecret": "MTIzNDU2Nzg5MDEyMzQ1Njc4OTA=",
            "accountName": "camel_user",
            "deviceId": "android:abc",
            "status": "1",
            "fullyEnrolled": 1,
            "session": { "steamLoginSecure": "76561198000000123%7C%7Csecret_tok" }
        }"#;
        let parsed_camel = parse_steam_mafile(camel_json, None, None)
            .unwrap_or_else(|e| panic!("camelCase maFile should parse: {e}"));
        assert_eq!(parsed_camel.account_name, "camel_user");
        assert_eq!(parsed_camel.device_id, "android:abc");
        assert_eq!(parsed_camel.status, 1);
        assert!(parsed_camel.fully_enrolled);
        assert_eq!(parsed_camel.steam_id_string().as_deref(), Some("76561198000000123"));
    }
}
