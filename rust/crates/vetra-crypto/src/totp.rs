use base64::Engine;
use base64::engine::general_purpose::STANDARD as BASE64_STD;
use hmac::{Hmac, KeyInit, Mac};
use sha1::Sha1;
use sha2::{Sha256, Sha512};
use zeroize::Zeroizing;

use crate::CryptoError;

const STEAM_ALPHABET: &[u8; 26] = b"23456789BCDFGHJKMNPQRTVWXY";

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum OtpAlgorithm {
    Sha1,
    Sha256,
    Sha512,
    Steam,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum OtpKind {
    Totp,
    Hotp,
    Yandex,
    Motp,
}

#[derive(Debug, Clone)]
pub struct OtpConfig {
    pub secret: Zeroizing<Vec<u8>>,
    pub algorithm: OtpAlgorithm,
    pub digits: u32,
    pub period_sec: u32,
    pub kind: OtpKind,
    pub counter: u64,
    pub pin: Zeroizing<String>,
}

/// Decodes RFC 4648 Base32 (case-insensitive, ignoring whitespace, hyphens, and '=' padding).
pub fn decode_base32(input: &str) -> Result<Zeroizing<Vec<u8>>, CryptoError> {
    let mut buffer: u32 = 0;
    let mut bits_left: u32 = 0;
    let mut out = Zeroizing::new(Vec::with_capacity(input.len() * 5 / 8 + 1));

    for byte in input.bytes() {
        if matches!(byte, b' ' | b'\t' | b'\r' | b'\n' | b'-' | b'=') {
            continue;
        }
        let val: u32 = match byte {
            b'A'..=b'Z' => u32::from(byte - b'A'),
            b'a'..=b'z' => u32::from(byte - b'a'),
            b'2'..=b'7' => u32::from(byte - b'2' + 26),
            _ => {
                return Err(CryptoError::InvalidInput(
                    "invalid Base32 character in TOTP secret".to_owned(),
                ));
            }
        };
        buffer = (buffer << 5) | val;
        bits_left += 5;
        if bits_left >= 8 {
            bits_left -= 8;
            out.push(((buffer >> bits_left) & 0xff) as u8);
        }
    }

    if out.is_empty() {
        return Err(CryptoError::InvalidInput("empty TOTP secret".to_owned()));
    }
    Ok(out)
}

/// Encodes raw bytes as uppercase unpadded RFC 4648 Base32.
pub fn encode_base32(data: &[u8]) -> Zeroizing<String> {
    const ALPHABET: &[u8; 32] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    let mut out = Zeroizing::new(String::with_capacity((data.len() * 8).div_ceil(5)));
    let mut buffer: u32 = 0;
    let mut bits_left: u32 = 0;
    for &b in data {
        buffer = (buffer << 8) | u32::from(b);
        bits_left += 8;
        while bits_left >= 5 {
            bits_left -= 5;
            let idx = ((buffer >> bits_left) & 0x1f) as usize;
            out.push(ALPHABET[idx] as char);
        }
    }
    if bits_left > 0 {
        let idx = ((buffer << (5 - bits_left)) & 0x1f) as usize;
        out.push(ALPHABET[idx] as char);
    }
    out
}

fn decode_hex_bytes(input: &str) -> Result<Zeroizing<Vec<u8>>, CryptoError> {
    let clean: String = input.chars().filter(|c| !c.is_whitespace()).collect();
    if clean.is_empty() || !clean.len().is_multiple_of(2) {
        return Err(CryptoError::InvalidInput("invalid hex OTP secret".to_owned()));
    }
    let mut out = Zeroizing::new(Vec::with_capacity(clean.len() / 2));
    let bytes = clean.as_bytes();
    let mut i = 0;
    while i < bytes.len() {
        let hi = hex_nibble(bytes[i])
            .ok_or_else(|| CryptoError::InvalidInput("invalid hex OTP secret".to_owned()))?;
        let lo = hex_nibble(bytes[i + 1])
            .ok_or_else(|| CryptoError::InvalidInput("invalid hex OTP secret".to_owned()))?;
        out.push((hi << 4) | lo);
        i += 2;
    }
    Ok(out)
}

fn parse_algorithm_str(raw: &str) -> Result<OtpAlgorithm, CryptoError> {
    let norm = raw
        .trim()
        .to_ascii_uppercase()
        .replace("HMAC", "")
        .replace(['-', '_'], "");
    match norm.as_str() {
        "" | "SHA1" => Ok(OtpAlgorithm::Sha1),
        "SHA256" => Ok(OtpAlgorithm::Sha256),
        "SHA512" => Ok(OtpAlgorithm::Sha512),
        "STEAM" => Ok(OtpAlgorithm::Steam),
        _ => Err(CryptoError::InvalidInput(format!(
            "unsupported OTP algorithm: {raw}"
        ))),
    }
}

/// Parses `otpauth://totp/...`, `otpauth://hotp/...`, `otpauth://steam/...`,
/// `otpauth://yaotp/...`, `steam://...`, `motp://...`, or KeeOtp query strings.
pub fn parse_otpauth_uri(uri: &str) -> Result<OtpConfig, CryptoError> {
    let trimmed = uri.trim();
    let lower = trimmed.to_ascii_lowercase();

    // mOTP URI: motp://issuer:account?secret=...&pin=...
    if lower.starts_with("motp://") {
        let query_part = trimmed.split_once('?').map(|(_, q)| q).ok_or_else(|| {
            CryptoError::InvalidInput("motp URI missing query parameters".to_owned())
        })?;
        let mut secret_raw: Option<Zeroizing<String>> = None;
        let mut pin = Zeroizing::new(String::new());
        for pair in query_part.split('&') {
            if pair.is_empty() {
                continue;
            }
            let (k, v) = pair.split_once('=').unwrap_or((pair, ""));
            let key_lower = k.to_ascii_lowercase();
            let val = percent_decode(v);
            match key_lower.as_str() {
                "secret" => secret_raw = Some(val),
                "pin" => pin = val,
                _ => {}
            }
        }
        let secret_str = secret_raw
            .filter(|s| !s.trim().is_empty())
            .ok_or_else(|| CryptoError::InvalidInput("motp URI missing secret".to_owned()))?;
        return Ok(OtpConfig {
            secret: Zeroizing::new(secret_str.trim().as_bytes().to_vec()),
            algorithm: OtpAlgorithm::Sha1,
            digits: 6,
            period_sec: 10,
            kind: OtpKind::Motp,
            counter: 0,
            pin,
        });
    }

    // KeeOtp query string without scheme: key=...&step=30&size=6&type=totp
    if trimmed.contains('=') && !trimmed.contains("://") {
        let mut key_raw: Option<Zeroizing<String>> = None;
        let mut algorithm = OtpAlgorithm::Sha1;
        let mut digits = 6u32;
        let mut period_sec = 30u32;
        let mut kind = OtpKind::Totp;
        let mut counter = 0u64;
        for pair in trimmed.split('&') {
            if pair.is_empty() {
                continue;
            }
            let (k, v) = pair.split_once('=').unwrap_or((pair, ""));
            let key_lower = k.to_ascii_lowercase();
            let val = percent_decode(v);
            match key_lower.as_str() {
                "key" | "secret" => key_raw = Some(val),
                "step" | "period" => {
                    if let Ok(p) = val.trim().parse::<u32>()
                        && (1..=3600).contains(&p)
                    {
                        period_sec = p;
                    }
                }
                "size" | "digits" => {
                    if let Ok(d) = val.trim().parse::<u32>()
                        && (1..=10).contains(&d)
                    {
                        digits = d;
                    }
                }
                "algorithm" => {
                    algorithm = parse_algorithm_str(&val)?;
                }
                "type" => match val.trim().to_ascii_lowercase().as_str() {
                    "hotp" => kind = OtpKind::Hotp,
                    "steam" | "s" => {
                        algorithm = OtpAlgorithm::Steam;
                        digits = 5;
                    }
                    _ => {}
                },
                "counter" => {
                    counter = val.trim().parse::<u64>().map_err(|_| {
                        CryptoError::InvalidInput("invalid HOTP counter".to_owned())
                    })?;
                    kind = OtpKind::Hotp;
                }
                _ => {}
            }
        }
        let secret_str = key_raw
            .ok_or_else(|| CryptoError::InvalidInput("KeeOtp string missing key".to_owned()))?;
        let secret = decode_base32(&secret_str)?;
        return Ok(OtpConfig {
            secret,
            algorithm,
            digits,
            period_sec,
            kind,
            counter,
            pin: Zeroizing::new(String::new()),
        });
    }

    let is_steam_scheme = lower.starts_with("steam://");
    let query_part = if let Some(idx) = trimmed.find('?') {
        &trimmed[idx + 1..]
    } else if is_steam_scheme {
        let raw = trimmed[8..].trim();
        let secret = decode_base32(raw)?;
        return Ok(OtpConfig {
            secret,
            algorithm: OtpAlgorithm::Steam,
            digits: 5,
            period_sec: 30,
            kind: OtpKind::Totp,
            counter: 0,
            pin: Zeroizing::new(String::new()),
        });
    } else {
        return Err(CryptoError::InvalidInput(
            "otpauth URI missing query parameters".to_owned(),
        ));
    };

    let mut kind = OtpKind::Totp;
    let mut encoder_steam = is_steam_scheme;
    if !is_steam_scheme {
        if lower.starts_with("otpauth://totp/") {
            kind = OtpKind::Totp;
        } else if lower.starts_with("otpauth://hotp/") {
            kind = OtpKind::Hotp;
        } else if lower.starts_with("otpauth://steam/") {
            kind = OtpKind::Totp;
            encoder_steam = true;
        } else if lower.starts_with("otpauth://yaotp/") {
            kind = OtpKind::Yandex;
        } else {
            return Err(CryptoError::InvalidInput(
                "unsupported otpauth URI scheme or type".to_owned(),
            ));
        }
    }

    let mut secret_raw: Option<Zeroizing<String>> = None;
    let mut algorithm = if encoder_steam {
        OtpAlgorithm::Steam
    } else {
        OtpAlgorithm::Sha1
    };
    let mut digits: u32 = if encoder_steam { 5 } else { 6 };
    let mut period_sec: u32 = 30;
    let mut counter: u64 = 0;
    let mut pin = Zeroizing::new(String::new());

    for pair in query_part.split('&') {
        if pair.is_empty() {
            continue;
        }
        let (k, v) = pair.split_once('=').unwrap_or((pair, ""));
        let key_lower = k.to_ascii_lowercase();
        let val = percent_decode(v);
        match key_lower.as_str() {
            "secret" => secret_raw = Some(val),
            "algorithm" => {
                let parsed_alg = parse_algorithm_str(&val)?;
                if parsed_alg == OtpAlgorithm::Steam {
                    encoder_steam = true;
                } else {
                    algorithm = parsed_alg;
                }
            }
            "encoder" => {
                if val.eq_ignore_ascii_case("steam") {
                    encoder_steam = true;
                }
            }
            "digits" => {
                let parsed = val.parse::<u32>().map_err(|_| {
                    CryptoError::InvalidInput("invalid TOTP digits parameter".to_owned())
                })?;
                if !(1..=10).contains(&parsed) {
                    return Err(CryptoError::InvalidInput(
                        "TOTP digits out of supported range 1..=10".to_owned(),
                    ));
                }
                digits = parsed;
            }
            "period" => {
                let parsed = val.parse::<u32>().map_err(|_| {
                    CryptoError::InvalidInput("invalid TOTP period parameter".to_owned())
                })?;
                if parsed == 0 || parsed > 3600 {
                    return Err(CryptoError::InvalidInput(
                        "TOTP period out of range 1..=3600".to_owned(),
                    ));
                }
                period_sec = parsed;
            }
            "counter" => {
                counter = val.trim().parse::<u64>().map_err(|_| {
                    CryptoError::InvalidInput("invalid HOTP counter parameter".to_owned())
                })?;
            }
            "pin" => pin = val,
            _ => {}
        }
    }

    if encoder_steam {
        algorithm = OtpAlgorithm::Steam;
        digits = 5;
    }

    let secret_str = secret_raw
        .ok_or_else(|| CryptoError::InvalidInput("otpauth URI missing secret".to_owned()))?;
    let secret = decode_base32(&secret_str)?;

    Ok(OtpConfig {
        secret,
        algorithm,
        digits,
        period_sec,
        kind,
        counter,
        pin,
    })
}

/// Parses KeePassXC / KeePassDX `TOTP Seed` + optional `TOTP Settings` (`<period>;<digits|S>[;<alg>]`).
pub fn parse_keepass_totp_fields(
    seed: &str,
    settings: Option<&str>,
) -> Result<OtpConfig, CryptoError> {
    let secret = decode_base32(seed)?;
    let mut period_sec = 30u32;
    let mut digits = 6u32;
    let mut algorithm = OtpAlgorithm::Sha1;
    let mut kind = OtpKind::Totp;
    let mut counter = 0u64;

    if let Some(raw_settings) = settings {
        let parts: Vec<&str> = raw_settings
            .trim()
            .split([';', ',', ' '])
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .collect();
        let mut positional_idx = 0usize;
        for token in parts {
            if let Some((k, v)) = token.split_once('=') {
                let kl = k.trim().to_ascii_lowercase();
                let vt = v.trim();
                match kl.as_str() {
                    "period" | "step" | "time_step" => {
                        if let Ok(p) = vt.parse::<u32>()
                            && (1..=3600).contains(&p)
                        {
                            period_sec = p;
                        }
                    }
                    "digits" | "length" => {
                        if let Ok(d) = vt.parse::<u32>()
                            && (1..=10).contains(&d)
                        {
                            digits = d;
                        }
                    }
                    "algorithm" | "algo" | "digest" => {
                        if let Ok(a) = parse_algorithm_str(vt) {
                            algorithm = a;
                        }
                    }
                    "counter" => {
                        if let Ok(c) = vt.parse::<u64>() {
                            counter = c;
                            kind = OtpKind::Hotp;
                        }
                    }
                    "type" | "otp_type" | "encoder" => match vt.to_ascii_lowercase().as_str() {
                        "hotp" => kind = OtpKind::Hotp,
                        "steam" | "s" => {
                            algorithm = OtpAlgorithm::Steam;
                            digits = 5;
                        }
                        _ => {}
                    },
                    _ => {}
                }
            } else if token.eq_ignore_ascii_case("S") || token.eq_ignore_ascii_case("STEAM") {
                algorithm = OtpAlgorithm::Steam;
                digits = 5;
                if positional_idx == 1 {
                    positional_idx += 1;
                }
            } else if token.eq_ignore_ascii_case("HOTP") {
                kind = OtpKind::Hotp;
            } else if token.to_ascii_uppercase().starts_with("SHA")
                || token.to_ascii_uppercase().starts_with("HMAC")
            {
                if let Ok(a) = parse_algorithm_str(token) {
                    algorithm = a;
                }
            } else if let Ok(num) = token.parse::<u32>() {
                match positional_idx {
                    0 if (1..=3600).contains(&num) => period_sec = num,
                    1 if (1..=10).contains(&num) => digits = num,
                    _ => {}
                }
                positional_idx += 1;
            }
        }
    }

    Ok(OtpConfig {
        secret,
        algorithm,
        digits,
        period_sec,
        kind,
        counter,
        pin: Zeroizing::new(String::new()),
    })
}

/// Parses KeePass 2.x native `TimeOtp-*` / `HmacOtp-*` or extended legacy TOTP/HOTP fields.
pub fn parse_keepass_entry_otp_fields<'a, F>(get_field: F) -> Option<OtpConfig>
where
    F: Fn(&str) -> Option<&'a str>,
{
    let non_empty = |name: &str| get_field(name).map(str::trim).filter(|v| !v.is_empty());

    // 1. Standard `otp` URI (otpauth://..., motp://..., steam://..., or KeeOtp query string)
    if let Some(otp_uri) = non_empty("otp")
        && let Ok(cfg) = parse_otpauth_uri(otp_uri)
    {
        return Some(cfg);
    }

    // 2. KeePass 2.x native TimeOtp-* fields
    if let Some(cfg) = parse_native_prefix(&get_field, "TimeOtp", false) {
        return Some(cfg);
    }

    // 3. Legacy TOTP Seed + TOTP Settings / Period / Digits / Algorithm / OTP Type / HOTP Counter
    let seed = non_empty("TOTP Seed").or_else(|| non_empty("TOTPSeed"));
    if let Some(seed_str) = seed {
        let settings = non_empty("TOTP Settings").or_else(|| non_empty("TOTPSettings"));
        if let Ok(mut cfg) = parse_keepass_totp_fields(seed_str, settings) {
            if let Some(p) = non_empty("TOTP Period")
                .or_else(|| non_empty("TOTPPeriod"))
                .and_then(|s| s.parse::<u32>().ok())
                .filter(|&p| (1..=3600).contains(&p))
            {
                cfg.period_sec = p;
            }
            if let Some(d) = non_empty("TOTP Digits")
                .or_else(|| non_empty("TOTPDigits"))
                .and_then(|s| s.parse::<u32>().ok())
                .filter(|&d| (1..=10).contains(&d))
            {
                cfg.digits = d;
            }
            if let Some(alg_str) = non_empty("TOTP Algorithm").or_else(|| non_empty("TOTPAlgorithm")) {
                if let Ok(a) = parse_algorithm_str(alg_str) {
                    cfg.algorithm = a;
                    if a == OtpAlgorithm::Steam {
                        cfg.digits = 5;
                    }
                } else {
                    return None;
                }
            }
            if let Some(c_str) = non_empty("HOTP Counter").or_else(|| non_empty("HOTPCounter")) {
                if let Ok(c) = c_str.parse::<u64>() {
                    cfg.counter = c;
                    cfg.kind = OtpKind::Hotp;
                } else {
                    return None;
                }
            }
            if let Some(t_str) = non_empty("OTP Type")
                .or_else(|| non_empty("OTPType"))
                .or_else(|| non_empty("TOTP Type"))
                .or_else(|| non_empty("TOTPType"))
            {
                match t_str.to_ascii_uppercase().as_str() {
                    "HOTP" => cfg.kind = OtpKind::Hotp,
                    "TOTP" => cfg.kind = OtpKind::Totp,
                    "STEAM" | "S" => {
                        cfg.kind = OtpKind::Totp;
                        cfg.algorithm = OtpAlgorithm::Steam;
                        cfg.digits = 5;
                    }
                    "YANDEX" | "YAOTP" => cfg.kind = OtpKind::Yandex,
                    "MOTP" => cfg.kind = OtpKind::Motp,
                    _ => {}
                }
            }
            return Some(cfg);
        }
    }

    // 4. KeePass 2.x native HmacOtp-* fields
    parse_native_prefix(&get_field, "HmacOtp", true)
}

fn parse_native_prefix<'a, F>(get_field: &F, prefix: &str, is_hotp: bool) -> Option<OtpConfig>
where
    F: Fn(&str) -> Option<&'a str>,
{
    let suffixes = ["Secret", "Secret-Hex", "Secret-Base32", "Secret-Base64"];
    let mut found: Vec<(&str, &str)> = Vec::new();
    for suffix in suffixes {
        let key = format!("{prefix}-{suffix}");
        if let Some(v) = get_field(&key)
            && !v.is_empty()
        {
            found.push((suffix, v));
        }
    }
    // KeePass requires exactly one encoding.
    if found.len() != 1 {
        return None;
    }
    let (encoding, raw) = found[0];
    let secret = match encoding {
        "Secret" => Zeroizing::new(raw.as_bytes().to_vec()),
        "Secret-Hex" => decode_hex_bytes(raw).ok()?,
        "Secret-Base64" => {
            let clean: String = raw.chars().filter(|c| !c.is_whitespace()).collect();
            let bytes = BASE64_STD.decode(&clean).ok()?;
            if bytes.is_empty() {
                return None;
            }
            Zeroizing::new(bytes)
        }
        _ => decode_base32(raw).ok()?,
    };
    if secret.is_empty() {
        return None;
    }

    if is_hotp {
        let counter = match get_field("HmacOtp-Counter").map(str::trim).filter(|s| !s.is_empty()) {
            Some(c_str) => c_str.parse::<u64>().ok()?,
            None => 0,
        };
        Some(OtpConfig {
            secret,
            algorithm: OtpAlgorithm::Sha1,
            digits: 6,
            period_sec: 30,
            kind: OtpKind::Hotp,
            counter,
            pin: Zeroizing::new(String::new()),
        })
    } else {
        let period_sec = get_field("TimeOtp-Period")
            .and_then(|s| s.trim().parse::<u32>().ok())
            .filter(|&p| (1..=3600).contains(&p))
            .unwrap_or(30);
        let digits = get_field("TimeOtp-Length")
            .and_then(|s| s.trim().parse::<u32>().ok())
            .filter(|&d| (1..=10).contains(&d))
            .unwrap_or(6);
        let algorithm = match get_field("TimeOtp-Algorithm").map(str::trim).filter(|s| !s.is_empty()) {
            Some(a) => parse_algorithm_str(a).ok()?,
            None => OtpAlgorithm::Sha1,
        };
        Some(OtpConfig {
            secret,
            algorithm,
            digits: if algorithm == OtpAlgorithm::Steam { 5 } else { digits },
            period_sec,
            kind: OtpKind::Totp,
            counter: 0,
            pin: Zeroizing::new(String::new()),
        })
    }
}

/// Formats `TOTP Settings` string (`<period>;<digits|S>[;<alg>]`) for KeePassDX/KeePassXC parity.
pub fn format_keepass_totp_settings(config: &OtpConfig) -> String {
    match config.algorithm {
        OtpAlgorithm::Steam => format!("{};S", config.period_sec),
        OtpAlgorithm::Sha1 => format!("{};{}", config.period_sec, config.digits),
        OtpAlgorithm::Sha256 => format!("{};{};SHA256", config.period_sec, config.digits),
        OtpAlgorithm::Sha512 => format!("{};{};SHA512", config.period_sec, config.digits),
    }
}

/// All KeePass 2.x / KeePassXC / KeePassDX / Monica OTP field keys that must be
/// cleared before writing an updated OTP configuration.
pub const KEEPASS_OTP_FIELD_KEYS: &[&str] = &[
    "otp",
    "TOTP Seed",
    "TOTP Settings",
    "TOTP Period",
    "TOTP Digits",
    "TOTP Algorithm",
    "OTP Type",
    "HOTP Counter",
    "TOTPSeed",
    "TOTPSettings",
    "TOTPPeriod",
    "TOTPDigits",
    "TOTPAlgorithm",
    "OTPType",
    "TOTP Type",
    "TOTPType",
    "HOTPCounter",
    "TimeOtp-Secret",
    "TimeOtp-Secret-Hex",
    "TimeOtp-Secret-Base32",
    "TimeOtp-Secret-Base64",
    "TimeOtp-Length",
    "TimeOtp-Period",
    "TimeOtp-Algorithm",
    "HmacOtp-Secret",
    "HmacOtp-Secret-Hex",
    "HmacOtp-Secret-Base32",
    "HmacOtp-Secret-Base64",
    "HmacOtp-Counter",
    "MonicaTotpData",
];

pub fn is_keepass_otp_field_key(key: &str) -> bool {
    KEEPASS_OTP_FIELD_KEYS
        .iter()
        .any(|candidate| candidate.eq_ignore_ascii_case(key))
}

#[derive(Debug, Clone)]
pub struct KeePassOtpField {
    pub key: &'static str,
    pub value: Zeroizing<String>,
    pub protected: bool,
}

#[derive(Debug, Clone)]
pub struct KeePassOtpWritePlan {
    pub keys_to_clear: Vec<&'static str>,
    pub fields: Vec<KeePassOtpField>,
}

#[derive(Debug, Clone)]
pub struct HotpAdvanceResult {
    pub code: String,
    pub previous_counter: u64,
    pub next_counter: u64,
    pub updated_config: OtpConfig,
    pub write_plan: KeePassOtpWritePlan,
}

fn percent_encode_rfc3986(input: &str) -> Zeroizing<String> {
    const HEX: &[u8; 16] = b"0123456789ABCDEF";
    let mut out = Zeroizing::new(String::with_capacity(input.len()));
    for b in input.bytes() {
        if b.is_ascii_alphanumeric() || matches!(b, b'-' | b'.' | b'_' | b'~') {
            out.push(b as char);
        } else {
            out.push('%');
            out.push(HEX[(b >> 4) as usize] as char);
            out.push(HEX[(b & 0x0f) as usize] as char);
        }
    }
    out
}

/// Serializes an `OtpConfig` into a canonical URI (`otpauth://...` or `motp://...`)
/// with RFC 3986 percent-encoding so mOTP/Yandex PINs with leading zeros or special
/// characters round-trip losslessly.
pub fn format_otpauth_uri(
    config: &OtpConfig,
    label: &str,
    issuer: Option<&str>,
) -> Zeroizing<String> {
    let encoded_label = percent_encode_rfc3986(if label.trim().is_empty() { "Account" } else { label.trim() });
    if config.kind == OtpKind::Motp {
        let secret_str = std::str::from_utf8(&config.secret).unwrap_or_default().trim();
        let encoded_secret = percent_encode_rfc3986(secret_str);
        let mut uri = Zeroizing::new(format!("motp://{}?secret={}", encoded_label.as_str(), encoded_secret.as_str()));
        if !config.pin.is_empty() {
            let encoded_pin = percent_encode_rfc3986(config.pin.as_str());
            uri.push_str("&pin=");
            uri.push_str(encoded_pin.as_str());
        }
        return uri;
    }

    let scheme_kind = if config.algorithm == OtpAlgorithm::Steam {
        "totp"
    } else {
        match config.kind {
            OtpKind::Totp => "totp",
            OtpKind::Hotp => "hotp",
            OtpKind::Yandex => "yaotp",
            OtpKind::Motp => "totp",
        }
    };
    let secret_b32 = encode_base32(&config.secret);
    let mut uri = Zeroizing::new(format!(
        "otpauth://{scheme_kind}/{}?secret={}",
        encoded_label.as_str(),
        secret_b32.as_str()
    ));
    if let Some(iss) = issuer.map(str::trim).filter(|s| !s.is_empty()) {
        let enc_iss = percent_encode_rfc3986(iss);
        uri.push_str("&issuer=");
        uri.push_str(enc_iss.as_str());
    }
    match config.algorithm {
        OtpAlgorithm::Steam => uri.push_str("&encoder=steam&digits=5"),
        OtpAlgorithm::Sha1 => uri.push_str(&format!("&algorithm=SHA1&digits={}", config.digits)),
        OtpAlgorithm::Sha256 => uri.push_str(&format!("&algorithm=SHA256&digits={}", config.digits)),
        OtpAlgorithm::Sha512 => uri.push_str(&format!("&algorithm=SHA512&digits={}", config.digits)),
    }
    match config.kind {
        OtpKind::Hotp => uri.push_str(&format!("&counter={}", config.counter)),
        OtpKind::Totp | OtpKind::Yandex => uri.push_str(&format!("&period={}", config.period_sec)),
        OtpKind::Motp => {}
    }
    if config.kind == OtpKind::Yandex && !config.pin.is_empty() {
        let encoded_pin = percent_encode_rfc3986(config.pin.as_str());
        uri.push_str("&pin=");
        uri.push_str(encoded_pin.as_str());
    }
    uri
}

/// Updates the `counter=` parameter of an `otpauth://hotp/...` URI in place,
/// preserving secret encoding, custom query parameters, and any `#fragment`.
pub fn update_hotp_uri_counter(uri: &str, new_counter: u64) -> Zeroizing<String> {
    let trimmed = uri.trim();
    let (without_frag, frag) = match trimmed.split_once('#') {
        Some((before, f)) => (before, Some(f)),
        None => (trimmed, None),
    };
    let mut out = Zeroizing::new(String::with_capacity(trimmed.len() + 16));
    if let Some((prefix, query)) = without_frag.split_once('?') {
        out.push_str(prefix);
        out.push('?');
        let mut replaced = false;
        let mut first = true;
        for pair in query.split('&') {
            if pair.is_empty() {
                continue;
            }
            if !first {
                out.push('&');
            }
            first = false;
            let (k, _) = pair.split_once('=').unwrap_or((pair, ""));
            if k.eq_ignore_ascii_case("counter") {
                out.push_str(k);
                out.push('=');
                out.push_str(&new_counter.to_string());
                replaced = true;
            } else {
                out.push_str(pair);
            }
        }
        if !replaced {
            if !first {
                out.push('&');
            }
            out.push_str(&format!("counter={new_counter}"));
        }
    } else {
        out.push_str(without_frag);
        out.push_str(&format!("?counter={new_counter}"));
    }
    if let Some(f) = frag {
        out.push('#');
        out.push_str(f);
    }
    out
}

/// Builds a conflict-free KeePass / Monica OTP write plan:
/// - High-order SHA-256/SHA-512 TOTP writes `TimeOtp-*` alongside `otp` / `TOTP *`.
/// - HOTP writes KeePass 2.x native `HmacOtp-*` ONLY for SHA-1 6-digit HOTP so KeePass 2.x
///   does not miscalculate SHA-256/512 or 8-digit HOTP entries.
pub fn build_keepass_otp_write_plan(
    config: &OtpConfig,
    override_otp_uri: Option<&str>,
) -> KeePassOtpWritePlan {
    let mut fields = Vec::new();
    let otp_uri = match override_otp_uri.map(str::trim).filter(|s| !s.is_empty()) {
        Some(raw) => Zeroizing::new(raw.to_owned()),
        None => format_otpauth_uri(config, "Account", None),
    };
    fields.push(KeePassOtpField {
        key: "otp",
        value: otp_uri,
        protected: true,
    });

    match config.kind {
        OtpKind::Totp => {
            let seed_b32 = encode_base32(&config.secret);
            let otp_type = if config.algorithm == OtpAlgorithm::Steam {
                "STEAM"
            } else {
                "TOTP"
            };
            let alg_short = match config.algorithm {
                OtpAlgorithm::Sha1 | OtpAlgorithm::Steam => "SHA1",
                OtpAlgorithm::Sha256 => "SHA256",
                OtpAlgorithm::Sha512 => "SHA512",
            };
            fields.push(KeePassOtpField {
                key: "OTP Type",
                value: Zeroizing::new(otp_type.to_owned()),
                protected: false,
            });
            fields.push(KeePassOtpField {
                key: "TOTP Seed",
                value: seed_b32.clone(),
                protected: true,
            });
            fields.push(KeePassOtpField {
                key: "TOTP Settings",
                value: Zeroizing::new(format_keepass_totp_settings(config)),
                protected: false,
            });
            fields.push(KeePassOtpField {
                key: "TOTP Period",
                value: Zeroizing::new(config.period_sec.to_string()),
                protected: false,
            });
            fields.push(KeePassOtpField {
                key: "TOTP Digits",
                value: Zeroizing::new(config.digits.to_string()),
                protected: false,
            });
            fields.push(KeePassOtpField {
                key: "TOTP Algorithm",
                value: Zeroizing::new(alg_short.to_owned()),
                protected: false,
            });
            if config.algorithm != OtpAlgorithm::Steam && config.digits <= 8 {
                let kp_alg = match config.algorithm {
                    OtpAlgorithm::Sha1 | OtpAlgorithm::Steam => "HMAC-SHA-1",
                    OtpAlgorithm::Sha256 => "HMAC-SHA-256",
                    OtpAlgorithm::Sha512 => "HMAC-SHA-512",
                };
                fields.push(KeePassOtpField {
                    key: "TimeOtp-Secret-Base32",
                    value: seed_b32,
                    protected: true,
                });
                fields.push(KeePassOtpField {
                    key: "TimeOtp-Period",
                    value: Zeroizing::new(config.period_sec.to_string()),
                    protected: false,
                });
                fields.push(KeePassOtpField {
                    key: "TimeOtp-Length",
                    value: Zeroizing::new(config.digits.to_string()),
                    protected: false,
                });
                fields.push(KeePassOtpField {
                    key: "TimeOtp-Algorithm",
                    value: Zeroizing::new(kp_alg.to_owned()),
                    protected: false,
                });
            }
        }
        OtpKind::Hotp => {
            let seed_b32 = encode_base32(&config.secret);
            let alg_short = match config.algorithm {
                OtpAlgorithm::Sha1 | OtpAlgorithm::Steam => "SHA1",
                OtpAlgorithm::Sha256 => "SHA256",
                OtpAlgorithm::Sha512 => "SHA512",
            };
            fields.push(KeePassOtpField {
                key: "OTP Type",
                value: Zeroizing::new("HOTP".to_owned()),
                protected: false,
            });
            fields.push(KeePassOtpField {
                key: "HOTP Counter",
                value: Zeroizing::new(config.counter.to_string()),
                protected: false,
            });
            fields.push(KeePassOtpField {
                key: "TOTP Digits",
                value: Zeroizing::new(config.digits.to_string()),
                protected: false,
            });
            fields.push(KeePassOtpField {
                key: "TOTP Algorithm",
                value: Zeroizing::new(alg_short.to_owned()),
                protected: false,
            });
            // KeePass 2.x native HmacOtp-* only supports SHA-1 6-digit HOTP.
            if config.algorithm == OtpAlgorithm::Sha1 && config.digits == 6 {
                fields.push(KeePassOtpField {
                    key: "HmacOtp-Secret-Base32",
                    value: seed_b32,
                    protected: true,
                });
                fields.push(KeePassOtpField {
                    key: "HmacOtp-Counter",
                    value: Zeroizing::new(config.counter.to_string()),
                    protected: false,
                });
            }
        }
        OtpKind::Motp => {
            fields.push(KeePassOtpField {
                key: "OTP Type",
                value: Zeroizing::new("MOTP".to_owned()),
                protected: false,
            });
        }
        OtpKind::Yandex => {
            fields.push(KeePassOtpField {
                key: "OTP Type",
                value: Zeroizing::new("YANDEX".to_owned()),
                protected: false,
            });
        }
    }

    KeePassOtpWritePlan {
        keys_to_clear: KEEPASS_OTP_FIELD_KEYS.to_vec(),
        fields,
    }
}

/// Atomically advances a counter-based HOTP config (`counter -> counter + 1`),
/// computes the next RFC 4226 code, and builds the conflict-free write plan.
pub fn advance_hotp_counter(
    config: &OtpConfig,
    existing_otp_uri: Option<&str>,
) -> Result<HotpAdvanceResult, CryptoError> {
    if config.kind != OtpKind::Hotp {
        return Err(CryptoError::InvalidInput(
            "cannot advance counter on non-HOTP entry".to_owned(),
        ));
    }
    let previous_counter = config.counter;
    let next_counter = previous_counter
        .checked_add(1)
        .ok_or_else(|| CryptoError::InvalidInput("HOTP counter overflow".to_owned()))?;
    let mut updated_config = config.clone();
    updated_config.counter = next_counter;
    let code = generate_hotp(&updated_config)?;
    let updated_uri = existing_otp_uri
        .map(str::trim)
        .filter(|u| !u.is_empty())
        .map(|u| update_hotp_uri_counter(u, next_counter));
    let write_plan = build_keepass_otp_write_plan(
        &updated_config,
        updated_uri.as_deref().map(String::as_str),
    );
    Ok(HotpAdvanceResult {
        code,
        previous_counter,
        next_counter,
        updated_config,
        write_plan,
    })
}

/// Computes an RFC 4226 HOTP code for the given counter-based `OtpConfig`.
pub fn generate_hotp(config: &OtpConfig) -> Result<String, CryptoError> {
    compute_hmac_otp(&config.secret, config.counter, config.algorithm, config.digits)
}

/// Computes OTP code, period, and remaining seconds for the given epoch timestamp.
/// Supports RFC 6238 TOTP, Steam Guard, RFC 4226 HOTP, Yandex (`yaotp`), and mOTP (`motp://`).
pub fn generate_totp(
    config: &OtpConfig,
    now_epoch_sec: i64,
    steam_time_offset_sec: i64,
) -> Result<(String, u32, u32), CryptoError> {
    match config.kind {
        OtpKind::Hotp => {
            let code = generate_hotp(config)?;
            return Ok((code, 0, 0));
        }
        OtpKind::Motp => {
            let period = config.period_sec.max(1);
            let digits = config.digits.clamp(1, 10) as usize;
            let now_u64 = u64::try_from(now_epoch_sec.max(0)).unwrap_or(0);
            let counter = now_u64 / u64::from(period);
            let remaining = (u64::from(period) - (now_u64 % u64::from(period))) as u32;
            let secret_str = std::str::from_utf8(&config.secret).unwrap_or_default();
            let preimage = Zeroizing::new(format!("{counter}{secret_str}{}", config.pin.as_str()));
            let digest = md5_digest(preimage.as_bytes());
            // Match Monica TotpGenerator.kt: lowercase 32-char MD5 hex -> filter ASCII digits -> take/pad to `digits`
            let mut full_hex = String::with_capacity(32);
            for &b in &digest {
                use std::fmt::Write;
                let _ = write!(&mut full_hex, "{b:02x}");
            }
            let mut code: String = full_hex
                .chars()
                .filter(char::is_ascii_digit)
                .take(digits)
                .collect();
            while code.len() < digits {
                code.push('0');
            }
            return Ok((code, period, remaining));
        }
        OtpKind::Totp | OtpKind::Yandex => {}
    }

    if config.period_sec == 0 {
        return Err(CryptoError::InvalidInput("TOTP period cannot be zero".to_owned()));
    }
    let effective_time = if config.algorithm == OtpAlgorithm::Steam {
        now_epoch_sec.saturating_add(steam_time_offset_sec)
    } else {
        now_epoch_sec
    };
    let effective_u64 = u64::try_from(effective_time.max(0)).unwrap_or(0);
    let period = u64::from(config.period_sec);
    let counter = effective_u64 / period;
    let remaining = (period - (effective_u64 % period)) as u32;

    let code = compute_hmac_otp(&config.secret, counter, config.algorithm, config.digits)?;
    Ok((code, config.period_sec, remaining))
}

fn compute_hmac_otp(
    secret: &[u8],
    counter: u64,
    algorithm: OtpAlgorithm,
    digits: u32,
) -> Result<String, CryptoError> {
    let counter_bytes = counter.to_be_bytes();

    let digest: Vec<u8> = match algorithm {
        OtpAlgorithm::Sha1 | OtpAlgorithm::Steam => {
            let mut mac = <Hmac<Sha1> as KeyInit>::new_from_slice(secret)
                .map_err(|_| CryptoError::Crypto("invalid HMAC-SHA1 key".to_owned()))?;
            mac.update(&counter_bytes);
            mac.finalize().into_bytes().to_vec()
        }
        OtpAlgorithm::Sha256 => {
            let mut mac = <Hmac<Sha256> as KeyInit>::new_from_slice(secret)
                .map_err(|_| CryptoError::Crypto("invalid HMAC-SHA256 key".to_owned()))?;
            mac.update(&counter_bytes);
            mac.finalize().into_bytes().to_vec()
        }
        OtpAlgorithm::Sha512 => {
            let mut mac = <Hmac<Sha512> as KeyInit>::new_from_slice(secret)
                .map_err(|_| CryptoError::Crypto("invalid HMAC-SHA512 key".to_owned()))?;
            mac.update(&counter_bytes);
            mac.finalize().into_bytes().to_vec()
        }
    };

    let offset = usize::from(*digest.last().ok_or_else(|| {
        CryptoError::Crypto("empty HMAC digest".to_owned())
    })? & 0x0f);
    if offset + 4 > digest.len() {
        return Err(CryptoError::Crypto("truncated HMAC digest".to_owned()));
    }
    let truncated = u32::from_be_bytes([
        digest[offset] & 0x7f,
        digest[offset + 1],
        digest[offset + 2],
        digest[offset + 3],
    ]);

    if algorithm == OtpAlgorithm::Steam {
        let mut full_code = truncated;
        let mut chars = String::with_capacity(5);
        for _ in 0..5 {
            let idx = (full_code % 26) as usize;
            chars.push(STEAM_ALPHABET[idx] as char);
            full_code /= 26;
        }
        Ok(chars)
    } else {
        if !(1..=10).contains(&digits) {
            return Err(CryptoError::InvalidInput(
                "TOTP digits must be between 1 and 10".to_owned(),
            ));
        }
        let modulus = 10u64.pow(digits);
        let numeric = u64::from(truncated) % modulus;
        Ok(format!("{numeric:0width$}", width = digits as usize))
    }
}

/// Minimal RFC 1321 MD5 used strictly for legacy mOTP (`motp://`) compatibility.
fn md5_digest(input: &[u8]) -> [u8; 16] {
    const S: [u32; 64] = [
        7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22,
        5,  9, 14, 20, 5,  9, 14, 20, 5,  9, 14, 20, 5,  9, 14, 20,
        4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23,
        6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21,
    ];
    const K: [u32; 64] = [
        0xd76aa478, 0xe8c7b756, 0x242070db, 0xc1bdceee, 0xf57c0faf, 0x4787c62a, 0xa8304613, 0xfd469501,
        0x698098d8, 0x8b44f7af, 0xffff5bb1, 0x895cd7be, 0x6b901122, 0xfd987193, 0xa679438e, 0x49b40821,
        0xf61e2562, 0xc040b340, 0x265e5a51, 0xe9b6c7aa, 0xd62f105d, 0x02441453, 0xd8a1e681, 0xe7d3fbc8,
        0x21e1cde6, 0xc33707d6, 0xf4d50d87, 0x455a14ed, 0xa9e3e905, 0xfcefa3f8, 0x676f02d9, 0x8d2a4c8a,
        0xfffa3942, 0x8771f681, 0x6d9d6122, 0xfde5380c, 0xa4beea44, 0x4bdecfa9, 0xf6bb4b60, 0xbebfbc70,
        0x289b7ec6, 0xeaa127fa, 0xd4ef3085, 0x04881d05, 0xd9d4d039, 0xe6db99e5, 0x1fa27cf8, 0xc4ac5665,
        0xf4292244, 0x432aff97, 0xab9423a7, 0xfc93a039, 0x655b59c3, 0x8f0ccc92, 0xffeff47d, 0x85845dd1,
        0x6fa87e4f, 0xfe2ce6e0, 0xa3014314, 0x4e0811a1, 0xf7537e82, 0xbd3af235, 0x2ad7d2bb, 0xeb86d391,
    ];

    let bit_len = (input.len() as u64).wrapping_mul(8);
    let mut msg = input.to_vec();
    msg.push(0x80);
    while (msg.len() % 64) != 56 {
        msg.push(0);
    }
    msg.extend_from_slice(&bit_len.to_le_bytes());

    let mut a0: u32 = 0x6745_2301;
    let mut b0: u32 = 0xefcd_ab89;
    let mut c0: u32 = 0x98ba_dcfe;
    let mut d0: u32 = 0x1032_5476;

    for chunk in msg.as_chunks::<64>().0 {
        let mut m = [0u32; 16];
        for (i, word) in m.iter_mut().enumerate() {
            let o = i * 4;
            *word = u32::from_le_bytes([chunk[o], chunk[o + 1], chunk[o + 2], chunk[o + 3]]);
        }
        let (mut a, mut b, mut c, mut d) = (a0, b0, c0, d0);
        for i in 0..64 {
            let (f, g) = match i {
                0..=15 => ((b & c) | ((!b) & d), i),
                16..=31 => ((d & b) | ((!d) & c), (5 * i + 1) % 16),
                32..=47 => (b ^ c ^ d, (3 * i + 5) % 16),
                _ => (c ^ (b | (!d)), (7 * i) % 16),
            };
            let temp = d;
            d = c;
            c = b;
            let sum = a.wrapping_add(f).wrapping_add(K[i]).wrapping_add(m[g]);
            b = b.wrapping_add(sum.rotate_left(S[i]));
            a = temp;
        }
        a0 = a0.wrapping_add(a);
        b0 = b0.wrapping_add(b);
        c0 = c0.wrapping_add(c);
        d0 = d0.wrapping_add(d);
    }

    let mut out = [0u8; 16];
    out[0..4].copy_from_slice(&a0.to_le_bytes());
    out[4..8].copy_from_slice(&b0.to_le_bytes());
    out[8..12].copy_from_slice(&c0.to_le_bytes());
    out[12..16].copy_from_slice(&d0.to_le_bytes());
    out
}

fn percent_decode(input: &str) -> Zeroizing<String> {
    let bytes = input.as_bytes();
    let mut out = Zeroizing::new(Vec::with_capacity(bytes.len()));
    let mut i = 0;
    while i < bytes.len() {
        if bytes[i] == b'%'
            && i + 2 < bytes.len()
            && let (Some(hi), Some(lo)) = (hex_nibble(bytes[i + 1]), hex_nibble(bytes[i + 2]))
        {
            out.push((hi << 4) | lo);
            i += 3;
            continue;
        }
        if bytes[i] == b'+' {
            out.push(b' ');
        } else {
            out.push(bytes[i]);
        }
        i += 1;
    }
    Zeroizing::new(String::from_utf8_lossy(&out).into_owned())
}

fn hex_nibble(b: u8) -> Option<u8> {
    match b {
        b'0'..=b'9' => Some(b - b'0'),
        b'a'..=b'f' => Some(b - b'a' + 10),
        b'A'..=b'F' => Some(b - b'A' + 10),
        _ => None,
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::collections::HashMap;

    #[test]
    fn rfc6238_sha1_sha256_sha512_vectors() {
        let sha1_cfg = OtpConfig {
            secret: Zeroizing::new(b"12345678901234567890".to_vec()),
            algorithm: OtpAlgorithm::Sha1,
            digits: 8,
            period_sec: 30,
            kind: OtpKind::Totp,
            counter: 0,
            pin: Zeroizing::new(String::new()),
        };
        let (code, period, rem) = generate_totp(&sha1_cfg, 59, 0).unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(code, "94287082");
        assert_eq!(period, 30);
        assert_eq!(rem, 1);

        let sha256_cfg = OtpConfig {
            secret: Zeroizing::new(b"12345678901234567890123456789012".to_vec()),
            algorithm: OtpAlgorithm::Sha256,
            digits: 8,
            period_sec: 30,
            kind: OtpKind::Totp,
            counter: 0,
            pin: Zeroizing::new(String::new()),
        };
        let (code256, _, _) = generate_totp(&sha256_cfg, 59, 0).unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(code256, "46119246");

        let sha512_cfg = OtpConfig {
            secret: Zeroizing::new(
                b"1234567890123456789012345678901234567890123456789012345678901234".to_vec(),
            ),
            algorithm: OtpAlgorithm::Sha512,
            digits: 8,
            period_sec: 30,
            kind: OtpKind::Totp,
            counter: 0,
            pin: Zeroizing::new(String::new()),
        };
        let (code512, _, _) = generate_totp(&sha512_cfg, 59, 0).unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(code512, "90693936");
    }

    #[test]
    fn rfc4226_hotp_vectors_and_native_fields() {
        // RFC 4226 Appendix D: secret "12345678901234567890" (Base32: GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ)
        let cfg = parse_otpauth_uri(
            "otpauth://hotp/Test:alice?secret=GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ&counter=0",
        )
        .unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(cfg.kind, OtpKind::Hotp);
        assert_eq!(generate_hotp(&cfg).unwrap_or_else(|e| panic!("{e}")), "755224");
        let (code_via_totp, period, _) = generate_totp(&cfg, 0, 0).unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(code_via_totp, "755224");
        assert_eq!(period, 0);

        let mut map = HashMap::new();
        map.insert("HmacOtp-Secret-Hex", "3132333435363738393031323334353637383930");
        map.insert("HmacOtp-Counter", "1");
        let native_hotp = parse_keepass_entry_otp_fields(|k| map.get(k).copied())
            .unwrap_or_else(|| panic!("HmacOtp should parse"));
        assert_eq!(native_hotp.kind, OtpKind::Hotp);
        assert_eq!(generate_hotp(&native_hotp).unwrap_or_else(|e| panic!("{e}")), "287082");
    }

    #[test]
    fn keepass_timeotp_all_encodings_and_yaotp_motp() {
        // TimeOtp-Secret (UTF-8)
        let mut m1 = HashMap::new();
        m1.insert("TimeOtp-Secret", "12345678901234567890");
        m1.insert("TimeOtp-Length", "8");
        m1.insert("TimeOtp-Period", "30");
        m1.insert("TimeOtp-Algorithm", "HMAC-SHA-1");
        let c1 = parse_keepass_entry_otp_fields(|k| m1.get(k).copied())
            .unwrap_or_else(|| panic!("TimeOtp-Secret should parse"));
        assert_eq!(generate_totp(&c1, 59, 0).unwrap_or_else(|e| panic!("{e}")).0, "94287082");

        // TimeOtp-Secret-Base64
        let mut m2 = HashMap::new();
        let b64 = BASE64_STD.encode(b"12345678901234567890");
        m2.insert("TimeOtp-Secret-Base64", b64.as_str());
        m2.insert("TimeOtp-Length", "8");
        let c2 = parse_keepass_entry_otp_fields(|k| m2.get(k).copied())
            .unwrap_or_else(|| panic!("TimeOtp-Secret-Base64 should parse"));
        assert_eq!(generate_totp(&c2, 59, 0).unwrap_or_else(|e| panic!("{e}")).0, "94287082");

        // TimeOtp-Secret-Base32 + HMAC-SHA-256
        let mut m3 = HashMap::new();
        let b32 = encode_base32(b"12345678901234567890123456789012");
        m3.insert("TimeOtp-Secret-Base32", b32.as_str());
        m3.insert("TimeOtp-Length", "8");
        m3.insert("TimeOtp-Algorithm", "HMAC-SHA-256");
        let c3 = parse_keepass_entry_otp_fields(|k| m3.get(k).copied())
            .unwrap_or_else(|| panic!("TimeOtp-Secret-Base32 should parse"));
        assert_eq!(generate_totp(&c3, 59, 0).unwrap_or_else(|e| panic!("{e}")).0, "46119246");

        // yaotp
        let ya = parse_otpauth_uri("otpauth://yaotp/Yandex:user?secret=JBSWY3DPEHPK3PXP&pin=1234")
            .unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(ya.kind, OtpKind::Yandex);
        assert_eq!(ya.pin.as_str(), "1234");
        assert_eq!(generate_totp(&ya, 1_700_000_000, 0).unwrap_or_else(|e| panic!("{e}")).0.len(), 6);
        let ya8 = parse_otpauth_uri("otpauth://yaotp/Yandex:user?secret=JBSWY3DPEHPK3PXP&digits=8&pin=0042")
            .unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(ya8.digits, 8);
        assert_eq!(ya8.pin.as_str(), "0042");

        // motp (Monica TotpGenerator.kt digits-only parity)
        let motp = parse_otpauth_uri("motp://Corp:alice?secret=deadbeef01234567&pin=1234")
            .unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(motp.kind, OtpKind::Motp);
        let (motp_code, period, _) =
            generate_totp(&motp, 1_700_000_000, 0).unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(period, 10);
        assert_eq!(motp_code.len(), 6);
        assert!(motp_code.chars().all(|c| c.is_ascii_digit()));
    }

    #[test]
    fn steam_guard_totp_and_offset() {
        let cfg = parse_otpauth_uri(
            "otpauth://totp/Steam:alice?secret=GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ&encoder=steam",
        )
        .unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(cfg.algorithm, OtpAlgorithm::Steam);
        assert_eq!(cfg.digits, 5);
        let (code_a, _, _) = generate_totp(&cfg, 1_700_000_000, 0).unwrap_or_else(|e| panic!("{e}"));
        let (code_b, _, _) =
            generate_totp(&cfg, 1_699_999_970, 30).unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(code_a.len(), 5);
        assert_eq!(code_a, code_b);
        assert!(code_a.bytes().all(|b| STEAM_ALPHABET.contains(&b)));
    }

    #[test]
    fn keepass_dual_format_totp_seed_and_settings() {
        let cfg = parse_keepass_totp_fields("JBSWY3DPEHPK3PXP", Some("30;8;SHA256"))
            .unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(cfg.algorithm, OtpAlgorithm::Sha256);
        assert_eq!(cfg.digits, 8);
        assert_eq!(cfg.period_sec, 30);
        assert_eq!(format_keepass_totp_settings(&cfg), "30;8;SHA256");

        let steam = parse_keepass_totp_fields("JBSWY3DPEHPK3PXP", Some("30;S"))
            .unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(steam.algorithm, OtpAlgorithm::Steam);
        assert_eq!(format_keepass_totp_settings(&steam), "30;S");
    }
}
