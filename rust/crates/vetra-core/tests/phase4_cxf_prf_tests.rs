use std::collections::HashMap;
use std::path::PathBuf;

use keepass::DatabaseKey;
use keepass::db::{Database, Value};
use vetra_core::{
    CancelToken, EntryDraft, EntryKind, create_empty_kdbx_to_path, open_kdbx_from_path,
};
use vetra_crypto::KdfPreset;
use vetra_crypto::passkey::{
    KPEX_PASSKEY_CREDENTIAL_ID, KPEX_PASSKEY_HMAC, KPEX_PASSKEY_PRF_ENABLED,
    KPEX_PASSKEY_PRIVATE_KEY_PEM, decode_passkey_hmac_secret, evaluate_passkey_prf,
};
use zeroize::Zeroizing;

fn temp_kdbx_path(tag: &str) -> PathBuf {
    let ts = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_nanos())
        .unwrap_or(0);
    std::env::temp_dir().join(format!("vetra_phase4_{tag}_{ts}.kdbx"))
}

fn load_raw_db(path: &PathBuf, master_pw: &str) -> Result<Database, Box<dyn std::error::Error>> {
    let key = DatabaseKey::new().with_password(master_pw);
    let mut file = std::fs::File::open(path)?;
    Ok(Database::open(&mut file, key)?)
}

fn blank_draft(group_uuid: &str, kind: EntryKind, title: &str) -> EntryDraft {
    EntryDraft {
        group_uuid: group_uuid.to_owned(),
        kind,
        title: title.to_owned(),
        username: String::new(),
        password_utf8: None,
        urls: Vec::new(),
        notes: String::new(),
        tags: Vec::new(),
        is_favorite: false,
        icon_key: None,
        totp_uri_utf8: None,
        plain_custom_fields: HashMap::new(),
        protected_custom_fields_utf8: HashMap::new(),
        preserve_unlisted_protected_fields: true,
        expires: false,
        expiry_time_epoch_sec: None,
    }
}

#[test]
fn webauthn_prf_hmac_protected_persistence_and_derivation() -> Result<(), Box<dyn std::error::Error>>
{
    let path = temp_kdbx_path("prf_hmac");
    let path_str = path.to_string_lossy().to_string();
    let token = CancelToken::new();
    create_empty_kdbx_to_path(
        &path_str,
        "PRF Test Vault",
        Zeroizing::new(b"master-pw".to_vec()),
        None,
        KdfPreset::Argon2idBalanced,
        &token,
    )?;

    let handle = open_kdbx_from_path(
        &path_str,
        Zeroizing::new(b"master-pw".to_vec()),
        None,
        &token,
    )?;
    let reg = handle.create_passkey_entry(
        "prf.example.com".to_owned(),
        "alice@example.com".to_owned(),
        "Alice".to_owned(),
        b"user-handle-123".to_vec(),
        vec![0x11u8; 32],
        true,
        None,
    )?;
    handle.enable_passkey_prf(reg.entry_uuid.clone())?;
    handle.encode_kdbx_to_path(&path_str, &token)?;

    // Verify KPEX_PASSKEY_HMAC is stored with Protected=True in KDBX
    let raw_db = load_raw_db(&path, "master-pw")?;
    let mut found_secret = None;
    for entry in raw_db.iter_all_entries() {
        if entry.get(KPEX_PASSKEY_CREDENTIAL_ID) == Some(reg.credential_id_b64url.as_str()) {
            assert_eq!(entry.get(KPEX_PASSKEY_PRF_ENABLED), Some("1"));
            assert!(matches!(
                entry.fields.get(KPEX_PASSKEY_HMAC),
                Some(Value::Protected(_))
            ));
            found_secret = entry.get(KPEX_PASSKEY_HMAC).map(str::to_owned);
        }
    }
    let secret_str = found_secret.ok_or("KPEX_PASSKEY_HMAC not found in saved KDBX")?;
    let secret_bytes = decode_passkey_hmac_secret(&secret_str)?;

    // Reopen and evaluate PRF via VaultHandle
    let reopened = open_kdbx_from_path(
        &path_str,
        Zeroizing::new(b"master-pw".to_vec()),
        None,
        &token,
    )?;
    let salt1 = b"vault-encryption-salt-1".to_vec();
    let salt2 = b"vault-encryption-salt-2".to_vec();
    let outputs = reopened.evaluate_passkey_prf_for_entry(
        reg.entry_uuid.clone(),
        salt1.clone(),
        Some(salt2.clone()),
    )?;
    let expected = evaluate_passkey_prf(secret_bytes.as_slice(), &salt1, Some(&salt2))?;
    assert_eq!(outputs.first.as_slice(), expected.first.as_slice());
    assert_eq!(
        outputs.second.as_ref().map(|v| v.as_slice()),
        expected.second.as_ref().map(|v| v.as_slice())
    );

    let _ = std::fs::remove_file(&path);
    Ok(())
}

#[test]
fn fido_cxf_encrypted_roundtrip_passkey_and_password_zero_plaintext()
-> Result<(), Box<dyn std::error::Error>> {
    let src_path = temp_kdbx_path("cxf_src");
    let dst_path = temp_kdbx_path("cxf_dst");
    let src_str = src_path.to_string_lossy().to_string();
    let dst_str = dst_path.to_string_lossy().to_string();
    let token = CancelToken::new();

    create_empty_kdbx_to_path(
        &src_str,
        "Source Vault",
        Zeroizing::new(b"src-master".to_vec()),
        None,
        KdfPreset::Argon2idBalanced,
        &token,
    )?;
    let src_handle = open_kdbx_from_path(
        &src_str,
        Zeroizing::new(b"src-master".to_vec()),
        None,
        &token,
    )?;

    // Add a Passkey with PRF enabled
    let reg = src_handle.create_passkey_entry(
        "github.com".to_owned(),
        "octocat".to_owned(),
        "Octo Cat".to_owned(),
        b"octo-handle".to_vec(),
        vec![0x22u8; 32],
        true,
        None,
    )?;
    src_handle.enable_passkey_prf(reg.entry_uuid.clone())?;

    // Add a Password login entry with TOTP
    let root_uuid = src_handle
        .list_groups()?
        .first()
        .map(|g| g.uuid.clone())
        .ok_or("missing root group")?;
    let mut login_draft = blank_draft(&root_uuid, EntryKind::Login, "Example Banking");
    login_draft.username = "bank_user".to_owned();
    login_draft.password_utf8 = Some(Zeroizing::new(b"SuperSecretBankPass!99".to_vec()));
    login_draft.urls = vec!["https://bank.example.com".to_owned()];
    login_draft.totp_uri_utf8 = Some(Zeroizing::new(
        b"otpauth://totp/Bank:bank_user?secret=JBSWY3DPEHPK3PXP&issuer=Bank".to_vec(),
    ));
    src_handle.create_entry(login_draft)?;

    // Export strictly in memory
    let cxf_passphrase = b"cxf-transfer-passphrase-2026";
    let encrypted_bytes = src_handle.export_cxf_encrypted(cxf_passphrase, "vetra.tedbin.dev")?;
    let encrypted_text = String::from_utf8(encrypted_bytes.clone())?;

    // Ensure zero plaintext secrets leak in exported payload
    assert!(!encrypted_text.contains("SuperSecretBankPass!99"));
    assert!(!encrypted_text.contains("BEGIN PRIVATE KEY"));
    assert!(!encrypted_text.contains(&reg.credential_id_b64url));
    assert!(encrypted_text.contains("AES-256-GCM"));
    assert!(encrypted_text.contains("HKDF-SHA256"));

    // Import into a brand new vault
    create_empty_kdbx_to_path(
        &dst_str,
        "Dest Vault",
        Zeroizing::new(b"dst-master".to_vec()),
        None,
        KdfPreset::Argon2idBalanced,
        &token,
    )?;
    let dst_handle = open_kdbx_from_path(
        &dst_str,
        Zeroizing::new(b"dst-master".to_vec()),
        None,
        &token,
    )?;

    // Wrong passphrase must fail
    assert!(
        dst_handle
            .import_cxf_encrypted(&encrypted_bytes, b"wrong-pass")
            .is_err()
    );

    // Valid import succeeds
    let summary = dst_handle.import_cxf_encrypted(&encrypted_bytes, cxf_passphrase)?;
    assert_eq!(summary.imported_passkeys, 1);
    assert_eq!(summary.imported_passwords, 1);
    assert_eq!(summary.skipped_duplicates, 0);

    // Re-importing same payload skips duplicates cleanly
    let dup_summary = dst_handle.import_cxf_encrypted(&encrypted_bytes, cxf_passphrase)?;
    assert_eq!(dup_summary.imported_passkeys, 0);
    assert_eq!(dup_summary.imported_passwords, 0);
    assert_eq!(dup_summary.skipped_duplicates, 2);

    // Save destination vault and verify protected fields & PRF parity
    dst_handle.encode_kdbx_to_path(&dst_str, &token)?;
    let dst_passkeys = dst_handle.list_all_passkeys()?;
    assert_eq!(dst_passkeys.len(), 1);
    assert_eq!(dst_passkeys[0].credential_id_b64url, reg.credential_id_b64url);
    assert_eq!(dst_passkeys[0].rp_id, "github.com");

    // Verify PRF outputs match identically between source and imported passkey
    let prf_src = src_handle.evaluate_passkey_prf_for_entry(
        reg.entry_uuid.clone(),
        b"sync-salt".to_vec(),
        None,
    )?;
    let prf_dst = dst_handle.evaluate_passkey_prf_for_entry(
        dst_passkeys[0].entry_uuid.clone(),
        b"sync-salt".to_vec(),
        None,
    )?;
    assert_eq!(prf_src.first.as_slice(), prf_dst.first.as_slice());

    // Verify protected storage in saved KDBX
    let raw_dst = load_raw_db(&dst_path, "dst-master")?;
    let mut verified_passkey_protected = false;
    let mut verified_password_protected = false;
    for entry in raw_dst.iter_all_entries() {
        if entry.get(KPEX_PASSKEY_CREDENTIAL_ID) == Some(reg.credential_id_b64url.as_str()) {
            assert!(matches!(
                entry.fields.get(KPEX_PASSKEY_PRIVATE_KEY_PEM),
                Some(Value::Protected(_))
            ));
            assert!(matches!(
                entry.fields.get(KPEX_PASSKEY_HMAC),
                Some(Value::Protected(_))
            ));
            verified_passkey_protected = true;
        }
        if entry.get_title() == Some("Example Banking") {
            assert!(matches!(
                entry.fields.get("Password"),
                Some(Value::Protected(_))
            ));
            assert_eq!(entry.get_password(), Some("SuperSecretBankPass!99"));
            verified_password_protected = true;
        }
    }
    assert!(verified_passkey_protected);
    assert!(verified_password_protected);

    let _ = std::fs::remove_file(&src_path);
    let _ = std::fs::remove_file(&dst_path);
    Ok(())
}

#[test]
fn cxf_golden_vector_cross_platform_interop_with_kotlin() -> Result<(), Box<dyn std::error::Error>>
{
    let golden_json = r#"{"version":1,"kdf":"HKDF-SHA256","cipher":"AES-256-GCM","saltB64url":"AQIDBAUGBwgJCgsMDQ4PEA","nonceB64url":"FRYXGBkaGxwdHh8g","ciphertextB64url":"1bMjtbW3pAql9aqQS2QNap4_73AbJ0mFHe4ZLCPgmjmqGawG5GkOtBBA4-bCfa_WO8eX2xxqXMUwEBOtiY3I3G91GQVzsYCsx7g3mtlyVqEU6EQDq8w_oSI"}"#;
    let envelope: vetra_crypto::passkey::CxfEncryptedEnvelope = serde_json::from_str(golden_json)?;
    let decrypted = vetra_crypto::passkey::cxf_decrypt_envelope(
        &envelope,
        b"vetra-golden-cxf-2026",
        vetra_core::cxf_exchange::CXF_AAD_V1,
    )?;
    assert_eq!(
        std::str::from_utf8(decrypted.as_slice())?,
        r#"{"version":{"major":0,"minor":1},"accounts":[{"id":"golden","items":[]}]}"#
    );
    Ok(())
}
