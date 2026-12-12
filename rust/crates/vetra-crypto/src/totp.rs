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

#[derive(Debug, Clone)]
pub struct OtpConfig {
    pub secret: Zeroizing<Vec<u8>>,
    pub algorithm: OtpAlgorithm,
    pub digits: u32,
    pub period_sec: u32,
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

/// Parses an `otpauth://totp/...` URI (including `encoder=steam` / `steam://` conventions).
pub fn parse_otpauth_uri(uri: &str) -> Result<OtpConfig, CryptoError> {
    let trimmed = uri.trim();
    let is_steam_scheme = trimmed.starts_with("steam://");
    let query_part = if let Some(idx) = trimmed.find('?') {
        &trimmed[idx + 1..]
    } else if is_steam_scheme {
        let raw = trimmed.trim_start_matches("steam://").trim();
        let secret = decode_base32(raw)?;
        return Ok(OtpConfig {
            secret,
            algorithm: OtpAlgorithm::Steam,
            digits: 5,
            period_sec: 30,
        });
    } else {
        return Err(CryptoError::InvalidInput(
            "otpauth URI missing query parameters".to_owned(),
        ));
    };

    if !is_steam_scheme && !trimmed.to_ascii_lowercase().starts_with("otpauth://totp/") {
        return Err(CryptoError::InvalidInput(
            "only otpauth://totp/ or steam:// URIs are supported".to_owned(),
        ));
    }

    let mut secret_raw: Option<Zeroizing<String>> = None;
    let mut algorithm = if is_steam_scheme {
        OtpAlgorithm::Steam
    } else {
        OtpAlgorithm::Sha1
    };
    let mut digits: u32 = if is_steam_scheme { 5 } else { 6 };
    let mut period_sec: u32 = 30;
    let mut encoder_steam = false;

    for pair in query_part.split('&') {
        if pair.is_empty() {
            continue;
        }
        let (k, v) = pair.split_once('=').unwrap_or((pair, ""));
        let key_lower = k.to_ascii_lowercase();
        let val = percent_decode(v);
        match key_lower.as_str() {
            "secret" => secret_raw = Some(val),
            "algorithm" => match val.to_ascii_uppercase().as_str() {
                "SHA1" | "SHA-1" => algorithm = OtpAlgorithm::Sha1,
                "SHA256" | "SHA-256" => algorithm = OtpAlgorithm::Sha256,
                "SHA512" | "SHA-512" => algorithm = OtpAlgorithm::Sha512,
                "STEAM" => encoder_steam = true,
                _ => {
                    return Err(CryptoError::InvalidInput(format!(
                        "unsupported TOTP algorithm: {}", val.as_str()
                    )));
                }
            },
            "encoder" => {
                if val.eq_ignore_ascii_case("steam") {
                    encoder_steam = true;
                }
            }
            "digits" => {
                let parsed = val.parse::<u32>().map_err(|_| {
                    CryptoError::InvalidInput("invalid TOTP digits parameter".to_owned())
                })?;
                if !(5..=10).contains(&parsed) {
                    return Err(CryptoError::InvalidInput(
                        "TOTP digits out of supported range 5..=10".to_owned(),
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

    if let Some(raw_settings) = settings {
        let parts: Vec<&str> = raw_settings.trim().split(';').collect();
        if let Some(p_str) = parts.first()
            && !p_str.is_empty()
            && let Ok(p) = p_str.trim().parse::<u32>()
            && p > 0
            && p <= 3600
        {
            period_sec = p;
        }
        if let Some(d_str) = parts.get(1) {
            let d_trimmed = d_str.trim();
            if d_trimmed.eq_ignore_ascii_case("S") {
                algorithm = OtpAlgorithm::Steam;
                digits = 5;
            } else if let Ok(d) = d_trimmed.parse::<u32>()
                && (5..=10).contains(&d)
            {
                digits = d;
            }
        }
        if let Some(alg_str) = parts.get(2) {
            match alg_str.trim().to_ascii_uppercase().as_str() {
                "SHA1" | "SHA-1" => algorithm = OtpAlgorithm::Sha1,
                "SHA256" | "SHA-256" => algorithm = OtpAlgorithm::Sha256,
                "SHA512" | "SHA-512" => algorithm = OtpAlgorithm::Sha512,
                "STEAM" => {
                    algorithm = OtpAlgorithm::Steam;
                    digits = 5;
                }
                _ => {}
            }
        }
    }

    Ok(OtpConfig {
        secret,
        algorithm,
        digits,
        period_sec,
    })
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

/// Computes TOTP code, period, and remaining seconds for the given epoch timestamp.
pub fn generate_totp(
    config: &OtpConfig,
    now_epoch_sec: i64,
    steam_time_offset_sec: i64,
) -> Result<(String, u32, u32), CryptoError> {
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
    let counter_bytes = counter.to_be_bytes();

    let digest: Vec<u8> = match config.algorithm {
        OtpAlgorithm::Sha1 | OtpAlgorithm::Steam => {
            let mut mac = <Hmac<Sha1> as KeyInit>::new_from_slice(&config.secret)
                .map_err(|_| CryptoError::Crypto("invalid HMAC-SHA1 key".to_owned()))?;
            mac.update(&counter_bytes);
            mac.finalize().into_bytes().to_vec()
        }
        OtpAlgorithm::Sha256 => {
            let mut mac = <Hmac<Sha256> as KeyInit>::new_from_slice(&config.secret)
                .map_err(|_| CryptoError::Crypto("invalid HMAC-SHA256 key".to_owned()))?;
            mac.update(&counter_bytes);
            mac.finalize().into_bytes().to_vec()
        }
        OtpAlgorithm::Sha512 => {
            let mut mac = <Hmac<Sha512> as KeyInit>::new_from_slice(&config.secret)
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

    let code = if config.algorithm == OtpAlgorithm::Steam {
        let mut full_code = truncated;
        let mut chars = String::with_capacity(5);
        for _ in 0..5 {
            let idx = (full_code % 26) as usize;
            chars.push(STEAM_ALPHABET[idx] as char);
            full_code /= 26;
        }
        chars
    } else {
        if !(1..=10).contains(&config.digits) {
            return Err(CryptoError::InvalidInput(
                "TOTP digits must be between 1 and 10".to_owned(),
            ));
        }
        let modulus = 10u64.pow(config.digits);
        let numeric = u64::from(truncated) % modulus;
        format!("{numeric:0width$}", width = config.digits as usize)
    };

    Ok((code, config.period_sec, remaining))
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

    #[test]
    fn rfc6238_sha1_sha256_sha512_vectors() {
        // RFC 6238 Appendix B test vectors at t = 59
        let sha1_cfg = OtpConfig {
            secret: Zeroizing::new(b"12345678901234567890".to_vec()),
            algorithm: OtpAlgorithm::Sha1,
            digits: 8,
            period_sec: 30,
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
        };
        let (code512, _, _) = generate_totp(&sha512_cfg, 59, 0).unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(code512, "90693936");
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
