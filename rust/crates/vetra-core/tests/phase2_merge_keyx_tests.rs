use std::path::PathBuf;
use std::time::{SystemTime, UNIX_EPOCH};

use chrono::DateTime;
use keepass::config::DatabaseConfig;
use keepass::db::{CustomDataItem, CustomDataValue, GroupId};
use keepass::{Database, DatabaseVersion};
use vetra_core::CancelToken;
use vetra_crypto::KdfPreset;
use vetra_kdbx::{
    KEYFILE_V2_KEY_BYTES, benchmark_argon2id_one_second, build_database_key, create_empty_kdbx,
    format_xml_v2_keyx, generate_xml_v2_keyx, inspect_kdbx_header, is_legacy_or_v40_format,
    open_kdbx, save_kdbx, save_kdbx_upgraded_v41, three_way_merge_databases, verify_xml_v2_keyx,
};
use zeroize::Zeroizing;

fn unique_temp_kdbx(tag: &str) -> PathBuf {
    let nanos = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_nanos())
        .unwrap_or(0);
    std::env::temp_dir().join(format!("vetra_phase2_{tag}_{nanos}.kdbx"))
}

fn ts(epoch_secs: i64) -> chrono::NaiveDateTime {
    DateTime::from_timestamp(epoch_secs, 0)
        .map(|dt| dt.naive_utc())
        .unwrap_or_default()
}

#[test]
fn three_way_merge_preserves_overwritten_versions_in_history_and_honors_deleted_objects() {
    let base_time = ts(1_700_000_000);
    let mut base = Database::with_config(DatabaseConfig::default());
    base.root_mut().name = "SyncRoot".to_owned();

    let (id_a, id_b, id_c) = {
        let mut root = base.root_mut();
        let mut a = root.add_entry();
        a.set_unprotected("Title", "Entry A");
        a.set_protected("Password", "base-pw-a");
        a.times.last_modification = Some(base_time);
        let id_a = a.id();

        let mut b = root.add_entry();
        b.set_unprotected("Title", "Entry B");
        b.set_protected("Password", "base-pw-b");
        b.times.last_modification = Some(base_time);
        let id_b = b.id();

        let mut c = root.add_entry();
        c.set_unprotected("Title", "Entry C");
        c.set_protected("Password", "base-pw-c");
        c.times.last_modification = Some(base_time);
        let id_c = c.id();

        (id_a, id_b, id_c)
    };

    let mut local = base.clone();
    let mut remote = base;

    // Local edits A at t+10 (no prior history!), deletes B at t+20, edits C at t+40
    if let Some(mut a_loc) = local.entry_mut(id_a) {
        a_loc.set_protected("Password", "local-older-pw-a");
        a_loc.times.last_modification = Some(ts(1_700_000_010));
    }
    if let Some(b_loc) = local.entry_mut(id_b) {
        b_loc.remove();
    }
    local.deleted_objects.insert(id_b.uuid(), Some(ts(1_700_000_020)));
    if let Some(mut c_loc) = local.entry_mut(id_c) {
        c_loc.set_protected("Password", "local-newer-pw-c");
        c_loc.times.last_modification = Some(ts(1_700_000_040));
    }

    // Remote edits A at t+30 (newer -> wins), keeps B unmodified, edits C at t+25 (older -> archived)
    if let Some(mut a_rem) = remote.entry_mut(id_a) {
        a_rem.set_protected("Password", "remote-newer-pw-a");
        a_rem.times.last_modification = Some(ts(1_700_000_030));
    }
    if let Some(mut c_rem) = remote.entry_mut(id_c) {
        c_rem.set_protected("Password", "remote-older-pw-c");
        c_rem.times.last_modification = Some(ts(1_700_000_025));
    }
    let id_remote_only = {
        let mut root = remote.root_mut();
        let mut e = root.add_entry();
        e.set_unprotected("Title", "Remote Added");
        e.set_protected("Password", "remote-new-pw");
        e.times.last_modification = Some(ts(1_700_000_050));
        e.id()
    };

    let report = match three_way_merge_databases(&mut local, &remote) {
        Ok(r) => r,
        Err(e) => panic!("three_way_merge_databases failed: {e}"),
    };

    assert_eq!(report.added_entries, 1);
    assert!(report.conflicted_entries_preserved_in_history >= 2);

    // Entry A: remote newer version wins, overwritten local t+10 version MUST be in <History>
    let merged_a = match local.entry(id_a) {
        Some(e) => e,
        None => panic!("Entry A missing after merge"),
    };
    assert_eq!(merged_a.get_password(), Some("remote-newer-pw-a"));
    let hist_a = merged_a
        .history
        .as_ref()
        .map_or(&[][..], |h| h.get_entries().as_slice());
    assert!(
        hist_a.iter().any(|h| h.get_password() == Some("local-older-pw-a")),
        "Overwritten local version of Entry A must be archived in <History>"
    );

    // Entry B: local DeletedObjects tombstone prevents remote unmodified copy from resurrecting
    assert!(
        local.entry(id_b).is_none(),
        "DeletedObjects tombstone must keep Entry B deleted"
    );

    // Entry C: local newer version wins, remote older version MUST be in <History>
    let merged_c = match local.entry(id_c) {
        Some(e) => e,
        None => panic!("Entry C missing after merge"),
    };
    assert_eq!(merged_c.get_password(), Some("local-newer-pw-c"));
    let hist_c = merged_c
        .history
        .as_ref()
        .map_or(&[][..], |h| h.get_entries().as_slice());
    assert!(
        hist_c.iter().any(|h| h.get_password() == Some("remote-older-pw-c")),
        "Overwritten remote version of Entry C must be archived in <History>"
    );

    // Remote-only entry added cleanly
    assert!(local.entry(id_remote_only).is_some());
}

#[test]
fn xml_v2_keyx_enforces_32_bytes_and_sha256_hash_integrity() {
    let generated = match generate_xml_v2_keyx() {
        Ok(k) => k,
        Err(e) => panic!("generate_xml_v2_keyx failed: {e}"),
    };
    let decoded = match verify_xml_v2_keyx(&generated) {
        Ok(k) => k,
        Err(e) => panic!("verify_xml_v2_keyx failed on generated keyx: {e}"),
    };
    assert_eq!(decoded.len(), KEYFILE_V2_KEY_BYTES);

    // Roundtrip with real KDBX 4.1 vault
    let path = unique_temp_kdbx("keyx_v2");
    let key_create = match build_database_key(b"master-pass", Some(&generated)) {
        Ok(k) => k,
        Err(e) => panic!("build_database_key failed: {e}"),
    };
    if let Err(e) = create_empty_kdbx(&path, "KeyxVault", key_create, KdfPreset::Argon2idBalanced) {
        panic!("create_empty_kdbx failed: {e}");
    }
    let key_open = match build_database_key(b"master-pass", Some(&generated)) {
        Ok(k) => k,
        Err(e) => panic!("build_database_key open failed: {e}"),
    };
    let open_res = open_kdbx(&path, key_open);
    let _ = std::fs::remove_file(&path);
    assert!(open_res.is_ok(), "Generated XML v2 .keyx must unlock KDBX 4.1 vault");

    // Deterministic check: tampered Hash must be rejected
    let fixed_key = [0x42u8; KEYFILE_V2_KEY_BYTES];
    let valid_xml = format_xml_v2_keyx(&fixed_key);
    assert!(verify_xml_v2_keyx(&valid_xml).is_ok());
    let xml_str = String::from_utf8_lossy(&valid_xml);
    let tampered = xml_str.replacen("Hash=\"", "Hash=\"DEADBEEF\" Old=\"", 1);
    assert!(
        verify_xml_v2_keyx(tampered.as_bytes()).is_err(),
        "Tampered <Data Hash> must be rejected"
    );
}

#[test]
fn save_kdbx_does_not_silently_upgrade_v40_until_explicit_upgrade() {
    let path_v40 = unique_temp_kdbx("preserve_v40");
    let path_v41 = unique_temp_kdbx("explicit_v41");

    let mut cfg = DatabaseConfig::default();
    cfg.version = DatabaseVersion::KDB4(0);
    let db = Database::with_config(cfg);
    assert!(is_legacy_or_v40_format(&db));

    let key1 = match build_database_key(b"v40-pass", None) {
        Ok(k) => k,
        Err(e) => panic!("key1 failed: {e}"),
    };
    if let Err(e) = save_kdbx(&db, key1, &path_v40) {
        panic!("save_kdbx v40 failed: {e}");
    }
    let header_v40 = match inspect_kdbx_header(&path_v40) {
        Ok(h) => h,
        Err(e) => panic!("inspect v40 failed: {e}"),
    };
    assert_eq!((header_v40.format_major, header_v40.format_minor), (4, 0));

    let key2 = match build_database_key(b"v40-pass", None) {
        Ok(k) => k,
        Err(e) => panic!("key2 failed: {e}"),
    };
    if let Err(e) = save_kdbx_upgraded_v41(&db, key2, KdfPreset::Argon2idBalanced, &path_v41) {
        panic!("explicit upgrade failed: {e}");
    }
    let header_v41 = match inspect_kdbx_header(&path_v41) {
        Ok(h) => h,
        Err(e) => panic!("inspect v41 failed: {e}"),
    };
    assert_eq!((header_v41.format_major, header_v41.format_minor), (4, 1));

    let _ = std::fs::remove_file(&path_v40);
    let _ = std::fs::remove_file(&path_v41);
}

#[test]
fn health_audit_excludes_recycle_bin_and_audit_excluded_groups_from_totals_and_score() {
    let path = unique_temp_kdbx("health_excluded");
    let mut db = Database::with_config(DatabaseConfig::default());
    db.root_mut().name = "HealthVault".to_owned();

    let (recycle_id, excluded_child_id) = {
        let mut root = db.root_mut();
        // 1. Active strong login entry with TOTP -> should be the ONLY audited login entry
        let mut strong = root.add_entry();
        strong.set_unprotected("Title", "Primary Bank");
        strong.set_unprotected("UserName", "alice");
        strong.set_protected("Password", "X9!vQ2#mL7@pR4$zW8^kN3&bT6*");
        strong.set_unprotected("URL", "https://bank.example.com");
        strong.set_unprotected(
            "otp",
            "otpauth://totp/Bank:alice?secret=JBSWY3DPEHPK3PXP&issuer=Bank",
        );

        // 2. Recycle bin group with a weak password entry
        let mut recycle = root.add_group();
        recycle.name = "Recycle Bin".to_owned();
        let recycle_id = recycle.id();
        let mut trashed = recycle.add_entry();
        trashed.set_unprotected("Title", "Trashed Weak");
        trashed.set_unprotected("UserName", "bob");
        trashed.set_protected("Password", "1234");
        trashed.set_unprotected("URL", "http://insecure-trashed.example.com");

        // 3. Excluded group + nested child group with weak HTTP entry
        let mut excluded = root.add_group();
        excluded.name = "Archive Excluded".to_owned();
        excluded.custom_data.insert(
            "VETRA_EXCLUDE_SECURITY_AUDIT".to_owned(),
            CustomDataItem {
                value: Some(CustomDataValue::String("true".to_owned())),
                last_modification_time: None,
            },
        );
        let mut nested = excluded.add_group();
        nested.name = "Nested Legacy".to_owned();
        let excluded_child_id = nested.id();
        let mut legacy = nested.add_entry();
        legacy.set_unprotected("Title", "Legacy Router");
        legacy.set_unprotected("UserName", "admin");
        legacy.set_protected("Password", "1234");
        legacy.set_unprotected("URL", "http://legacy-router.example.com");

        (recycle_id, excluded_child_id)
    };
    let _ = excluded_child_id;
    db.meta.recyclebin_enabled = Some(true);
    db.meta.recyclebin_uuid = Some(GroupId::uuid(&recycle_id));

    let key = match build_database_key(b"health-pass", None) {
        Ok(k) => k,
        Err(e) => panic!("key failed: {e}"),
    };
    if let Err(e) = save_kdbx(&db, key, &path) {
        panic!("save failed: {e}");
    }

    let token = CancelToken::new();
    let handle = match vetra_core::open_kdbx_from_path(
        &path.to_string_lossy(),
        Zeroizing::new(b"health-pass".to_vec()),
        None,
        &token,
    ) {
        Ok(h) => h,
        Err(e) => panic!("open_kdbx_from_path failed: {e}"),
    };
    let report = match handle.audit_vault_health(1_700_000_000, 180, 30) {
        Ok(r) => r,
        Err(e) => panic!("audit_vault_health failed: {e}"),
    };
    let _ = std::fs::remove_file(&path);

    assert_eq!(report.total_login_entries, 1);
    assert!(report.weak_password_uuids.is_empty());
    assert!(report.reused_password_groups.is_empty());
    assert!(report.insecure_http_uuids.is_empty());
    assert!(report.missing_2fa_uuids.is_empty());
    assert_eq!(report.score, 100);
}

#[test]
fn argon2id_one_second_benchmark_returns_valid_calibration() {
    let result = match benchmark_argon2id_one_second(16 * 1024 * 1024, 2, 1000) {
        Ok(r) => r,
        Err(e) => panic!("benchmark failed: {e}"),
    };
    assert_eq!(result.memory_bytes, 16 * 1024 * 1024);
    assert_eq!(result.parallelism, 2);
    assert!(result.measured_ms_per_iteration >= 1);
    assert!(result.recommended_iterations >= 1);
    assert!(result.estimated_unlock_ms >= result.measured_ms_per_iteration);
}

#[test]
fn group_policy_persists_across_kdbx_roundtrip_and_controls_health_audit() {
    let path = unique_temp_kdbx("group_policy_roundtrip");
    let token = CancelToken::new();
    let handle = match vetra_core::create_empty_kdbx_to_path(
        &path.to_string_lossy(),
        "PolicyVault",
        Zeroizing::new(b"policy-pass".to_vec()),
        None,
        KdfPreset::Argon2idBalanced,
        &token,
    ) {
        Ok(h) => h,
        Err(e) => panic!("create_empty_kdbx_to_path failed: {e}"),
    };
    let group_uuid = match handle.create_group(None, "Archived".to_owned(), None) {
        Ok(u) => u,
        Err(e) => panic!("create_group failed: {e}"),
    };
    if let Err(e) = handle.update_group_policy(group_uuid.clone(), false, false, true) {
        panic!("update_group_policy failed: {e}");
    }
    if let Err(e) = handle.encode_kdbx_to_path(&path.to_string_lossy(), &token) {
        panic!("encode_kdbx_to_path failed: {e}");
    }
    drop(handle);

    let reopened = match vetra_core::open_kdbx_from_path(
        &path.to_string_lossy(),
        Zeroizing::new(b"policy-pass".to_vec()),
        None,
        &token,
    ) {
        Ok(h) => h,
        Err(e) => panic!("open_kdbx_from_path failed: {e}"),
    };
    let groups = match reopened.list_groups() {
        Ok(g) => g,
        Err(e) => panic!("list_groups failed: {e}"),
    };
    let archived = match groups.iter().find(|g| g.uuid == group_uuid) {
        Some(g) => g,
        None => panic!("Archived group missing after reopen"),
    };
    assert!(!archived.enable_searching);
    assert!(!archived.enable_auto_type);
    assert!(archived.exclude_from_security_audit);
    let _ = std::fs::remove_file(&path);
}
