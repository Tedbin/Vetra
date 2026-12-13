use base64::Engine;
use base64::engine::general_purpose::URL_SAFE_NO_PAD;
use ciborium::Value as CborValue;
use ed25519_dalek::pkcs8::DecodePrivateKey as Ed25519DecodePrivateKey;
use hmac::{Hmac, KeyInit, Mac};
use p256::ecdsa::signature::Signer;
use p256::ecdsa::{DerSignature, SigningKey as P256SigningKey};
use p256::pkcs8::EncodePrivateKey as P256EncodePrivateKey;
use p256::pkcs8::LineEnding;
use sha2::{Digest, Sha256};
use zeroize::Zeroizing;

use crate::CryptoError;

/// Standard KeePassXC / KeePassDX / Monica custom field names for Passkeys.
pub const KPEX_PASSKEY_CREDENTIAL_ID: &str = "KPEX_PASSKEY_CREDENTIAL_ID";
pub const KPEX_PASSKEY_PRIVATE_KEY_PEM: &str = "KPEX_PASSKEY_PRIVATE_KEY_PEM";
pub const KPEX_PASSKEY_RELYING_PARTY: &str = "KPEX_PASSKEY_RELYING_PARTY";
pub const KPEX_PASSKEY_USERNAME: &str = "KPEX_PASSKEY_USERNAME";
pub const KPEX_PASSKEY_USER_HANDLE: &str = "KPEX_PASSKEY_USER_HANDLE";
pub const KPEX_PASSKEY_USER_DISPLAY_NAME: &str = "KPEX_PASSKEY_USER_DISPLAY_NAME";
pub const KPEX_PASSKEY_ORIGIN: &str = "KPEX_PASSKEY_ORIGIN";
pub const KPEX_PASSKEY_FLAG_BE: &str = "KPEX_PASSKEY_FLAG_BE";
pub const KPEX_PASSKEY_FLAG_BS: &str = "KPEX_PASSKEY_FLAG_BS";
pub const KPEX_PASSKEY_PRF_ENABLED: &str = "KPEX_PASSKEY_PRF_ENABLED";
pub const KPEX_PASSKEY_PRF_SECRET: &str = "KPEX_PASSKEY_PRF_SECRET";
pub const KPEX_PASSKEY_MARKER: &str = "Passkey";

// WebAuthn authenticatorData flags:
// UP = 0x01 (User Present), UV = 0x04 (User Verified), BE = 0x08 (Backup Eligible),
// BS = 0x10 (Backup State), AT = 0x40 (Attested Credential Data included)
const FLAG_UP: u8 = 0x01;
const FLAG_UV: u8 = 0x04;
const FLAG_BE: u8 = 0x08;
const FLAG_BS: u8 = 0x10;
const FLAG_AT: u8 = 0x40;

pub struct GeneratedPasskey {
    pub credential_id_b64url: String,
    pub private_key_pem: Zeroizing<String>,
    pub attestation_object: Vec<u8>,
    pub authenticator_data: Vec<u8>,
    pub cose_public_key: Vec<u8>,
}

/// WebAuthn PRF (`hmac-secret`) extension outputs for `first` and optional `second` salts.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct PasskeyPrfOutputs {
    pub first: Zeroizing<Vec<u8>>,
    pub second: Option<Zeroizing<Vec<u8>>>,
}

/// Evaluates WebAuthn PRF extension outputs:
/// `HMAC-SHA256(key = prf_secret, msg = SHA-256("WebAuthn PRF\0" || salt))`
/// (matches WebAuthn Level 3 & Monica `PasskeyPrf.kt`).
pub fn evaluate_passkey_prf(
    prf_secret: &[u8],
    salt_first: &[u8],
    salt_second: Option<&[u8]>,
) -> Result<PasskeyPrfOutputs, CryptoError> {
    if prf_secret.is_empty() || salt_first.is_empty() {
        return Err(CryptoError::InvalidPasskey(
            "PRF secret and first salt must be non-empty".to_owned(),
        ));
    }
    let eval_one = |salt: &[u8]| -> Result<Zeroizing<Vec<u8>>, CryptoError> {
        let mut salt_hasher = Sha256::new();
        salt_hasher.update(b"WebAuthn PRF\0");
        salt_hasher.update(salt);
        let hashed_salt = salt_hasher.finalize();

        let mut mac = <Hmac<Sha256> as KeyInit>::new_from_slice(prf_secret)
            .map_err(|_| CryptoError::Crypto("invalid HMAC-SHA256 PRF key".to_owned()))?;
        mac.update(&hashed_salt);
        Ok(Zeroizing::new(mac.finalize().into_bytes().to_vec()))
    };

    let first = eval_one(salt_first)?;
    let second = match salt_second {
        Some(s) if !s.is_empty() => Some(eval_one(s)?),
        Some(_) => {
            return Err(CryptoError::InvalidPasskey(
                "PRF second salt cannot be empty".to_owned(),
            ));
        }
        None => None,
    };
    Ok(PasskeyPrfOutputs { first, second })
}

/// Generates a new ES256 (P-256) Passkey credential with `signCount = 0` and no PRF extension.
pub fn generate_p256_passkey(
    rp_id: &str,
    user_verified: bool,
) -> Result<GeneratedPasskey, CryptoError> {
    if rp_id.trim().is_empty() {
        return Err(CryptoError::InvalidPasskey("empty rp_id".to_owned()));
    }

    let mut cred_id = [0u8; 32];
    getrandom::fill(&mut cred_id)
        .map_err(|e| CryptoError::Crypto(format!("random cred_id failed: {e}")))?;
    let credential_id_b64url = URL_SAFE_NO_PAD.encode(cred_id);

    // Generate a valid non-zero P-256 scalar from OS CSPRNG.
    let mut scalar_bytes = Zeroizing::new([0u8; 32]);
    let signing_key = loop {
        getrandom::fill(&mut *scalar_bytes)
            .map_err(|e| CryptoError::Crypto(format!("random p256 scalar failed: {e}")))?;
        if let Ok(key) = P256SigningKey::from_bytes(&(*scalar_bytes).into()) {
            break key;
        }
    };

    let private_key_pem = signing_key
        .to_pkcs8_pem(LineEnding::LF)
        .map_err(|e| CryptoError::Crypto(format!("pkcs8 pem encode failed: {e}")))?;

    let verifying_key = signing_key.verifying_key();
    let encoded_point = verifying_key.to_sec1_point(false);
    let x = encoded_point
        .x()
        .ok_or_else(|| CryptoError::Crypto("missing P-256 x coordinate".to_owned()))?;
    let y = encoded_point
        .y()
        .ok_or_else(|| CryptoError::Crypto("missing P-256 y coordinate".to_owned()))?;

    // COSE EC2 key map: {1: 2 (EC2), 3: -7 (ES256), -1: 1 (P-256), -2: x, -3: y}
    let cose_map = CborValue::Map(vec![
        (CborValue::Integer(1.into()), CborValue::Integer(2.into())),
        (CborValue::Integer(3.into()), CborValue::Integer((-7).into())),
        (CborValue::Integer((-1).into()), CborValue::Integer(1.into())),
        (CborValue::Integer((-2).into()), CborValue::Bytes(x.as_slice().to_vec())),
        (CborValue::Integer((-3).into()), CborValue::Bytes(y.as_slice().to_vec())),
    ]);
    let mut cose_public_key = Vec::new();
    ciborium::into_writer(&cose_map, &mut cose_public_key)
        .map_err(|e| CryptoError::Crypto(format!("CBOR COSE encode failed: {e}")))?;

    // authenticatorData = rpIdHash(32) || flags(1) || signCount(4 = 0) || aaguid(16 = 0) || credIdLen(2) || credId || cosePublicKey
    let rp_id_hash = Sha256::digest(rp_id.trim().to_ascii_lowercase().as_bytes());
    let mut flags = FLAG_UP | FLAG_BE | FLAG_BS | FLAG_AT;
    if user_verified {
        flags |= FLAG_UV;
    }
    let mut authenticator_data = Vec::with_capacity(32 + 1 + 4 + 16 + 2 + cred_id.len() + cose_public_key.len());
    authenticator_data.extend_from_slice(&rp_id_hash);
    authenticator_data.push(flags);
    authenticator_data.extend_from_slice(&0u32.to_be_bytes()); // signCount = 0
    authenticator_data.extend_from_slice(&[0u8; 16]); // AAGUID = all zeros
    authenticator_data.extend_from_slice(&(cred_id.len() as u16).to_be_bytes());
    authenticator_data.extend_from_slice(&cred_id);
    authenticator_data.extend_from_slice(&cose_public_key);

    // attestationObject = { "fmt": "none", "attStmt": {}, "authData": authenticator_data }
    let att_obj = CborValue::Map(vec![
        (
            CborValue::Text("fmt".to_owned()),
            CborValue::Text("none".to_owned()),
        ),
        (
            CborValue::Text("attStmt".to_owned()),
            CborValue::Map(Vec::new()),
        ),
        (
            CborValue::Text("authData".to_owned()),
            CborValue::Bytes(authenticator_data.clone()),
        ),
    ]);
    let mut attestation_object = Vec::new();
    ciborium::into_writer(&att_obj, &mut attestation_object)
        .map_err(|e| CryptoError::Crypto(format!("CBOR attestation encode failed: {e}")))?;

    Ok(GeneratedPasskey {
        credential_id_b64url,
        private_key_pem,
        attestation_object,
        authenticator_data,
        cose_public_key,
    })
}

/// Signs a WebAuthn assertion over `authenticatorData || clientDataHash` using a PKCS#8 PEM
/// private key (supports ES256/P-256 and Ed25519). `signCount` is fixed at 0.
pub fn sign_passkey_assertion(
    private_key_pem: &str,
    rp_id: &str,
    client_data_hash: &[u8],
    user_verified: bool,
) -> Result<(Vec<u8>, Vec<u8>), CryptoError> {
    sign_passkey_assertion_with_flags(
        private_key_pem,
        rp_id,
        client_data_hash,
        user_verified,
        true,
        true,
    )
}

/// Signs a WebAuthn assertion with explicit Backup Eligibility (`BE`) and Backup State (`BS`) flags.
pub fn sign_passkey_assertion_with_flags(
    private_key_pem: &str,
    rp_id: &str,
    client_data_hash: &[u8],
    user_verified: bool,
    backup_eligible: bool,
    backup_state: bool,
) -> Result<(Vec<u8>, Vec<u8>), CryptoError> {
    if rp_id.trim().is_empty() || client_data_hash.len() != 32 {
        return Err(CryptoError::InvalidPasskey(
            "invalid rp_id or non-32-byte client_data_hash".to_owned(),
        ));
    }

    let rp_id_hash = Sha256::digest(rp_id.trim().to_ascii_lowercase().as_bytes());
    let mut flags = FLAG_UP;
    if user_verified {
        flags |= FLAG_UV;
    }
    if backup_eligible {
        flags |= FLAG_BE;
    }
    if backup_eligible && backup_state {
        flags |= FLAG_BS;
    }

    let mut authenticator_data = Vec::with_capacity(37);
    authenticator_data.extend_from_slice(&rp_id_hash);
    authenticator_data.push(flags);
    authenticator_data.extend_from_slice(&0u32.to_be_bytes()); // signCount = 0

    let mut signed_payload = Vec::with_capacity(authenticator_data.len() + client_data_hash.len());
    signed_payload.extend_from_slice(&authenticator_data);
    signed_payload.extend_from_slice(client_data_hash);

    // Try P-256 PKCS#8 first (primary WebAuthn algorithm), then Ed25519 PKCS#8.
    if let Ok(p256_key) = P256SigningKey::from_pkcs8_pem(private_key_pem) {
        let sig: DerSignature = p256_key.sign(&signed_payload);
        return Ok((authenticator_data, sig.as_bytes().to_vec()));
    }

    if let Ok(ed_key) = ed25519_dalek::SigningKey::from_pkcs8_pem(private_key_pem) {
        let sig = ed_key.sign(&signed_payload);
        return Ok((authenticator_data, sig.to_bytes().to_vec()));
    }

    Err(CryptoError::InvalidPasskey(
        "unsupported or malformed PKCS#8 private key PEM".to_owned(),
    ))
}

#[cfg(test)]
mod tests {
    use super::*;
    use ed25519_dalek::pkcs8::EncodePrivateKey as Ed25519EncodePrivateKey;
    use p256::ecdsa::VerifyingKey as P256VerifyingKey;
    use p256::ecdsa::signature::Verifier;

    #[test]
    fn p256_passkey_registration_and_assertion_verify() {
        let generated = generate_p256_passkey("example.com", true)
            .unwrap_or_else(|e| panic!("generate failed: {e}"));
        assert!(!generated.credential_id_b64url.is_empty());
        assert!(generated.private_key_pem.contains("BEGIN PRIVATE KEY"));
        // Verify flags: UP(0x01) | UV(0x04) | BE(0x08) | BS(0x10) | AT(0x40) = 0x5D
        assert_eq!(generated.authenticator_data[32], 0x5d);
        // Verify signCount == 0
        assert_eq!(&generated.authenticator_data[33..37], &[0, 0, 0, 0]);

        let client_hash = Sha256::digest(b"{\"type\":\"webauthn.get\"}");
        let (auth_data, sig_der) =
            sign_passkey_assertion(&generated.private_key_pem, "example.com", &client_hash, true)
                .unwrap_or_else(|e| panic!("sign failed: {e}"));
        assert_eq!(auth_data.len(), 37);
        assert_eq!(auth_data[32], 0x1d); // UP | UV | BE | BS
        assert_eq!(&auth_data[33..37], &[0, 0, 0, 0]);

        let signing_key = P256SigningKey::from_pkcs8_pem(&generated.private_key_pem)
            .unwrap_or_else(|e| panic!("parse pem: {e}"));
        let verifying_key: P256VerifyingKey = *signing_key.verifying_key();
        let mut msg = auth_data;
        msg.extend_from_slice(&client_hash);
        let parsed_sig = DerSignature::from_bytes(&sig_der).unwrap_or_else(|e| panic!("{e}"));
        assert!(verifying_key.verify(&msg, &parsed_sig).is_ok());
    }

    #[test]
    fn ed25519_passkey_assertion_verifies() {
        let seed = [7u8; 32];
        let ed_key = ed25519_dalek::SigningKey::from_bytes(&seed);
        let pem = ed_key
            .to_pkcs8_pem(LineEnding::LF)
            .unwrap_or_else(|e| panic!("{e}"));
        let client_hash = Sha256::digest(b"challenge");
        let (auth_data, sig_bytes) =
            sign_passkey_assertion(&pem, "passkey.org", &client_hash, false)
                .unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(auth_data[32], 0x19); // UP | BE | BS (UV = false)
        assert_eq!(sig_bytes.len(), 64);
        let mut msg = auth_data;
        msg.extend_from_slice(&client_hash);
        let sig = ed25519_dalek::Signature::from_slice(&sig_bytes).unwrap_or_else(|e| panic!("{e}"));
        assert!(ed_key.verifying_key().verify(&msg, &sig).is_ok());
    }

    #[test]
    fn webauthn_prf_evaluation_matches_spec() {
        let secret = [0x42u8; 32];
        let salt1 = b"first-salt-value";
        let salt2 = b"second-salt-value";
        let outputs = evaluate_passkey_prf(&secret, salt1, Some(salt2))
            .unwrap_or_else(|e| panic!("prf eval failed: {e}"));
        assert_eq!(outputs.first.len(), 32);
        let second = outputs.second.as_ref().unwrap_or_else(|| panic!("expected second output"));
        assert_eq!(second.len(), 32);
        assert_ne!(outputs.first.as_slice(), second.as_slice());

        // Cross-check exact WebAuthn Level 3 formula
        let mut h = Sha256::new();
        h.update(b"WebAuthn PRF\0");
        h.update(salt1);
        let mut mac = <Hmac<Sha256> as KeyInit>::new_from_slice(&secret)
            .unwrap_or_else(|e| panic!("{e}"));
        mac.update(&h.finalize());
        assert_eq!(outputs.first.as_slice(), mac.finalize().into_bytes().as_slice());
    }
}
