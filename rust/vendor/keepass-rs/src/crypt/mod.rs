#[cfg(feature = "challenge_response")]
use hybrid_array::typenum::U20;
use hybrid_array::{
    typenum::{U32, U64},
    Array as GenericArray,
};

use cipher::{InvalidLength, KeyInit};
use hmac::{Hmac, Mac};
#[cfg(feature = "challenge_response")]
use sha1::Sha1;
use sha2::{Digest, Sha256, Sha512};
use thiserror::Error;

pub(crate) mod ciphers;
pub(crate) mod kdf;

pub(crate) fn calculate_hmac(elements: &[&[u8]], key: &[u8]) -> Result<GenericArray<u8, U32>, InvalidLength> {
    type HmacSha256 = Hmac<Sha256>;
    let mut mac = HmacSha256::new_from_slice(key)?;

    for element in elements {
        mac.update(element);
    }

    let result = mac.finalize();
    Ok(result.into_bytes())
}

pub(crate) fn verify_hmac(
    elements: &[&[u8]],
    key: &[u8],
    expected_mac: &[u8],
) -> Result<bool, InvalidLength> {
    type HmacSha256 = Hmac<Sha256>;
    let mut mac = HmacSha256::new_from_slice(key)?;
    for element in elements {
        mac.update(element);
    }
    Ok(mac.verify_slice(expected_mac).is_ok())
}

pub(crate) fn constant_time_eq(a: &[u8], b: &[u8]) -> bool {
    if a.len() != b.len() {
        return false;
    }
    let mut diff: u8 = 0;
    for (&x, &y) in a.iter().zip(b.iter()) {
        diff |= x ^ y;
    }
    // Use black_box to prevent short-circuiting optimizations
    std::hint::black_box(diff) == 0
}


#[cfg(feature = "challenge_response")]
pub(crate) fn calculate_hmac_sha1(
    elements: &[&[u8]],
    key: &[u8],
) -> Result<GenericArray<u8, U20>, InvalidLength> {
    type HmacSha1 = Hmac<Sha1>;
    let mut mac = HmacSha1::new_from_slice(key)?;

    for element in elements {
        mac.update(element);
    }

    let result = mac.finalize();
    Ok(result.into_bytes())
}

pub(crate) fn calculate_sha256(elements: &[&[u8]]) -> GenericArray<u8, U32> {
    let mut digest = Sha256::new();

    for element in elements {
        digest.update(element);
    }

    digest.finalize()
}

pub(crate) fn calculate_sha512(elements: &[&[u8]]) -> GenericArray<u8, U64> {
    let mut digest = Sha512::new();

    for element in elements {
        digest.update(element);
    }

    digest.finalize()
}

/// Errors that can occur during cryptographic operations
#[derive(Error, Debug)]
#[non_exhaustive]
pub enum CryptographyError {
    /// An invalid key length was provided
    #[error(transparent)]
    InvalidLength(#[from] InvalidLength),

    /// Data has invalid padding
    #[error(transparent)]
    InvalidPadding(#[from] cipher::block_padding::Error),

    /// Errors related to the Argon2 key derivation function
    #[error(transparent)]
    Argon2(#[from] argon2::Error),
}
