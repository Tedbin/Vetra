#![allow(clippy::expect_used, clippy::unwrap_used)]

use std::collections::HashMap;
use std::io::Cursor;
use std::path::{Path, PathBuf};

use keepass::config::KdfConfig;
use keepass::db::{GroupId, Value};
use keepass::{Database, DatabaseKey};
use uuid::Uuid;
use vetra_core::{
    CancelToken, EntryDraft, EntryKind, SecretFieldKey, SteamTokenPatch, create_empty_kdbx_to_path,
    inspect_kdbx_header, open_kdbx_from_path, verify_kdbx_password_from_path,
};
use vetra_crypto::KdfPreset;
use zeroize::Zeroizing;

fn make_temp_dir(tag: &str) -> PathBuf {
    let dir = std::env::temp_dir().join(format!("vetra_monica_{tag}_{}", Uuid::new_v4()));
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
fn item1_secure_note_roundtrip_syncs_monica_item_data_and_notes() {
    let dir = make_temp_dir("item1");
    let path = dir.join("note.kdbx");
    let mut db = Database::new();
    let note_uuid;
    {
        let mut root = db.root_mut();
        let mut e = root.add_entry();
        e.set_unprotected("Title", "Monica Note");
        e.set_unprotected("Notes", "");
        e.set_unprotected("MonicaItemType", "NOTE");
        e.set_protected("MonicaItemNotes", "Fallback Body");
        e.set_protected(
            "MonicaItemData",
            r#"{"content":"Fallback Body","tags":["old"],"isMarkdown":true,"customExtra":"keep-me"}"#,
        );
        note_uuid = e.id().uuid().to_string();
    }
    save_raw_db(&db, &path, "pw");

    let token = CancelToken::new();
    let handle = open_kdbx_from_path(&path.to_string_lossy(), Zeroizing::new(b"pw".to_vec()), None, &token)
        .expect("open note db");
    let detail = handle.get_entry_detail(note_uuid.clone()).expect("detail");
    assert_eq!(detail.summary.kind, EntryKind::SecureNote);
    assert_eq!(detail.notes, "Fallback Body");
    assert!(
        detail
            .custom_fields
            .iter()
            .any(|f| f.key == "VETRA_NOTE_FORMAT" && f.plain_value.as_deref() == Some("markdown"))
    );

    let mut draft = base_draft(&detail.summary.group_uuid, EntryKind::SecureNote, "Monica Note Edited");
    draft.notes = "Updated from Vetra".to_owned();
    draft.tags = vec!["updated".to_owned()];
    draft.plain_custom_fields.insert("VETRA_NOTE_FORMAT".to_owned(), "markdown".to_owned());
    handle.update_entry(note_uuid.clone(), draft).expect("update note");
    handle.encode_kdbx_to_path(&path.to_string_lossy(), &token).expect("save");

    let reopened = open_raw_db(&path, "pw");
    let entry = reopened.iter_all_entries().next().expect("entry");
    assert_eq!(entry.get("Notes"), Some("Updated from Vetra"));
    assert_eq!(entry.get("MonicaItemType"), Some("NOTE"));
    assert_eq!(entry.get("MonicaItemNotes"), Some("Updated from Vetra"));
    assert!(matches!(entry.fields.get("MonicaItemNotes"), Some(Value::Protected(_))));
    let json: serde_json::Value =
        serde_json::from_str(entry.get("MonicaItemData").expect("MonicaItemData")).expect("json");
    assert_eq!(json["content"], "Updated from Vetra");
    assert_eq!(json["isMarkdown"], true);
    assert_eq!(json["customExtra"], "keep-me");
    assert_eq!(json["tags"][0], "updated");

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn item2_totp_clear_and_edit_prevents_resurrection() {
    let dir = make_temp_dir("item2");
    let path = dir.join("totp.kdbx");
    let mut db = Database::new();
    let entry_uuid;
    {
        let mut root = db.root_mut();
        let mut e = root.add_entry();
        e.set_unprotected("Title", "Monica 2FA");
        e.set_protected("otp", "otpauth://totp/Test:a?secret=JBSWY3DPEHPK3PXP");
        e.set_protected("TOTP Seed", "JBSWY3DPEHPK3PXP");
        e.set_unprotected("TOTP Settings", "30;6");
        e.set_unprotected("TOTP Period", "30");
        e.set_unprotected("TOTP Digits", "6");
        e.set_unprotected("TOTP Algorithm", "SHA1");
        e.set_unprotected("OTP Type", "TOTP");
        e.set_unprotected("HOTP Counter", "5");
        e.set_protected("TimeOtp-Secret-Base32", "JBSWY3DPEHPK3PXP");
        e.set_unprotected("TimeOtp-Period", "30");
        e.set_protected("HmacOtp-Secret-Base32", "JBSWY3DPEHPK3PXP");
        e.set_unprotected("HmacOtp-Counter", "5");
        e.set_protected("MonicaTotpData", r#"{"secret":"JBSWY3DPEHPK3PXP"}"#);
        e.set_unprotected("MonicaItemType", "TOTP");
        e.set_protected(
            "MonicaItemData",
            r#"{"secret":"JBSWY3DPEHPK3PXP","issuer":"Old","customKeep":42}"#,
        );
        entry_uuid = e.id().uuid().to_string();
    }
    save_raw_db(&db, &path, "pw");

    let token = CancelToken::new();
    let handle = open_kdbx_from_path(&path.to_string_lossy(), Zeroizing::new(b"pw".to_vec()), None, &token)
        .expect("open");
    let detail = handle.get_entry_detail(entry_uuid.clone()).expect("detail");
    let mut draft = base_draft(&detail.summary.group_uuid, EntryKind::Login, "Monica 2FA");
    draft.totp_uri_utf8 = Some(Zeroizing::new(Vec::new()));
    handle.update_entry(entry_uuid.clone(), draft).expect("clear totp");
    handle.encode_kdbx_to_path(&path.to_string_lossy(), &token).expect("save");

    let reopened = open_raw_db(&path, "pw");
    let e = reopened.iter_all_entries().next().expect("entry");
    for forbidden in [
        "otp",
        "TOTP Seed",
        "TOTP Settings",
        "TOTP Period",
        "TOTP Digits",
        "TOTP Algorithm",
        "OTP Type",
        "HOTP Counter",
        "TimeOtp-Secret-Base32",
        "TimeOtp-Period",
        "HmacOtp-Secret-Base32",
        "HmacOtp-Counter",
        "MonicaTotpData",
    ] {
        assert!(!e.fields.contains_key(forbidden), "stale key remained: {forbidden}");
    }
    let json: serde_json::Value =
        serde_json::from_str(e.get("MonicaItemData").expect("data")).expect("json");
    assert!(json.get("secret").is_none());
    assert!(json.get("issuer").is_none());
    assert_eq!(json["customKeep"], 42);

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn item3_and_4_argon2_secret_associated_data_and_negative_maintenance_history_days() {
    let dir = make_temp_dir("item3_4");
    let path = dir.join("argon2_ka_neg_days.kdbx");
    let mut cfg = vetra_kdbx::config_for_preset(KdfPreset::Argon2idBalanced);
    if let KdfConfig::Argon2id {
        ref mut iterations,
        ref mut memory,
        ref mut parallelism,
        ref mut secret,
        ref mut associated_data,
        ..
    } = cfg.kdf_config
    {
        *iterations = 2;
        *memory = 64 * 1024;
        *parallelism = 1;
        *secret = Some(Zeroizing::new(b"monica-kdf-secret-K".to_vec()));
        *associated_data = Some(b"monica-kdf-ad-A".to_vec());
    } else {
        panic!("expected default KDF to be Argon2id");
    }
    let mut db = Database::with_config(cfg);
    db.meta.maintenance_history_days = Some(-1);
    {
        let mut root = db.root_mut();
        let mut e = root.add_entry();
        e.set_unprotected("Title", "Argon2 K+A Entry");
    }
    save_raw_db(&db, &path, "pw");

    let token = CancelToken::new();
    let handle = open_kdbx_from_path(&path.to_string_lossy(), Zeroizing::new(b"pw".to_vec()), None, &token)
        .expect("open argon2 K+A with -1 days");
    let out_path = dir.join("roundtrip.kdbx");
    handle.encode_kdbx_to_path(&out_path.to_string_lossy(), &token).expect("save");

    let reopened = open_raw_db(&out_path, "pw");
    assert_eq!(reopened.meta.maintenance_history_days, Some(-1));
    match &reopened.config.kdf_config {
        KdfConfig::Argon2id { secret, associated_data, .. } => {
            assert_eq!(secret.as_ref().map(|v| v.as_slice()), Some(b"monica-kdf-secret-K".as_slice()));
            assert_eq!(associated_data.as_deref(), Some(b"monica-kdf-ad-A".as_slice()));
        }
        other => panic!("unexpected KDF: {other:?}"),
    }

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn item5_steam_guard_bidirectional_monica_mafile() {
    let dir = make_temp_dir("item5");
    let path = dir.join("steam.kdbx");
    let mafile_json = r#"{
        "shared_secret": "cnOgv/KdpLoP6Nbh0GMkXkPXALQ=",
        "identity_secret": "aWRlbnRpdHlfc2VjcmV0XzE=",
        "account_name": "monica_gamer",
        "device_id": "android:11112222-3333-4444-5555-666677778888",
        "revocation_code": "R12345",
        "monica_display_name": "My Main Steam",
        "Session": {
            "SteamID": "76561198000000001",
            "AccessToken": "old-access",
            "RefreshToken": "old-refresh"
        }
    }"#;

    let mut db = Database::new();
    let steam_uuid;
    {
        let mut root = db.root_mut();
        let mut e = root.add_entry();
        e.set_unprotected("Title", "Steam Main");
        e.set_unprotected("MonicaLoginType", "STEAM_MAFILE");
        e.set_unprotected("Monica.Type", "steam_mafile_v1");
        e.add_attachment("monica_gamer.maFile", Value::Unprotected(mafile_json.as_bytes().to_vec()));
        steam_uuid = e.id().uuid().to_string();
    }
    save_raw_db(&db, &path, "pw");

    let token = CancelToken::new();
    let handle = open_kdbx_from_path(&path.to_string_lossy(), Zeroizing::new(b"pw".to_vec()), None, &token)
        .expect("open steam db");

    let accounts = handle.list_steam_accounts().expect("list steam");
    assert_eq!(accounts.len(), 1);
    assert_eq!(accounts[0].account_name, "monica_gamer");
    assert_eq!(accounts[0].steam_id, "76561198000000001");
    assert!(accounts[0].has_identity_secret);
    assert!(accounts[0].has_refresh_token);

    let otps = handle.compute_otp_batch(vec![steam_uuid.clone()], 1_700_000_000, 0).expect("otp");
    assert_eq!(otps.len(), 1);
    assert_eq!(otps[0].code.len(), 5);

    let conf = handle.compute_steam_confirmation_hash(steam_uuid.clone(), "conf".to_owned(), 1_700_000_000);
    assert!(conf.is_ok());
    let sig = handle.sign_steam_login_approval(steam_uuid.clone(), b"challenge".to_vec());
    assert!(sig.is_ok());

    let tokens = handle.read_steam_session_tokens(steam_uuid.clone()).expect("read tokens");
    assert_eq!(tokens.access_token_utf8.as_deref(), Some(b"old-access".as_slice()));
    assert_eq!(tokens.refresh_token_utf8.as_deref(), Some(b"old-refresh".as_slice()));

    handle
        .update_steam_session_tokens(
            steam_uuid.clone(),
            SteamTokenPatch::Set(Zeroizing::new(b"new-access".to_vec())),
            SteamTokenPatch::Set(Zeroizing::new(b"new-refresh".to_vec())),
        )
        .expect("update tokens");
    handle.encode_kdbx_to_path(&path.to_string_lossy(), &token).expect("save");

    let reopened = open_raw_db(&path, "pw");
    let e = reopened.iter_all_entries().next().expect("entry");
    let (_, att) = e
        .attachments_named()
        .find(|(n, _)| *n == "monica_gamer.maFile")
        .expect("updated maFile attachment");
    let parsed: serde_json::Value = serde_json::from_slice(att.data.get()).expect("maFile json");
    assert_eq!(parsed["monica_display_name"], "My Main Steam");
    assert_eq!(parsed["Session"]["AccessToken"], "new-access");
    assert_eq!(parsed["Session"]["RefreshToken"], "new-refresh");

    // Also test Vetra import_steam_mafile writes Monica-compatible .maFile attachment
    let imported_uuid = handle
        .import_steam_mafile(Zeroizing::new(mafile_json.as_bytes().to_vec()), None, None, None)
        .expect("import steam");
    let out2 = dir.join("steam2.kdbx");
    handle.encode_kdbx_to_path(&out2.to_string_lossy(), &token).expect("save2");
    let reopened2 = open_raw_db(&out2, "pw");
    let imported = reopened2
        .iter_all_entries()
        .find(|e| e.id().uuid().to_string() == imported_uuid)
        .expect("imported entry");
    assert_eq!(imported.get("MonicaLoginType"), Some("STEAM_MAFILE"));
    assert_eq!(imported.get("Monica.Type"), Some("steam_mafile_v1"));
    assert!(imported.attachments_named().any(|(n, _)| n.ends_with(".maFile")));

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn item6_and_7_bank_card_and_document_bidirectional_sync() {
    let dir = make_temp_dir("item6_7");
    let path = dir.join("cards_docs.kdbx");
    let mut db = Database::new();
    let card_uuid;
    let doc_uuid;
    {
        let mut root = db.root_mut();
        let mut c = root.add_entry();
        c.set_unprotected("Title", "Visa Platinum");
        c.set_unprotected("MonicaItemType", "BANK_CARD");
        c.set_protected("Card Number", "4111 2222 3333 4444");
        c.set_unprotected("Card Holder", "ALICE WANG");
        c.set_unprotected("Expiry Month", "8");
        c.set_unprotected("Expiry Year", "2029");
        c.set_protected("Card CVV", "987");
        c.set_protected("PIN", "2468");
        c.set_unprotected("Bank Name", "DBS");
        c.set_unprotected("Brand", "VISA");
        c.set_unprotected("Billing Address", "1 Marina Blvd");
        card_uuid = c.id().uuid().to_string();

        let mut d = root.add_entry();
        d.set_unprotected("Title", "SG Passport");
        d.set_unprotected("MonicaItemType", "DOCUMENT");
        d.set_protected(
            "MonicaItemData",
            r#"{"documentType":"PASSPORT","documentNumber":"E1234567","fullName":"Jane Doe","nationality":"SG","issuedBy":"ICA","issuedDate":"2020-01-01","expiryDate":"2030-01-01","extraMeta":"keep"}"#,
        );
        doc_uuid = d.id().uuid().to_string();
    }
    save_raw_db(&db, &path, "pw");

    let token = CancelToken::new();
    let handle = open_kdbx_from_path(&path.to_string_lossy(), Zeroizing::new(b"pw".to_vec()), None, &token)
        .expect("open");

    // Verify Bank Card read
    let card_detail = handle.get_entry_detail(card_uuid.clone()).expect("card detail");
    assert_eq!(card_detail.summary.kind, EntryKind::BankCard);
    assert_eq!(card_detail.summary.subtitle, "•••• 4444");
    assert!(
        card_detail
            .custom_fields
            .iter()
            .any(|f| f.key == "CardExpiry" && f.plain_value.as_deref() == Some("08/2029"))
    );
    assert_eq!(
        handle.reveal_secret_utf8(card_uuid.clone(), SecretFieldKey::CardNumber, None).expect("num").as_slice(),
        b"4111 2222 3333 4444"
    );
    assert_eq!(
        handle.reveal_secret_utf8(card_uuid.clone(), SecretFieldKey::CardCvv, None).expect("cvv").as_slice(),
        b"987"
    );
    assert_eq!(
        handle.reveal_secret_utf8(card_uuid.clone(), SecretFieldKey::CustomProtected, Some("CardPin".to_owned())).expect("pin").as_slice(),
        b"2468"
    );

    // Create a new Bank Card from Vetra and verify Monica spaced keys are written
    let mut new_card = base_draft(&card_detail.summary.group_uuid, EntryKind::BankCard, "Amex Gold");
    new_card.protected_custom_fields_utf8.insert("CardNumber".to_owned(), Zeroizing::new(b"378282246310005".to_vec()));
    new_card.protected_custom_fields_utf8.insert("CardCvv".to_owned(), Zeroizing::new(b"1234".to_vec()));
    new_card.protected_custom_fields_utf8.insert("CardPin".to_owned(), Zeroizing::new(b"9999".to_vec()));
    new_card.plain_custom_fields.insert("CardHolder".to_owned(), "BOB".to_owned());
    new_card.plain_custom_fields.insert("CardExpiry".to_owned(), "05/28".to_owned());
    new_card.plain_custom_fields.insert("CardBank".to_owned(), "AMEX".to_owned());
    let new_card_uuid = handle.create_entry(new_card).expect("create card");

    // Verify Document read & update
    let doc_detail = handle.get_entry_detail(doc_uuid.clone()).expect("doc detail");
    assert_eq!(doc_detail.summary.kind, EntryKind::IdentityDoc);
    assert!(
        doc_detail
            .custom_fields
            .iter()
            .any(|f| f.key == "DocFullName" && f.plain_value.as_deref() == Some("Jane Doe"))
    );
    assert_eq!(
        handle.reveal_secret_utf8(doc_uuid.clone(), SecretFieldKey::CustomProtected, Some("DocNumber".to_owned())).expect("doc num").as_slice(),
        b"E1234567"
    );

    let mut doc_edit = base_draft(&doc_detail.summary.group_uuid, EntryKind::IdentityDoc, "SG Passport");
    doc_edit.plain_custom_fields.insert("DocType".to_owned(), "PASSPORT".to_owned());
    doc_edit.plain_custom_fields.insert("DocFullName".to_owned(), "Jane Smith".to_owned());
    doc_edit.protected_custom_fields_utf8.insert("DocNumber".to_owned(), Zeroizing::new(b"E9999999".to_vec()));
    handle.update_entry(doc_uuid.clone(), doc_edit).expect("update doc");

    handle.encode_kdbx_to_path(&path.to_string_lossy(), &token).expect("save");
    let reopened = open_raw_db(&path, "pw");

    let saved_card = reopened
        .iter_all_entries()
        .find(|e| e.id().uuid().to_string() == new_card_uuid)
        .expect("saved card");
    assert_eq!(saved_card.get("MonicaItemType"), Some("BANK_CARD"));
    assert_eq!(saved_card.get("Card Number"), Some("378282246310005"));
    assert!(matches!(saved_card.fields.get("Card Number"), Some(Value::Protected(_))));
    assert_eq!(saved_card.get("Expiry Month"), Some("05"));
    assert_eq!(saved_card.get("Expiry Year"), Some("2028"));
    assert_eq!(saved_card.get("Card Holder"), Some("BOB"));
    assert_eq!(saved_card.get("Bank Name"), Some("AMEX"));

    let saved_doc = reopened
        .iter_all_entries()
        .find(|e| e.id().uuid().to_string() == doc_uuid)
        .expect("saved doc");
    assert_eq!(saved_doc.get("MonicaItemType"), Some("DOCUMENT"));
    let doc_json: serde_json::Value =
        serde_json::from_str(saved_doc.get("MonicaItemData").expect("doc json")).expect("parse");
    assert_eq!(doc_json["documentNumber"], "E9999999");
    assert_eq!(doc_json["fullName"], "Jane Smith");
    assert_eq!(doc_json["extraMeta"], "keep");

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn item8_keepass2x_timeotp_hotp_yaotp_motp_compute_codes() {
    let dir = make_temp_dir("item8");
    let path = dir.join("otp_variants.kdbx");
    let mut db = Database::new();
    let mut uuids = Vec::new();
    {
        let mut root = db.root_mut();

        let mut e1 = root.add_entry();
        e1.set_unprotected("Title", "TimeOtp Base32");
        e1.set_protected("TimeOtp-Secret-Base32", "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ");
        e1.set_unprotected("TimeOtp-Period", "30");
        e1.set_unprotected("TimeOtp-Length", "6");
        e1.set_unprotected("TimeOtp-Algorithm", "HMAC-SHA-1");
        uuids.push(e1.id().uuid().to_string());

        let mut e2 = root.add_entry();
        e2.set_unprotected("Title", "HmacOtp");
        e2.set_protected("HmacOtp-Secret-Base32", "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ");
        e2.set_unprotected("HmacOtp-Counter", "0");
        uuids.push(e2.id().uuid().to_string());

        let mut e3 = root.add_entry();
        e3.set_unprotected("Title", "Yandex OTP");
        e3.set_protected("otp", "otpauth://yaotp/user?secret=JBSWY3DPEHPK3PXP&pin=1234");
        uuids.push(e3.id().uuid().to_string());

        let mut e4 = root.add_entry();
        e4.set_unprotected("Title", "mOTP");
        e4.set_protected("otp", "motp://user?secret=1234567890abcdef&pin=1234");
        uuids.push(e4.id().uuid().to_string());
    }
    save_raw_db(&db, &path, "pw");

    let token = CancelToken::new();
    let handle = open_kdbx_from_path(&path.to_string_lossy(), Zeroizing::new(b"pw".to_vec()), None, &token)
        .expect("open");
    let summaries = handle.list_entries(None, None, None, false).expect("list");
    assert_eq!(summaries.len(), 4);
    assert!(summaries.iter().all(|s| s.has_totp));

    let codes = handle.compute_otp_batch(uuids.clone(), 59, 0).expect("batch");
    assert_eq!(codes.len(), 4);
    // RFC 6238 SHA1 @ t=59 -> 287082, RFC 4226 HOTP @ c=0 -> 755224
    assert_eq!(codes[0].code, "287082");
    assert_eq!(codes[1].code, "755224");
    assert_eq!(codes[2].code.len(), 6);
    assert_eq!(codes[3].code.len(), 6);

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn item10_11_12_kp2a_url_android_package_and_monica_favorites() {
    let dir = make_temp_dir("item10_11_12");
    let path = dir.join("urls_app_fav.kdbx");
    let mut db = Database::new();
    let entry_uuid;
    {
        let mut root = db.root_mut();
        let mut e = root.add_entry();
        e.set_unprotected("Title", "My Bank App");
        e.set_unprotected("URL", "https://one.example.com");
        e.set_unprotected("KP2A_URL", "https://two.example.com");
        e.set_unprotected("KP2A_URL_1", "https://three.example.com");
        e.set_unprotected("App Package Name", "com.example.mybank");
        e.set_unprotected("App Name", "My Bank");
        e.set_unprotected("MonicaIsFavorite", "true");
        entry_uuid = e.id().uuid().to_string();
    }
    save_raw_db(&db, &path, "pw");

    let token = CancelToken::new();
    let handle = open_kdbx_from_path(&path.to_string_lossy(), Zeroizing::new(b"pw".to_vec()), None, &token)
        .expect("open");

    let detail = handle.get_entry_detail(entry_uuid.clone()).expect("detail");
    assert_eq!(
        detail.summary.urls,
        vec![
            "https://one.example.com",
            "https://two.example.com",
            "https://three.example.com"
        ]
    );
    assert!(detail.summary.is_favorite);

    // Item 11: Android App Package Name autofill match
    let matched = handle
        .match_autofill(Some("com.example.mybank".to_owned()), None)
        .expect("autofill");
    assert_eq!(matched.len(), 1);
    assert_eq!(matched[0].uuid, entry_uuid);

    // Item 12: Unfavorite removes both VETRA_FAVORITE and MonicaIsFavorite
    handle.set_entry_favorite(entry_uuid.clone(), false).expect("unfav");
    handle.encode_kdbx_to_path(&path.to_string_lossy(), &token).expect("save");
    let reopened = open_raw_db(&path, "pw");
    let e = reopened.iter_all_entries().next().expect("entry");
    assert!(!e.fields.contains_key("MonicaIsFavorite"));
    assert!(!e.fields.contains_key("VETRA_FAVORITE"));

    // Re-favorite + update URLs writes URL, KP2A_URL, KP2A_URL_1
    let mut draft = base_draft(&detail.summary.group_uuid, EntryKind::Login, "My Bank App");
    draft.is_favorite = true;
    draft.urls = vec![
        "https://a.example.com".to_owned(),
        "https://b.example.com".to_owned(),
        "https://c.example.com".to_owned(),
    ];
    handle.update_entry(entry_uuid.clone(), draft).expect("update");
    handle.encode_kdbx_to_path(&path.to_string_lossy(), &token).expect("save2");
    let reopened2 = open_raw_db(&path, "pw");
    let e2 = reopened2.iter_all_entries().next().expect("entry2");
    assert_eq!(e2.get("URL"), Some("https://a.example.com"));
    assert_eq!(e2.get("KP2A_URL"), Some("https://b.example.com"));
    assert_eq!(e2.get("KP2A_URL_1"), Some("https://c.example.com"));
    assert!(!e2.fields.contains_key("KP2A_URL_2"));
    assert_eq!(e2.get("MonicaIsFavorite"), Some("true"));
    assert_eq!(e2.get("VETRA_FAVORITE"), Some("true"));

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn item13_passkey_protection_flags_and_delete_cleanup() {
    let dir = make_temp_dir("item13");
    let path = dir.join("passkey.kdbx");
    let token = CancelToken::new();
    let handle = create_empty_kdbx_to_path(
        &path.to_string_lossy(),
        "PK Vault",
        Zeroizing::new(b"pw".to_vec()),
        None,
        KdfPreset::Argon2idBalanced,
        &token,
    )
    .expect("create");

    let reg = handle
        .create_passkey_entry(
            "example.com".to_owned(),
            "alice".to_owned(),
            "Alice".to_owned(),
            b"user-handle-1".to_vec(),
            vec![0xAA; 32],
            true,
            None,
        )
        .expect("create passkey");
    handle.encode_kdbx_to_path(&path.to_string_lossy(), &token).expect("save");

    let mut raw = open_raw_db(&path, "pw");
    {
        let e = raw.iter_all_entries().next().expect("pk entry");
        assert!(matches!(e.fields.get("KPEX_PASSKEY_CREDENTIAL_ID"), Some(Value::Protected(_))));
        assert!(matches!(e.fields.get("KPEX_PASSKEY_PRIVATE_KEY_PEM"), Some(Value::Protected(_))));
        assert!(matches!(e.fields.get("KPEX_PASSKEY_USER_HANDLE"), Some(Value::Protected(_))));
        assert_eq!(e.get("KPEX_PASSKEY_FLAG_BE"), Some("1"));
        assert_eq!(e.get("KPEX_PASSKEY_FLAG_BS"), Some("1"));
        assert_eq!(e.get("Passkey"), Some(""));
    }

    // Mutate BE=0, BS=0 and add MonicaPasskey* fields, then verify assertion flags & delete cleanup
    let eid = raw.iter_all_entries().next().expect("e").id();
    {
        let mut e = raw.entry_mut(eid).expect("mut");
        e.set_unprotected("KPEX_PASSKEY_FLAG_BE", "0");
        e.set_unprotected("KPEX_PASSKEY_FLAG_BS", "0");
        e.set_unprotected("MonicaPasskeyCredentialId", "cred-x");
        e.set_protected("MonicaPasskeyData", "{}");
        e.set_unprotected("MonicaPasskeyMode", "KEEPASS_COMPAT");
    }
    save_raw_db(&raw, &path, "pw");

    let handle2 = open_kdbx_from_path(&path.to_string_lossy(), Zeroizing::new(b"pw".to_vec()), None, &token)
        .expect("reopen");
    let assertion = handle2
        .sign_passkey_assertion(reg.entry_uuid.clone(), vec![0xBB; 32], true)
        .expect("sign");
    let flags = assertion.authenticator_data[32];
    assert_eq!(flags & 0x08, 0, "BE bit should be 0");
    assert_eq!(flags & 0x10, 0, "BS bit should be 0");
    assert_ne!(flags & 0x01, 0, "UP bit should be 1");
    assert_ne!(flags & 0x04, 0, "UV bit should be 1");

    handle2.delete_passkey(reg.entry_uuid.clone()).expect("delete pk");
    handle2.encode_kdbx_to_path(&path.to_string_lossy(), &token).expect("save3");
    let raw2 = open_raw_db(&path, "pw");
    let e2 = raw2.iter_all_entries().next().expect("e2");
    for removed in [
        "KPEX_PASSKEY_CREDENTIAL_ID",
        "KPEX_PASSKEY_PRIVATE_KEY_PEM",
        "KPEX_PASSKEY_USER_HANDLE",
        "KPEX_PASSKEY_FLAG_BE",
        "KPEX_PASSKEY_FLAG_BS",
        "Passkey",
        "MonicaPasskeyCredentialId",
        "MonicaPasskeyData",
        "MonicaPasskeyMode",
    ] {
        assert!(!e2.fields.contains_key(removed), "stale passkey key remained: {removed}");
    }

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn item14_empty_password_plus_large_keyfile_fallback() {
    let dir = make_temp_dir("item14");
    let path = dir.join("empty_pw_kf.kdbx");
    // 5 MiB binary keyfile (exceeds old 1 MiB limit, within new 10 MiB limit)
    let large_kf = vec![0x5Au8; 5 * 1024 * 1024];

    let mut db = Database::new();
    {
        let mut root = db.root_mut();
        let mut e = root.add_entry();
        e.set_unprotected("Title", "Keyfile Only With Empty Pw");
    }
    let key = DatabaseKey::new()
        .with_password("")
        .with_keyfile(&mut Cursor::new(&large_kf))
        .expect("build key");
    let mut f = std::fs::File::create(&path).expect("create");
    db.save(&mut f, key).expect("save");

    let token = CancelToken::new();
    // Open with empty password Vec (keyfile-only UI mode) -> automatic fallback to "" + keyfile
    assert!(
        verify_kdbx_password_from_path(
            &path.to_string_lossy(),
            Zeroizing::new(Vec::new()),
            Some(Zeroizing::new(large_kf.clone())),
            &token,
        )
        .expect("verify")
    );
    let handle = open_kdbx_from_path(
        &path.to_string_lossy(),
        Zeroizing::new(Vec::new()),
        Some(Zeroizing::new(large_kf.clone())),
        &token,
    )
    .expect("open with empty-password fallback");
    assert_eq!(handle.list_entries(None, None, None, false).expect("list").len(), 1);

    // Save & reopen using the same fallback credential path
    let out_path = dir.join("resaved.kdbx");
    handle.encode_kdbx_to_path(&out_path.to_string_lossy(), &token).expect("resave");
    let handle2 = open_kdbx_from_path(
        &out_path.to_string_lossy(),
        Zeroizing::new(Vec::new()),
        Some(Zeroizing::new(large_kf)),
        &token,
    )
    .expect("reopen resaved");
    assert_eq!(handle2.list_entries(None, None, None, false).expect("list2").len(), 1);

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn item15_and_16_nested_recycle_bin_subgroups_and_colon_tag_delimiter() {
    let dir = make_temp_dir("item15_16");
    let path = dir.join("nested_bin.kdbx");
    let mut db = Database::new();
    let recycle_id: GroupId;
    let nested_entry_uuid: String;
    let active_entry_uuid: String;
    {
        let mut root = db.root_mut();
        let mut active = root.add_entry();
        active.set_unprotected("Title", "Active");
        active.tags = vec!["alpha".to_owned(), "beta".to_owned()];
        active_entry_uuid = active.id().uuid().to_string();

        let mut bin = root.add_group();
        bin.name = "Recycle Bin".to_owned();
        recycle_id = bin.id();
        let mut sub = bin.add_group();
        sub.name = "Deleted Folder".to_owned();
        let mut trashed = sub.add_entry();
        trashed.set_unprotected("Title", "Trashed Nested");
        trashed.set_unprotected("URL", "https://trashed.example.com");
        trashed.set_unprotected("App Package Name", "com.trashed.app");
        trashed.set_protected("KPEX_PASSKEY_CREDENTIAL_ID", "cred-trashed");
        trashed.set_unprotected("KPEX_PASSKEY_RELYING_PARTY", "trashed.example.com");
        trashed.set_protected("VETRA_STEAM_SHARED_SECRET", "cnOgv/KdpLoP6Nbh0GMkXkPXALQ=");
        nested_entry_uuid = trashed.id().uuid().to_string();
    }
    db.meta.recyclebin_enabled = Some(true);
    db.meta.recyclebin_uuid = Some(recycle_id.uuid());
    save_raw_db(&db, &path, "pw");

    let token = CancelToken::new();
    let handle = open_kdbx_from_path(&path.to_string_lossy(), Zeroizing::new(b"pw".to_vec()), None, &token)
        .expect("open");

    // Nested trashed entry must be excluded from autofill, passkeys, and steam accounts
    assert!(
        handle
            .match_autofill(Some("com.trashed.app".to_owned()), Some("trashed.example.com".to_owned()))
            .expect("autofill")
            .is_empty()
    );
    assert!(handle.list_all_passkeys().expect("passkeys").is_empty());
    assert!(handle.list_steam_accounts().expect("steam").is_empty());

    // Soft-deleting an entry already inside a nested recycle-bin subgroup permanently removes it
    handle.delete_entry(nested_entry_uuid.clone(), false).expect("delete nested");
    assert!(handle.get_entry_detail(nested_entry_uuid).is_err());
    assert!(handle.get_entry_detail(active_entry_uuid).is_ok());

    // Item 16: Tag delimiter `:` verified via XML database round-trip (keepass-rs unit test also checks TAG_DELIMITERS)
    let mut colon_db = Database::new();
    {
        let mut root = colon_db.root_mut();
        let mut e = root.add_entry();
        e.set_unprotected("Title", "ColonTags");
        e.tags = vec!["work:finance:urgent".to_owned()];
    }
    let colon_path = dir.join("colon_tags.kdbx");
    save_raw_db(&colon_db, &colon_path, "pw");
    let reopened_colon = open_raw_db(&colon_path, "pw");
    let e = reopened_colon.iter_all_entries().next().expect("entry");
    assert_eq!(e.tags, vec!["work", "finance", "urgent"]);

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn item17_monica_wifi_ssh_key_sso_lossless_roundtrip() {
    let dir = make_temp_dir("item17");
    let path = dir.join("monica_extras.kdbx");
    let mut db = Database::new();
    let entry_uuid: String;
    {
        let mut root = db.root_mut();
        let mut e = root.add_entry();
        e.set_unprotected("Title", "Monica Full Password Entry");
        e.set_unprotected("UserName", "alice@example.com");
        e.set_protected("Password", "S3cret!Pass");
        e.set_unprotected("URL", "https://portal.example.com");
        e.set_unprotected("Notes", "Initial note");
        // Real Monica KeePassPasswordEntryWriter.kt & PR #201 hidden metadata keys
        e.set_unprotected("MonicaLocalId", "42");
        e.set_unprotected("App Package Name", "com.example.portal");
        e.set_unprotected("App Name", "Portal App");
        e.set_unprotected("Email", "alice@example.com");
        e.set_unprotected("Phone", "+1-555-0100");
        e.set_unprotected("Address", "123 Main St");
        e.set_protected("SSH Private Key", "-----BEGIN OPENSSH PRIVATE KEY-----");
        e.set_unprotected("SSH Public Key", "ssh-ed25519 AAAA");
        e.set_protected("SSH Passphrase", "ssh-pass");
        e.set_unprotected("Wi-Fi SSID", "Home5G");
        e.set_unprotected("Wi-Fi Security", "WPA3");
        e.set_unprotected("SSO Provider", "Google");
        e.set_unprotected("SSO Protocol", "OIDC");
        e.set_unprotected("monica_password_category", "work");
        e.set_protected("monica_hidden_meta", r#"{"rev":7,"pin":"keep"}"#);
        e.set_unprotected("monica.sync.revision", "12");
        e.set_unprotected("_etm_version", "2");
        entry_uuid = e.id().uuid().to_string();
    }
    save_raw_db(&db, &path, "pw");

    let token = CancelToken::new();
    let handle = open_kdbx_from_path(&path.to_string_lossy(), Zeroizing::new(b"pw".to_vec()), None, &token)
        .expect("open");

    let detail = handle.get_entry_detail(entry_uuid.clone()).expect("detail");
    assert_eq!(detail.summary.kind, EntryKind::Login);

    let mut draft = base_draft(&detail.summary.group_uuid, detail.summary.kind, "Monica Full Password Entry");
    draft.username = detail.username.clone();
    draft.urls = detail.summary.urls.clone();
    draft.notes = "Edited unrelated note".to_owned();
    // Simulate Android edit form preserving user-visible plain custom fields while omitting
    // Monica system metadata & protected fields from the draft.
    for field in &detail.custom_fields {
        if !field.is_protected
            && !field.key.starts_with("Monica")
            && !field.key.starts_with("monica_")
            && !field.key.starts_with("monica.")
            && !field.key.starts_with("_etm_")
            && field.key != "App Package Name"
            && field.key != "App Name"
            && let Some(ref val) = field.plain_value
        {
            draft.plain_custom_fields.insert(field.key.clone(), val.clone());
        }
    }
    draft.preserve_unlisted_protected_fields = true;
    handle.update_entry(entry_uuid.clone(), draft).expect("update");
    handle.encode_kdbx_to_path(&path.to_string_lossy(), &token).expect("save");

    let reopened = open_raw_db(&path, "pw");
    let e = reopened
        .iter_all_entries()
        .find(|e| e.id().uuid().to_string() == entry_uuid)
        .expect("entry");
    assert_eq!(e.get("Notes"), Some("Edited unrelated note"));
    assert_eq!(e.get("VETRA_KIND"), None, "plain Login must not inject VETRA_KIND");
    assert_eq!(e.get("MonicaItemType"), None);
    for (k, expected) in [
        ("MonicaLocalId", "42"),
        ("App Package Name", "com.example.portal"),
        ("App Name", "Portal App"),
        ("Email", "alice@example.com"),
        ("Phone", "+1-555-0100"),
        ("Address", "123 Main St"),
        ("SSH Private Key", "-----BEGIN OPENSSH PRIVATE KEY-----"),
        ("SSH Public Key", "ssh-ed25519 AAAA"),
        ("SSH Passphrase", "ssh-pass"),
        ("Wi-Fi SSID", "Home5G"),
        ("Wi-Fi Security", "WPA3"),
        ("SSO Provider", "Google"),
        ("SSO Protocol", "OIDC"),
        ("monica_password_category", "work"),
        ("monica_hidden_meta", r#"{"rev":7,"pin":"keep"}"#),
        ("monica.sync.revision", "12"),
        ("_etm_version", "2"),
    ] {
        assert_eq!(e.get(k), Some(expected), "field {k} must survive roundtrip");
    }
    assert!(matches!(e.fields.get("SSH Private Key"), Some(Value::Protected(_))));
    assert!(matches!(e.fields.get("monica_hidden_meta"), Some(Value::Protected(_))));

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn item9_kdbx31_inplace_save_preserves_version_and_attachments() {
    let sample = Path::new(env!("CARGO_MANIFEST_DIR"))
        .join("../../vendor/keepass-rs/tests/resources/test_db_with_password.kdbx");
    let dir = make_temp_dir("item9");
    let out = dir.join("edited_v31.kdbx");
    let token = CancelToken::new();

    let handle = open_kdbx_from_path(
        &sample.to_string_lossy(),
        Zeroizing::new(b"demopass".to_vec()),
        None,
        &token,
    )
    .expect("open kdbx 3.1");
    assert!(!handle.is_read_only_legacy_kdbx3());

    let root_uuid = handle.list_groups().expect("groups")[0].uuid.clone();
    let draft = base_draft(&root_uuid, EntryKind::Login, "Added in KDBX 3.1");
    let new_uuid = handle.create_entry(draft).expect("create");
    handle
        .encode_kdbx_to_path(&out.to_string_lossy(), &token)
        .expect("save kdbx 3.1 in place");

    let hdr = inspect_kdbx_header(&out.to_string_lossy()).expect("hdr");
    assert_eq!(hdr.format_major, 3);
    assert_eq!(hdr.format_minor, 1);

    let reopened = open_kdbx_from_path(
        &out.to_string_lossy(),
        Zeroizing::new(b"demopass".to_vec()),
        None,
        &token,
    )
    .expect("reopen");
    let detail = reopened.get_entry_detail(new_uuid).expect("detail");
    assert_eq!(detail.summary.title, "Added in KDBX 3.1");

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn round1_p0_2_monica_bank_card_edit_preserves_protected_fields() {
    let dir = make_temp_dir("r1_p0_2");
    let path = dir.join("monica_card.kdbx");

    let mut db = Database::new();
    {
        let mut root = db.root_mut();
        let mut e = root.add_entry();
        e.set_unprotected("Title", "Monica Visa");
        e.set_unprotected("MonicaItemType", "BANK_CARD");
        e.set_protected("Card Number", "4111222233334444");
        e.set_unprotected("Card Holder", "Alice");
        e.set_unprotected("Expiry Month", "09");
        e.set_unprotected("Expiry Year", "2029");
        e.set_protected("Card CVV", "987");
        e.set_protected("PIN", "4321");
        e.set_unprotected("Bank Name", "Chase");
        e.set_unprotected("Brand", "Visa");
        e.set_protected(
            "MonicaItemData",
            r#"{"cardNumber":"4111222233334444","cardholderName":"Alice","expiryMonth":"09","expiryYear":"2029","cvv":"987","pin":"4321","bankName":"Chase","brand":"Visa"}"#,
        );
    }
    save_raw_db(&db, &path, "pw");

    let token = CancelToken::new();
    let handle = open_kdbx_from_path(&path.to_string_lossy(), Zeroizing::new(b"pw".to_vec()), None, &token)
        .expect("open");
    let entry = handle.list_entries(None, None, None, false).expect("list").pop().expect("entry");
    assert_eq!(entry.kind, EntryKind::BankCard);

    // Simulate Vetra UI editing only Title/Notes with preserve_unlisted_protected_fields = true
    let mut plain = HashMap::new();
    plain.insert("CardHolder".to_owned(), "Alice".to_owned());
    plain.insert("CardExpiry".to_owned(), "09/2029".to_owned());
    plain.insert("CardBrand".to_owned(), "Visa".to_owned());
    plain.insert("CardBank".to_owned(), "Chase".to_owned());
    let mut draft = base_draft(&entry.group_uuid, EntryKind::BankCard, "Monica Visa Renamed");
    draft.notes = "Updated note".to_owned();
    draft.plain_custom_fields = plain.clone();
    draft.preserve_unlisted_protected_fields = true;
    handle.update_entry(entry.uuid.clone(), draft).expect("update");

    let out_path = dir.join("after_edit.kdbx");
    handle.encode_kdbx_to_path(&out_path.to_string_lossy(), &token).expect("save");
    let raw = open_raw_db(&out_path, "pw");
    let e = raw.iter_all_entries().next().expect("e");
    assert_eq!(e.get("Card Number"), Some("4111222233334444"));
    assert_eq!(e.get("Card CVV"), Some("987"));
    assert_eq!(e.get("PIN"), Some("4321"));
    let json: serde_json::Value = serde_json::from_str(e.get("MonicaItemData").unwrap()).unwrap();
    assert_eq!(json["cardNumber"], "4111222233334444");
    assert_eq!(json["cvv"], "987");
    assert_eq!(json["pin"], "4321");

    // Explicitly clearing PIN (passing empty "") removes PIN while keeping Card Number & CVV
    let mut draft2 = base_draft(&entry.group_uuid, EntryKind::BankCard, "Monica Visa Renamed");
    draft2.plain_custom_fields = plain;
    draft2.protected_custom_fields_utf8.insert("CardPin".to_owned(), Zeroizing::new(Vec::new()));
    draft2.preserve_unlisted_protected_fields = true;
    handle.update_entry(entry.uuid.clone(), draft2).expect("update2");
    handle.encode_kdbx_to_path(&out_path.to_string_lossy(), &token).expect("save2");
    let raw2 = open_raw_db(&out_path, "pw");
    let e2 = raw2.iter_all_entries().next().expect("e2");
    assert_eq!(e2.get("Card Number"), Some("4111222233334444"));
    assert_eq!(e2.get("Card CVV"), Some("987"));
    assert_eq!(e2.get("PIN"), None);
    let json2: serde_json::Value = serde_json::from_str(e2.get("MonicaItemData").unwrap()).unwrap();
    assert!(json2.get("pin").is_none());

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn round1_p1_3_document_monica_schema_and_field_clearing() {
    let dir = make_temp_dir("r1_p1_3");
    let path = dir.join("doc.kdbx");
    let token = CancelToken::new();
    let handle = create_empty_kdbx_to_path(
        &path.to_string_lossy(),
        "DocVault",
        Zeroizing::new(b"pw".to_vec()),
        None,
        KdfPreset::Argon2idBalanced,
        &token,
    )
    .expect("create");
    let root_id = handle.list_groups().expect("groups")[0].uuid.clone();

    let mut draft = base_draft(&root_id, EntryKind::IdentityDoc, "My License");
    draft.notes = "Class C".to_owned();
    draft.plain_custom_fields.insert("DocType".to_owned(), "Driver's License".to_owned());
    draft.plain_custom_fields.insert("DocFullName".to_owned(), "Jane Doe".to_owned());
    draft.plain_custom_fields.insert("DocIssuingCountry".to_owned(), "US".to_owned());
    draft.plain_custom_fields.insert("DocExpiryDate".to_owned(), "2030-05-01".to_owned());
    draft.protected_custom_fields_utf8.insert("DocNumber".to_owned(), Zeroizing::new(b"DL-9988".to_vec()));
    let uid = handle.create_entry(draft).expect("create doc");
    handle.encode_kdbx_to_path(&path.to_string_lossy(), &token).expect("save");

    let mut raw = open_raw_db(&path, "pw");
    let eid = raw.iter_all_entries().next().unwrap().id();
    {
        let e = raw.entry(eid).unwrap();
        let json: serde_json::Value = serde_json::from_str(e.get("MonicaItemData").unwrap()).unwrap();
        assert_eq!(json["documentType"], "DRIVER_LICENSE");
        assert_eq!(json["documentNumber"], "DL-9988");
        assert_eq!(json["fullName"], "Jane Doe");
        assert_eq!(json["nationality"], "US");
        assert_eq!(json["expiryDate"], "2030-05-01");
        assert_eq!(json["additionalInfo"], "Class C");
    }
    // Inject an extra unknown key to verify preservation when clearing optional fields
    {
        let mut e = raw.entry_mut(eid).unwrap();
        let mut json: serde_json::Map<String, serde_json::Value> =
            serde_json::from_str(e.as_ref().get("MonicaItemData").unwrap()).unwrap();
        json.insert("customExtra".to_owned(), serde_json::json!("keep-me"));
        e.set_protected("MonicaItemData", serde_json::to_string(&json).unwrap());
    }
    save_raw_db(&raw, &path, "pw");

    // Reopen and clear optional fields (country, expiryDate, notes) while keeping DocType blank -> "OTHER"
    let handle2 = open_kdbx_from_path(&path.to_string_lossy(), Zeroizing::new(b"pw".to_vec()), None, &token)
        .expect("reopen");
    let mut draft2 = base_draft(&root_id, EntryKind::IdentityDoc, "My License");
    draft2.preserve_unlisted_protected_fields = true; // preserves DocNumber!
    handle2.update_entry(uid, draft2).expect("update2");
    handle2.encode_kdbx_to_path(&path.to_string_lossy(), &token).expect("save2");

    let raw2 = open_raw_db(&path, "pw");
    let e2 = raw2.iter_all_entries().next().unwrap();
    let json2: serde_json::Value = serde_json::from_str(e2.get("MonicaItemData").unwrap()).unwrap();
    assert_eq!(json2["documentType"], "OTHER");
    assert_eq!(json2["documentNumber"], "DL-9988");
    assert_eq!(json2["fullName"], "");
    assert!(json2.get("nationality").is_none());
    assert!(json2.get("expiryDate").is_none());
    assert!(json2.get("additionalInfo").is_none());
    assert_eq!(json2["customExtra"], "keep-me");

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn round1_p1_4_steam_mafile_protected_and_session_tokens_cleaned() {
    let dir = make_temp_dir("r1_p1_4");
    let path = dir.join("steam_tokens.kdbx");
    let mafile_json = r#"{
        "shared_secret": "YWJjZGVmZ2hpamtsbW5vcA==",
        "identity_secret": "MTIzNDU2Nzg5MGFiY2RlZg==",
        "account_name": "steamuser",
        "device_id": "android:test",
        "steamLoginSecure": "76561198000000001%7C%7Cold_access",
        "Session": {
            "SteamID": "76561198000000001",
            "AccessToken": "old_access",
            "RefreshToken": "old_refresh",
            "SteamLoginSecure": "76561198000000001%7C%7Cold_access",
            "OAuthToken": "old_oauth"
        }
    }"#;

    let token = CancelToken::new();
    let handle = create_empty_kdbx_to_path(
        &path.to_string_lossy(),
        "SteamVault",
        Zeroizing::new(b"pw".to_vec()),
        None,
        KdfPreset::Argon2idBalanced,
        &token,
    )
    .expect("create");
    let uid = handle
        .import_steam_mafile(Zeroizing::new(mafile_json.as_bytes().to_vec()), None, None, None)
        .expect("import");

    // Update access token -> .maFile must be Value::Protected and loginSecure/OAuthToken updated
    handle
        .update_steam_session_tokens(
            uid.clone(),
            vetra_core::SteamTokenPatch::Set(Zeroizing::new(b"new_access_tok".to_vec())),
            vetra_core::SteamTokenPatch::Keep,
        )
        .expect("update token");
    handle.encode_kdbx_to_path(&path.to_string_lossy(), &token).expect("save1");

    let raw1 = open_raw_db(&path, "pw");
    let e1 = raw1.iter_all_entries().next().unwrap();
    let id1 = e1.attachment_ids().find(|(n, _)| n.ends_with(".maFile")).expect("maFile").1;
    let att1 = e1.attachment(id1).expect("maFile att");
    assert!(att1.data.is_protected(), ".maFile attachment must be Value::Protected");
    let j1: serde_json::Value = serde_json::from_slice(att1.data.get()).unwrap();
    assert_eq!(j1["steamLoginSecure"], "76561198000000001%7C%7Cnew_access_tok");
    assert_eq!(j1["Session"]["SteamLoginSecure"], "76561198000000001%7C%7Cnew_access_tok");
    assert_eq!(j1["Session"]["OAuthToken"], "new_access_tok");

    // Clear tokens -> all stale tokens scrubbed
    handle
        .update_steam_session_tokens(
            uid,
            vetra_core::SteamTokenPatch::Clear,
            vetra_core::SteamTokenPatch::Clear,
        )
        .expect("clear tokens");
    handle.encode_kdbx_to_path(&path.to_string_lossy(), &token).expect("save2");

    let raw2 = open_raw_db(&path, "pw");
    let e2 = raw2.iter_all_entries().next().unwrap();
    let id2 = e2.attachment_ids().find(|(n, _)| n.ends_with(".maFile")).expect("maFile2").1;
    let att2 = e2.attachment(id2).expect("maFile2 att");
    assert!(att2.data.is_protected());
    let j2: serde_json::Value = serde_json::from_slice(att2.data.get()).unwrap();
    assert!(j2.get("steamLoginSecure").is_none());
    assert!(j2.get("access_token").is_none());
    assert!(j2["Session"].get("SteamLoginSecure").is_none());
    assert!(j2["Session"].get("OAuthToken").is_none());
    assert!(j2["Session"].get("AccessToken").is_none());

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn round1_p1_5_and_p2_5_hotp_motp_yandex_and_case_insensitive_cleanup() {
    let dir = make_temp_dir("r1_p1_5");
    let path = dir.join("otp_variants.kdbx");

    let mut db = Database::new();
    {
        let mut root = db.root_mut();
        let mut e = root.add_entry();
        e.set_unprotected("Title", "Monica OTP");
        e.set_unprotected("MonicaItemType", "TOTP");
        e.set_protected("MonicaItemData", r#"{"secret":"OLD","otpType":"TOTP","period":30,"digits":6,"algorithm":"SHA1"}"#);
        // Mixed-case legacy OTP keys to test P2-5 case-insensitive cleanup
        e.set_protected("totp seed", "JBSWY3DPEHPK3PXP");
        e.set_protected("TIMEOTP-SECRET-BASE32", "JBSWY3DPEHPK3PXP");
        e.set_unprotected("Otp", "otpauth://totp/old?secret=JBSWY3DPEHPK3PXP");
    }
    save_raw_db(&db, &path, "pw");

    let token = CancelToken::new();
    let handle = open_kdbx_from_path(&path.to_string_lossy(), Zeroizing::new(b"pw".to_vec()), None, &token)
        .expect("open");
    let entry = handle.list_entries(None, None, None, false).expect("list").pop().expect("entry");

    // 1. Update to HOTP -> no TOTP Seed/Settings, has HmacOtp-Secret-Base32 & HOTP Counter
    let mut d_hotp = base_draft(&entry.group_uuid, EntryKind::TotpOnly, "Monica OTP");
    d_hotp.totp_uri_utf8 = Some(Zeroizing::new(b"otpauth://hotp/Test:u?secret=GEZDGNBVGY3TQOJQ&counter=7".to_vec()));
    handle.update_entry(entry.uuid.clone(), d_hotp).expect("hotp");
    handle.encode_kdbx_to_path(&path.to_string_lossy(), &token).expect("save hotp");
    let raw_hotp = open_raw_db(&path, "pw");
    let eh = raw_hotp.iter_all_entries().next().unwrap();
    assert_eq!(eh.get("TOTP Seed"), None);
    assert_eq!(eh.get("TOTP Settings"), None);
    assert_eq!(eh.get("totp seed"), None);
    assert_eq!(eh.get("TIMEOTP-SECRET-BASE32"), None);
    assert_eq!(eh.get("Otp"), None);
    assert_eq!(eh.get("OTP Type"), Some("HOTP"));
    assert_eq!(eh.get("HOTP Counter"), Some("7"));
    assert_eq!(eh.get("HmacOtp-Secret-Base32"), Some("GEZDGNBVGY3TQOJQ"));
    assert_eq!(eh.get("HmacOtp-Counter"), Some("7"));

    // 2. Update to MOTP -> raw UTF-8 secret + pin in MonicaItemData, digits-only code
    let mut d_motp = base_draft(&entry.group_uuid, EntryKind::TotpOnly, "Monica OTP");
    d_motp.totp_uri_utf8 = Some(Zeroizing::new(b"motp://Corp:alice?secret=deadbeef01234567&pin=1234".to_vec()));
    handle.update_entry(entry.uuid.clone(), d_motp).expect("motp");
    let snaps = handle.compute_otp_batch(vec![entry.uuid.clone()], 1_700_000_000, 0).expect("otp");
    assert_eq!(snaps.len(), 1);
    assert_eq!(snaps[0].code.len(), 6);
    assert!(snaps[0].code.chars().all(|c| c.is_ascii_digit()), "mOTP must be digits-only: {}", snaps[0].code);
    handle.encode_kdbx_to_path(&path.to_string_lossy(), &token).expect("save motp");
    let raw_motp = open_raw_db(&path, "pw");
    let em = raw_motp.iter_all_entries().next().unwrap();
    assert_eq!(em.get("TOTP Seed"), None);
    assert_eq!(em.get("TOTP Settings"), None);
    let jm: serde_json::Value = serde_json::from_str(em.get("MonicaItemData").unwrap()).unwrap();
    assert_eq!(jm["otpType"], "MOTP");
    assert_eq!(jm["secret"], "deadbeef01234567");
    assert_eq!(jm["pin"], "1234");

    // 3. Update to YANDEX -> no TOTP Seed/Settings, OTP Type = YANDEX
    let mut d_ya = base_draft(&entry.group_uuid, EntryKind::TotpOnly, "Monica OTP");
    d_ya.totp_uri_utf8 = Some(Zeroizing::new(b"otpauth://yaotp/Yandex:u?secret=JBSWY3DPEHPK3PXP&pin=5678".to_vec()));
    handle.update_entry(entry.uuid.clone(), d_ya).expect("yandex");
    handle.encode_kdbx_to_path(&path.to_string_lossy(), &token).expect("save ya");
    let raw_ya = open_raw_db(&path, "pw");
    let ey = raw_ya.iter_all_entries().next().unwrap();
    assert_eq!(ey.get("TOTP Seed"), None);
    assert_eq!(ey.get("TOTP Settings"), None);
    assert_eq!(ey.get("OTP Type"), Some("YANDEX"));
    let jy: serde_json::Value = serde_json::from_str(ey.get("MonicaItemData").unwrap()).unwrap();
    assert_eq!(jy["otpType"], "YANDEX");
    assert_eq!(jy["pin"], "5678");

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn round1_p1_6_secure_note_markdown_can_be_disabled() {
    let dir = make_temp_dir("r1_p1_6");
    let path = dir.join("note_md.kdbx");

    let mut db = Database::new();
    {
        let mut root = db.root_mut();
        let mut e = root.add_entry();
        e.set_unprotected("Title", "MD Note");
        e.set_unprotected("Notes", "# Heading");
        e.set_unprotected("MonicaItemType", "NOTE");
        e.set_protected("MonicaItemData", r##"{"content":"# Heading","isMarkdown":true}"##);
    }
    save_raw_db(&db, &path, "pw");

    let token = CancelToken::new();
    let handle = open_kdbx_from_path(&path.to_string_lossy(), Zeroizing::new(b"pw".to_vec()), None, &token)
        .expect("open");
    let entry = handle.list_entries(None, None, None, false).expect("list").pop().expect("entry");

    // Disable markdown explicitly via VETRA_NOTE_FORMAT = "plain"
    let mut draft = base_draft(&entry.group_uuid, EntryKind::SecureNote, "MD Note");
    draft.notes = "Plain body".to_owned();
    draft.plain_custom_fields.insert("VETRA_NOTE_FORMAT".to_owned(), "plain".to_owned());
    handle.update_entry(entry.uuid.clone(), draft).expect("update plain");
    handle.encode_kdbx_to_path(&path.to_string_lossy(), &token).expect("save plain");

    let raw1 = open_raw_db(&path, "pw");
    let j1: serde_json::Value = serde_json::from_str(
        raw1.iter_all_entries().next().unwrap().get("MonicaItemData").unwrap(),
    ).unwrap();
    assert_eq!(j1["isMarkdown"], false);

    // Re-enable markdown via VETRA_NOTE_FORMAT = "markdown"
    let mut draft2 = base_draft(&entry.group_uuid, EntryKind::SecureNote, "MD Note");
    draft2.notes = "**Bold**".to_owned();
    draft2.plain_custom_fields.insert("VETRA_NOTE_FORMAT".to_owned(), "markdown".to_owned());
    handle.update_entry(entry.uuid, draft2).expect("update md");
    handle.encode_kdbx_to_path(&path.to_string_lossy(), &token).expect("save md");

    let raw2 = open_raw_db(&path, "pw");
    let j2: serde_json::Value = serde_json::from_str(
        raw2.iter_all_entries().next().unwrap().get("MonicaItemData").unwrap(),
    ).unwrap();
    assert_eq!(j2["isMarkdown"], true);

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn round1_p2_2_kdbx3_writable_and_reports_is_legacy_kdbx3() {
    let dir = make_temp_dir("r1_p2_2");
    let path = dir.join("legacy.kdbx");
    let mut cfg = keepass::config::DatabaseConfig::default();
    cfg.version = keepass::config::DatabaseVersion::KDB3(1);
    cfg.kdf_config = KdfConfig::Aes { rounds: 100 };
    cfg.inner_cipher_config = keepass::config::InnerCipherConfig::Salsa20;
    let mut db = Database::with_config(cfg);
    {
        let mut root = db.root_mut();
        let mut e = root.add_entry();
        e.set_unprotected("Title", "Legacy Entry");
    }
    save_raw_db(&db, &path, "pw");

    let token = CancelToken::new();
    let handle = open_kdbx_from_path(&path.to_string_lossy(), Zeroizing::new(b"pw".to_vec()), None, &token)
        .expect("open kdbx3");
    assert!(!handle.is_read_only_legacy_kdbx3(), "KDBX 3.1 must be writable");
    assert!(handle.is_legacy_kdbx3(), "KDBX 3.1 must still report is_legacy_kdbx3() for upgrade UI");

    let upgraded_path = dir.join("upgraded_v4.kdbx");
    handle
        .upgrade_legacy_kdbx3_to_kdbx4_path(&upgraded_path.to_string_lossy(), KdfPreset::Argon2idBalanced, &token)
        .expect("upgrade");
    handle.commit_kdbx4_upgrade_in_memory().expect("commit");
    assert!(!handle.is_legacy_kdbx3(), "After KDBX 4.1 upgrade commit, is_legacy_kdbx3() must be false");

    let _ = std::fs::remove_dir_all(&dir);
}

type HistorySnapshot = (Uuid, HashMap<String, Value<String>>);


fn read_attachment_bytes(handle: &vetra_core::VaultHandle, entry_uuid: &str, name: &str) -> Vec<u8> {
    use std::os::unix::io::AsRawFd;
    let tmp = std::env::temp_dir().join(format!("vetra_att_{}.bin", Uuid::new_v4()));
    let file = std::fs::OpenOptions::new()
        .create(true)
        .truncate(true)
        .read(true)
        .write(true)
        .open(&tmp)
        .expect("create temp att file");
    handle
        .read_attachment_to_fd(entry_uuid.to_owned(), name.to_owned(), file.as_raw_fd())
        .expect("read attachment to fd");
    drop(file);
    let data = std::fs::read(&tmp).expect("read temp att");
    let _ = std::fs::remove_file(&tmp);
    data
}

fn fixtures_dir() -> PathBuf {
    Path::new(env!("CARGO_MANIFEST_DIR")).join("tests/fixtures")
}

#[test]
fn m1_t4_monica_kdbx31_subsecond_and_attachments_roundtrip() {
    let fixture = fixtures_dir().join("monica_kdbx31_subsecond_attachments.kdbx");
    let header = inspect_kdbx_header(&fixture.to_string_lossy()).expect("inspect kdbx31 header");
    assert_eq!(header.format_major, 3);
    assert_eq!(header.format_minor, 1);

    let token = CancelToken::new();
    let pw = b"monica-kdbx31-fixture".to_vec();
    let handle = open_kdbx_from_path(&fixture.to_string_lossy(), Zeroizing::new(pw.clone()), None, &token)
        .expect("open monica kdbx 3.1 fixture");
    assert!(!handle.is_read_only_legacy_kdbx3());
    assert!(handle.is_legacy_kdbx3());

    let entries = handle.list_entries(None, None, None, false).expect("list entries");
    assert_eq!(entries.len(), 2);
    let primary = entries.iter().find(|e| e.title == "Monica 3.1 Primary").expect("primary entry");
    let secondary = entries
        .iter()
        .find(|e| e.title == "Monica 3.1 Shared Attachment")
        .expect("secondary entry");

    let primary_pw = handle
        .reveal_secret_utf8(primary.uuid.clone(), SecretFieldKey::Password, None)
        .expect("primary password");
    assert_eq!(primary_pw.as_slice(), b"Kdbx31!Salsa20#Pass1");
    let secondary_pw = handle
        .reveal_secret_utf8(secondary.uuid.clone(), SecretFieldKey::Password, None)
        .expect("secondary password");
    assert_eq!(secondary_pw.as_slice(), b"Kdbx31!Salsa20#Pass2");

    let receipt = read_attachment_bytes(&handle, &primary.uuid, "receipt.bin");
    assert_eq!(receipt.as_slice(), b"monica-kdbx31-nonempty-attachment-payload");
    let empty_att = read_attachment_bytes(&handle, &primary.uuid, "empty.txt");
    assert!(empty_att.is_empty(), "0-byte attachment must decode as empty slice");
    let shared_a = read_attachment_bytes(&handle, &primary.uuid, "shared_a.bin");
    let shared_b = read_attachment_bytes(&handle, &secondary.uuid, "shared_b.bin");
    assert_eq!(shared_a.as_slice(), b"shared-payload-across-two-entries-v31");
    assert_eq!(shared_a, shared_b);

    // Edit and save in-place as KDBX 3.1
    let detail = handle.get_entry_detail(primary.uuid.clone()).expect("primary detail");
    let mut draft = base_draft(&detail.summary.group_uuid, detail.summary.kind, "Monica 3.1 Primary Edited");
    draft.username = detail.username.clone();
    draft.notes = "Roundtrip verified on KDBX 3.1".to_owned();
    handle.update_entry(primary.uuid.clone(), draft).expect("update primary");

    let dir = make_temp_dir("m1_t4_kdbx31");
    let out_path = dir.join("roundtrip_v31.kdbx");
    handle
        .encode_kdbx_to_path(&out_path.to_string_lossy(), &token)
        .expect("save kdbx31 in place");

    let out_header = inspect_kdbx_header(&out_path.to_string_lossy()).expect("re-inspect header");
    assert_eq!(out_header.format_major, 3);
    assert_eq!(out_header.format_minor, 1);

    // Reopen via Vetra and verify all attachments + protected fields survived
    let reopened = open_kdbx_from_path(&out_path.to_string_lossy(), Zeroizing::new(pw), None, &token)
        .expect("reopen saved kdbx31");
    assert_eq!(
        reopened
            .reveal_secret_utf8(primary.uuid.clone(), SecretFieldKey::Password, None)
            .expect("reopened pw")
            .as_slice(),
        b"Kdbx31!Salsa20#Pass1"
    );
    assert_eq!(
        read_attachment_bytes(&reopened, &primary.uuid, "receipt.bin").as_slice(),
        b"monica-kdbx31-nonempty-attachment-payload"
    );
    assert!(read_attachment_bytes(&reopened, &primary.uuid, "empty.txt").is_empty());
    assert_eq!(
        read_attachment_bytes(&reopened, &secondary.uuid, "shared_b.bin").as_slice(),
        b"shared-payload-across-two-entries-v31"
    );

    // Also verify raw keepass-rs reopen preserves protected MonicaItemData
    let raw = open_raw_db(&out_path, "monica-kdbx31-fixture");
    let raw_primary = raw
        .iter_all_entries()
        .find(|e| e.get_title() == Some("Monica 3.1 Primary Edited"))
        .expect("raw primary");
    assert!(matches!(raw_primary.fields.get("Password"), Some(Value::Protected(_))));
    assert!(matches!(raw_primary.fields.get("MonicaItemData"), Some(Value::Protected(_))));

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn m1_t4_monica_kdx04_password_and_combined_keyfile_roundtrip() {
    let dir = make_temp_dir("m1_t4_kdx04");
    let token = CancelToken::new();

    // 1. Password-only fixture
    let pw_fixture = fixtures_dir().join("monica_kdx04_password.kdbx");
    let h_pw = open_kdbx_from_path(
        &pw_fixture.to_string_lossy(),
        Zeroizing::new(b"kdx02-password-fixture".to_vec()),
        None,
        &token,
    )
    .expect("open monica kdx04 password fixture");
    let orig_pw_count = h_pw.list_entries(None, None, None, false).expect("list").len();
    let root_gid = h_pw.list_groups().expect("groups")[0].uuid.clone();
    h_pw.create_entry(base_draft(&root_gid, EntryKind::Login, "Vetra KDX04 Added"))
        .expect("create entry");
    let out_pw = dir.join("kdx04_pw_out.kdbx");
    h_pw.encode_kdbx_to_path(&out_pw.to_string_lossy(), &token)
        .expect("save kdx04 pw");

    let raw_pw = open_raw_db(&out_pw, "kdx02-password-fixture");
    assert_eq!(raw_pw.iter_all_entries().count(), orig_pw_count + 1);

    // 2. Combined password + keyfile XML fixture
    let comb_fixture = fixtures_dir().join("monica_kdx04_combined.kdbx");
    let keyfile_bytes = std::fs::read(fixtures_dir().join("monica_kdx04_keyfile.xml"))
        .expect("read monica_kdx04_keyfile.xml");
    let h_comb = open_kdbx_from_path(
        &comb_fixture.to_string_lossy(),
        Zeroizing::new(b"kdx02-combined-passphrase".to_vec()),
        Some(Zeroizing::new(keyfile_bytes.clone())),
        &token,
    )
    .expect("open monica kdx04 combined fixture");
    let orig_comb_count = h_comb.list_entries(None, None, None, false).expect("list").len();
    let comb_root = h_comb.list_groups().expect("groups")[0].uuid.clone();
    h_comb
        .create_entry(base_draft(&comb_root, EntryKind::Login, "Vetra KDX04 Combined Added"))
        .expect("create combined entry");
    let out_comb = dir.join("kdx04_comb_out.kdbx");
    h_comb
        .encode_kdbx_to_path(&out_comb.to_string_lossy(), &token)
        .expect("save kdx04 combined");

    // Wrong (password-only) must fail
    assert!(
        open_kdbx_from_path(
            &out_comb.to_string_lossy(),
            Zeroizing::new(b"kdx02-combined-passphrase".to_vec()),
            None,
            &token,
        )
        .is_err()
    );
    // Correct (password + keyfile) succeeds
    let h_comb_reopen = open_kdbx_from_path(
        &out_comb.to_string_lossy(),
        Zeroizing::new(b"kdx02-combined-passphrase".to_vec()),
        Some(Zeroizing::new(keyfile_bytes)),
        &token,
    )
    .expect("reopen combined");
    assert_eq!(
        h_comb_reopen.list_entries(None, None, None, false).expect("list").len(),
        orig_comb_count + 1
    );

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn m1_t4_monica_task04c_history_mismatched_uuid_roundtrip() {
    let dir = make_temp_dir("m1_t4_task04c");
    let token = CancelToken::new();
    let fixtures = [
        ("monica_task04c_argon2id_64m.kdbx", "task04c_argon2id_out.kdbx"),
        ("monica_task04c_argon2d_secret_ad.kdbx", "task04c_argon2d_out.kdbx"),
    ];

    for (fixture_name, out_name) in fixtures {
        let fixture_path = fixtures_dir().join(fixture_name);

        // 1. Inspect raw original KDBX to snapshot every parent entry's history UUIDs & full fields
        let orig_raw = open_raw_db(&fixture_path, "task04c-password");
        let orig_entry_count = orig_raw.iter_all_entries().count();
        let mut orig_histories: HashMap<Uuid, Vec<HistorySnapshot>> = HashMap::new();
        let mut orig_mismatched_uuid_count = 0usize;

        for entry in orig_raw.iter_all_entries() {
            let parent_uuid = entry.id().uuid();
            let mut snapshots = Vec::new();
            if let Some(history) = &entry.history {
                for hist in history.get_entries() {
                    let hist_uuid = hist.id().uuid();
                    if hist_uuid != parent_uuid {
                        orig_mismatched_uuid_count += 1;
                    }
                    snapshots.push((hist_uuid, hist.fields.clone()));
                }
            }
            orig_histories.insert(parent_uuid, snapshots);
        }
        assert!(
            orig_mismatched_uuid_count > 0,
            "{fixture_name}: expected at least one historical snapshot with UUID != parent UUID"
        );

        // 2. Open with Vetra, mutate (add a new entry), and save back
        let handle = open_kdbx_from_path(
            &fixture_path.to_string_lossy(),
            Zeroizing::new(b"task04c-password".to_vec()),
            None,
            &token,
        )
        .unwrap_or_else(|e| panic!("open {fixture_name} failed: {e}"));

        let entries = handle.list_entries(None, None, None, false).expect("list entries");
        assert!(
            entries.iter().any(|e| e.title.contains("TASK-04C")),
            "{fixture_name}: expected TASK-04C interop marker entry"
        );
        let root_gid = handle.list_groups().expect("groups")[0].uuid.clone();
        handle
            .create_entry(base_draft(&root_gid, EntryKind::Login, "Vetra Task04C Roundtrip"))
            .expect("create entry");

        let out_path = dir.join(out_name);
        handle
            .encode_kdbx_to_path(&out_path.to_string_lossy(), &token)
            .expect("encode task04c");

        // 3. Re-parse raw KDBX and assert zero corruption on entries, unknown fields, and history snapshots
        let reopened_raw = open_raw_db(&out_path, "task04c-password");
        assert_eq!(
            reopened_raw.iter_all_entries().count(),
            orig_entry_count + 1,
            "{fixture_name}: entry count mismatch after roundtrip"
        );

        let mut preserved_unknown_field = false;
        let mut checked_mismatched_uuid_count = 0usize;

        for (parent_uuid, expected_snapshots) in &orig_histories {
            let reopened_entry = reopened_raw
                .iter_all_entries()
                .find(|e| e.id().uuid() == *parent_uuid)
                .unwrap_or_else(|| panic!("{fixture_name}: missing parent entry {parent_uuid}"));
            if reopened_entry.get("External Unknown Field").is_some() {
                preserved_unknown_field = true;
            }
            let actual_snapshots: Vec<HistorySnapshot> = reopened_entry
                .history
                .as_ref()
                .map(|h| h.get_entries().iter().map(|he| (he.id().uuid(), he.fields.clone())).collect())
                .unwrap_or_default();
            assert_eq!(
                actual_snapshots.len(),
                expected_snapshots.len(),
                "{fixture_name}: history snapshot count changed for {parent_uuid}"
            );
            for (idx, ((actual_uuid, actual_fields), (expected_uuid, expected_fields))) in
                actual_snapshots.iter().zip(expected_snapshots.iter()).enumerate()
            {
                assert_eq!(
                    actual_uuid, expected_uuid,
                    "{fixture_name}: history[{idx}] UUID altered for parent {parent_uuid}"
                );
                if actual_uuid != parent_uuid {
                    checked_mismatched_uuid_count += 1;
                }
                assert_eq!(
                    actual_fields, expected_fields,
                    "{fixture_name}: history[{idx}] fields altered for parent {parent_uuid}"
                );
            }
        }
        assert_eq!(checked_mismatched_uuid_count, orig_mismatched_uuid_count);
        assert!(
            preserved_unknown_field,
            "{fixture_name}: External Unknown Field must survive Vetra roundtrip"
        );
    }

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn m1_t4_master_password_raw_utf8_no_silent_nfc_matches_monica_kdbx() {
    let dir = make_temp_dir("m1_t4_utf8_nfc");
    let token = CancelToken::new();

    // Pairs that would collide if silent NFC normalization were applied;
    // Monica KDBX (kotpass EncryptedValue.fromString) passes raw UTF-8 bytes without NFC.
    let pairs = [
        ("latin", "cafe\u{0301}", "caf\u{00e9}"),
        ("hangul", "\u{1112}\u{1161}\u{11AB}", "\u{D55C}"),
        ("cjk_compat", "\u{FA0E}", "\u{580D}"),
    ];

    for (label, nfd_or_compat, nfc_canonical) in pairs {
        assert_ne!(nfd_or_compat.as_bytes(), nfc_canonical.as_bytes());

        let path_a = dir.join(format!("{label}_a.kdbx"));
        let _h_a = create_empty_kdbx_to_path(
            &path_a.to_string_lossy(),
            "UTF8-A",
            Zeroizing::new(nfd_or_compat.as_bytes().to_vec()),
            None,
            KdfPreset::Argon2idBalanced,
            &token,
        )
        .expect("create vault A");

        assert!(
            verify_kdbx_password_from_path(
                &path_a.to_string_lossy(),
                Zeroizing::new(nfd_or_compat.as_bytes().to_vec()),
                None,
                &token,
            )
            .expect("verify exact A")
        );
        assert!(
            !verify_kdbx_password_from_path(
                &path_a.to_string_lossy(),
                Zeroizing::new(nfc_canonical.as_bytes().to_vec()),
                None,
                &token,
            )
            .expect("verify distinct B")
        );

        let path_b = dir.join(format!("{label}_b.kdbx"));
        let _h_b = create_empty_kdbx_to_path(
            &path_b.to_string_lossy(),
            "UTF8-B",
            Zeroizing::new(nfc_canonical.as_bytes().to_vec()),
            None,
            KdfPreset::Argon2idBalanced,
            &token,
        )
        .expect("create vault B");

        assert!(
            verify_kdbx_password_from_path(
                &path_b.to_string_lossy(),
                Zeroizing::new(nfc_canonical.as_bytes().to_vec()),
                None,
                &token,
            )
            .expect("verify exact B")
        );
        assert!(
            !verify_kdbx_password_from_path(
                &path_b.to_string_lossy(),
                Zeroizing::new(nfd_or_compat.as_bytes().to_vec()),
                None,
                &token,
            )
            .expect("verify distinct A")
        );
    }

    // Chinese + Emoji ZWJ multi-codepoint master password bidirectional roundtrip
    let complex_pw = "中文主密码👨‍👩‍👧‍👦👍🏽🔐Vetra";
    let zwj_path = dir.join("zwj_unicode.kdbx");
    let h_zwj = create_empty_kdbx_to_path(
        &zwj_path.to_string_lossy(),
        "Unicode Vault",
        Zeroizing::new(complex_pw.as_bytes().to_vec()),
        None,
        KdfPreset::Argon2idBalanced,
        &token,
    )
    .expect("create unicode vault");
    let gid = h_zwj.list_groups().expect("groups")[0].uuid.clone();
    h_zwj
        .create_entry(base_draft(&gid, EntryKind::Login, "Unicode Entry"))
        .expect("add entry");
    h_zwj
        .encode_kdbx_to_path(&zwj_path.to_string_lossy(), &token)
        .expect("save unicode vault");

    let raw_zwj = open_raw_db(&zwj_path, complex_pw);
    assert_eq!(raw_zwj.iter_all_entries().count(), 1);
    let reopened_zwj = open_kdbx_from_path(
        &zwj_path.to_string_lossy(),
        Zeroizing::new(complex_pw.as_bytes().to_vec()),
        None,
        &token,
    )
    .expect("reopen unicode vault");
    assert_eq!(reopened_zwj.list_entries(None, None, None, false).expect("list").len(), 1);

    let _ = std::fs::remove_dir_all(&dir);
}


#[test]
fn m2_t1_login_with_card_number_stays_login_and_card_expiry_roundtrip() {
    let dir = make_temp_dir("m2_t1");
    let path = dir.join("login_and_card.kdbx");
    let mut db = Database::new();
    let login_uuid: String;
    let card_uuid: String;
    {
        let mut root = db.root_mut();
        // Login entry that happens to carry Card Number (e.g. Monica login with linked card)
        let mut login = root.add_entry();
        login.set_unprotected("Title", "Bank Web Login");
        login.set_unprotected("UserName", "bob");
        login.set_protected("Password", "LoginP@ss");
        login.set_unprotected("URL", "https://bank.example.com");
        login.set_protected("Card Number", "4111 2222 3333 4444");
        login_uuid = login.id().uuid().to_string();

        // Real Monica BankCard with only "Card Expiry" (no Expiry Month / Expiry Year)
        let mut card = root.add_entry();
        card.set_unprotected("Title", "Corporate Card");
        card.set_unprotected("MonicaItemType", "BANK_CARD");
        card.set_protected("Card Number", "5500 1111 2222 3333");
        card.set_unprotected("Card Expiry", "11/2029");
        card_uuid = card.id().uuid().to_string();
    }
    save_raw_db(&db, &path, "pw");

    let token = CancelToken::new();
    let handle = open_kdbx_from_path(&path.to_string_lossy(), Zeroizing::new(b"pw".to_vec()), None, &token)
        .expect("open");

    // 1. Login with Card Number must NOT be hijacked as BankCard
    let login_detail = handle.get_entry_detail(login_uuid.clone()).expect("login detail");
    assert_eq!(login_detail.summary.kind, EntryKind::Login);

    let mut login_draft = base_draft(&login_detail.summary.group_uuid, login_detail.summary.kind, "Bank Web Login");
    login_draft.username = "bob".to_owned();
    login_draft.urls = vec!["https://bank.example.com".to_owned()];
    login_draft.notes = "Updated login note".to_owned();
    handle.update_entry(login_uuid.clone(), login_draft).expect("update login");

    // 2. BankCard reads "Card Expiry" and writes back Expiry Month + Expiry Year + Card Expiry
    let card_detail = handle.get_entry_detail(card_uuid.clone()).expect("card detail");
    assert_eq!(card_detail.summary.kind, EntryKind::BankCard);
    assert!(
        card_detail
            .custom_fields
            .iter()
            .any(|f| f.key == "CardExpiry" && f.plain_value.as_deref() == Some("11/2029"))
    );

    let mut card_draft = base_draft(&card_detail.summary.group_uuid, EntryKind::BankCard, "Corporate Card");
    card_draft.plain_custom_fields.insert("CardExpiry".to_owned(), "03.31".to_owned());
    handle.update_entry(card_uuid.clone(), card_draft).expect("update card");

    handle.encode_kdbx_to_path(&path.to_string_lossy(), &token).expect("save");
    let reopened = open_raw_db(&path, "pw");

    let raw_login = reopened
        .iter_all_entries()
        .find(|e| e.id().uuid().to_string() == login_uuid)
        .expect("raw login");
    assert_eq!(raw_login.get("MonicaItemType"), None);
    assert_eq!(raw_login.get("Card Number"), Some("4111 2222 3333 4444"));

    let raw_card = reopened
        .iter_all_entries()
        .find(|e| e.id().uuid().to_string() == card_uuid)
        .expect("raw card");
    assert_eq!(raw_card.get("MonicaItemType"), Some("BANK_CARD"));
    assert_eq!(raw_card.get("Expiry Month"), Some("03"));
    assert_eq!(raw_card.get("Expiry Year"), Some("2031"));
    assert_eq!(raw_card.get("Card Expiry"), Some("03/2031"));

    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn m2_t2_full_fidelity_roundtrip_monica_meta_prf_encrypted_mafile_replicas_urls_refs() {
    let dir = make_temp_dir("m2_t2");
    let path = dir.join("full_fidelity.kdbx");
    let mut db = Database::new();
    let login_uuid: String;
    let steam_uuid: String;
    let encrypted_mafile_bytes = br#"{"encrypted":true,"iv":"YWJjZGVmMTIzNDU2","salt":"c2FsdDEyMzQ=","data":"Y2lwaGVydGV4dA=="}"#.to_vec();
    {
        let mut root = db.root_mut();
        let mut e = root.add_entry();
        e.set_unprotected("Title", "Complex Login");
        e.set_protected("UserName", "{REF:U@I:00112233445566778899AABBCCDDEEFF}");
        e.set_protected("Password", "{REF:P@I:00112233445566778899AABBCCDDEEFF}");
        e.set_unprotected("URL", "https://a.example.com\nhttps://b.example.com");
        e.set_unprotected("URL_1", "https://c.example.com");
        e.set_unprotected("KPEX_PASSKEY_PRF_ENABLED", "1");
        e.set_protected("KPEX_PASSKEY_PRF_SECRET", "00112233445566778899aabbccddeeff");
        e.set_unprotected("monica_custom_plain", "keep-plain");
        e.set_protected("monica_custom_secret", "keep-secret");
        e.set_unprotected("_etm_nested", "replica-v1");
        login_uuid = e.id().uuid().to_string();

        let mut s = root.add_entry();
        s.set_unprotected("Title", "Encrypted Steam");
        s.set_unprotected("MonicaLoginType", "STEAM_MAFILE");
        s.set_unprotected("Monica.Type", "steam_mafile_v1");
        s.set_protected("VETRA_STEAM_SHARED_SECRET", "cnOgv/KdpLoP6Nbh0GMkXkPXALQ=");
        s.add_attachment("encrypted.maFile", Value::protected(encrypted_mafile_bytes.clone()));
        steam_uuid = s.id().uuid().to_string();
    }
    save_raw_db(&db, &path, "pw");

    let token = CancelToken::new();
    let handle = open_kdbx_from_path(&path.to_string_lossy(), Zeroizing::new(b"pw".to_vec()), None, &token)
        .expect("open");

    // Edit only Notes on complex login; unchanged UserName/URL/PRF/Monica keys must remain intact
    let detail = handle.get_entry_detail(login_uuid.clone()).expect("detail");
    let mut draft = base_draft(&detail.summary.group_uuid, detail.summary.kind, "Complex Login");
    draft.username = detail.username.clone();
    draft.urls = detail.summary.urls.clone();
    draft.notes = "Touched notes only".to_owned();
    handle.update_entry(login_uuid.clone(), draft).expect("update login");

    // Updating Steam tokens must NOT clobber encrypted .maFile attachment
    handle
        .update_steam_session_tokens(
            steam_uuid.clone(),
            SteamTokenPatch::Set(Zeroizing::new(b"new-access".to_vec())),
            SteamTokenPatch::Keep,
        )
        .expect("update steam tokens");

    handle.encode_kdbx_to_path(&path.to_string_lossy(), &token).expect("save");
    let reopened = open_raw_db(&path, "pw");

    let raw_login = reopened
        .iter_all_entries()
        .find(|e| e.id().uuid().to_string() == login_uuid)
        .expect("raw login");
    assert!(matches!(raw_login.fields.get("UserName"), Some(Value::Protected(_))));
    assert_eq!(raw_login.get("URL"), Some("https://a.example.com\nhttps://b.example.com"));
    assert_eq!(raw_login.get("URL_1"), Some("https://c.example.com"));
    assert_eq!(raw_login.get("KPEX_PASSKEY_PRF_ENABLED"), Some("1"));
    assert_eq!(raw_login.get("KPEX_PASSKEY_PRF_SECRET"), Some("00112233445566778899aabbccddeeff"));
    assert_eq!(raw_login.get("monica_custom_plain"), Some("keep-plain"));
    assert_eq!(raw_login.get("monica_custom_secret"), Some("keep-secret"));
    assert_eq!(raw_login.get("_etm_nested"), Some("replica-v1"));

    let raw_steam = reopened
        .iter_all_entries()
        .find(|e| e.id().uuid().to_string() == steam_uuid)
        .expect("raw steam");
    let (_, att) = raw_steam
        .attachments_named()
        .find(|(n, _)| *n == "encrypted.maFile")
        .expect("encrypted.maFile");
    assert_eq!(att.data.get(), encrypted_mafile_bytes.as_slice());

    let _ = std::fs::remove_dir_all(&dir);
}


#[test]
fn m2_p1_1_deleting_plain_custom_field_succeeds_with_preserve_unlisted_protected() {
    let dir = make_temp_dir("m2_p1_1");
    let path = dir.join("delete_plain_custom.kdbx");
    let mut db = Database::new();
    let entry_uuid: String;
    {
        let mut root = db.root_mut();
        let mut e = root.add_entry();
        e.set_unprotected("Title", "Custom Field Delete Test");
        e.set_unprotected("UserName", "alice");
        e.set_protected("Password", "S3cret!");
        e.set_unprotected("UserPlainKeep", "keep-me");
        e.set_unprotected("UserPlainDelete", "delete-me");
        e.set_protected("UserSecretKeep", "secret-val");
        e.set_unprotected("MonicaLocalId", "99");
        e.set_unprotected("monica_hidden_plain", "keep-monica-plain");
        e.set_unprotected("App Package Name", "com.example.keep");
        entry_uuid = e.id().uuid().to_string();
    }
    save_raw_db(&db, &path, "pw");

    let token = CancelToken::new();
    let handle = open_kdbx_from_path(&path.to_string_lossy(), Zeroizing::new(b"pw".to_vec()), None, &token)
        .expect("open");
    let detail = handle.get_entry_detail(entry_uuid.clone()).expect("detail");

    // Android edit form default: preserve_unlisted_protected_fields = true,
    // user keeps UserPlainKeep and deletes UserPlainDelete.
    let mut draft = base_draft(&detail.summary.group_uuid, EntryKind::Login, "Custom Field Delete Test");
    draft.username = "alice".to_owned();
    draft.preserve_unlisted_protected_fields = true;
    draft.plain_custom_fields.insert("UserPlainKeep".to_owned(), "keep-me".to_owned());
    handle.update_entry(entry_uuid.clone(), draft).expect("update");
    handle.encode_kdbx_to_path(&path.to_string_lossy(), &token).expect("save");

    let reopened = open_raw_db(&path, "pw");
    let e = reopened
        .iter_all_entries()
        .find(|e| e.id().uuid().to_string() == entry_uuid)
        .expect("entry");
    assert_eq!(e.get("UserPlainDelete"), None, "deleted plain custom field must be removed");
    assert_eq!(e.get("UserPlainKeep"), Some("keep-me"));
    assert_eq!(e.get("UserSecretKeep"), Some("secret-val"));
    assert!(matches!(e.fields.get("UserSecretKeep"), Some(Value::Protected(_))));
    assert_eq!(e.get("MonicaLocalId"), Some("99"));
    assert_eq!(e.get("monica_hidden_plain"), Some("keep-monica-plain"));
    assert_eq!(e.get("App Package Name"), Some("com.example.keep"));

    let _ = std::fs::remove_dir_all(&dir);
}
