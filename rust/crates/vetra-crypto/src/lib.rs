pub mod passkey;
pub mod steam;
pub mod totp;

use std::fs::File;
use std::io::{self, Read};
use std::path::Path;

use sha2::{Digest, Sha256};
use thiserror::Error;
use zeroize::Zeroizing;

#[derive(Debug, Error)]
pub enum CryptoError {
    #[error("invalid input: {0}")]
    InvalidInput(String),
    #[error("invalid passkey payload: {0}")]
    InvalidPasskey(String),
    #[error("invalid maFile: {0}")]
    InvalidMaFile(String),
    #[error("crypto failure: {0}")]
    Crypto(String),
}

/// Mobile-calibrated KDF presets defined in Vetra Architecture Blueprint Section 4.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum KdfPreset {
    /// 32 MiB / 3 iterations / 2 lanes (Argon2id)
    Argon2idBalanced,
    /// 64 MiB / 4 iterations / 2 lanes (Argon2id)
    Argon2idHigh,
    /// 32 MiB / 3 iterations / 2 lanes (Argon2d compatibility)
    Argon2dCompat,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct KdfParameters {
    pub memory_bytes: u64,
    pub iterations: u64,
    pub parallelism: u32,
    pub is_argon2id: bool,
}

impl KdfPreset {
    pub const fn parameters(self) -> KdfParameters {
        match self {
            Self::Argon2idBalanced => KdfParameters {
                memory_bytes: 32 * 1024 * 1024,
                iterations: 3,
                parallelism: 2,
                is_argon2id: true,
            },
            Self::Argon2idHigh => KdfParameters {
                memory_bytes: 64 * 1024 * 1024,
                iterations: 4,
                parallelism: 2,
                is_argon2id: true,
            },
            Self::Argon2dCompat => KdfParameters {
                memory_bytes: 32 * 1024 * 1024,
                iterations: 3,
                parallelism: 2,
                is_argon2id: false,
            },
        }
    }
}

/// Streams a file in fixed 64 KiB chunks to compute its lowercase hex SHA-256 digest
/// without loading large vaults into heap memory.
pub fn sha256_file_hex(path: &Path) -> io::Result<String> {
    let mut file = File::open(path)?;
    let mut hasher = Sha256::new();
    let mut buf = [0u8; 64 * 1024];
    loop {
        let read = file.read(&mut buf)?;
        if read == 0 {
            break;
        }
        hasher.update(&buf[..read]);
    }
    let digest = hasher.finalize();
    Ok(hex::encode(digest))
}

/// Computes lowercase hex SHA-256 digest of an in-memory byte slice.
pub fn sha256_bytes_hex(bytes: &[u8]) -> String {
    hex::encode(Sha256::digest(bytes))
}

/// Wraps sensitive UTF-8 password bytes into a `Zeroizing<String>` without
/// performing any silent Unicode NFC/NFD normalization (KeePass 2.x / KeePassXC parity).
pub fn decode_raw_utf8_secret(
    raw: Zeroizing<Vec<u8>>,
) -> Result<Zeroizing<String>, std::str::Utf8Error> {
    let text = std::str::from_utf8(raw.as_slice())?;
    Ok(Zeroizing::new(text.to_owned()))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn kdf_presets_match_blueprint_budgets() {
        let balanced = KdfPreset::Argon2idBalanced.parameters();
        assert_eq!(balanced.memory_bytes, 32 * 1024 * 1024);
        assert_eq!(balanced.iterations, 3);
        assert_eq!(balanced.parallelism, 2);
        assert!(balanced.is_argon2id);

        let high = KdfPreset::Argon2idHigh.parameters();
        assert_eq!(high.memory_bytes, 64 * 1024 * 1024);
        assert_eq!(high.iterations, 4);
        assert_eq!(high.parallelism, 2);
        assert!(high.is_argon2id);
    }

    #[test]
    fn decode_raw_utf8_preserves_non_normalized_unicode() {
        // "e" + COMBINING ACUTE ACCENT (NFD) must not be silently normalized to NFC.
        let nfd = Zeroizing::new("e\u{0301}".as_bytes().to_vec());
        let decoded = decode_raw_utf8_secret(nfd);
        assert!(decoded.is_ok());
        if let Ok(s) = decoded {
            assert_eq!(s.as_bytes(), "e\u{0301}".as_bytes());
        }
    }
}
