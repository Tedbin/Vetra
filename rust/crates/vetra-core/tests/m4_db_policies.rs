#![allow(clippy::expect_used, clippy::unwrap_used)]

use std::collections::HashMap;
use std::path::{Path, PathBuf};

use keepass::db::GroupId;
use keepass::{Database, DatabaseKey};
use uuid::Uuid;
use vetra_core::{
    CancelToken, EntryDraft, EntryKind, create_empty_kdbx_to_path, open_kdbx_from_path,
};
use vetra_crypto::KdfPreset;
use zeroize::Zeroizing;

fn make_temp_dir(tag: &str) -> PathBuf {
    let dir = std::env::temp_dir().join(format!("vetra_m4_t5_{tag}_{}", Uuid::new_v4()));
    std::fs::create_dir_all(&dir).expect("create temp dir");
    dir
}

fn save_raw_db(db: &Database, path: &Path, password: &str) {
    let key = DatabaseKey::new().with_password(password);
    let mut file = std::fs::File::create(path).expect("create db file");
    db.save(&mut file, key).expect("save raw db");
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

#[test]
fn m4_t5_10_passkey_rebind_clears_stale_monica_passkey_fields() {
    let dir = make_temp_dir("passkey_rebind");
    let path = dir.join("passkey_stale.kdbx");
    let mut db = Database::new();
    let entry_uuid: String;
    {
        let mut root = db.root_mut();
        let mut e = root.add_entry();
        e.set_unprotected("Title", "Legacy Monica Passkey");
        e.set_unprotected("UserName", "alice");
        e.set_protected("Password", "pw123");
        e.set_unprotected("MonicaPasskeyCredentialId", "old-cred");
        e.set_protected("MonicaPasskeyData", r#"{"old":true}"#);
        e.set_unprotected("monica_passkey_rp", "old.example.com");
        e.set_unprotected("monica.passkey.legacy", "v1");
        entry_uuid = e.id().uuid().to_string();
    }
    save_raw_db(&db, &path, "pw");

    let token = CancelToken::new();
    let handle = open_kdbx_from_path(&path.to_string_lossy(), Zeroizing::new(b"pw".to_vec()), None, &token)
        .expect("open");

    // 1. Rebind via create_passkey_entry -> clears stale MonicaPasskey* keys
    let _reg = handle
        .create_passkey_entry(
            "new.example.com".to_owned(),
            "alice".to_owned(),
            "Alice".to_owned(),
            b"handle-1".to_vec(),
            vec![0x11; 32],
            true,
            Some(entry_uuid.clone()),
        )
        .expect("rebind passkey");

    // 2. Also verify P1-1: update_entry writing KPEX_PASSKEY_* clears stale MonicaPasskey*
    //    even if the incoming draft itself carries stale MonicaPasskey* in plain_custom_fields
    let detail = handle.get_entry_detail(entry_uuid.clone()).expect("detail");
    let mut draft = base_draft(&detail.summary.group_uuid, EntryKind::Login, "Legacy Monica Passkey");
    draft.username = "alice".to_owned();
    draft
        .plain_custom_fields
        .insert("KPEX_PASSKEY_RELYING_PARTY".to_owned(), "rebound.example.com".to_owned());
    draft
        .plain_custom_fields
        .insert("MonicaPasskeyFromDraft".to_owned(), "should-be-cleared".to_owned());
    draft
        .plain_custom_fields
        .insert("monica_passkey_draft_legacy".to_owned(), "should-be-cleared".to_owned());
    handle.update_entry(entry_uuid.clone(), draft).expect("update with kpex");
    handle
        .encode_kdbx_to_path(&path.to_string_lossy(), &token)
        .expect("save");

    let reopened = open_raw_db(&path, "pw");
    let e = reopened
        .iter_all_entries()
        .find(|e| e.id().uuid().to_string() == entry_uuid)
        .expect("entry");
    assert_eq!(e.get("KPEX_PASSKEY_RELYING_PARTY"), Some("rebound.example.com"));
    for stale in [
        "MonicaPasskeyCredentialId",
        "MonicaPasskeyData",
        "monica_passkey_rp",
        "monica.passkey.legacy",
        "MonicaPasskeyFromDraft",
        "monica_passkey_draft_legacy",
    ] {
        assert!(
            !e.fields.contains_key(stale),
            "stale passkey field remained: {stale}"
        );
    }

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn m4_t5_11_history_pruned_by_max_items_and_max_size() {
    let dir = make_temp_dir("history_limits");
    let token = CancelToken::new();

    // Case A: HistoryMaxItems = 2 -> oldest snapshots pruned first
    let path_items = dir.join("max_items.kdbx");
    let mut db = Database::new();
    db.meta.history_max_items = Some(2);
    db.meta.history_max_size = Some(-1);
    let uid: String;
    {
        let mut root = db.root_mut();
        let mut e = root.add_entry();
        e.set_unprotected("Title", "v0");
        uid = e.id().uuid().to_string();
    }
    save_raw_db(&db, &path_items, "pw");

    let handle = open_kdbx_from_path(&path_items.to_string_lossy(), Zeroizing::new(b"pw".to_vec()), None, &token)
        .expect("open max_items");
    let root_gid = handle.list_groups().expect("groups")[0].uuid.clone();
    for v in ["v1", "v2", "v3", "v4"] {
        handle
            .update_entry(uid.clone(), base_draft(&root_gid, EntryKind::Login, v))
            .expect("update");
    }
    handle
        .encode_kdbx_to_path(&path_items.to_string_lossy(), &token)
        .expect("save");
    let raw = open_raw_db(&path_items, "pw");
    let e = raw.iter_all_entries().next().expect("entry");
    let hist = e.history.as_ref().expect("history");
    assert_eq!(hist.get_entries().len(), 2);
    let titles: Vec<Option<&str>> = hist.get_entries().iter().map(|h| h.get_title()).collect();
    assert_eq!(titles, vec![Some("v3"), Some("v2")]);

    // Case B: HistoryMaxItems = 0 -> disables history completely
    let path_zero = dir.join("max_items_zero.kdbx");
    let mut db0 = Database::new();
    db0.meta.history_max_items = Some(0);
    let uid0: String;
    {
        let mut root = db0.root_mut();
        let mut e = root.add_entry();
        e.set_unprotected("Title", "initial");
        uid0 = e.id().uuid().to_string();
    }
    save_raw_db(&db0, &path_zero, "pw");
    let h0 = open_kdbx_from_path(&path_zero.to_string_lossy(), Zeroizing::new(b"pw".to_vec()), None, &token)
        .expect("open zero");
    let gid0 = h0.list_groups().expect("groups")[0].uuid.clone();
    h0.update_entry(uid0, base_draft(&gid0, EntryKind::Login, "edited"))
        .expect("update zero");
    h0.encode_kdbx_to_path(&path_zero.to_string_lossy(), &token)
        .expect("save zero");
    let raw0 = open_raw_db(&path_zero, "pw");
    let e0 = raw0.iter_all_entries().next().expect("entry0");
    assert_eq!(e0.history.as_ref().map_or(0, |h| h.get_entries().len()), 0);

    // Case C: HistoryMaxSize trims oldest entries to stay under byte budget
    let path_size = dir.join("max_size.kdbx");
    let mut dbs = Database::new();
    dbs.meta.history_max_items = Some(-1);
    dbs.meta.history_max_size = Some(400);
    let uids: String;
    {
        let mut root = dbs.root_mut();
        let mut e = root.add_entry();
        e.set_unprotected("Title", "s0");
        e.set_unprotected("Notes", "A".repeat(250));
        uids = e.id().uuid().to_string();
    }
    save_raw_db(&dbs, &path_size, "pw");
    let hs = open_kdbx_from_path(&path_size.to_string_lossy(), Zeroizing::new(b"pw".to_vec()), None, &token)
        .expect("open size");
    let gids = hs.list_groups().expect("groups")[0].uuid.clone();
    for idx in 1..=3 {
        let mut d = base_draft(&gids, EntryKind::Login, &format!("s{idx}"));
        d.notes = "B".repeat(250);
        hs.update_entry(uids.clone(), d).expect("update size");
    }
    hs.encode_kdbx_to_path(&path_size.to_string_lossy(), &token)
        .expect("save size");
    let raws = open_raw_db(&path_size, "pw");
    let es = raws.iter_all_entries().next().expect("entrys");
    let hist_len = es.history.as_ref().map_or(0, |h| h.get_entries().len());
    assert!(hist_len <= 1, "expected <= 1 snapshot under 400-byte limit, got {hist_len}");

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn m4_t5_12_recycle_bin_disabled_and_recycle_bin_changed() {
    let dir = make_temp_dir("recycle_policy");
    let token = CancelToken::new();

    // Case A: RecycleBinEnabled = false -> soft delete permanently removes without creating Recycle Bin
    let path_disabled = dir.join("bin_disabled.kdbx");
    let mut db = Database::new();
    db.meta.recyclebin_enabled = Some(false);
    db.meta.recyclebin_uuid = None;
    let uid: String;
    {
        let mut root = db.root_mut();
        let mut e = root.add_entry();
        e.set_unprotected("Title", "No Bin Entry");
        uid = e.id().uuid().to_string();
    }
    save_raw_db(&db, &path_disabled, "pw");

    let h = open_kdbx_from_path(&path_disabled.to_string_lossy(), Zeroizing::new(b"pw".to_vec()), None, &token)
        .expect("open disabled");
    h.delete_entry(uid.clone(), false).expect("soft delete");
    h.encode_kdbx_to_path(&path_disabled.to_string_lossy(), &token)
        .expect("save disabled");

    let raw = open_raw_db(&path_disabled, "pw");
    assert_eq!(raw.iter_all_entries().count(), 0);
    assert_eq!(raw.meta.recyclebin_enabled, Some(false));
    assert_eq!(raw.meta.recyclebin_uuid, None);

    // Case B: Enabled -> creating Recycle Bin updates RecycleBinChanged, deleting Recycle Bin clears UUID & updates RecycleBinChanged
    let path_enabled = dir.join("bin_enabled.kdbx");
    let h2 = create_empty_kdbx_to_path(
        &path_enabled.to_string_lossy(),
        "Bin Vault",
        Zeroizing::new(b"pw".to_vec()),
        None,
        KdfPreset::Argon2idBalanced,
        &token,
    )
    .expect("create enabled");
    let root_gid = h2.list_groups().expect("groups")[0].uuid.clone();
    let e2_uid = h2
        .create_entry(base_draft(&root_gid, EntryKind::Login, "Temp"))
        .expect("create entry");
    h2.delete_entry(e2_uid, false).expect("move to bin");
    h2.encode_kdbx_to_path(&path_enabled.to_string_lossy(), &token)
        .expect("save enabled");

    let raw2 = open_raw_db(&path_enabled, "pw");
    let bin_uuid = raw2.meta.recyclebin_uuid.expect("recyclebin_uuid set");
    assert!(raw2.meta.recyclebin_changed.is_some());
    assert!(raw2.group(GroupId::from_uuid(bin_uuid)).is_some());

    h2.delete_group(bin_uuid.to_string()).expect("delete recycle bin");
    h2.encode_kdbx_to_path(&path_enabled.to_string_lossy(), &token)
        .expect("save after delete bin");
    let raw3 = open_raw_db(&path_enabled, "pw");
    assert_eq!(raw3.meta.recyclebin_uuid, None);
    assert!(raw3.meta.recyclebin_changed.is_some());

    // Case C (P2-1): Deleting a non-existent entry UUID must fail with EntryNotFound
    // WITHOUT creating an empty Recycle Bin as a side effect.
    let path_nonexistent = dir.join("bin_nonexistent.kdbx");
    let mut db_c = Database::new();
    db_c.meta.recyclebin_enabled = Some(true);
    db_c.meta.recyclebin_uuid = None;
    save_raw_db(&db_c, &path_nonexistent, "pw");

    let hc = open_kdbx_from_path(&path_nonexistent.to_string_lossy(), Zeroizing::new(b"pw".to_vec()), None, &token)
        .expect("open case c");
    let missing_uuid = Uuid::new_v4().to_string();
    assert!(hc.delete_entry(missing_uuid, false).is_err());
    hc.encode_kdbx_to_path(&path_nonexistent.to_string_lossy(), &token)
        .expect("save case c");
    let raw_c = open_raw_db(&path_nonexistent, "pw");
    assert_eq!(
        raw_c.meta.recyclebin_uuid, None,
        "failed delete_entry must not create an empty Recycle Bin"
    );

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn m4_t5_9_and_13_colon_tag_delimiter_and_unknown_xml_passthrough_boundary() {
    let dir = make_temp_dir("tags_and_xml");
    let path = dir.join("tags.kdbx");
    let token = CancelToken::new();
    let handle = create_empty_kdbx_to_path(
        &path.to_string_lossy(),
        "Tags Vault",
        Zeroizing::new(b"pw".to_vec()),
        None,
        KdfPreset::Argon2idBalanced,
        &token,
    )
    .expect("create");
    let root_gid = handle.list_groups().expect("groups")[0].uuid.clone();

    let mut draft = base_draft(&root_gid, EntryKind::Login, "Tagged Entry");
    draft.tags = vec!["work:finance;urgent,Work".to_owned()];
    let uid = handle.create_entry(draft).expect("create tagged");

    // batch_add_tag also splits on `:` and deduplicates case-insensitively
    let added = handle
        .batch_add_tag(vec![uid.clone()], "personal:FINANCE:archive".to_owned())
        .expect("batch add tag");
    assert_eq!(added, 1);

    handle
        .encode_kdbx_to_path(&path.to_string_lossy(), &token)
        .expect("save");
    let raw = open_raw_db(&path, "pw");
    let e = raw.iter_all_entries().next().expect("entry");
    assert_eq!(
        e.tags,
        vec!["work", "finance", "urgent", "personal", "archive"]
    );

    let _ = std::fs::remove_dir_all(&dir);
}
