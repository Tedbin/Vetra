//! Offline lossless import parsers for Bitwarden `.json` exports (including folders,
//! logins, TOTP, and RFC 7468 PEM Passkeys) and Stratum Authenticator `.json` exports,
//! plus batch OTP import helpers.

use std::collections::HashMap;

use base64::Engine;
use base64::engine::general_purpose::{STANDARD as BASE64_STD, URL_SAFE, URL_SAFE_NO_PAD};
use serde_json::Value as JsonValue;
use vetra_crypto::passkey::{
    KPEX_PASSKEY_CREDENTIAL_ID, KPEX_PASSKEY_FLAG_BE, KPEX_PASSKEY_FLAG_BS, KPEX_PASSKEY_MARKER,
    KPEX_PASSKEY_ORIGIN, KPEX_PASSKEY_PRIVATE_KEY_PEM, KPEX_PASSKEY_RELYING_PARTY,
    KPEX_PASSKEY_USER_DISPLAY_NAME, KPEX_PASSKEY_USER_HANDLE, KPEX_PASSKEY_USERNAME,
    normalize_credential_id_b64url, normalize_passkey_pem_rfc7468,
};
use zeroize::Zeroizing;

use crate::models::{EntryDraft, EntryKind, MigratedOtpAccount, VetraError};

const MAX_IMPORT_JSON_BYTES: usize = 16 * 1024 * 1024;
const MAX_IMPORT_ITEMS: usize = 10_000;

/// Parsed Bitwarden JSON export ready to be materialized into a KDBX vault.
#[derive(Debug, Clone)]
pub struct BitwardenImportBundle {
    /// Folder ID -> folder path (e.g. `"Work/Cloud"`).
    pub folders: HashMap<String, String>,
    /// Each entry draft paired with its optional Bitwarden folder path.
    pub items: Vec<(Option<String>, EntryDraft)>,
    /// Number of skipped items (unsupported or completely empty).
    pub skipped_count: u32,
}

/// Parses an unencrypted Bitwarden `.json` export into KDBX-compatible `EntryDraft` records,
/// preserving folder hierarchy, logins, TOTP URIs, custom fields, and Passkeys (normalizing
/// Passkey private keys to RFC 7468 PEM in `protected_custom_fields_utf8`).
pub fn parse_bitwarden_json_export(
    json_utf8: &[u8],
    fallback_group_uuid: &str,
) -> Result<BitwardenImportBundle, VetraError> {
    if json_utf8.len() > MAX_IMPORT_JSON_BYTES {
        return Err(VetraError::InternalFailure(
            "Bitwarden JSON exceeds 16 MiB limit".to_owned(),
        ));
    }
    let root: JsonValue = serde_json::from_slice(json_utf8)
        .map_err(|e| VetraError::InternalFailure(format!("invalid Bitwarden JSON: {e}")))?;

    if root
        .get("encrypted")
        .and_then(JsonValue::as_bool)
        .unwrap_or(false)
    {
        return Err(VetraError::InternalFailure(
            "encrypted Bitwarden JSON exports are not supported; export unencrypted JSON".to_owned(),
        ));
    }

    let mut folders = HashMap::new();
    if let Some(arr) = root.get("folders").and_then(JsonValue::as_array) {
        for folder in arr {
            if let (Some(id), Some(name)) = (
                folder.get("id").and_then(JsonValue::as_str),
                folder.get("name").and_then(JsonValue::as_str),
            ) {
                let trimmed = name.trim();
                if !id.is_empty() && !trimmed.is_empty() {
                    folders.insert(id.to_owned(), trimmed.to_owned());
                }
            }
        }
    }

    let raw_items = root
        .get("items")
        .and_then(JsonValue::as_array)
        .ok_or_else(|| VetraError::InternalFailure("Bitwarden JSON missing items array".to_owned()))?;
    if raw_items.len() > MAX_IMPORT_ITEMS {
        return Err(VetraError::InternalFailure(
            "Bitwarden JSON item count exceeds 10,000 limit".to_owned(),
        ));
    }

    let mut parsed_items = Vec::with_capacity(raw_items.len());
    let mut skipped_count = 0u32;

    for item in raw_items {
        let item_type = item.get("type").and_then(JsonValue::as_u64).unwrap_or(1);
        let title = item
            .get("name")
            .and_then(JsonValue::as_str)
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .unwrap_or("Imported Entry")
            .to_owned();
        let notes = item
            .get("notes")
            .and_then(JsonValue::as_str)
            .unwrap_or_default()
            .to_owned();
        let is_favorite = item
            .get("favorite")
            .and_then(JsonValue::as_bool)
            .unwrap_or(false);
        let folder_path = item
            .get("folderId")
            .and_then(JsonValue::as_str)
            .and_then(|fid| folders.get(fid).cloned());

        let mut plain_custom_fields: HashMap<String, String> = HashMap::new();
        let mut protected_custom_fields_utf8: HashMap<String, Zeroizing<Vec<u8>>> = HashMap::new();

        if let Some(fields) = item.get("fields").and_then(JsonValue::as_array) {
            for field in fields {
                let Some(fname) = field
                    .get("name")
                    .and_then(JsonValue::as_str)
                    .map(str::trim)
                    .filter(|s| !s.is_empty())
                else {
                    continue;
                };
                let fval = field
                    .get("value")
                    .and_then(JsonValue::as_str)
                    .unwrap_or_default();
                let ftype = field.get("type").and_then(JsonValue::as_u64).unwrap_or(0);
                if ftype == 1 {
                    protected_custom_fields_utf8
                        .insert(fname.to_owned(), Zeroizing::new(fval.as_bytes().to_vec()));
                } else {
                    plain_custom_fields.insert(fname.to_owned(), fval.to_owned());
                }
            }
        }

        let mut kind = EntryKind::Login;
        let mut username = String::new();
        let mut password_utf8: Option<Zeroizing<Vec<u8>>> = None;
        let mut totp_uri_utf8: Option<Zeroizing<Vec<u8>>> = None;
        let mut urls: Vec<String> = Vec::new();

        match item_type {
            1 => {
                // Login (with optional TOTP & Passkey fido2Credentials)
                if let Some(login) = item.get("login") {
                    username = login
                        .get("username")
                        .and_then(JsonValue::as_str)
                        .unwrap_or_default()
                        .to_owned();
                    if let Some(pw) = login.get("password").and_then(JsonValue::as_str)
                        && !pw.is_empty()
                    {
                        password_utf8 = Some(Zeroizing::new(pw.as_bytes().to_vec()));
                    }
                    if let Some(uri_arr) = login.get("uris").and_then(JsonValue::as_array) {
                        for u in uri_arr {
                            if let Some(uri) = u
                                .get("uri")
                                .and_then(JsonValue::as_str)
                                .map(str::trim)
                                .filter(|s| !s.is_empty())
                            {
                                urls.push(uri.to_owned());
                            }
                        }
                    }
                    if let Some(totp_raw) = login
                        .get("totp")
                        .and_then(JsonValue::as_str)
                        .map(str::trim)
                        .filter(|s| !s.is_empty())
                    {
                        totp_uri_utf8 = normalize_totp_field(totp_raw, &title, &username);
                    }
                    if let Some(fido_arr) =
                        login.get("fido2Credentials").and_then(JsonValue::as_array)
                        && let Some(cred) = fido_arr.first()
                    {
                        apply_bitwarden_passkey(
                            cred,
                            &mut plain_custom_fields,
                            &mut protected_custom_fields_utf8,
                        )?;
                    }
                }
            }
            2 => {
                kind = EntryKind::SecureNote;
            }
            3 => {
                kind = EntryKind::BankCard;
                if let Some(card) = item.get("card") {
                    if let Some(num) = card
                        .get("number")
                        .and_then(JsonValue::as_str)
                        .filter(|s| !s.is_empty())
                    {
                        protected_custom_fields_utf8.insert(
                            crate::FIELD_CARD_NUMBER.to_owned(),
                            Zeroizing::new(num.as_bytes().to_vec()),
                        );
                    }
                    if let Some(cvv) = card
                        .get("code")
                        .and_then(JsonValue::as_str)
                        .filter(|s| !s.is_empty())
                    {
                        protected_custom_fields_utf8.insert(
                            crate::FIELD_CARD_CVV.to_owned(),
                            Zeroizing::new(cvv.as_bytes().to_vec()),
                        );
                    }
                    for (src, dst) in [
                        ("cardholderName", "CardHolder"),
                        ("brand", "CardBrand"),
                        ("expMonth", "CardExpiryMonth"),
                        ("expYear", "CardExpiryYear"),
                    ] {
                        if let Some(val) = card
                            .get(src)
                            .and_then(JsonValue::as_str)
                            .map(str::trim)
                            .filter(|s| !s.is_empty())
                        {
                            plain_custom_fields.insert(dst.to_owned(), val.to_owned());
                        }
                    }
                }
            }
            4 => {
                kind = EntryKind::IdentityDoc;
                if let Some(ident) = item.get("identity").and_then(JsonValue::as_object) {
                    for (k, v) in ident {
                        if let Some(s) = v.as_str().map(str::trim).filter(|s| !s.is_empty()) {
                            plain_custom_fields.insert(format!("Identity_{k}"), s.to_owned());
                        }
                    }
                }
            }
            _ => {
                skipped_count = skipped_count.saturating_add(1);
                continue;
            }
        }

        let draft = EntryDraft {
            group_uuid: fallback_group_uuid.to_owned(),
            kind,
            title,
            username,
            password_utf8,
            totp_uri_utf8,
            urls,
            tags: Vec::new(),
            notes,
            is_favorite,
            icon_key: None,
            plain_custom_fields,
            protected_custom_fields_utf8,
            preserve_unlisted_protected_fields: true,
            expires: false,
            expiry_time_epoch_sec: None,
        };
        parsed_items.push((folder_path, draft));
    }

    Ok(BitwardenImportBundle {
        folders,
        items: parsed_items,
        skipped_count,
    })
}

fn apply_bitwarden_passkey(
    cred: &JsonValue,
    plain_fields: &mut HashMap<String, String>,
    protected_fields: &mut HashMap<String, Zeroizing<Vec<u8>>>,
) -> Result<(), VetraError> {
    let raw_cred_id = cred
        .get("credentialId")
        .and_then(JsonValue::as_str)
        .map(str::trim)
        .unwrap_or_default();
    let raw_key_value = cred
        .get("keyValue")
        .and_then(JsonValue::as_str)
        .map(str::trim)
        .unwrap_or_default();
    if raw_cred_id.is_empty() || raw_key_value.is_empty() {
        return Ok(());
    }

    let normalized_pem = normalize_bitwarden_passkey_key_to_pem(raw_key_value)?;
    let normalized_cred_id = normalize_credential_id_b64url(raw_cred_id)
        .unwrap_or_else(|_| raw_cred_id.to_owned());
    let rp_id = cred
        .get("rpId")
        .and_then(JsonValue::as_str)
        .map(str::trim)
        .unwrap_or_default();
    let user_name = cred
        .get("userName")
        .and_then(JsonValue::as_str)
        .map(str::trim)
        .unwrap_or_default();
    let user_display_name = cred
        .get("userDisplayName")
        .and_then(JsonValue::as_str)
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or(user_name);
    let user_handle = cred
        .get("userHandle")
        .and_then(JsonValue::as_str)
        .map(str::trim)
        .unwrap_or_default();

    plain_fields.insert(KPEX_PASSKEY_MARKER.to_owned(), "1".to_owned());
    plain_fields.insert(KPEX_PASSKEY_CREDENTIAL_ID.to_owned(), normalized_cred_id);
    if !rp_id.is_empty() {
        plain_fields.insert(KPEX_PASSKEY_RELYING_PARTY.to_owned(), rp_id.to_owned());
        plain_fields.insert(KPEX_PASSKEY_ORIGIN.to_owned(), format!("https://{rp_id}"));
    }
    if !user_name.is_empty() {
        plain_fields.insert(KPEX_PASSKEY_USERNAME.to_owned(), user_name.to_owned());
    }
    if !user_display_name.is_empty() {
        plain_fields.insert(
            KPEX_PASSKEY_USER_DISPLAY_NAME.to_owned(),
            user_display_name.to_owned(),
        );
    }
    if !user_handle.is_empty() {
        plain_fields.insert(KPEX_PASSKEY_USER_HANDLE.to_owned(), user_handle.to_owned());
    }
    plain_fields.insert(KPEX_PASSKEY_FLAG_BE.to_owned(), "1".to_owned());
    plain_fields.insert(KPEX_PASSKEY_FLAG_BS.to_owned(), "1".to_owned());

    // Store private key strictly as RFC 7468 PEM with Protected=true
    protected_fields.insert(
        KPEX_PASSKEY_PRIVATE_KEY_PEM.to_owned(),
        Zeroizing::new(normalized_pem.as_bytes().to_vec()),
    );
    Ok(())
}

/// Normalizes a Bitwarden `keyValue` (either existing PEM or raw Base64/Base64URL PKCS#8 DER)
/// into strict RFC 7468 PEM (`-----BEGIN PRIVATE KEY-----` with 64-char lines).
pub(crate) fn normalize_bitwarden_passkey_key_to_pem(
    raw_key: &str,
) -> Result<Zeroizing<String>, VetraError> {
    let trimmed = raw_key.trim();
    if trimmed.contains("-----BEGIN ") {
        return normalize_passkey_pem_rfc7468(trimmed)
            .map_err(|e| VetraError::InternalFailure(format!("invalid passkey PEM: {e}")));
    }
    // Bitwarden commonly exports `keyValue` as raw Base64URL or Base64 PKCS#8 DER bytes.
    let compact: String = trimmed.chars().filter(|c| !c.is_ascii_whitespace()).collect();
    let der_bytes = Zeroizing::new(
        URL_SAFE_NO_PAD
            .decode(compact.as_bytes())
            .or_else(|_| URL_SAFE.decode(compact.as_bytes()))
            .or_else(|_| BASE64_STD.decode(compact.as_bytes()))
            .map_err(|_| {
                VetraError::InternalFailure("invalid passkey keyValue encoding".to_owned())
            })?,
    );
    if der_bytes.is_empty() {
        return Err(VetraError::InternalFailure(
            "empty passkey private key".to_owned(),
        ));
    }
    let b64_std = Zeroizing::new(BASE64_STD.encode(&*der_bytes));
    let wrapped = Zeroizing::new(format!(
        "-----BEGIN PRIVATE KEY-----\n{}\n-----END PRIVATE KEY-----",
        b64_std.as_str()
    ));
    normalize_passkey_pem_rfc7468(wrapped.as_str())
        .map_err(|e| VetraError::InternalFailure(format!("failed to normalize passkey PEM: {e}")))
}

/// Parses an unencrypted Stratum Authenticator (formerly Authenticator Pro) `.json` export
/// into standard `MigratedOtpAccount` entries completely offline.
pub fn parse_stratum_json_export(json_utf8: &[u8]) -> Result<Vec<MigratedOtpAccount>, VetraError> {
    if json_utf8.len() > MAX_IMPORT_JSON_BYTES {
        return Err(VetraError::InternalFailure(
            "Stratum JSON exceeds 16 MiB limit".to_owned(),
        ));
    }
    let root: JsonValue = serde_json::from_slice(json_utf8)
        .map_err(|e| VetraError::InternalFailure(format!("invalid Stratum JSON: {e}")))?;

    let list = root
        .get("Authenticators")
        .or_else(|| root.get("authenticators"))
        .and_then(JsonValue::as_array)
        .ok_or_else(|| {
            VetraError::InternalFailure(
                "Stratum JSON missing Authenticators array (or file is encrypted)".to_owned(),
            )
        })?;
    if list.len() > MAX_IMPORT_ITEMS {
        return Err(VetraError::InternalFailure(
            "Stratum authenticator count exceeds limit".to_owned(),
        ));
    }

    let mut accounts = Vec::with_capacity(list.len());
    for auth in list {
        let secret_raw = json_str_ci(auth, &["Secret", "secret"]).unwrap_or_default();
        let cleaned_secret = Zeroizing::new(
            secret_raw
                .chars()
                .filter(|c| !c.is_whitespace() && *c != '-')
                .map(|c| c.to_ascii_uppercase())
                .collect::<String>(),
        );
        if cleaned_secret.is_empty() {
            continue;
        }
        let issuer = json_str_ci(auth, &["Issuer", "issuer"])
            .unwrap_or_default()
            .trim()
            .to_owned();
        let account_name = json_str_ci(auth, &["Username", "username", "Account", "account"])
            .unwrap_or_default()
            .trim()
            .to_owned();
        let auth_type = auth
            .get("Type")
            .or_else(|| auth.get("type"))
            .and_then(JsonValue::as_u64)
            .unwrap_or(2); // 1=HOTP, 2=TOTP, 3=mOTP, 4=Steam, 5=Yandex
        let digits = auth
            .get("Digits")
            .or_else(|| auth.get("digits"))
            .and_then(JsonValue::as_u64)
            .unwrap_or(if auth_type == 4 { 5 } else { 6 });
        let period = auth
            .get("Period")
            .or_else(|| auth.get("period"))
            .and_then(JsonValue::as_u64)
            .filter(|&p| p > 0)
            .unwrap_or(30);
        let counter = auth
            .get("Counter")
            .or_else(|| auth.get("counter"))
            .and_then(JsonValue::as_u64)
            .unwrap_or(0);
        let algo = parse_stratum_algorithm(auth.get("Algorithm").or_else(|| auth.get("algorithm")));

        let label = if !issuer.is_empty() && !account_name.is_empty() {
            format!("{}:{}", percent_encode(&issuer), percent_encode(&account_name))
        } else if !account_name.is_empty() {
            percent_encode(&account_name)
        } else if !issuer.is_empty() {
            percent_encode(&issuer)
        } else {
            "Authenticator".to_owned()
        };

        let scheme_type = if auth_type == 1 { "hotp" } else { "totp" };
        let mut uri = Zeroizing::new(format!(
            "otpauth://{scheme_type}/{label}?secret={}&algorithm={algo}&digits={digits}",
            cleaned_secret.as_str()
        ));
        if !issuer.is_empty() {
            uri.push_str("&issuer=");
            uri.push_str(&percent_encode(&issuer));
        }
        if auth_type == 1 {
            uri.push_str(&format!("&counter={counter}"));
        } else {
            uri.push_str(&format!("&period={period}"));
        }
        if auth_type == 4 {
            uri.push_str("&encoder=steam");
        } else if auth_type == 3
            && let Some(pin) = json_str_ci(auth, &["Pin", "pin"])
            && !pin.trim().is_empty()
        {
            uri.push_str("&encoder=motp&pin=");
            uri.push_str(&percent_encode(pin.trim()));
        }

        accounts.push(MigratedOtpAccount {
            issuer,
            account_name,
            otpauth_uri_utf8: Zeroizing::new(uri.as_bytes().to_vec()),
        });
    }

    Ok(accounts)
}

fn json_str_ci<'a>(obj: &'a JsonValue, keys: &[&str]) -> Option<&'a str> {
    keys.iter().find_map(|k| obj.get(*k).and_then(JsonValue::as_str))
}

fn parse_stratum_algorithm(val: Option<&JsonValue>) -> &'static str {
    match val {
        Some(JsonValue::Number(n)) => match n.as_u64() {
            Some(1) => "SHA256",
            Some(2) => "SHA512",
            _ => "SHA1",
        },
        Some(JsonValue::String(s)) => {
            if s.eq_ignore_ascii_case("sha256") {
                "SHA256"
            } else if s.eq_ignore_ascii_case("sha512") {
                "SHA512"
            } else {
                "SHA1"
            }
        }
        _ => "SHA1",
    }
}

fn normalize_totp_field(
    raw: &str,
    title: &str,
    username: &str,
) -> Option<Zeroizing<Vec<u8>>> {
    if raw.starts_with("otpauth://") {
        return Some(Zeroizing::new(raw.as_bytes().to_vec()));
    }
    if let Some(steam_secret) = raw.strip_prefix("steam://") {
        let cleaned = steam_secret.trim().to_ascii_uppercase();
        if !cleaned.is_empty() {
            let label = if !username.is_empty() {
                percent_encode(username)
            } else {
                percent_encode(title)
            };
            let built = Zeroizing::new(format!(
                "otpauth://totp/{label}?secret={cleaned}&digits=5&period=30&encoder=steam"
            ));
            return Some(Zeroizing::new(built.as_bytes().to_vec()));
        }
    }
    let cleaned = Zeroizing::new(
        raw.chars()
            .filter(|c| !c.is_whitespace() && *c != '-')
            .map(|c| c.to_ascii_uppercase())
            .collect::<String>(),
    );
    let is_valid_base32 = !cleaned.is_empty()
        && cleaned
            .bytes()
            .all(|b| matches!(b, b'A'..=b'Z' | b'2'..=b'7' | b'='));
    if is_valid_base32 {
        let label = if !username.is_empty() {
            format!("{}:{}", percent_encode(title), percent_encode(username))
        } else {
            percent_encode(title)
        };
        let built = Zeroizing::new(format!(
            "otpauth://totp/{label}?secret={}&period=30",
            cleaned.as_str()
        ));
        Some(Zeroizing::new(built.as_bytes().to_vec()))
    } else {
        None
    }
}

fn percent_encode(input: &str) -> String {
    let mut out = String::with_capacity(input.len());
    for b in input.bytes() {
        if b.is_ascii_alphanumeric() || matches!(b, b'-' | b'_' | b'.' | b'~') {
            out.push(b as char);
        } else {
            out.push_str(&format!("%{b:02X}"));
        }
    }
    out
}
