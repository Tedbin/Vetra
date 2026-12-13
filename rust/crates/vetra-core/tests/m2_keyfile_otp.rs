#![allow(clippy::expect_used, clippy::unwrap_used)]

use std::collections::HashMap;
use std::path::{Path, PathBuf};

use keepass::{Database, DatabaseKey};
use sha2::{Digest, Sha256};
use uuid::Uuid;
use vetra_core::{
    CancelToken, EntryDraft, EntryKind, create_empty_kdbx_to_path, open_kdbx_from_path,
};
use vetra_crypto::KdfPreset;
use vetra_crypto::totp::{OtpAlgorithm, OtpKind, parse_otpauth_uri};
use vetra_kdbx::{build_database_key, export_raw_composite_key};
use zeroize::Zeroizing;

fn make_temp_dir(tag: &str) -> PathBuf {
    let dir = std::env::temp_dir().join(format!("vetra_m2_{tag}_{}", Uuid::new_v4()));
    std::fs::create_dir_all(&dir).expect("create temp dir");
    dir
}

fn open_raw_db(path: &Path, password: &str) -> Database {
    let key = DatabaseKey::new().with_password(password);
    let mut file = std::fs::File::open(path).expect("open db file");
    Database::open(&mut file, key).expect("open raw db")
}

fn base_draft(group_uuid: &str, kind: EntryKind, title: &str) -> EntryDraft {
    EntryDraft {
        group_uuid: group_uuid.to_owned(),
        kind,
        title: title.to_owned(),
        username: String::new(),
        password_utf8: None,
        totp_uri_utf8: None,
        urls: Vec::new(),
        tags: Vec::new(),
        notes: String::new(),
        is_favorite: false,
        icon_key: None,
        plain_custom_fields: HashMap::new(),
        protected_custom_fields_utf8: HashMap::new(),
        preserve_unlisted_protected_fields: true,
        expires: false,
        expiry_time_epoch_sec: None,
    }
}

fn encode_hex_upper(bytes: &[u8]) -> String {
    use std::fmt::Write;
    let mut s = String::with_capacity(bytes.len() * 2);
    for b in bytes {
        let _ = write!(&mut s, "{b:02X}");
    }
    s
}

fn build_xml_v2_keyfile(key_bytes: &[u8; 32], hash_hex_override: Option<&str>) -> Vec<u8> {
    let hex_key = encode_hex_upper(key_bytes);
    let computed_hash = encode_hex_upper(&Sha256::digest(key_bytes)[..4]);
    let hash_attr = hash_hex_override.unwrap_or(&computed_hash);
    format!(
        r#"<?xml version="1.0" encoding="utf-8"?>
<KeyFile>
  <Meta>
    <Version>2.0</Version>
  </Meta>
  <Key>
    <Data Hash="{hash_attr}">
      {} {} {} {}
    </Data>
  </Key>
</KeyFile>"#,
        &hex_key[0..16],
        &hex_key[16..32],
        &hex_key[32..48],
        &hex_key[48..64],
    )
    .into_bytes()
}

#[test]
fn m2_t4_xml_v2_keyfile_hash_and_format_validation() {
    let key_bytes = [0x42u8; 32];
    let valid_xml = build_xml_v2_keyfile(&key_bytes, None);
    let tampered_hash_xml = build_xml_v2_keyfile(&key_bytes, Some("DEADBEEF"));
    let truncated_xml = b"<?xml version=\"1.0\"?><KeyFile><Meta><Version>2.0</Version></Meta>";
    let non_hex_64 = [b'Z'; 64];

    assert!(
        build_database_key(b"pw", Some(&valid_xml))
            .and_then(|k| export_raw_composite_key(&k))
            .is_ok()
    );
    assert!(
        build_database_key(b"pw", Some(&tampered_hash_xml))
            .and_then(|k| export_raw_composite_key(&k))
            .is_err()
    );
    assert!(
        build_database_key(b"pw", Some(truncated_xml))
            .and_then(|k| export_raw_composite_key(&k))
            .is_err()
    );
    assert!(
        build_database_key(b"pw", Some(&non_hex_64))
            .and_then(|k| export_raw_composite_key(&k))
            .is_err()
    );

    // Valid XML v2.0 keyfile roundtrips end-to-end with a real KDBX vault
    let dir = make_temp_dir("xml_v2_kf");
    let path = dir.join("kf_v2.kdbx");
    let token = CancelToken::new();
    let handle = create_empty_kdbx_to_path(
        &path.to_string_lossy(),
        "KF2 Vault",
        Zeroizing::new(b"pw".to_vec()),
        Some(Zeroizing::new(valid_xml.clone())),
        KdfPreset::Argon2idBalanced,
        &token,
    )
    .expect("create with valid v2 keyfile");
    drop(handle);

    let reopened = open_kdbx_from_path(
        &path.to_string_lossy(),
        Zeroizing::new(b"pw".to_vec()),
        Some(Zeroizing::new(valid_xml)),
        &token,
    );
    assert!(reopened.is_ok());

    let rejected = open_kdbx_from_path(
        &path.to_string_lossy(),
        Zeroizing::new(b"pw".to_vec()),
        Some(Zeroizing::new(tampered_hash_xml)),
        &token,
    );
    assert!(rejected.is_err());

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn m2_t4_yaotp_defaults_to_6_digits() {
    let cfg = parse_otpauth_uri("otpauth://yaotp/user?secret=JBSWY3DPEHPK3PXP&pin=1234")
        .expect("parse yaotp");
    assert_eq!(cfg.kind, OtpKind::Yandex);
    assert_eq!(cfg.digits, 6);
}

#[test]
fn e2e_vault_advance_hotp_counter_atomic_persist_and_reject_non_hotp() {
    let dir = make_temp_dir("hotp_advance");
    let path = dir.join("hotp.kdbx");
    let token = CancelToken::new();
    let handle = create_empty_kdbx_to_path(
        &path.to_string_lossy(),
        "HOTP Vault",
        Zeroizing::new(b"pw".to_vec()),
        None,
        KdfPreset::Argon2idBalanced,
        &token,
    )
    .expect("create");
    let root_gid = handle.list_groups().expect("groups")[0].uuid.clone();

    let mut hotp_draft = base_draft(&root_gid, EntryKind::TotpOnly, "RFC4226 HOTP");
    hotp_draft.totp_uri_utf8 = Some(Zeroizing::new(
        b"otpauth://hotp/Test:user?secret=GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ&counter=0".to_vec(),
    ));
    let hotp_uuid = handle.create_entry(hotp_draft).expect("create hotp");

    let mut totp_draft = base_draft(&root_gid, EntryKind::TotpOnly, "Regular TOTP");
    totp_draft.totp_uri_utf8 = Some(Zeroizing::new(
        b"otpauth://totp/Test:user?secret=GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ".to_vec(),
    ));
    let totp_uuid = handle.create_entry(totp_draft).expect("create totp");
    handle
        .encode_kdbx_to_path(&path.to_string_lossy(), &token)
        .expect("save initial");

    // Non-HOTP entry must be rejected
    assert!(handle.advance_hotp_counter(totp_uuid).is_err());

    // RFC 4226 test vectors: advancing 0->1 yields counter=1 ("287082"), 1->2 yields counter=2 ("359152")
    let snap0 = handle
        .advance_hotp_counter(hotp_uuid.clone())
        .expect("advance 0->1");
    assert_eq!(snap0.code, "287082");
    assert_eq!(snap0.period_sec, 0);

    // Must already be atomically persisted on disk without a separate encode_kdbx_to_path call
    let raw_after_first = open_raw_db(&path, "pw");
    let e_first = raw_after_first
        .iter_all_entries()
        .find(|e| e.id().uuid().to_string() == hotp_uuid)
        .expect("persisted hotp entry");
    assert_eq!(e_first.get("HmacOtp-Counter"), Some("1"));
    assert_eq!(e_first.get("HOTP Counter"), Some("1"));
    assert!(
        e_first
            .get("otp")
            .is_some_and(|u| u.contains("counter=1"))
    );

    let snap1 = handle
        .advance_hotp_counter(hotp_uuid.clone())
        .expect("advance 1->2");
    assert_eq!(snap1.code, "359152");

    let raw_after_second = open_raw_db(&path, "pw");
    let e_second = raw_after_second
        .iter_all_entries()
        .find(|e| e.id().uuid().to_string() == hotp_uuid)
        .expect("persisted hotp entry 2");
    assert_eq!(e_second.get("HmacOtp-Counter"), Some("2"));
    assert_eq!(e_second.get("HOTP Counter"), Some("2"));

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn e2e_vault_sha256_sha512_otp_update_clears_conflicting_fields() {
    let dir = make_temp_dir("sha256_512_otp");
    let path = dir.join("sha256.kdbx");
    let token = CancelToken::new();
    let handle = create_empty_kdbx_to_path(
        &path.to_string_lossy(),
        "SHA256 Vault",
        Zeroizing::new(b"pw".to_vec()),
        None,
        KdfPreset::Argon2idBalanced,
        &token,
    )
    .expect("create");
    let root_gid = handle.list_groups().expect("groups")[0].uuid.clone();

    let mut d1 = base_draft(&root_gid, EntryKind::TotpOnly, "Upgraded OTP");
    d1.totp_uri_utf8 = Some(Zeroizing::new(
        b"otpauth://totp/Test:a?secret=JBSWY3DPEHPK3PXP&algorithm=SHA1&digits=6&period=30".to_vec(),
    ));
    let uid = handle.create_entry(d1).expect("create sha1");

    // Upgrade to SHA-256 8-digit TOTP -> TimeOtp-* + TOTP Algorithm=SHA256 written, no stale HOTP keys
    let mut d2 = base_draft(&root_gid, EntryKind::TotpOnly, "Upgraded OTP");
    d2.totp_uri_utf8 = Some(Zeroizing::new(
        b"otpauth://totp/Test:a?secret=GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ&algorithm=SHA256&digits=8&period=30".to_vec(),
    ));
    handle.update_entry(uid.clone(), d2).expect("update sha256");
    handle
        .encode_kdbx_to_path(&path.to_string_lossy(), &token)
        .expect("save sha256");

    let raw = open_raw_db(&path, "pw");
    let e = raw
        .iter_all_entries()
        .find(|e| e.id().uuid().to_string() == uid)
        .expect("entry");
    assert_eq!(e.get("HmacOtp-Secret-Base32"), None);
    assert_eq!(e.get("HOTP Counter"), None);
    assert_eq!(e.get("TOTP Algorithm"), Some("SHA256"));
    assert_eq!(e.get("TOTP Digits"), Some("8"));
    assert_eq!(e.get("TimeOtp-Algorithm"), Some("HMAC-SHA-256"));
    assert_eq!(e.get("TimeOtp-Length"), Some("8"));
    assert_eq!(e.get("TimeOtp-Period"), Some("30"));
    assert_eq!(
        e.get("TimeOtp-Secret-Base32"),
        Some("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ")
    );
    let parsed_cfg = parse_otpauth_uri(e.get("otp").expect("otp")).expect("parse otp");
    assert_eq!(parsed_cfg.algorithm, OtpAlgorithm::Sha256);
    assert_eq!(parsed_cfg.digits, 8);

    // Upgrade to SHA-512 HOTP -> non-SHA1 HOTP skips HmacOtp-* to avoid KeePass 2.x SHA-1 misread
    let mut d3 = base_draft(&root_gid, EntryKind::TotpOnly, "Upgraded OTP");
    d3.totp_uri_utf8 = Some(Zeroizing::new(
        b"otpauth://hotp/Test:a?secret=GEZDGNBVGY3TQOJQ&algorithm=SHA512&digits=8&counter=4".to_vec(),
    ));
    handle.update_entry(uid.clone(), d3).expect("update sha512 hotp");
    handle
        .encode_kdbx_to_path(&path.to_string_lossy(), &token)
        .expect("save sha512 hotp");

    let raw2 = open_raw_db(&path, "pw");
    let e2 = raw2
        .iter_all_entries()
        .find(|e| e.id().uuid().to_string() == uid)
        .expect("entry2");
    assert_eq!(e2.get("TimeOtp-Algorithm"), None);
    assert_eq!(e2.get("TimeOtp-Secret-Base32"), None);
    assert_eq!(e2.get("HmacOtp-Secret-Base32"), None);
    assert_eq!(e2.get("HmacOtp-Counter"), None);
    assert_eq!(e2.get("OTP Type"), Some("HOTP"));
    assert_eq!(e2.get("HOTP Counter"), Some("4"));

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn e2e_vault_motp_pin_preserved_on_update_and_reopen() {
    let dir = make_temp_dir("motp_pin");
    let path = dir.join("motp.kdbx");
    let token = CancelToken::new();
    let handle = create_empty_kdbx_to_path(
        &path.to_string_lossy(),
        "mOTP Vault",
        Zeroizing::new(b"pw".to_vec()),
        None,
        KdfPreset::Argon2idBalanced,
        &token,
    )
    .expect("create");
    let root_gid = handle.list_groups().expect("groups")[0].uuid.clone();

    let mut d1 = base_draft(&root_gid, EntryKind::TotpOnly, "Corp mOTP");
    d1.totp_uri_utf8 = Some(Zeroizing::new(
        b"motp://Corp:alice?secret=1234567890abcdef&pin=4321".to_vec(),
    ));
    let uid = handle.create_entry(d1).expect("create motp");

    // Update mOTP secret without re-supplying pin= in the URI -> existing PIN must be preserved
    let mut d2 = base_draft(&root_gid, EntryKind::TotpOnly, "Corp mOTP");
    d2.totp_uri_utf8 = Some(Zeroizing::new(
        b"motp://Corp:alice?secret=fedcba0987654321".to_vec(),
    ));
    handle.update_entry(uid.clone(), d2).expect("update motp");
    handle
        .encode_kdbx_to_path(&path.to_string_lossy(), &token)
        .expect("save motp");

    let reopened = open_kdbx_from_path(
        &path.to_string_lossy(),
        Zeroizing::new(b"pw".to_vec()),
        None,
        &token,
    )
    .expect("reopen");
    let codes = reopened
        .compute_otp_batch(vec![uid.clone()], 1_700_000_000, 0)
        .expect("compute motp");
    assert_eq!(codes.len(), 1);
    assert_eq!(codes[0].code.len(), 6);

    let raw = open_raw_db(&path, "pw");
    let e = raw
        .iter_all_entries()
        .find(|e| e.id().uuid().to_string() == uid)
        .expect("entry");
    let parsed = parse_otpauth_uri(e.get("otp").expect("otp")).expect("parse motp");
    assert_eq!(parsed.kind, OtpKind::Motp);
    assert_eq!(parsed.pin.as_str(), "4321");

    let _ = std::fs::remove_dir_all(&dir);
}
