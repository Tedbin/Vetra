use std::collections::HashMap;
use std::path::PathBuf;

use keepass::{Database, DatabaseKey};
use uuid::Uuid;
use vetra_core::{CancelToken, EntryDraft, EntryKind, open_kdbx_from_path};
use zeroize::Zeroizing;

fn make_temp_path(tag: &str) -> Result<PathBuf, Box<dyn std::error::Error>> {
    let dir = std::env::temp_dir().join(format!("vetra_rc2_1c_{tag}_{}", Uuid::new_v4()));
    std::fs::create_dir_all(&dir)?;
    Ok(dir.join("vault.kdbx"))
}

fn save_raw_db(
    db: &Database,
    path: &PathBuf,
    password: &str,
) -> Result<(), Box<dyn std::error::Error>> {
    let key = DatabaseKey::new().with_password(password);
    let mut file = std::fs::File::create(path)?;
    db.save(&mut file, key)?;
    Ok(())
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
fn health_audit_recognizes_all_four_2fa_paths() -> Result<(), Box<dyn std::error::Error>> {
    let path = make_temp_path("2fa_paths")?;
    let mut db = Database::new();

    let login_own_otp;
    let login_timeotp;
    let login_standalone_totp;
    let login_standalone_steam;
    let login_kpex_passkey;
    let login_monica_passkey;
    let login_no_2fa;

    {
        let mut root = db.root_mut();

        {
            let mut e = root.add_entry();
            login_own_otp = e.id().uuid().to_string();
            e.set_unprotected("Title", "Own OTP Login");
            e.set_unprotected("UserName", "alice@own.dev");
            e.set_protected("Password", "StrongPass!987654321");
            e.set_unprotected("URL", "https://own.dev");
            e.set_protected(
                "otp",
                "otpauth://totp/Own:alice@own.dev?secret=JBSWY3DPEHPK3PXP&issuer=Own",
            );
        }

        {
            let mut e = root.add_entry();
            login_timeotp = e.id().uuid().to_string();
            e.set_unprotected("Title", "KeePass2 TimeOtp");
            e.set_unprotected("UserName", "bob@kp2.dev");
            e.set_protected("Password", "StrongPass!234567890");
            e.set_unprotected("URL", "https://kp2.dev");
            e.set_protected("TimeOtp-Secret-Base32", "JBSWY3DPEHPK3PXP");
        }

        {
            let mut e = root.add_entry();
            login_standalone_totp = e.id().uuid().to_string();
            e.set_unprotected("Title", "GitHub Account");
            e.set_unprotected("UserName", "octocat");
            e.set_protected("Password", "StrongPass!345678901");
            e.set_unprotected("URL", "https://login.github.com/session");
        }
        {
            let mut e = root.add_entry();
            e.set_unprotected("Title", "GitHub");
            e.set_unprotected("UserName", "octocat");
            e.set_unprotected("URL", "https://github.com");
            e.set_protected(
                "otp",
                "otpauth://totp/GitHub:octocat?secret=JBSWY3DPEHPK3PXP&issuer=GitHub",
            );
        }

        {
            let mut e = root.add_entry();
            login_standalone_steam = e.id().uuid().to_string();
            e.set_unprotected("Title", "Steam Store");
            e.set_unprotected("UserName", "gaben_test");
            e.set_protected("Password", "StrongPass!456789012");
            e.set_unprotected("URL", "https://store.steampowered.com");
        }
        {
            let mut e = root.add_entry();
            e.set_unprotected("Title", "Steam Guard");
            e.set_unprotected("UserName", "gaben_test");
            e.set_protected("VETRA_STEAM_SHARED_SECRET", "c2VjcmV0X3N0ZWFtX2tleQ==");
            e.set_unprotected("VETRA_STEAM_ACCOUNT_NAME", "gaben_test");
        }

        {
            let mut e = root.add_entry();
            login_kpex_passkey = e.id().uuid().to_string();
            e.set_unprotected("Title", "Google Login");
            e.set_unprotected("UserName", "carol@gmail.com");
            e.set_protected("Password", "StrongPass!567890123");
            e.set_unprotected("URL", "https://accounts.google.com");
        }
        {
            let mut e = root.add_entry();
            e.set_unprotected("Title", "Google Passkey");
            e.set_protected("KPEX_PASSKEY_CREDENTIAL_ID", "cred_google_123");
            e.set_unprotected("KPEX_PASSKEY_RELYING_PARTY", "google.com");
            e.set_unprotected("KPEX_PASSKEY_USERNAME", "carol@gmail.com");
        }

        {
            let mut e = root.add_entry();
            login_monica_passkey = e.id().uuid().to_string();
            e.set_unprotected("Title", "Dropbox Login");
            e.set_unprotected("UserName", "dave@dropbox.test");
            e.set_protected("Password", "StrongPass!678901234");
            e.set_unprotected("URL", "https://www.dropbox.com/login");
        }
        {
            let mut e = root.add_entry();
            e.set_unprotected("Title", "Dropbox Passkey");
            e.set_unprotected("MonicaPasskeyRpId", "dropbox.com");
            e.set_protected("MonicaPasskeyCredentialId", "cred_dropbox_1");
        }

        {
            let mut e = root.add_entry();
            login_no_2fa = e.id().uuid().to_string();
            e.set_unprotected("Title", "Plain Site");
            e.set_unprotected("UserName", "eve");
            e.set_protected("Password", "StrongPass!789012345");
            e.set_unprotected("URL", "https://plain.example.org");
        }
    }

    save_raw_db(&db, &path, "master")?;
    let session = open_kdbx_from_path(
        &path.to_string_lossy(),
        Zeroizing::new(b"master".to_vec()),
        None,
        &CancelToken::new(),
    )?;
    let report = session.audit_vault_health(1_775_000_000, 180, 30)?;

    assert!(!report.missing_2fa_uuids.contains(&login_own_otp));
    assert!(!report.missing_2fa_uuids.contains(&login_timeotp));
    assert!(!report.missing_2fa_uuids.contains(&login_standalone_totp));
    assert!(!report.missing_2fa_uuids.contains(&login_standalone_steam));
    assert!(!report.missing_2fa_uuids.contains(&login_kpex_passkey));
    assert!(!report.missing_2fa_uuids.contains(&login_monica_passkey));
    assert_eq!(report.missing_2fa_uuids, vec![login_no_2fa]);
    Ok(())
}

#[test]
fn health_audit_exempts_private_local_http_and_ignore_marker()
-> Result<(), Box<dyn std::error::Error>> {
    let path = make_temp_path("http_exempt")?;
    let mut db = Database::new();

    let public_http_uuid;
    let ignored_http_uuid;
    let mut exempt_uuids = Vec::new();

    {
        let mut root = db.root_mut();
        for (idx, url) in [
            "http://10.0.0.1/admin",
            "http://172.16.10.5:8080/login",
            "http://192.168.1.1",
            "http://localhost:3000",
            "http://127.0.0.1:8000",
            "http://[::1]:8443/panel",
            "http://nas.local:5000",
        ]
        .iter()
        .enumerate()
        {
            let mut e = root.add_entry();
            exempt_uuids.push(e.id().uuid().to_string());
            e.set_unprotected("Title", format!("LAN {idx}"));
            e.set_unprotected("UserName", "admin");
            e.set_protected("Password", format!("StrongPass!Lan{idx}9988"));
            e.set_unprotected("URL", *url);
        }

        {
            let mut e = root.add_entry();
            ignored_http_uuid = e.id().uuid().to_string();
            e.set_unprotected("Title", "Ignored Legacy HTTP");
            e.set_unprotected("UserName", "legacy");
            e.set_protected("Password", "StrongPass!Ignored9988");
            e.set_unprotected("URL", "http://legacy-ignored.example.com");
            e.set_unprotected("VETRA_AUDIT_IGNORE_HTTP", "1");
        }

        {
            let mut e = root.add_entry();
            public_http_uuid = e.id().uuid().to_string();
            e.set_unprotected("Title", "Public Insecure HTTP");
            e.set_unprotected("UserName", "user");
            e.set_protected("Password", "StrongPass!Public9988");
            e.set_unprotected("URL", "http://insecure.example.com/login");
        }
    }

    save_raw_db(&db, &path, "master")?;
    let session = open_kdbx_from_path(
        &path.to_string_lossy(),
        Zeroizing::new(b"master".to_vec()),
        None,
        &CancelToken::new(),
    )?;
    let report = session.audit_vault_health(1_775_000_000, 180, 30)?;

    for uuid in &exempt_uuids {
        assert!(!report.insecure_http_uuids.contains(uuid));
    }
    assert!(!report.insecure_http_uuids.contains(&ignored_http_uuid));
    assert_eq!(report.insecure_http_uuids, vec![public_http_uuid]);
    Ok(())
}

#[test]
fn passkey_2026_timestamp_roundtrips_without_year_regression()
-> Result<(), Box<dyn std::error::Error>> {
    let path = make_temp_path("passkey_2026_ts")?;
    let mut db = Database::new();

    let expected_2026 = chrono::NaiveDate::from_ymd_opt(2026, 6, 15)
        .and_then(|d| d.and_hms_opt(12, 0, 0))
        .ok_or("invalid 2026 date")?;
    let expected_2026_epoch = expected_2026.and_utc().timestamp();

    let passkey_uuid;
    {
        let mut root = db.root_mut();
        let mut e = root.add_entry();
        passkey_uuid = e.id().uuid().to_string();
        e.set_unprotected("Title", "GitHub Passkey");
        e.set_unprotected("UserName", "octocat");
        e.set_unprotected("URL", "https://github.com");
        e.set_protected("KPEX_PASSKEY_CREDENTIAL_ID", "cred_2026_test");
        e.set_unprotected("KPEX_PASSKEY_RELYING_PARTY", "github.com");
        e.set_unprotected("KPEX_PASSKEY_USERNAME", "octocat");
        e.times.creation = Some(expected_2026);
        e.times.last_modification = Some(expected_2026);
    }

    save_raw_db(&db, &path, "master")?;

    let session = open_kdbx_from_path(
        &path.to_string_lossy(),
        Zeroizing::new(b"master".to_vec()),
        None,
        &CancelToken::new(),
    )?;
    let detail_before = session.get_entry_detail(passkey_uuid.clone())?;
    assert_eq!(detail_before.created_at_epoch_sec, expected_2026_epoch);

    let mut draft = base_draft(
        &detail_before.summary.group_uuid,
        EntryKind::Passkey,
        "GitHub Passkey v2",
    );
    draft.username = "octocat".to_owned();
    draft.urls = vec!["https://github.com".to_owned()];
    draft
        .plain_custom_fields
        .insert("KPEX_PASSKEY_RELYING_PARTY".to_owned(), "github.com".to_owned());
    draft
        .plain_custom_fields
        .insert("KPEX_PASSKEY_USERNAME".to_owned(), "octocat".to_owned());
    session.update_entry(passkey_uuid.clone(), draft)?;
    session.encode_kdbx_to_path(&path.to_string_lossy(), &CancelToken::new())?;

    let reopened = open_kdbx_from_path(
        &path.to_string_lossy(),
        Zeroizing::new(b"master".to_vec()),
        None,
        &CancelToken::new(),
    )?;
    let detail_after = reopened.get_entry_detail(passkey_uuid)?;
    assert_eq!(detail_after.created_at_epoch_sec, expected_2026_epoch);
    assert_eq!(detail_after.history_timestamps_epoch_sec.len(), 1);
    let hist_ts = detail_after.history_timestamps_epoch_sec[0];
    assert_eq!(hist_ts, expected_2026_epoch);
    assert!((1_767_225_600..1_798_761_600).contains(&hist_ts));
    Ok(())
}
