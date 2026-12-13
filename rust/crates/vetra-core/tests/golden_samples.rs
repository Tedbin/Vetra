use std::collections::HashMap;
use std::path::{Path, PathBuf};

use sha2::{Digest, Sha256};
use uuid::Uuid;
use vetra_core::{
    SteamTokenPatch,
    CancelToken, EntryDraft, EntryKind, SecretFieldKey, VetraError, create_empty_kdbx_to_path,
    inspect_kdbx_header, open_kdbx_from_path, open_kdbx_with_composite_key_from_path,
};
use vetra_crypto::{KdfPreset, sha256_file_hex};
use zeroize::Zeroizing;

fn resources_dir() -> PathBuf {
    Path::new(env!("CARGO_MANIFEST_DIR")).join("../../vendor/keepass-rs/tests/resources")
}

#[test]
fn golden_kdbx31_saves_in_place_and_supports_explicit_upgrade_to_kdbx41() {
    let sample = resources_dir().join("test_db_with_password.kdbx");
    let sample_str = sample.to_string_lossy().to_string();
    let header = inspect_kdbx_header(&sample_str).unwrap_or_else(|e| panic!("header: {e}"));
    assert_eq!(header.format_major, 3);
    assert_eq!(header.format_minor, 1);

    let token = CancelToken::new();
    let handle = open_kdbx_from_path(
        &sample_str,
        Zeroizing::new(b"demopass".to_vec()),
        None,
        &token,
    )
    .unwrap_or_else(|e| panic!("open kdbx 3.1 failed: {e}"));

    assert!(!handle.is_read_only_legacy_kdbx3());
    assert!(handle.create_group(None, "InPlace KDBX3".to_owned(), None).is_ok());

    let dir = std::env::temp_dir().join(format!("vetra_upgrade_{}", Uuid::new_v4()));
    assert!(std::fs::create_dir_all(&dir).is_ok());
    let inplace_path = dir.join("saved_v31.kdbx");
    let inplace_str = inplace_path.to_string_lossy().to_string();

    // Direct encode_kdbx_to_path saves KDBX 3.1 in place without forced upgrade
    handle
        .encode_kdbx_to_path(&inplace_str, &token)
        .unwrap_or_else(|e| panic!("in-place kdbx3 save failed: {e}"));
    let inplace_header =
        inspect_kdbx_header(&inplace_str).unwrap_or_else(|e| panic!("inplace header: {e}"));
    assert_eq!(inplace_header.format_major, 3);
    assert_eq!(inplace_header.format_minor, 1);

    let reopened_v3 = open_kdbx_from_path(
        &inplace_str,
        Zeroizing::new(b"demopass".to_vec()),
        None,
        &token,
    )
    .unwrap_or_else(|e| panic!("reopen kdbx 3.1 failed: {e}"));
    assert!(
        reopened_v3
            .list_groups()
            .unwrap_or_default()
            .iter()
            .any(|g| g.name == "InPlace KDBX3")
    );

    // Explicit upgrade to KDBX 4.1 remains supported
    let upgraded_path = dir.join("upgraded_v41.kdbx");
    let upgraded_str = upgraded_path.to_string_lossy().to_string();
    handle
        .upgrade_legacy_kdbx3_to_kdbx4_path(&upgraded_str, KdfPreset::Argon2idBalanced, &token)
        .unwrap_or_else(|e| panic!("upgrade failed: {e}"));

    let upgraded_header =
        inspect_kdbx_header(&upgraded_str).unwrap_or_else(|e| panic!("upgraded header: {e}"));
    assert_eq!(upgraded_header.format_major, 4);
    assert_eq!(upgraded_header.format_minor, 1);

    handle
        .commit_kdbx4_upgrade_in_memory()
        .unwrap_or_else(|e| panic!("commit failed: {e}"));
    assert!(!handle.is_read_only_legacy_kdbx3());
    assert!(handle.create_group(None, "After Upgrade".to_owned(), None).is_ok());

    // Reopen upgraded KDBX 4.1 with same password
    let reopened = open_kdbx_from_path(
        &upgraded_str,
        Zeroizing::new(b"demopass".to_vec()),
        None,
        &token,
    )
    .unwrap_or_else(|e| panic!("reopen upgraded failed: {e}"));
    assert!(!reopened.is_read_only_legacy_kdbx3());
    assert!(!reopened.list_entries(None, None, None, false).unwrap_or_default().is_empty());

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn golden_kdbx4_argon2id_keyfile_v2_kdbx41_and_totp_sha512_roundtrip() {
    let token = CancelToken::new();
    let dir = std::env::temp_dir().join(format!("vetra_golden4_{}", Uuid::new_v4()));
    assert!(std::fs::create_dir_all(&dir).is_ok());

    // 1. KDBX 4.0 Argon2id + raw composite key reopen
    let argon2id_path = resources_dir().join("test_db_kdbx4_with_password_argon2id.kdbx");
    let h1 = open_kdbx_from_path(
        &argon2id_path.to_string_lossy(),
        Zeroizing::new(b"demopass".to_vec()),
        None,
        &token,
    )
    .unwrap_or_else(|e| panic!("argon2id open: {e}"));
    assert!(!h1.is_read_only_legacy_kdbx3());
    let raw_comp = h1
        .export_raw_composite_key_for_keystore()
        .unwrap_or_else(|e| panic!("export raw composite: {e}"));
    let h1_bio = open_kdbx_with_composite_key_from_path(
        &argon2id_path.to_string_lossy(),
        raw_comp,
        &token,
    )
    .unwrap_or_else(|e| panic!("composite reopen: {e}"));
    assert_eq!(
        h1.list_entries(None, None, None, false).unwrap_or_default().len(),
        h1_bio.list_entries(None, None, None, false).unwrap_or_default().len()
    );

    // 2. KDBX 4.0 with KeyFile v2 XML
    let kf_db = resources_dir().join("test_db_kdbx4_with_keyfile_v2.kdbx");
    let kf_bytes =
        std::fs::read(resources_dir().join("test_db_kdbx4_with_keyfile_v2.keyx"))
            .unwrap_or_else(|e| panic!("read keyfile: {e}"));
    let h_kf = open_kdbx_from_path(
        &kf_db.to_string_lossy(),
        Zeroizing::new(b"demopass".to_vec()),
        Some(Zeroizing::new(kf_bytes.clone())),
        &token,
    )
    .unwrap_or_else(|e| panic!("keyfile v2 open: {e}"));
    let kf_saved = dir.join("kf_roundtrip.kdbx");
    h_kf.encode_kdbx_to_path(&kf_saved.to_string_lossy(), &token)
        .unwrap_or_else(|e| panic!("keyfile v2 save: {e}"));
    assert!(
        open_kdbx_from_path(
            &kf_saved.to_string_lossy(),
            Zeroizing::new(b"demopass".to_vec()),
            Some(Zeroizing::new(kf_bytes)),
            &token,
        )
        .is_ok()
    );

    // 3. KDBX 4.1 features roundtrip
    let kdbx41 = resources_dir().join("test_db_kdbx41_features.kdbx");
    let h41 = open_kdbx_from_path(
        &kdbx41.to_string_lossy(),
        Zeroizing::new(b"demopass".to_vec()),
        None,
        &token,
    )
    .unwrap_or_else(|e| panic!("kdbx41 open: {e}"));
    let kdbx41_out = dir.join("kdbx41_out.kdbx");
    h41.encode_kdbx_to_path(&kdbx41_out.to_string_lossy(), &token)
        .unwrap_or_else(|e| panic!("kdbx41 save: {e}"));
    let h41_reopen = open_kdbx_from_path(
        &kdbx41_out.to_string_lossy(),
        Zeroizing::new(b"demopass".to_vec()),
        None,
        &token,
    )
    .unwrap_or_else(|e| panic!("kdbx41 reopen: {e}"));
    assert_eq!(
        h41.list_groups().unwrap_or_default().len(),
        h41_reopen.list_groups().unwrap_or_default().len()
    );

    // 4. KDBX 4.0 TOTP SHA-512 sample
    let totp_db = resources_dir().join("test_db_kdbx4_with_totp_sha512_entry.kdbx");
    let h_totp = open_kdbx_from_path(
        &totp_db.to_string_lossy(),
        Zeroizing::new(b"test".to_vec()),
        None,
        &token,
    )
    .unwrap_or_else(|e| panic!("totp sha512 open: {e}"));
    let totp_entries: Vec<String> = h_totp
        .list_entries(None, None, None, false)
        .unwrap_or_default()
        .into_iter()
        .filter(|e| e.has_totp)
        .map(|e| e.uuid)
        .collect();
    assert!(!totp_entries.is_empty());
    let codes = h_totp
        .compute_otp_batch(totp_entries, 1_700_000_000, 0)
        .unwrap_or_else(|e| panic!("compute otp: {e}"));
    assert!(!codes.is_empty());

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn unicode_non_normalized_nfd_vs_nfc_and_cjk_emoji_master_passwords() {
    let dir = std::env::temp_dir().join(format!("vetra_unicode_{}", Uuid::new_v4()));
    assert!(std::fs::create_dir_all(&dir).is_ok());
    let token = CancelToken::new();

    // NFD "e\u{0301}" must NOT match NFC "\u{00e9}"
    let nfd_path = dir.join("nfd.kdbx");
    let nfd_str = nfd_path.to_string_lossy().to_string();
    let _ = create_empty_kdbx_to_path(
        &nfd_str,
        "NFD Vault",
        Zeroizing::new("cafe\u{0301}".as_bytes().to_vec()),
        None,
        KdfPreset::Argon2idBalanced,
        &token,
    )
    .unwrap_or_else(|e| panic!("{e}"));

    assert!(
        open_kdbx_from_path(
            &nfd_str,
            Zeroizing::new("cafe\u{0301}".as_bytes().to_vec()),
            None,
            &token
        )
        .is_ok()
    );
    assert!(matches!(
        open_kdbx_from_path(
            &nfd_str,
            Zeroizing::new("caf\u{00e9}".as_bytes().to_vec()),
            None,
            &token
        ),
        Err(VetraError::InvalidCredentials)
    ));

    // CJK + Emoji master password
    let cjk_path = dir.join("cjk_emoji.kdbx");
    let cjk_str = cjk_path.to_string_lossy().to_string();
    let pass = "招商银行🔑Vetra🔐密码库";
    let _ = create_empty_kdbx_to_path(
        &cjk_str,
        "中文库",
        Zeroizing::new(pass.as_bytes().to_vec()),
        None,
        KdfPreset::Argon2idBalanced,
        &token,
    )
    .unwrap_or_else(|e| panic!("{e}"));
    assert!(
        open_kdbx_from_path(
            &cjk_str,
            Zeroizing::new(pass.as_bytes().to_vec()),
            None,
            &token
        )
        .is_ok()
    );

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn passkey_steam_and_bidirectional_conflict_merge_end_to_end() {
    let dir = std::env::temp_dir().join(format!("vetra_e2e_{}", Uuid::new_v4()));
    assert!(std::fs::create_dir_all(&dir).is_ok());
    let base_path = dir.join("base.kdbx");
    let remote_path = dir.join("remote.kdbx");
    let token = CancelToken::new();

    let local = create_empty_kdbx_to_path(
        &base_path.to_string_lossy(),
        "Sync Vault",
        Zeroizing::new(b"sync-pass".to_vec()),
        None,
        KdfPreset::Argon2idBalanced,
        &token,
    )
    .unwrap_or_else(|e| panic!("{e}"));

    let root_uuid = local.list_groups().unwrap_or_default()[0].uuid.clone();
    let shared_entry_uuid = local
        .create_entry(EntryDraft {
            group_uuid: root_uuid.clone(),
            kind: EntryKind::Login,
            title: "GitHub".to_owned(),
            username: "dev".to_owned(),
            password_utf8: Some(Zeroizing::new(b"initial-pw".to_vec())),
            totp_uri_utf8: None,
            urls: vec!["https://github.com".to_owned()],
            tags: vec![],
            notes: "base".to_owned(),
            is_favorite: false,
            icon_key: None,
            plain_custom_fields: HashMap::new(),
            protected_custom_fields_utf8: HashMap::new(),
            preserve_unlisted_protected_fields: false,
            expires: false,
            expiry_time_epoch_sec: None,
        })
        .unwrap_or_else(|e| panic!("{e}"));

    // Save base so remote starts from the same entry UUID
    local
        .encode_kdbx_to_path(&base_path.to_string_lossy(), &token)
        .unwrap_or_else(|e| panic!("{e}"));

    // Open remote copy and modify the same entry + add a new remote-only entry
    let remote = open_kdbx_from_path(
        &base_path.to_string_lossy(),
        Zeroizing::new(b"sync-pass".to_vec()),
        None,
        &token,
    )
    .unwrap_or_else(|e| panic!("{e}"));

    // Modify local
    local
        .update_entry(
            shared_entry_uuid.clone(),
            EntryDraft {
                group_uuid: root_uuid.clone(),
                kind: EntryKind::Login,
                title: "GitHub Local".to_owned(),
                username: "dev".to_owned(),
                password_utf8: Some(Zeroizing::new(b"local-pw".to_vec())),
                totp_uri_utf8: None,
                urls: vec!["https://github.com".to_owned()],
                tags: vec![],
                notes: "local edit".to_owned(),
                is_favorite: false,
                icon_key: None,
                plain_custom_fields: HashMap::new(),
                protected_custom_fields_utf8: HashMap::new(),
            preserve_unlisted_protected_fields: false,
            expires: false,
            expiry_time_epoch_sec: None,
            },
        )
        .unwrap_or_else(|e| panic!("{e}"));

    // Sleep 1.1s so remote modification timestamp is strictly newer than local
    std::thread::sleep(std::time::Duration::from_millis(1100));
    remote
        .update_entry(
            shared_entry_uuid.clone(),
            EntryDraft {
                group_uuid: root_uuid.clone(),
                kind: EntryKind::Login,
                title: "GitHub Remote".to_owned(),
                username: "dev".to_owned(),
                password_utf8: Some(Zeroizing::new(b"remote-pw".to_vec())),
                totp_uri_utf8: None,
                urls: vec!["https://github.com".to_owned()],
                tags: vec![],
                notes: "remote edit".to_owned(),
                is_favorite: false,
                icon_key: None,
                plain_custom_fields: HashMap::new(),
                protected_custom_fields_utf8: HashMap::new(),
            preserve_unlisted_protected_fields: false,
            expires: false,
            expiry_time_epoch_sec: None,
            },
        )
        .unwrap_or_else(|e| panic!("{e}"));
    let _ = remote
        .create_entry(EntryDraft {
            group_uuid: root_uuid.clone(),
            kind: EntryKind::SecureNote,
            title: "Remote Only Note".to_owned(),
            username: String::new(),
            password_utf8: None,
            totp_uri_utf8: None,
            urls: vec![],
            tags: vec![],
            notes: "created offline on desktop".to_owned(),
            is_favorite: false,
            icon_key: None,
            plain_custom_fields: HashMap::new(),
            protected_custom_fields_utf8: HashMap::new(),
            preserve_unlisted_protected_fields: false,
            expires: false,
            expiry_time_epoch_sec: None,
        })
        .unwrap_or_else(|e| panic!("{e}"));
    remote
        .encode_kdbx_to_path(&remote_path.to_string_lossy(), &token)
        .unwrap_or_else(|e| panic!("{e}"));

    // Merge remote into local
    let report = local
        .merge_kdbx_from_path(&remote_path.to_string_lossy(), &token)
        .unwrap_or_else(|e| panic!("merge failed: {e}"));
    assert_eq!(report.added_entries, 1);
    assert!(report.conflicted_entries_preserved_in_history >= 1);

    let merged_detail = local
        .get_entry_detail(shared_entry_uuid.clone())
        .unwrap_or_else(|e| panic!("{e}"));
    assert_eq!(merged_detail.summary.title, "GitHub Remote");
    assert!(merged_detail.history_timestamps_epoch_sec.len() >= 2);

    // Passkey registration + assertion + Signal API sync
    let client_hash = Sha256::digest(b"webauthn-challenge").to_vec();
    let reg = local
        .create_passkey_entry(
            "github.com".to_owned(),
            "dev".to_owned(),
            "Dev User".to_owned(),
            b"user-handle-1".to_vec(),
            client_hash.clone(),
            true,
            None,
        )
        .unwrap_or_else(|e| panic!("create passkey: {e}"));
    let matches = local
        .find_passkeys("github.com".to_owned(), vec![])
        .unwrap_or_else(|e| panic!("{e}"));
    assert_eq!(matches.len(), 1);
    assert_eq!(matches[0].credential_id_b64url, reg.credential_id_b64url);

    let assertion = local
        .sign_passkey_assertion(reg.entry_uuid.clone(), client_hash, true)
        .unwrap_or_else(|e| panic!("sign assertion: {e}"));
    assert!(!assertion.signature.is_empty());
    assert_eq!(assertion.user_handle, b"user-handle-1");

    // Signal API reports empty accepted list -> removes stale passkey
    let pruned = local
        .sync_passkey_accepted_ids("github.com".to_owned(), b"user-handle-1".to_vec(), vec![])
        .unwrap_or_else(|e| panic!("{e}"));
    assert_eq!(pruned, 1);
    assert!(
        local
            .find_passkeys("github.com".to_owned(), vec![])
            .unwrap_or_default()
            .is_empty()
    );

    // Steam Guard import + OTP + confirmation hash + token update + export
    let mafile = br#"{"shared_secret":"MTIzNDU2Nzg5MDEyMzQ1Njc4OTA=","identity_secret":"YWJjZGVmZ2hpamtsbW5vcHFyc3Q=","account_name":"gaben","device_id":"android:test-1","Session":{"SteamID":"76561197960287930"}}"#;
    let steam_uuid = local
        .import_steam_mafile(Zeroizing::new(mafile.to_vec()), None, None, None)
        .unwrap_or_else(|e| panic!("import mafile: {e}"));
    let steam_accounts = local.list_steam_accounts().unwrap_or_default();
    assert_eq!(steam_accounts.len(), 1);
    assert_eq!(steam_accounts[0].account_name, "gaben");

    let steam_otp = local
        .compute_otp_batch(vec![steam_uuid.clone()], 1_700_000_000, 0)
        .unwrap_or_default();
    assert_eq!(steam_otp.len(), 1);
    assert_eq!(steam_otp[0].code.len(), 5);

    local
        .update_steam_session_tokens(
            steam_uuid.clone(),
            SteamTokenPatch::Set(Zeroizing::new(b"access-tok".to_vec())),
            SteamTokenPatch::Set(Zeroizing::new(b"refresh-tok".to_vec())),
        )
        .unwrap_or_else(|e| panic!("{e}"));
    let tokens = local
        .read_steam_session_tokens(steam_uuid.clone())
        .unwrap_or_else(|e| panic!("{e}"));
    assert_eq!(tokens.access_token_utf8, Some(b"access-tok".to_vec()));
    assert_eq!(tokens.refresh_token_utf8, Some(b"refresh-tok".to_vec()));

    // Rotate access_token only while keeping refresh_token intact
    local
        .update_steam_session_tokens(
            steam_uuid.clone(),
            SteamTokenPatch::Set(Zeroizing::new(b"access-tok-v2".to_vec())),
            SteamTokenPatch::Keep,
        )
        .unwrap_or_else(|e| panic!("{e}"));
    let tokens_kept = local
        .read_steam_session_tokens(steam_uuid.clone())
        .unwrap_or_else(|e| panic!("{e}"));
    assert_eq!(tokens_kept.access_token_utf8, Some(b"access-tok-v2".to_vec()));
    assert_eq!(tokens_kept.refresh_token_utf8, Some(b"refresh-tok".to_vec()));

    // Explicitly clear access_token while keeping refresh_token intact
    local
        .update_steam_session_tokens(
            steam_uuid.clone(),
            SteamTokenPatch::Clear,
            SteamTokenPatch::Keep,
        )
        .unwrap_or_else(|e| panic!("{e}"));
    let tokens_cleared = local
        .read_steam_session_tokens(steam_uuid.clone())
        .unwrap_or_else(|e| panic!("{e}"));
    assert_eq!(tokens_cleared.access_token_utf8, None);
    assert_eq!(tokens_cleared.refresh_token_utf8, Some(b"refresh-tok".to_vec()));

    let exported = local
        .export_steam_mafile(steam_uuid.clone())
        .unwrap_or_else(|e| panic!("{e}"));
    assert!(String::from_utf8_lossy(&exported).contains("refresh-tok"));

    let pw = local
        .reveal_secret_utf8(shared_entry_uuid, SecretFieldKey::Password, None)
        .unwrap_or_else(|e| panic!("{e}"));
    assert_eq!(pw.as_slice(), b"remote-pw");

    let _ = std::fs::remove_dir_all(&dir);
}

#[cfg(unix)]
#[test]
fn streaming_50mb_attachment_via_raw_fd_preserves_exact_sha256() {
    use std::io::Write;
    use std::os::fd::AsRawFd;

    let dir = std::env::temp_dir().join(format!("vetra_50mb_{}", Uuid::new_v4()));
    assert!(std::fs::create_dir_all(&dir).is_ok());
    let vault_path = dir.join("big.kdbx");
    let src_path = dir.join("blob_50mb.bin");
    let dst_path = dir.join("blob_50mb_out.bin");

    // Write 50 MiB deterministic payload in 1 MiB chunks
    {
        let mut f = std::fs::File::create(&src_path).unwrap_or_else(|e| panic!("{e}"));
        let mut block = vec![0u8; 1024 * 1024];
        for i in 0u8..50u8 {
            block.fill(i.wrapping_mul(37).wrapping_add(11));
            assert!(f.write_all(&block).is_ok());
        }
    }
    let expected_sha = sha256_file_hex(&src_path).unwrap_or_else(|e| panic!("{e}"));

    let token = CancelToken::new();
    let handle = create_empty_kdbx_to_path(
        &vault_path.to_string_lossy(),
        "Big Vault",
        Zeroizing::new(b"big-pass".to_vec()),
        None,
        KdfPreset::Argon2idBalanced,
        &token,
    )
    .unwrap_or_else(|e| panic!("{e}"));
    let root_uuid = handle.list_groups().unwrap_or_default()[0].uuid.clone();
    let entry_uuid = handle
        .create_entry(EntryDraft {
            group_uuid: root_uuid,
            kind: EntryKind::SecureNote,
            title: "50MB Doc".to_owned(),
            username: String::new(),
            password_utf8: None,
            totp_uri_utf8: None,
            urls: vec![],
            tags: vec![],
            notes: String::new(),
            is_favorite: false,
            icon_key: None,
            plain_custom_fields: HashMap::new(),
            protected_custom_fields_utf8: HashMap::new(),
            preserve_unlisted_protected_fields: false,
            expires: false,
            expiry_time_epoch_sec: None,
        })
        .unwrap_or_else(|e| panic!("{e}"));

    {
        let src_file = std::fs::File::open(&src_path).unwrap_or_else(|e| panic!("{e}"));
        handle
            .put_attachment_from_fd(
                entry_uuid.clone(),
                "blob_50mb.bin".to_owned(),
                src_file.as_raw_fd(),
            )
            .unwrap_or_else(|e| panic!("put 50MB failed: {e}"));
    }

    handle
        .encode_kdbx_to_path(&vault_path.to_string_lossy(), &token)
        .unwrap_or_else(|e| panic!("encode 50MB vault: {e}"));

    {
        let dst_file = std::fs::File::create(&dst_path).unwrap_or_else(|e| panic!("{e}"));
        handle
            .read_attachment_to_fd(entry_uuid, "blob_50mb.bin".to_owned(), dst_file.as_raw_fd())
            .unwrap_or_else(|e| panic!("read 50MB failed: {e}"));
    }
    let actual_sha = sha256_file_hex(&dst_path).unwrap_or_else(|e| panic!("{e}"));
    assert_eq!(actual_sha, expected_sha);

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn rejects_malformed_golden_kdbx_files_without_panicking() {
    let token = CancelToken::new();
    for name in ["broken_kdbx_version.kdbx", "broken_random_data.kdbx"] {
        let p = resources_dir().join(name);
        let res = open_kdbx_from_path(
            &p.to_string_lossy(),
            Zeroizing::new(b"demopass".to_vec()),
            None,
            &token,
        );
        assert!(res.is_err(), "expected error for {name}");
    }
}


#[test]
#[allow(clippy::expect_used)]
fn golden_permanent_delete_records_tombstone_preventing_merge_resurrection() {
    let nonce = std::process::id();
    let path_a = std::env::temp_dir().join(format!("vetra_tombstone_a_{nonce}.kdbx"));
    let path_b = std::env::temp_dir().join(format!("vetra_tombstone_b_{nonce}.kdbx"));
    let token = CancelToken::new();

    let handle_a = create_empty_kdbx_to_path(
        path_a.to_str().expect("p"),
        "TombstoneVault",
        Zeroizing::new(b"pw".to_vec()),
        None,
        KdfPreset::Argon2idBalanced,
        &token,
    )
    .expect("create");
    let root_id = handle_a.list_groups().expect("groups")[0].uuid.clone();
    let entry_id = handle_a
        .create_entry(EntryDraft {
            group_uuid: root_id,
            kind: EntryKind::Login,
            title: "ToBeDeleted".to_owned(),
            username: "u".to_owned(),
            password_utf8: Some(Zeroizing::new(b"p".to_vec())),
            urls: Vec::new(),
            totp_uri_utf8: None,
            notes: String::new(),
            tags: Vec::new(),
            is_favorite: false,
            icon_key: None,
            plain_custom_fields: std::collections::HashMap::new(),
            protected_custom_fields_utf8: std::collections::HashMap::new(),
            preserve_unlisted_protected_fields: false,
            expires: false,
            expiry_time_epoch_sec: None,
        })
        .expect("create entry");

    handle_a
        .encode_kdbx_to_path(path_b.to_str().expect("p"), &token)
        .expect("save b");

    handle_a.delete_entry(entry_id, true).expect("perm delete");
    assert!(handle_a.list_entries(None, None, None, false).expect("list").is_empty());

    let _report = handle_a
        .merge_kdbx_from_path(path_b.to_str().expect("p"), &token)
        .expect("merge");
    assert!(
        handle_a.list_entries(None, None, None, false).expect("list").is_empty(),
        "Permanently deleted entry must not resurrect on bidirectional merge"
    );
    let _ = std::fs::remove_file(&path_a);
    let _ = std::fs::remove_file(&path_b);
}

#[test]
fn golden_monica_kdbx31_and_kdbx41_fixtures_roundtrip() {
    let fixtures_dir = Path::new(env!("CARGO_MANIFEST_DIR")).join("tests/fixtures");
    let dir = std::env::temp_dir().join(format!("vetra_golden_monica_{}", Uuid::new_v4()));
    assert!(std::fs::create_dir_all(&dir).is_ok());
    let token = CancelToken::new();

    let keyfile_bytes = std::fs::read(fixtures_dir.join("monica_kdx04_keyfile.xml"))
        .unwrap_or_else(|e| panic!("read monica_kdx04_keyfile.xml: {e}"));

    type FixtureCase<'a> = (&'a str, &'a [u8], Option<Vec<u8>>, u32);
    let cases: [FixtureCase<'_>; 5] = [
        ("monica_kdbx31_subsecond_attachments.kdbx", b"monica-kdbx31-fixture", None, 3),
        ("monica_kdx04_password.kdbx", b"kdx02-password-fixture", None, 4),
        ("monica_kdx04_combined.kdbx", b"kdx02-combined-passphrase", Some(keyfile_bytes), 4),
        ("monica_task04c_argon2id_64m.kdbx", b"task04c-password", None, 4),
        ("monica_task04c_argon2d_secret_ad.kdbx", b"task04c-password", None, 4),
    ];

    for (name, pw, kf, expected_major) in cases {
        let src = fixtures_dir.join(name);
        let hdr = inspect_kdbx_header(&src.to_string_lossy())
            .unwrap_or_else(|e| panic!("{name}: inspect header: {e}"));
        assert_eq!(hdr.format_major, expected_major, "{name}: major version mismatch");

        let handle = open_kdbx_from_path(
            &src.to_string_lossy(),
            Zeroizing::new(pw.to_vec()),
            kf.clone().map(Zeroizing::new),
            &token,
        )
        .unwrap_or_else(|e| panic!("{name}: open failed: {e}"));
        let orig_entries = handle
            .list_entries(None, None, None, false)
            .unwrap_or_else(|e| panic!("{name}: list entries: {e}"))
            .len();

        let out = dir.join(format!("rt_{name}"));
        handle
            .encode_kdbx_to_path(&out.to_string_lossy(), &token)
            .unwrap_or_else(|e| panic!("{name}: encode failed: {e}"));

        let reopened = open_kdbx_from_path(
            &out.to_string_lossy(),
            Zeroizing::new(pw.to_vec()),
            kf.map(Zeroizing::new),
            &token,
        )
        .unwrap_or_else(|e| panic!("{name}: reopen failed: {e}"));
        let reopened_entries = reopened
            .list_entries(None, None, None, false)
            .unwrap_or_else(|e| panic!("{name}: list reopened: {e}"))
            .len();
        assert_eq!(orig_entries, reopened_entries, "{name}: entry count mismatch");
    }

    let _ = std::fs::remove_dir_all(&dir);
}
