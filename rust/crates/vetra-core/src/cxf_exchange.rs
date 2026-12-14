use std::collections::HashSet;

use keepass::Database;
use keepass::db::{GroupId, Times};
use serde_json::{Value as JsonValue, json};
use vetra_crypto::passkey::{
    CxfEncryptedEnvelope, KPEX_PASSKEY_CREDENTIAL_ID, KPEX_PASSKEY_FLAG_BE, KPEX_PASSKEY_FLAG_BS,
    KPEX_PASSKEY_HMAC, KPEX_PASSKEY_MARKER, KPEX_PASSKEY_ORIGIN, KPEX_PASSKEY_PRF_ENABLED,
    KPEX_PASSKEY_PRF_SECRET, KPEX_PASSKEY_PRIVATE_KEY_PEM, KPEX_PASSKEY_RELYING_PARTY,
    KPEX_PASSKEY_USER_DISPLAY_NAME, KPEX_PASSKEY_USER_HANDLE, KPEX_PASSKEY_USERNAME,
    cxf_decrypt_envelope, cxf_encrypt_envelope, normalize_credential_id_b64url,
    normalize_passkey_pem_rfc7468, parse_passkey_bool_flag,
};
use zeroize::Zeroizing;

use crate::{FIELD_VETRA_KIND, VetraError};

pub const CXF_AAD_V1: &[u8] = b"fido-cxf-v1";

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct CxfImportSummary {
    pub imported_passkeys: u32,
    pub imported_passwords: u32,
    pub skipped_duplicates: u32,
}

fn is_in_recycle_bin(
    db: &Database,
    entry: &keepass::db::EntryRef<'_>,
    recycle_id: Option<GroupId>,
) -> bool {
    let Some(rid) = recycle_id else {
        return false;
    };
    let mut cur_id = Some(entry.parent().id());
    while let Some(gid) = cur_id {
        if gid == rid {
            return true;
        }
        cur_id = db.group(gid).and_then(|g| g.parent().map(|p| p.id()));
    }
    false
}

/// Exports Passkey and Password entries from `db` into an encrypted FIDO CXF/CXP
/// JSON envelope strictly in memory (zero plaintext written to disk).
pub fn export_database_to_cxf_encrypted(
    db: &Database,
    passphrase: &[u8],
    exporter_rp_id: &str,
) -> Result<Vec<u8>, VetraError> {
    if passphrase.is_empty() {
        return Err(VetraError::InvalidPasskeyPayload(
            "CXF export passphrase must not be empty".to_owned(),
        ));
    }

    let recycle_id = db.meta.recyclebin_uuid.map(GroupId::from_uuid);
    let mut items = Vec::new();

    for entry in db.iter_all_entries() {
        if is_in_recycle_bin(db, &entry, recycle_id) {
            continue;
        }
        let mut credentials = Vec::new();

        // 1. Export Passkey credential if present
        if let (Some(raw_cid), Some(raw_pem), Some(rp_id)) = (
            entry.get(KPEX_PASSKEY_CREDENTIAL_ID),
            entry.get(KPEX_PASSKEY_PRIVATE_KEY_PEM),
            entry.get(KPEX_PASSKEY_RELYING_PARTY),
        ) {
            let credential_id = normalize_credential_id_b64url(raw_cid)
                .unwrap_or_else(|_| raw_cid.trim().to_owned());
            let private_key_pem = normalize_passkey_pem_rfc7468(raw_pem)
                .map(|z| z.to_string())
                .unwrap_or_else(|_| raw_pem.to_owned());
            let user_name = entry
                .get(KPEX_PASSKEY_USERNAME)
                .or_else(|| entry.get_username())
                .unwrap_or_default()
                .to_owned();
            let user_display_name = entry
                .get(KPEX_PASSKEY_USER_DISPLAY_NAME)
                .unwrap_or(&user_name)
                .to_owned();
            let user_handle_b64url = entry
                .get(KPEX_PASSKEY_USER_HANDLE)
                .unwrap_or_default()
                .to_owned();
            let backup_eligible = parse_passkey_bool_flag(entry.get(KPEX_PASSKEY_FLAG_BE), true);
            let backup_state = parse_passkey_bool_flag(entry.get(KPEX_PASSKEY_FLAG_BS), true);
            let hmac_secret_b64url = entry
                .get(KPEX_PASSKEY_HMAC)
                .or_else(|| entry.get(KPEX_PASSKEY_PRF_SECRET))
                .map(str::trim)
                .filter(|v| !v.is_empty())
                .map(str::to_owned);

            credentials.push(json!({
                "type": "passkey",
                "credentialId": credential_id,
                "rpId": rp_id.trim(),
                "userName": user_name,
                "userDisplayName": user_display_name,
                "userHandleB64url": user_handle_b64url,
                "privateKeyPem": private_key_pem,
                "backupEligible": backup_eligible,
                "backupState": backup_state,
                "hmacSecretB64url": hmac_secret_b64url,
            }));
        }

        // 2. Export BasicAuth (username/password + optional otp) if present
        let username = entry.get_username().unwrap_or_default();
        let password = entry.get_password().unwrap_or_default();
        let totp_uri = entry.get("otp");
        if !password.is_empty() || (!username.is_empty() && credentials.is_empty()) {
            credentials.push(json!({
                "type": "basic-auth",
                "username": username,
                "password": password,
                "totpUri": totp_uri,
            }));
        }

        if credentials.is_empty() {
            continue;
        }

        let scope_urls: Vec<&str> = entry
            .get_url()
            .map(str::trim)
            .filter(|u| !u.is_empty())
            .into_iter()
            .collect();
        let notes = entry.get("Notes").filter(|n| !n.is_empty());

        items.push(json!({
            "id": entry.id().uuid().to_string(),
            "title": entry.get_title().unwrap_or_default(),
            "creationAt": entry.times.creation.map(|dt| dt.and_utc().timestamp()),
            "modifiedAt": entry.times.last_modification.map(|dt| dt.and_utc().timestamp()),
            "credentials": credentials,
            "scopeUrls": scope_urls,
            "notes": notes,
        }));
    }

    let doc = json!({
        "version": { "major": 0, "minor": 1 },
        "exporterRpId": exporter_rp_id,
        "timestamp": chrono::Utc::now().timestamp(),
        "accounts": [{
            "id": "vetra-primary-vault",
            "userName": db.meta.database_name.as_deref().unwrap_or_default(),
            "items": items,
        }],
    });

    let plaintext_json = Zeroizing::new(
        serde_json::to_vec(&doc)
            .map_err(|e| VetraError::InvalidPasskeyPayload(format!("CXF serialize failed: {e}")))?,
    );
    let envelope = cxf_encrypt_envelope(plaintext_json.as_slice(), passphrase, CXF_AAD_V1)?;
    serde_json::to_vec(&envelope).map_err(|e| {
        VetraError::InvalidPasskeyPayload(format!("CXF envelope serialize failed: {e}"))
    })
}

struct ParsedPasskeyCred {
    credential_id: String,
    rp_id: String,
    user_name: String,
    user_display_name: String,
    user_handle_b64url: String,
    private_key_pem: String,
    backup_eligible: bool,
    backup_state: bool,
    hmac_secret_b64url: Option<String>,
}

struct ParsedBasicCred {
    username: String,
    password: String,
    totp_uri: Option<String>,
}

fn json_str(obj: &serde_json::Map<String, JsonValue>, key: &str) -> String {
    obj.get(key)
        .and_then(JsonValue::as_str)
        .unwrap_or_default()
        .to_owned()
}

fn json_opt_str(obj: &serde_json::Map<String, JsonValue>, key: &str) -> Option<String> {
    obj.get(key)
        .and_then(JsonValue::as_str)
        .map(str::trim)
        .filter(|v| !v.is_empty())
        .map(str::to_owned)
}

/// Imports an encrypted FIDO CXF/CXP JSON envelope strictly in memory into `db`.
/// Zeroizes decrypted JSON bytes immediately after parsing.
pub fn import_cxf_encrypted_into_database(
    db: &mut Database,
    encrypted_payload: &[u8],
    passphrase: &[u8],
) -> Result<CxfImportSummary, VetraError> {
    if passphrase.is_empty() {
        return Err(VetraError::InvalidPasskeyPayload(
            "CXF import passphrase must not be empty".to_owned(),
        ));
    }
    let envelope: CxfEncryptedEnvelope = serde_json::from_slice(encrypted_payload).map_err(|e| {
        VetraError::InvalidPasskeyPayload(format!("invalid CXF encrypted envelope: {e}"))
    })?;
    let plaintext_json = cxf_decrypt_envelope(&envelope, passphrase, CXF_AAD_V1)?;
    let doc: JsonValue = serde_json::from_slice(plaintext_json.as_slice()).map_err(|e| {
        VetraError::InvalidPasskeyPayload(format!("invalid CXF document payload: {e}"))
    })?;

    let accounts = doc
        .get("accounts")
        .and_then(JsonValue::as_array)
        .ok_or_else(|| VetraError::InvalidPasskeyPayload("CXF document missing accounts".to_owned()))?;

    let mut existing_passkey_ids: HashSet<String> = HashSet::new();
    let mut existing_login_keys: HashSet<(String, String, String)> = HashSet::new();
    for entry in db.iter_all_entries() {
        if let Some(cid) = entry.get(KPEX_PASSKEY_CREDENTIAL_ID) {
            let norm = normalize_credential_id_b64url(cid).unwrap_or_else(|_| cid.trim().to_owned());
            existing_passkey_ids.insert(norm);
        }
        let key = (
            entry.get_title().unwrap_or_default().to_ascii_lowercase(),
            entry.get_username().unwrap_or_default().to_ascii_lowercase(),
            entry.get_url().unwrap_or_default().to_ascii_lowercase(),
        );
        if !key.0.is_empty() || !key.1.is_empty() {
            existing_login_keys.insert(key);
        }
    }

    let mut summary = CxfImportSummary {
        imported_passkeys: 0,
        imported_passwords: 0,
        skipped_duplicates: 0,
    };

    let now = Times::now();
    for account in accounts {
        let Some(items) = account.get("items").and_then(JsonValue::as_array) else {
            continue;
        };
        for item_val in items {
            let Some(item_obj) = item_val.as_object() else {
                continue;
            };
            let title = json_str(item_obj, "title");
            let notes = json_opt_str(item_obj, "notes");
            let scope_urls: Vec<String> = item_obj
                .get("scopeUrls")
                .and_then(JsonValue::as_array)
                .map(|arr| {
                    arr.iter()
                        .filter_map(JsonValue::as_str)
                        .map(str::to_owned)
                        .collect()
                })
                .unwrap_or_default();

            let Some(creds_arr) = item_obj.get("credentials").and_then(JsonValue::as_array) else {
                continue;
            };

            let mut passkey_cred: Option<ParsedPasskeyCred> = None;
            let mut basic_cred: Option<ParsedBasicCred> = None;

            for cred_val in creds_arr {
                let Some(cobj) = cred_val.as_object() else {
                    continue;
                };
                match cobj.get("type").and_then(JsonValue::as_str) {
                    Some("passkey") => {
                        passkey_cred = Some(ParsedPasskeyCred {
                            credential_id: json_str(cobj, "credentialId"),
                            rp_id: json_str(cobj, "rpId"),
                            user_name: json_str(cobj, "userName"),
                            user_display_name: json_str(cobj, "userDisplayName"),
                            user_handle_b64url: json_str(cobj, "userHandleB64url"),
                            private_key_pem: json_str(cobj, "privateKeyPem"),
                            backup_eligible: cobj
                                .get("backupEligible")
                                .and_then(JsonValue::as_bool)
                                .unwrap_or(true),
                            backup_state: cobj
                                .get("backupState")
                                .and_then(JsonValue::as_bool)
                                .unwrap_or(true),
                            hmac_secret_b64url: json_opt_str(cobj, "hmacSecretB64url"),
                        });
                    }
                    Some("basic-auth") => {
                        basic_cred = Some(ParsedBasicCred {
                            username: json_str(cobj, "username"),
                            password: json_str(cobj, "password"),
                            totp_uri: json_opt_str(cobj, "totpUri"),
                        });
                    }
                    _ => {}
                }
            }

            if passkey_cred.is_none() && basic_cred.is_none() {
                continue;
            }

            if let Some(ref pk) = passkey_cred {
                let norm_cid = normalize_credential_id_b64url(&pk.credential_id)
                    .unwrap_or_else(|_| pk.credential_id.trim().to_owned());
                if existing_passkey_ids.contains(&norm_cid) {
                    summary.skipped_duplicates += 1;
                    continue;
                }
                existing_passkey_ids.insert(norm_cid);
            } else if let Some(ref bc) = basic_cred {
                let url = scope_urls.first().cloned().unwrap_or_default();
                let dedup_key = (
                    title.to_ascii_lowercase(),
                    bc.username.to_ascii_lowercase(),
                    url.to_ascii_lowercase(),
                );
                if existing_login_keys.contains(&dedup_key) {
                    summary.skipped_duplicates += 1;
                    continue;
                }
                existing_login_keys.insert(dedup_key);
            }

            let mut root = db.root_mut();
            let mut entry = root.add_entry();
            entry.times.creation = Some(now);
            entry.times.last_modification = Some(now);
            entry.times.last_access = Some(now);
            entry.set_unprotected("Title", &title);
            if let Some(first_url) = scope_urls.first() {
                entry.set_unprotected("URL", first_url);
            }
            if let Some(ref n) = notes {
                entry.set_unprotected("Notes", n);
            }

            if let Some(bc) = basic_cred {
                entry.set_unprotected("UserName", &bc.username);
                if !bc.password.is_empty() {
                    entry.set_protected("Password", bc.password);
                }
                if let Some(otp) = bc.totp_uri {
                    entry.set_protected("otp", otp);
                }
                summary.imported_passwords += 1;
            }

            if let Some(pk) = passkey_cred {
                let norm_cid = normalize_credential_id_b64url(&pk.credential_id)
                    .unwrap_or_else(|_| pk.credential_id.trim().to_owned());
                let norm_pem = normalize_passkey_pem_rfc7468(&pk.private_key_pem)
                    .map(|z| z.to_string())
                    .unwrap_or(pk.private_key_pem);
                if entry.as_ref().get_username().unwrap_or_default().is_empty() {
                    entry.set_unprotected("UserName", &pk.user_name);
                }
                if entry.as_ref().get_url().unwrap_or_default().is_empty() && !pk.rp_id.is_empty() {
                    entry.set_unprotected("URL", format!("https://{}", pk.rp_id));
                }
                entry.set_unprotected(FIELD_VETRA_KIND, "Passkey");
                entry.set_protected(KPEX_PASSKEY_CREDENTIAL_ID, norm_cid);
                entry.set_protected(KPEX_PASSKEY_PRIVATE_KEY_PEM, norm_pem);
                entry.set_unprotected(KPEX_PASSKEY_RELYING_PARTY, &pk.rp_id);
                entry.set_unprotected(KPEX_PASSKEY_USERNAME, &pk.user_name);
                entry.set_unprotected(KPEX_PASSKEY_USER_DISPLAY_NAME, &pk.user_display_name);
                entry.set_protected(KPEX_PASSKEY_USER_HANDLE, pk.user_handle_b64url);
                entry.set_unprotected(KPEX_PASSKEY_ORIGIN, format!("https://{}", pk.rp_id));
                entry.set_unprotected(
                    KPEX_PASSKEY_FLAG_BE,
                    if pk.backup_eligible { "1" } else { "0" },
                );
                entry.set_unprotected(
                    KPEX_PASSKEY_FLAG_BS,
                    if pk.backup_state { "1" } else { "0" },
                );
                entry.set_unprotected(KPEX_PASSKEY_MARKER, "");
                if let Some(hmac_secret) = pk.hmac_secret_b64url {
                    entry.set_protected(KPEX_PASSKEY_HMAC, hmac_secret);
                    entry.set_unprotected(KPEX_PASSKEY_PRF_ENABLED, "1");
                }
                summary.imported_passkeys += 1;
            }
        }
    }

    Ok(summary)
}
