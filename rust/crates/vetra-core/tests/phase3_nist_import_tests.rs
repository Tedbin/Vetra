use std::collections::HashMap;
use std::path::PathBuf;

use base64::Engine;
use base64::engine::general_purpose::{STANDARD as BASE64_STD, URL_SAFE_NO_PAD};
use uuid::Uuid;
use vetra_core::{
    CancelToken, EntryDraft, EntryKind, SecretFieldKey, VetraError, create_empty_kdbx_to_path,
    evaluate_password_strength, is_weak_password_nist, open_kdbx_from_path,
    parse_bitwarden_json_export, parse_stratum_json_export,
};
use vetra_crypto::KdfPreset;
use vetra_crypto::passkey::{
    KPEX_PASSKEY_CREDENTIAL_ID, KPEX_PASSKEY_PRIVATE_KEY_PEM, KPEX_PASSKEY_RELYING_PARTY,
    generate_p256_passkey,
};
use zeroize::Zeroizing;

fn make_temp_vault() -> Result<(PathBuf, String, vetra_core::VaultHandle), VetraError> {
    let dir = std::env::temp_dir().join(format!("vetra_phase3_{}", Uuid::new_v4()));
    std::fs::create_dir_all(&dir)
        .map_err(|e| VetraError::InternalFailure(format!("create_dir_all failed: {e}")))?;
    let path = dir.join("phase3.kdbx").to_string_lossy().into_owned();
    let pw = Zeroizing::new(b"Phase3-Master-Key-92#!".to_vec());
    let cancel = CancelToken::new();
    create_empty_kdbx_to_path(&path, "Phase3", pw.clone(), None, KdfPreset::Argon2idBalanced, &cancel)?;
    let handle = open_kdbx_from_path(&path, pw, None, &cancel)?;
    Ok((dir, path, handle))
}

#[test]
fn nist_password_strength_catches_blocklist_and_patterns_and_accepts_passphrases() {
    for blocked in ["password", "P@ssw0rd!", "12345678", "qwerty123", "Adm1n123"] {
        let rep = evaluate_password_strength(blocked);
        assert!(rep.is_blocklisted, "{blocked} should be blocklisted");
        assert!(rep.is_weak, "{blocked} should be weak");
        assert_eq!(rep.score, 0);
    }

    for patterned in [
        "qwertyuiop123",
        "abcd1234efgh",
        "dragon19980512",
        "abcabcabc",
        "Summer2026!",
        "short7!",
    ] {
        assert!(
            is_weak_password_nist(patterned),
            "expected structural pattern '{patterned}' to be flagged weak"
        );
    }

    let strong_random = evaluate_password_strength("k9#Xm!2pQ7$vL4@nR8");
    assert!(!strong_random.is_weak);
    assert!(strong_random.score >= 3);

    let strong_passphrase = evaluate_password_strength("violet-timber-copper-anchor");
    assert!(!strong_passphrase.is_weak);
    assert!(strong_passphrase.score >= 2);
}

#[test]
fn nist_health_audit_does_not_penalize_aged_strong_password_by_default() -> Result<(), VetraError> {
    let (dir, _path, handle) = make_temp_vault()?;
    let root_uuid = handle
        .list_groups()?
        .into_iter()
        .next()
        .ok_or(VetraError::GroupNotFound)?
        .uuid;

    let entry_uuid = handle.create_entry(EntryDraft {
        group_uuid: root_uuid,
        kind: EntryKind::Login,
        title: "GitHub".to_owned(),
        username: "alice@example.com".to_owned(),
        password_utf8: Some(Zeroizing::new(b"k9#Xm!2pQ7$vL4@nR8".to_vec())),
        totp_uri_utf8: Some(Zeroizing::new(
            b"otpauth://totp/GitHub:alice?secret=JBSWY3DPEHPK3PXP&issuer=GitHub".to_vec(),
        )),
        urls: vec!["https://github.com".to_owned()],
        tags: Vec::new(),
        notes: String::new(),
        is_favorite: false,
        icon_key: None,
        plain_custom_fields: HashMap::new(),
        protected_custom_fields_utf8: HashMap::new(),
        preserve_unlisted_protected_fields: true,
        expires: false,
        expiry_time_epoch_sec: None,
    })?;

    // Audit 400 days in the future so the password is flagged in old_password_uuids (>180 days)
    let now_future = chrono::Utc::now().timestamp() + 400 * 86_400;
    let report = handle.audit_vault_health(now_future, 180, 30)?;
    assert!(
        report.old_password_uuids.contains(&entry_uuid),
        "old_password_uuids must remain populated as an informational reference"
    );
    assert!(report.weak_password_uuids.is_empty());
    assert!(report.reused_password_groups.is_empty());
    assert!(report.missing_2fa_uuids.is_empty());
    assert_eq!(
        report.score, 100,
        "NIST SP 800-63B-4: aged password must not penalize default health score"
    );
    let _ = std::fs::remove_dir_all(dir);
    Ok(())
}

#[test]
fn bitwarden_json_lossless_import_migrates_folders_totp_and_rfc7468_protected_passkey()
-> Result<(), VetraError> {
    let (dir, path, handle) = make_temp_vault()?;
    let root_uuid = handle
        .list_groups()?
        .into_iter()
        .next()
        .ok_or(VetraError::GroupNotFound)?
        .uuid;

    // Generate a real P-256 Passkey and strip PEM headers to simulate Bitwarden raw base64url keyValue
    let generated = generate_p256_passkey("github.com", true)
        .map_err(|e| VetraError::InternalFailure(format!("gen passkey failed: {e}")))?;

    let pem_body_b64: String = generated
        .private_key_pem
        .lines()
        .filter(|l| !l.starts_with("-----"))
        .collect();
    let der_bytes = BASE64_STD
        .decode(pem_body_b64.as_bytes())
        .map_err(|e| VetraError::InternalFailure(format!("decode pem body failed: {e}")))?;
    let raw_key_b64url = URL_SAFE_NO_PAD.encode(&der_bytes);

    let bw_json = serde_json::json!({
        "encrypted": false,
        "folders": [
            { "id": "f-work", "name": "Work/Cloud" }
        ],
        "items": [
            {
                "id": "i-1",
                "folderId": "f-work",
                "type": 1,
                "name": "GitHub Enterprise",
                "notes": "Corp SSO account",
                "favorite": true,
                "fields": [
                    { "name": "Region", "value": "us-east-1", "type": 0 },
                    { "name": "RecoveryPin", "value": "884219", "type": 1 }
                ],
                "login": {
                    "username": "octocat",
                    "password": "k9#Xm!2pQ7$vL4@nR8",
                    "totp": "otpauth://totp/GitHub:octocat?secret=JBSWY3DPEHPK3PXP&issuer=GitHub",
                    "uris": [{ "uri": "https://github.com/login" }],
                    "fido2Credentials": [
                        {
                            "credentialId": generated.credential_id_b64url,
                            "keyValue": raw_key_b64url,
                            "rpId": "github.com",
                            "userName": "octocat",
                            "userDisplayName": "Octo Cat",
                            "userHandle": "AQIDBA"
                        }
                    ]
                }
            }
        ]
    });
    let payload = Zeroizing::new(bw_json.to_string().into_bytes());

    let report = handle.import_bitwarden_json(payload, Some(root_uuid.clone()))?;
    assert_eq!(report.imported_count, 1);
    assert_eq!(report.skipped_count, 0);
    let created_uuid = report
        .created_uuids
        .first()
        .ok_or(VetraError::EntryNotFound)?
        .clone();

    // Verify nested folder hierarchy "Work" -> "Cloud" was created
    let groups = handle.list_groups()?;
    let work_group = groups
        .iter()
        .find(|g| g.name == "Work")
        .ok_or(VetraError::GroupNotFound)?;
    let cloud_group = groups
        .iter()
        .find(|g| g.name == "Cloud" && g.parent_uuid.as_deref() == Some(work_group.uuid.as_str()))
        .ok_or(VetraError::GroupNotFound)?;

    let detail = handle.get_entry_detail(created_uuid.clone())?;
    assert_eq!(detail.summary.group_uuid, cloud_group.uuid);
    assert_eq!(detail.username, "octocat");
    assert!(detail.summary.has_totp);
    assert!(detail.summary.has_passkey);
    assert!(detail.summary.is_favorite);

    // Verify Passkey PEM is protected and strictly RFC 7468 formatted
    let pem_field = detail
        .custom_fields
        .iter()
        .find(|f| f.key == KPEX_PASSKEY_PRIVATE_KEY_PEM)
        .ok_or_else(|| {
            VetraError::InternalFailure("missing KPEX_PASSKEY_PRIVATE_KEY_PEM".to_owned())
        })?;
    assert!(pem_field.is_protected, "Passkey private key MUST have Protected=true");

    let revealed_pem_bytes = handle.reveal_secret_utf8(
        created_uuid.clone(),
        SecretFieldKey::CustomProtected,
        Some(KPEX_PASSKEY_PRIVATE_KEY_PEM.to_owned()),
    )?;
    let revealed_pem = std::str::from_utf8(&revealed_pem_bytes)
        .map_err(|_| VetraError::InternalFailure("non-utf8 pem".to_owned()))?;
    assert!(revealed_pem.starts_with("-----BEGIN PRIVATE KEY-----\n"));
    assert!(revealed_pem.trim_end().ends_with("\n-----END PRIVATE KEY-----"));
    assert!(
        revealed_pem.lines().all(|l| l.len() <= 64),
        "RFC 7468 PEM lines must be <= 64 chars"
    );

    // Verify RP ID and Credential ID survived save + reopen
    handle.encode_kdbx_to_path(&path, &CancelToken::new())?;
    let reopened = open_kdbx_from_path(
        &path,
        Zeroizing::new(b"Phase3-Master-Key-92#!".to_vec()),
        None,
        &CancelToken::new(),
    )?;
    let reopened_detail = reopened.get_entry_detail(created_uuid)?;
    assert!(reopened_detail.custom_fields.iter().any(|f| {
        f.key == KPEX_PASSKEY_RELYING_PARTY && f.plain_value.as_deref() == Some("github.com")
    }));
    assert!(reopened_detail.custom_fields.iter().any(|f| {
        f.key == KPEX_PASSKEY_CREDENTIAL_ID
            && (f.is_protected || f.plain_value.as_deref().is_some_and(|v| !v.is_empty()))
    }));

    // Encrypted Bitwarden export must be rejected cleanly
    let enc_json = br#"{"encrypted": true, "items": []}"#;
    assert!(parse_bitwarden_json_export(enc_json, &root_uuid).is_err());
    let _ = std::fs::remove_dir_all(dir);
    Ok(())
}

#[test]
fn otpauth_migration_and_stratum_json_batch_import_offline() -> Result<(), VetraError> {
    let (dir, _path, handle) = make_temp_vault()?;
    let root_uuid = handle
        .list_groups()?
        .into_iter()
        .next()
        .ok_or(VetraError::GroupNotFound)?
        .uuid;

    // 1. Construct a valid Google Authenticator protobuf payload for 1 TOTP account
    let mut param = Vec::new();
    param.push(0x0A); // field 1, secret
    param.push(10);
    param.extend_from_slice(b"1234567890");
    param.push(0x12); // field 2, name
    param.push(17);
    param.extend_from_slice(b"alice@example.com");
    param.push(0x1A); // field 3, issuer
    param.push(6);
    param.extend_from_slice(b"GitHub");
    param.push(0x20); // field 4, algorithm = SHA1 (1)
    param.push(1);
    param.push(0x28); // field 5, digits = SIX (1)
    param.push(1);
    param.push(0x30); // field 6, type = TOTP (2)
    param.push(2);

    let mut migration_proto = Vec::new();
    migration_proto.push(0x0A); // MigrationPayload.otp_parameters (field 1)
    migration_proto.push(u8::try_from(param.len()).unwrap_or(0));
    migration_proto.extend_from_slice(&param);

    let uri = format!(
        "otpauth-migration://offline?data={}",
        BASE64_STD.encode(&migration_proto)
    );
    let ga_report = handle.import_otpauth_migration_uri(
        Zeroizing::new(uri.into_bytes()),
        Some(root_uuid.clone()),
    )?;
    assert_eq!(ga_report.imported_count, 1);

    // 2. Stratum Authenticator unencrypted JSON backup with TOTP + Steam
    let stratum_json = serde_json::json!({
        "Authenticators": [
            {
                "Type": 2,
                "Issuer": "Cloudflare",
                "Username": "ops@example.com",
                "Secret": "JBSWY3DPEHPK3PXP",
                "Algorithm": 0,
                "Digits": 6,
                "Period": 30
            },
            {
                "Type": 4,
                "Issuer": "Steam",
                "Username": "gaben",
                "Secret": "JBSWY3DPEHPK3PXP",
                "Algorithm": 0,
                "Digits": 5,
                "Period": 30
            }
        ]
    });
    let stratum_bytes = Zeroizing::new(stratum_json.to_string().into_bytes());
    let parsed_stratum = parse_stratum_json_export(&stratum_bytes)?;
    assert_eq!(parsed_stratum.len(), 2);

    let stratum_report = handle.import_stratum_json(stratum_bytes, Some(root_uuid))?;
    assert_eq!(stratum_report.imported_count, 2);

    let all_created: Vec<String> = ga_report
        .created_uuids
        .into_iter()
        .chain(stratum_report.created_uuids)
        .collect();
    let codes = handle.compute_otp_batch(all_created, 1_775_000_000, 1_775_000_000)?;
    assert_eq!(codes.len(), 3);
    assert!(codes.iter().all(|c| !c.code.is_empty()));
    let _ = std::fs::remove_dir_all(dir);
    Ok(())
}
