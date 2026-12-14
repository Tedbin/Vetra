use std::collections::HashMap;
use std::path::{Path, PathBuf};
use std::time::{SystemTime, UNIX_EPOCH};

use chrono::DateTime;
use keepass::DatabaseKey;
use keepass::config::DatabaseConfig;
use keepass::db::{Database, Value};
use vetra_core::{
    CancelToken, EntryDraft, EntryKind, create_empty_kdbx_to_path, open_kdbx_from_path,
};
use vetra_crypto::KdfPreset;
use vetra_crypto::passkey::{
    KPEX_PASSKEY_CREDENTIAL_ID, KPEX_PASSKEY_FLAG_BE, KPEX_PASSKEY_FLAG_BS, KPEX_PASSKEY_HMAC,
    KPEX_PASSKEY_PRIVATE_KEY_PEM,
};
use vetra_kdbx::{
    KEYFILE_V2_KEY_BYTES, build_database_key, generate_xml_v2_keyx, three_way_merge_databases,
    verify_xml_v2_keyx,
};
use zeroize::Zeroizing;

fn unique_temp_path(tag: &str, ext: &str) -> PathBuf {
    let nanos = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_nanos())
        .unwrap_or(0);
    std::env::temp_dir().join(format!("vetra_qa_interop_{tag}_{nanos}.{ext}"))
}

fn load_raw_db(path: &Path, master_pw: &str) -> Result<Database, Box<dyn std::error::Error>> {
    let key = DatabaseKey::new().with_password(master_pw);
    let mut file = std::fs::File::open(path)?;
    Ok(Database::open(&mut file, key)?)
}

fn save_raw_db(
    db: &Database,
    path: &Path,
    master_pw: &str,
) -> Result<(), Box<dyn std::error::Error>> {
    let key = DatabaseKey::new().with_password(master_pw);
    let mut file = std::fs::File::create(path)?;
    db.save(&mut file, key)?;
    Ok(())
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

fn ts(epoch_secs: i64) -> chrono::NaiveDateTime {
    DateTime::from_timestamp(epoch_secs, 0)
        .map(|dt| dt.naive_utc())
        .unwrap_or_default()
}

fn assert_rfc7468_pem(pem: &str) -> Result<(), Box<dyn std::error::Error>> {
    if pem.contains('\r') {
        return Err("RFC 7468 PEM must use LF-only line endings".into());
    }
    let lines: Vec<&str> = pem.lines().collect();
    assert_eq!(lines.first().copied(), Some("-----BEGIN PRIVATE KEY-----"));
    assert_eq!(lines.last().copied(), Some("-----END PRIVATE KEY-----"));
    assert!(lines.len() >= 4, "RFC 7468 PEM must have wrapped body lines");
    for (idx, line) in lines[1..lines.len() - 1].iter().enumerate() {
        assert!(line.len() <= 64, "PEM line {idx} exceeds 64 chars");
        if idx + 1 < lines.len() - 2 {
            assert_eq!(line.len(), 64, "non-final PEM line {idx} must be 64 chars");
        }
    }
    Ok(())
}

#[test]
fn qa_1_passkey_kpex_be_bs_rfc7468_protected_b64url_and_prf_hmac()
-> Result<(), Box<dyn std::error::Error>> {
    let path = unique_temp_path("passkey", "kdbx");
    let token = CancelToken::new();
    let handle = create_empty_kdbx_to_path(
        &path.to_string_lossy(),
        "QA Passkey Vault",
        Zeroizing::new(b"qa-master-pw".to_vec()),
        None,
        KdfPreset::Argon2idBalanced,
        &token,
    )?;

    let reg = handle.create_passkey_entry(
        "passkeys.example.org".to_owned(),
        "qa_user".to_owned(),
        "QA User".to_owned(),
        b"qa-user-handle-01".to_vec(),
        vec![0x22; 32],
        true,
        None,
    )?;

    assert!(!reg.credential_id_b64url.contains('='));
    assert!(!reg.credential_id_b64url.contains('+'));
    assert!(!reg.credential_id_b64url.contains('/'));

    handle.enable_passkey_prf(reg.entry_uuid.clone())?;
    let prf_out_1 = handle.evaluate_passkey_prf_for_entry(
        reg.entry_uuid.clone(),
        b"salt-primary".to_vec(),
        Some(b"salt-secondary".to_vec()),
    )?;
    assert_eq!(prf_out_1.first.len(), 32);
    assert_eq!(prf_out_1.second.as_ref().map(|v| v.len()), Some(32));

    handle.encode_kdbx_to_path(&path.to_string_lossy(), &token)?;
    let raw_db = load_raw_db(&path, "qa-master-pw")?;
    let entry = raw_db
        .iter_all_entries()
        .find(|e| e.id().uuid().to_string() == reg.entry_uuid)
        .ok_or("passkey entry missing after KDBX 4.1 round-trip")?;

    assert_eq!(entry.get(KPEX_PASSKEY_FLAG_BE), Some("1"));
    assert_eq!(entry.get(KPEX_PASSKEY_FLAG_BS), Some("1"));
    assert_eq!(
        entry.get(KPEX_PASSKEY_CREDENTIAL_ID),
        Some(reg.credential_id_b64url.as_str())
    );

    assert!(
        matches!(
            entry.fields.get(KPEX_PASSKEY_PRIVATE_KEY_PEM),
            Some(Value::Protected(_))
        ),
        "private key PEM must be Protected=True"
    );
    let pem_str = entry
        .get(KPEX_PASSKEY_PRIVATE_KEY_PEM)
        .ok_or("missing KPEX_PASSKEY_PRIVATE_KEY_PEM")?;
    assert_rfc7468_pem(pem_str)?;

    assert!(
        matches!(entry.fields.get(KPEX_PASSKEY_HMAC), Some(Value::Protected(_))),
        "KPEX_PASSKEY_HMAC must be Protected=True"
    );
    let hmac_val = entry
        .get(KPEX_PASSKEY_HMAC)
        .ok_or("missing KPEX_PASSKEY_HMAC")?;
    assert!(!hmac_val.is_empty(), "KPEX_PASSKEY_HMAC must be non-empty");

    let reopened = open_kdbx_from_path(
        &path.to_string_lossy(),
        Zeroizing::new(b"qa-master-pw".to_vec()),
        None,
        &token,
    )?;
    let prf_out_2 = reopened.evaluate_passkey_prf_for_entry(
        reg.entry_uuid,
        b"salt-primary".to_vec(),
        Some(b"salt-secondary".to_vec()),
    )?;
    assert_eq!(prf_out_1.first, prf_out_2.first);
    assert_eq!(prf_out_1.second, prf_out_2.second);

    let _ = std::fs::remove_file(&path);
    Ok(())
}

#[test]
fn qa_2_totp_hotp_and_steam_shared_secret_with_slash_round_trip()
-> Result<(), Box<dyn std::error::Error>> {
    let path = unique_temp_path("otp_steam", "kdbx");
    let token = CancelToken::new();
    let handle = create_empty_kdbx_to_path(
        &path.to_string_lossy(),
        "QA OTP Vault",
        Zeroizing::new(b"qa-otp-pw".to_vec()),
        None,
        KdfPreset::Argon2idBalanced,
        &token,
    )?;
    let groups = handle.list_groups()?;
    let root_uuid = groups
        .first()
        .ok_or("root group missing")?
        .uuid
        .clone();

    let mut totp_draft = blank_draft(&root_uuid, EntryKind::Login, "RFC6238 TOTP");
    totp_draft.totp_uri_utf8 = Some(Zeroizing::new(
        b"otpauth://totp/Vetra:alice?secret=GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ&digits=6&period=30"
            .to_vec(),
    ));
    let totp_uuid = handle.create_entry(totp_draft)?;

    let mut hotp_draft = blank_draft(&root_uuid, EntryKind::Login, "RFC4226 HOTP");
    hotp_draft.totp_uri_utf8 = Some(Zeroizing::new(
        b"otpauth://hotp/Vetra:hotp?secret=GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ&counter=0&digits=6"
            .to_vec(),
    ));
    let hotp_uuid = handle.create_entry(hotp_draft)?;

    let steam_mafile = br#"{
        "account_name": "qa_steam_slash",
        "shared_secret": "cnOgv/KdpLoP6Nbh0GMkXkPXALQ=",
        "identity_secret": "aWRlbnRpdHkvU2VjcmV0PQ==",
        "revocation_code": "R12345",
        "device_id": "android:qa-dev-01",
        "Session": { "SteamID": 76561198000000001 }
    }"#;
    let steam_uuid = handle.import_steam_mafile(
        Zeroizing::new(steam_mafile.to_vec()),
        None,
        None,
        None,
    )?;

    handle.encode_kdbx_to_path(&path.to_string_lossy(), &token)?;
    let reopened = open_kdbx_from_path(
        &path.to_string_lossy(),
        Zeroizing::new(b"qa-otp-pw".to_vec()),
        None,
        &token,
    )?;

    let batch = reopened.compute_otp_batch(
        vec![totp_uuid.clone(), hotp_uuid.clone(), steam_uuid.clone()],
        59,
        0,
    )?;
    let by_id: HashMap<String, String> = batch
        .into_iter()
        .map(|s| (s.entry_uuid, s.code))
        .collect();

    assert_eq!(by_id.get(&totp_uuid).map(String::as_str), Some("287082"));
    assert_eq!(by_id.get(&hotp_uuid).map(String::as_str), Some("755224"));
    let steam_code = by_id
        .get(&steam_uuid)
        .ok_or("Steam OTP snapshot missing after round-trip")?;
    assert_eq!(steam_code.len(), 5, "Steam Guard code must be 5 chars");
    assert!(
        steam_code
            .chars()
            .all(|c| "23456789BCDFGHJKMNPQRTVWXY".contains(c)),
        "Steam Guard code contains invalid character: {steam_code}"
    );

    let _ = std::fs::remove_file(&path);
    Ok(())
}

#[test]
fn qa_3_multi_url_kp2a_url_persistence_and_order() -> Result<(), Box<dyn std::error::Error>> {
    let path = unique_temp_path("kp2a_urls", "kdbx");
    let token = CancelToken::new();
    let handle = create_empty_kdbx_to_path(
        &path.to_string_lossy(),
        "QA Multi-URL Vault",
        Zeroizing::new(b"qa-url-pw".to_vec()),
        None,
        KdfPreset::Argon2idBalanced,
        &token,
    )?;
    let groups = handle.list_groups()?;
    let root_uuid = groups
        .first()
        .ok_or("root group missing")?
        .uuid
        .clone();

    let mut draft = blank_draft(&root_uuid, EntryKind::Login, "Multi-Domain Login");
    draft.urls = vec![
        "https://primary.example.com".to_owned(),
        "https://sso.example.com".to_owned(),
        "https://m.example.com".to_owned(),
        "https://api.example.com".to_owned(),
    ];
    let entry_uuid = handle.create_entry(draft)?;
    handle.encode_kdbx_to_path(&path.to_string_lossy(), &token)?;

    let raw_db = load_raw_db(&path, "qa-url-pw")?;
    let raw_entry = raw_db
        .iter_all_entries()
        .find(|e| e.id().uuid().to_string() == entry_uuid)
        .ok_or("multi-URL entry missing in raw KDBX")?;
    assert_eq!(raw_entry.get("URL"), Some("https://primary.example.com"));
    assert_eq!(raw_entry.get("KP2A_URL"), Some("https://sso.example.com"));
    assert_eq!(raw_entry.get("KP2A_URL_1"), Some("https://m.example.com"));
    assert_eq!(raw_entry.get("KP2A_URL_2"), Some("https://api.example.com"));

    let reopened = open_kdbx_from_path(
        &path.to_string_lossy(),
        Zeroizing::new(b"qa-url-pw".to_vec()),
        None,
        &token,
    )?;
    let detail = reopened.get_entry_detail(entry_uuid)?;
    assert_eq!(
        detail.summary.urls,
        vec![
            "https://primary.example.com".to_owned(),
            "https://sso.example.com".to_owned(),
            "https://m.example.com".to_owned(),
            "https://api.example.com".to_owned(),
        ]
    );

    let _ = std::fs::remove_file(&path);
    Ok(())
}

#[test]
fn qa_4_recycle_bin_and_group_search_exclusion_policies() -> Result<(), Box<dyn std::error::Error>>
{
    let path = unique_temp_path("recycle_policy", "kdbx");
    let path_disabled = unique_temp_path("recycle_disabled", "kdbx");
    let mut db = Database::new();
    let visible_entry_title = "VisibleSecretTokenXYZ";
    let recycle_entry_uuid: String;
    let excluded_group_uuid: String;
    {
        let mut root = db.root_mut();
        let mut visible = root.add_entry();
        visible.set_unprotected("Title", visible_entry_title);
        visible.set_unprotected("UserName", "alice");
        recycle_entry_uuid = visible.id().uuid().to_string();

        let mut excluded_group = root.add_group();
        excluded_group.name = "ArchiveExcluded".to_owned();
        excluded_group_uuid = excluded_group.id().uuid().to_string();
    }
    db.meta.recyclebin_enabled = Some(true);
    save_raw_db(&db, &path, "qa-policy-pw")?;

    let token = CancelToken::new();
    let handle = open_kdbx_from_path(
        &path.to_string_lossy(),
        Zeroizing::new(b"qa-policy-pw".to_vec()),
        None,
        &token,
    )?;

    // Apply group exclusion policies (search, auto-type, security audit)
    handle.update_group_policy(excluded_group_uuid.clone(), false, false, true)?;

    // Soft-delete moves entry to Recycle Bin and excludes it from default active search
    handle.delete_entry(recycle_entry_uuid.clone(), false)?;
    let active_hits = handle.list_entries(
        None,
        None,
        Some("VisibleSecretTokenXYZ".to_owned()),
        false,
    )?;
    assert!(
        active_hits.is_empty(),
        "recycled entry must be excluded from active search"
    );
    let with_bin_hits = handle.list_entries(
        None,
        None,
        Some("VisibleSecretTokenXYZ".to_owned()),
        true,
    )?;
    assert_eq!(with_bin_hits.len(), 1);

    handle.encode_kdbx_to_path(&path.to_string_lossy(), &token)?;
    let reopened = open_kdbx_from_path(
        &path.to_string_lossy(),
        Zeroizing::new(b"qa-policy-pw".to_vec()),
        None,
        &token,
    )?;
    let groups = reopened.list_groups()?;
    let excluded = groups
        .iter()
        .find(|g| g.uuid == excluded_group_uuid)
        .ok_or("excluded group missing after KDBX 4.1 round-trip")?;
    assert!(!excluded.enable_searching);
    assert!(!excluded.enable_auto_type);
    assert!(excluded.exclude_from_security_audit);

    // RecycleBinEnabled = false -> soft delete permanently removes without creating Recycle Bin
    let mut db_off = Database::new();
    db_off.meta.recyclebin_enabled = Some(false);
    db_off.meta.recyclebin_uuid = None;
    let uid_off = {
        let mut root = db_off.root_mut();
        let mut e = root.add_entry();
        e.set_unprotected("Title", "NoBinEntry");
        e.id().uuid().to_string()
    };
    save_raw_db(&db_off, &path_disabled, "qa-policy-pw")?;
    let h_off = open_kdbx_from_path(
        &path_disabled.to_string_lossy(),
        Zeroizing::new(b"qa-policy-pw".to_vec()),
        None,
        &token,
    )?;
    h_off.delete_entry(uid_off, false)?;
    h_off.encode_kdbx_to_path(&path_disabled.to_string_lossy(), &token)?;
    let raw_off = load_raw_db(&path_disabled, "qa-policy-pw")?;
    assert_eq!(raw_off.iter_all_entries().count(), 0);
    assert_eq!(raw_off.meta.recyclebin_uuid, None);

    let _ = std::fs::remove_file(&path);
    let _ = std::fs::remove_file(&path_disabled);
    Ok(())
}

#[test]
fn qa_5_three_way_merge_archives_older_to_history_and_honors_deleted_objects()
-> Result<(), Box<dyn std::error::Error>> {
    let base_time = ts(1_710_000_000);
    let mut base = Database::with_config(DatabaseConfig::default());
    base.root_mut().name = "QASyncRoot".to_owned();

    let (id_conflict, id_deleted) = {
        let mut root = base.root_mut();
        let mut a = root.add_entry();
        a.set_unprotected("Title", "Conflict Entry");
        a.set_protected("Password", "base-pw");
        a.times.last_modification = Some(base_time);
        let id_a = a.id();

        let mut b = root.add_entry();
        b.set_unprotected("Title", "Tombstone Entry");
        b.set_protected("Password", "tombstone-pw");
        b.times.last_modification = Some(base_time);
        let id_b = b.id();

        (id_a, id_b)
    };

    let mut local = base.clone();
    let mut remote = base;

    if let Some(mut a_loc) = local.entry_mut(id_conflict) {
        a_loc.set_protected("Password", "local-older-pw");
        a_loc.times.last_modification = Some(ts(1_710_000_010));
    }
    if let Some(b_loc) = local.entry_mut(id_deleted) {
        b_loc.remove();
    }
    local
        .deleted_objects
        .insert(id_deleted.uuid(), Some(ts(1_710_000_020)));

    if let Some(mut a_rem) = remote.entry_mut(id_conflict) {
        a_rem.set_protected("Password", "remote-newer-pw");
        a_rem.times.last_modification = Some(ts(1_710_000_030));
    }

    let report = three_way_merge_databases(&mut local, &remote)?;
    assert!(report.conflicted_entries_preserved_in_history >= 1);

    let merged = local
        .entry(id_conflict)
        .ok_or("merged conflict entry missing")?;
    assert_eq!(merged.get_password(), Some("remote-newer-pw"));
    let hist = merged
        .history
        .as_ref()
        .map_or(&[][..], |h| h.get_entries().as_slice());
    assert!(
        hist.iter().any(|h| h.get_password() == Some("local-older-pw")),
        "overwritten older version must be preserved in <History>"
    );
    assert!(
        local.entry(id_deleted).is_none(),
        "DeletedObjects tombstone must prevent resurrection"
    );
    assert!(local.deleted_objects.contains_key(&id_deleted.uuid()));
    Ok(())
}

#[test]
fn qa_6_xml_v2_keyx_32_bytes_data_hash_and_kdbx41_round_trip()
-> Result<(), Box<dyn std::error::Error>> {
    let keyx_bytes = generate_xml_v2_keyx()?;
    let keyx_str = std::str::from_utf8(keyx_bytes.as_slice())?;
    assert!(keyx_str.contains("<Version>2.0</Version>"));
    assert!(keyx_str.contains("<Data Hash=\""));

    let verified_key = verify_xml_v2_keyx(keyx_bytes.as_slice())?;
    assert_eq!(verified_key.len(), KEYFILE_V2_KEY_BYTES);

    let tampered = keyx_str.replacen("<Data Hash=\"", "<Data Hash=\"00000000\" data-orig=\"", 1);
    assert!(verify_xml_v2_keyx(tampered.as_bytes()).is_err());

    let _composite = build_database_key(b"qa-keyx-pw", Some(keyx_bytes.as_slice()))?;
    let path = unique_temp_path("keyx_vault", "kdbx");
    let token = CancelToken::new();
    let handle = create_empty_kdbx_to_path(
        &path.to_string_lossy(),
        "QA Keyx Vault",
        Zeroizing::new(b"qa-keyx-pw".to_vec()),
        Some(Zeroizing::new(keyx_bytes.to_vec())),
        KdfPreset::Argon2idBalanced,
        &token,
    )?;
    handle.encode_kdbx_to_path(&path.to_string_lossy(), &token)?;

    let reopened = open_kdbx_from_path(
        &path.to_string_lossy(),
        Zeroizing::new(b"qa-keyx-pw".to_vec()),
        Some(Zeroizing::new(keyx_bytes.to_vec())),
        &token,
    )?;
    let groups = reopened.list_groups()?;
    assert_eq!(groups.first().map(|g| g.name.as_str()), Some("QA Keyx Vault"));

    let other_keyx = generate_xml_v2_keyx()?;
    assert!(
        open_kdbx_from_path(
            &path.to_string_lossy(),
            Zeroizing::new(b"qa-keyx-pw".to_vec()),
            Some(Zeroizing::new(other_keyx.to_vec())),
            &token,
        )
        .is_err()
    );

    let _ = std::fs::remove_file(&path);
    Ok(())
}
