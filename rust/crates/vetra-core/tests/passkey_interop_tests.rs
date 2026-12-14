use std::collections::HashMap;
use std::path::PathBuf;

use base64::Engine;
use base64::engine::general_purpose::{STANDARD, URL_SAFE, URL_SAFE_NO_PAD};
use keepass::DatabaseKey;
use keepass::db::{Database, Value};
use vetra_core::{
    CancelToken, EntryDraft, EntryKind, create_empty_kdbx_to_path, open_kdbx_from_path,
};
use vetra_crypto::KdfPreset;
use vetra_crypto::passkey::{
    KPEX_PASSKEY_CREDENTIAL_ID, KPEX_PASSKEY_FLAG_BE, KPEX_PASSKEY_FLAG_BS,
    KPEX_PASSKEY_PRIVATE_KEY_PEM, KPEX_PASSKEY_RELYING_PARTY, KPEX_PASSKEY_USERNAME,
    generate_p256_passkey,
};
use zeroize::Zeroizing;

fn temp_kdbx_path(tag: &str) -> PathBuf {
    let ts = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_nanos())
        .unwrap_or(0);
    std::env::temp_dir().join(format!("vetra_passkey_interop_{tag}_{ts}.kdbx"))
}

fn save_raw_db(
    db: &Database,
    path: &PathBuf,
    master_pw: &str,
) -> Result<(), Box<dyn std::error::Error>> {
    let key = DatabaseKey::new().with_password(master_pw);
    let mut file = std::fs::File::create(path)?;
    db.save(&mut file, key)?;
    Ok(())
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

fn assert_rfc7468_pem(pem: &str) {
    assert!(!pem.contains('\r'), "RFC 7468 PEM must use LF line endings");
    let lines: Vec<&str> = pem.lines().collect();
    assert_eq!(lines.first().copied(), Some("-----BEGIN PRIVATE KEY-----"));
    assert_eq!(lines.last().copied(), Some("-----END PRIVATE KEY-----"));
    assert!(lines.len() >= 4, "expected multi-line RFC 7468 PEM body");
    for (idx, body_line) in lines[1..lines.len() - 1].iter().enumerate() {
        assert!(
            body_line.len() <= 64,
            "PEM line {idx} exceeds 64 chars: {}",
            body_line.len()
        );
        if idx + 1 < lines.len() - 2 {
            assert_eq!(
                body_line.len(),
                64,
                "non-final PEM line {idx} must be 64 chars"
            );
        }
    }
}

#[test]
fn new_passkey_writes_pure_kpex_rfc7468_protected_unpadded_b64url_and_be_bs_one()
-> Result<(), Box<dyn std::error::Error>> {
    let path = temp_kdbx_path("new_clean");
    let token = CancelToken::new();
    let handle = create_empty_kdbx_to_path(
        &path.to_string_lossy(),
        "Passkey Interop Vault",
        Zeroizing::new(b"master-pw".to_vec()),
        None,
        KdfPreset::Argon2idBalanced,
        &token,
    )?;

    let reg = handle.create_passkey_entry(
        "github.com".to_owned(),
        "alice".to_owned(),
        "Alice".to_owned(),
        b"user-handle-01".to_vec(),
        vec![0x11; 32],
        true,
        None,
    )?;
    assert!(!reg.credential_id_b64url.contains('='));
    assert!(!reg.credential_id_b64url.contains('+'));
    assert!(!reg.credential_id_b64url.contains('/'));

    handle.encode_kdbx_to_path(&path.to_string_lossy(), &token)?;
    let raw_db = load_raw_db(&path, "master-pw")?;
    let entry = raw_db
        .iter_all_entries()
        .find(|e| e.id().uuid().to_string() == reg.entry_uuid)
        .ok_or("created passkey entry not found in saved KDBX")?;

    assert_eq!(entry.get(KPEX_PASSKEY_FLAG_BE), Some("1"));
    assert_eq!(entry.get(KPEX_PASSKEY_FLAG_BS), Some("1"));
    assert!(matches!(
        entry.fields.get(KPEX_PASSKEY_PRIVATE_KEY_PEM),
        Some(Value::Protected(_))
    ));
    assert!(matches!(
        entry.fields.get(KPEX_PASSKEY_CREDENTIAL_ID),
        Some(Value::Protected(_))
    ));

    let pem = entry
        .get(KPEX_PASSKEY_PRIVATE_KEY_PEM)
        .ok_or("missing private key pem")?;
    assert_rfc7468_pem(pem);

    for key in entry.fields.keys() {
        let low = key.to_ascii_lowercase();
        assert!(
            !low.starts_with("monicapasskey") && !low.starts_with("monica passkey"),
            "unexpected dual-write legacy key: {key}"
        );
    }

    let _ = std::fs::remove_file(&path);
    Ok(())
}

#[test]
fn draft_save_forces_pem_protection_rfc7468_unpadded_cred_id_and_preserves_existing_be()
-> Result<(), Box<dyn std::error::Error>> {
    let path = temp_kdbx_path("draft_normalize_be");
    let token = CancelToken::new();
    let generated = generate_p256_passkey("bank.example", true)?;
    let single_line_pem = generated.private_key_pem.replace(['\r', '\n'], "");
    let raw_cred_bytes = [0xfbu8, 0xff, 0x10, 0x20, 0x30];
    let padded_std_cred = STANDARD.encode(raw_cred_bytes);
    let expected_b64url = URL_SAFE_NO_PAD.encode(raw_cred_bytes);

    let mut db = Database::new();
    let entry_uuid: String;
    {
        let mut root = db.root_mut();
        let mut e = root.add_entry();
        entry_uuid = e.id().uuid().to_string();
        e.set_unprotected("Title", "Legacy Hardware-Bound Passkey");
        e.set_unprotected(KPEX_PASSKEY_CREDENTIAL_ID, &padded_std_cred);
        e.set_unprotected(KPEX_PASSKEY_PRIVATE_KEY_PEM, &single_line_pem);
        e.set_unprotected(KPEX_PASSKEY_RELYING_PARTY, "bank.example");
        e.set_unprotected(KPEX_PASSKEY_USERNAME, "bob");
        e.set_unprotected(KPEX_PASSKEY_FLAG_BE, "false");
        e.set_unprotected(KPEX_PASSKEY_FLAG_BS, "0");
    }
    save_raw_db(&db, &path, "master-pw")?;

    let handle = open_kdbx_from_path(
        &path.to_string_lossy(),
        Zeroizing::new(b"master-pw".to_vec()),
        None,
        &token,
    )?;

    let assertion = handle.sign_passkey_assertion(entry_uuid.clone(), vec![0x22; 32], true)?;
    assert_eq!(assertion.authenticator_data[32], 0x05); // UP | UV, BE=0, BS=0

    let detail = handle.get_entry_detail(entry_uuid.clone())?;
    let mut draft = blank_draft(&detail.summary.group_uuid, EntryKind::Passkey, "Updated Passkey");
    draft
        .plain_custom_fields
        .insert(KPEX_PASSKEY_PRIVATE_KEY_PEM.to_owned(), single_line_pem);
    draft
        .plain_custom_fields
        .insert(KPEX_PASSKEY_CREDENTIAL_ID.to_owned(), URL_SAFE.encode(raw_cred_bytes));
    draft
        .plain_custom_fields
        .insert(KPEX_PASSKEY_RELYING_PARTY.to_owned(), "bank.example".to_owned());
    draft
        .plain_custom_fields
        .insert(KPEX_PASSKEY_FLAG_BE.to_owned(), "1".to_owned());
    draft
        .plain_custom_fields
        .insert("Monica Passkey Credential ID".to_owned(), "stale-id".to_owned());

    handle.update_entry(entry_uuid.clone(), draft)?;
    handle.encode_kdbx_to_path(&path.to_string_lossy(), &token)?;
    let reloaded = load_raw_db(&path, "master-pw")?;
    let saved_entry = reloaded
        .iter_all_entries()
        .find(|e| e.id().uuid().to_string() == entry_uuid)
        .ok_or("updated entry not found")?;

    assert_eq!(saved_entry.get(KPEX_PASSKEY_FLAG_BE), Some("false"));
    assert!(matches!(
        saved_entry.fields.get(KPEX_PASSKEY_PRIVATE_KEY_PEM),
        Some(Value::Protected(_))
    ));
    assert!(matches!(
        saved_entry.fields.get(KPEX_PASSKEY_CREDENTIAL_ID),
        Some(Value::Protected(_))
    ));
    assert_eq!(
        saved_entry.get(KPEX_PASSKEY_CREDENTIAL_ID),
        Some(expected_b64url.as_str())
    );
    let saved_pem = saved_entry
        .get(KPEX_PASSKEY_PRIVATE_KEY_PEM)
        .ok_or("missing saved pem")?;
    assert_rfc7468_pem(saved_pem);
    assert!(saved_entry.get("Monica Passkey Credential ID").is_none());

    let _ = std::fs::remove_file(&path);
    Ok(())
}

#[test]
fn reads_legacy_monica_passkey_fields_and_rebinds_to_clean_kpex_only()
-> Result<(), Box<dyn std::error::Error>> {
    let path = temp_kdbx_path("legacy_monica_read");
    let token = CancelToken::new();
    let generated = generate_p256_passkey("legacy.example", true)?;
    let single_line_pem = generated.private_key_pem.replace(['\r', '\n'], "");
    let raw_cred_bytes = [0xaa, 0xbb, 0xcc, 0xdd, 0xee];
    let padded_std_cred = STANDARD.encode(raw_cred_bytes);
    let expected_b64url = URL_SAFE_NO_PAD.encode(raw_cred_bytes);

    let mut db = Database::new();
    let entry_uuid: String;
    {
        let mut root = db.root_mut();
        let mut e = root.add_entry();
        entry_uuid = e.id().uuid().to_string();
        e.set_unprotected("Title", "Legacy Monica Space-Named Passkey");
        e.set_protected("Monica Passkey Credential ID", &padded_std_cred);
        e.set_protected("Monica Passkey Private Key PEM", &single_line_pem);
        e.set_unprotected("Monica Passkey RP ID", "legacy.example");
        e.set_unprotected("Monica Passkey Username", "carol");
        e.set_unprotected("Monica Passkey User Handle", URL_SAFE_NO_PAD.encode(b"carol-id"));
        e.set_unprotected("Monica Passkey Flag BE", "true");
        e.set_unprotected("Monica Passkey Flag BS", "false");
    }
    save_raw_db(&db, &path, "master-pw")?;

    let handle = open_kdbx_from_path(
        &path.to_string_lossy(),
        Zeroizing::new(b"master-pw".to_vec()),
        None,
        &token,
    )?;

    let found = handle.find_passkeys("legacy.example".to_owned(), vec![padded_std_cred])?;
    assert_eq!(found.len(), 1);
    assert_eq!(found[0].entry_uuid, entry_uuid);
    assert_eq!(found[0].credential_id_b64url, expected_b64url);
    assert_eq!(found[0].user_name, "carol");
    assert_eq!(found[0].user_handle, b"carol-id");

    let assertion = handle.sign_passkey_assertion(entry_uuid.clone(), vec![0x33; 32], true)?;
    assert_eq!(assertion.authenticator_data[32], 0x0d); // UP | UV | BE, BS=0
    assert_eq!(assertion.user_handle, b"carol-id");

    let _ = handle.create_passkey_entry(
        "legacy.example".to_owned(),
        "carol".to_owned(),
        "Carol".to_owned(),
        b"carol-id".to_vec(),
        vec![0x44; 32],
        true,
        Some(entry_uuid.clone()),
    )?;
    handle.encode_kdbx_to_path(&path.to_string_lossy(), &token)?;
    let reloaded = load_raw_db(&path, "master-pw")?;
    let entry = reloaded
        .iter_all_entries()
        .find(|e| e.id().uuid().to_string() == entry_uuid)
        .ok_or("rebound entry missing")?;

    assert_eq!(entry.get(KPEX_PASSKEY_RELYING_PARTY), Some("legacy.example"));
    assert_eq!(entry.get(KPEX_PASSKEY_USERNAME), Some("carol"));
    assert_eq!(entry.get(KPEX_PASSKEY_FLAG_BE), Some("true"));
    assert_eq!(entry.get(KPEX_PASSKEY_FLAG_BS), Some("false"));
    assert!(matches!(
        entry.fields.get(KPEX_PASSKEY_PRIVATE_KEY_PEM),
        Some(Value::Protected(_))
    ));
    assert!(matches!(
        entry.fields.get(KPEX_PASSKEY_CREDENTIAL_ID),
        Some(Value::Protected(_))
    ));
    for key in entry.fields.keys() {
        let low = key.to_ascii_lowercase();
        assert!(
            !low.starts_with("monicapasskey") && !low.starts_with("monica passkey"),
            "stale legacy key survived rebind: {key}"
        );
    }

    let _ = std::fs::remove_file(&path);
    Ok(())
}
