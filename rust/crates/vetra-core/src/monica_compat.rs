use std::collections::HashSet;

use base64::Engine;
use base64::engine::general_purpose::STANDARD as BASE64_STD;
use keepass::db::{EntryMut, EntryRef, Value};
use serde_json::{Map as JsonMap, Value as JsonValue};
use vetra_crypto::steam::{
    SteamMaFile, SteamMaSession, export_steam_mafile, is_encrypted_mafile_payload,
    parse_steam_mafile,
};
use vetra_crypto::totp::{
    KeePassOtpWritePlan, OtpAlgorithm, OtpConfig, OtpKind, build_keepass_otp_write_plan,
    encode_base32, format_otpauth_uri, is_keepass_otp_field_key, parse_keepass_entry_otp_fields,
    parse_otpauth_uri,
};
use zeroize::Zeroizing;

use crate::models::{CustomFieldMeta, EntryDraft, EntryKind};
use crate::{
    FIELD_CARD_CVV, FIELD_CARD_NUMBER, FIELD_STEAM_ACCESS_TOKEN, FIELD_STEAM_ACCOUNT_NAME,
    FIELD_STEAM_DEVICE_ID, FIELD_STEAM_ID, FIELD_STEAM_IDENTITY_SECRET, FIELD_STEAM_RAW_MAFILE,
    FIELD_STEAM_REFRESH_TOKEN, FIELD_STEAM_REVOCATION_CODE, FIELD_STEAM_SERIAL_NUMBER,
    FIELD_STEAM_SHARED_SECRET, FIELD_STEAM_TOKEN_GID,
};

pub(crate) const FIELD_MONICA_ITEM_TYPE: &str = "MonicaItemType";
pub(crate) const FIELD_MONICA_ITEM_DATA: &str = "MonicaItemData";
pub(crate) const FIELD_MONICA_ITEM_NOTES: &str = "MonicaItemNotes";
pub(crate) const FIELD_MONICA_IS_FAVORITE: &str = "MonicaIsFavorite";
pub(crate) const FIELD_MONICA_LOGIN_TYPE: &str = "MonicaLoginType";
pub(crate) const FIELD_MONICA_TYPE: &str = "Monica.Type";
pub(crate) const FIELD_APP_PACKAGE_NAME: &str = "App Package Name";
pub(crate) const FIELD_KP2A_URL: &str = "KP2A_URL";

pub(crate) const FIELD_CARD_HOLDER: &str = "CardHolder";
pub(crate) const FIELD_CARD_EXPIRY: &str = "CardExpiry";
pub(crate) const FIELD_CARD_PIN: &str = "CardPin";
pub(crate) const FIELD_CARD_BRAND: &str = "CardBrand";
pub(crate) const FIELD_CARD_BANK: &str = "CardBank";
pub(crate) const FIELD_CARD_BILLING_ADDRESS: &str = "CardBillingAddress";

pub(crate) const MONICA_CARD_NUMBER: &str = "Card Number";
pub(crate) const MONICA_CARD_HOLDER: &str = "Card Holder";
pub(crate) const MONICA_EXPIRY_MONTH: &str = "Expiry Month";
pub(crate) const MONICA_EXPIRY_YEAR: &str = "Expiry Year";
pub(crate) const MONICA_CARD_EXPIRY: &str = "Card Expiry";

/// Tag delimiters aligned with KeePass 2.x / keepass-rs (`;`, `,`, `:`, `\t`).
pub(crate) const TAG_DELIMITERS: [char; 4] = [';', ',', ':', '\t'];

/// Normalize entry tags by splitting on KeePass delimiters (`;`, `,`, `:`, `\t`),
/// trimming whitespace, dropping empties, and deduplicating ASCII case-insensitively.
///
/// Unknown XML passthrough boundary (#13):
/// `keepass-rs` preserves unknown child XML nodes (including nested `Protected="True"`
/// inner-stream values) on `<KeePassFile>`, `<Meta>`, `<Root>`, `<Group>`, and `<Entry>`.
/// Deleted nodes and leaf inner XML inside `<History><Entry>` are outside structural
/// passthrough.
pub(crate) fn normalize_entry_tags(tags: &[String]) -> Vec<String> {
    let mut out = Vec::new();
    let mut seen = HashSet::new();
    for raw in tags {
        for part in raw.split(TAG_DELIMITERS) {
            let trimmed = part.trim();
            if !trimmed.is_empty() && seen.insert(trimmed.to_ascii_lowercase()) {
                out.push(trimmed.to_owned());
            }
        }
    }
    out
}
pub(crate) const MONICA_CARD_CVV: &str = "Card CVV";
pub(crate) const MONICA_CARD_PIN: &str = "PIN";
pub(crate) const MONICA_CARD_BANK: &str = "Bank Name";
pub(crate) const MONICA_CARD_BRAND: &str = "Brand";
pub(crate) const MONICA_CARD_BILLING_ADDRESS: &str = "Billing Address";

pub(crate) const FIELD_DOC_TYPE: &str = "DocType";
pub(crate) const FIELD_DOC_NUMBER: &str = "DocNumber";
pub(crate) const FIELD_DOC_FULL_NAME: &str = "DocFullName";
pub(crate) const FIELD_DOC_ISSUING_COUNTRY: &str = "DocIssuingCountry";
pub(crate) const FIELD_DOC_ISSUING_AUTHORITY: &str = "DocIssuingAuthority";
pub(crate) const FIELD_DOC_ISSUE_DATE: &str = "DocIssueDate";
pub(crate) const FIELD_DOC_EXPIRY_DATE: &str = "DocExpiryDate";
pub(crate) const FIELD_DOC_BIRTH_DATE: &str = "DocBirthDate";

/// All KeePass 2.x / KeePassXC / KeePassDX / Monica OTP field names that must be
/// cleaned up on TOTP clear/update to prevent stale-field "resurrection".
pub(crate) const ALL_OTP_FIELD_KEYS: &[&str] = &[
    "otp",
    "TOTP Seed",
    "TOTP Settings",
    "TOTP Period",
    "TOTP Digits",
    "TOTP Algorithm",
    "OTP Type",
    "HOTP Counter",
    "TOTPSeed",
    "TOTPSettings",
    "TOTPPeriod",
    "TOTPDigits",
    "TOTPAlgorithm",
    "OTPType",
    "TOTP Type",
    "TOTPType",
    "HOTPCounter",
    "TimeOtp-Secret",
    "TimeOtp-Secret-Hex",
    "TimeOtp-Secret-Base32",
    "TimeOtp-Secret-Base64",
    "TimeOtp-Length",
    "TimeOtp-Period",
    "TimeOtp-Algorithm",
    "HmacOtp-Secret",
    "HmacOtp-Secret-Hex",
    "HmacOtp-Secret-Base32",
    "HmacOtp-Secret-Base64",
    "HmacOtp-Counter",
    "MonicaTotpData",
];

pub(crate) fn is_otp_field_key(key: &str) -> bool {
    is_keepass_otp_field_key(key)
        || ALL_OTP_FIELD_KEYS
            .iter()
            .any(|otp_key| key.eq_ignore_ascii_case(otp_key))
}

pub(crate) fn is_extra_url_field_key(key: &str) -> bool {
    if key.eq_ignore_ascii_case(FIELD_KP2A_URL) {
        return true;
    }
    if key.len() > 9 && key[..9].eq_ignore_ascii_case("KP2A_URL_") {
        let rest = &key[9..];
        return !rest.is_empty() && rest.chars().all(|c| c.is_ascii_digit());
    }
    if key.len() > 4 && key[..4].eq_ignore_ascii_case("URL_") {
        let rest = &key[4..];
        return !rest.is_empty() && rest.chars().all(|c| c.is_ascii_digit());
    }
    false
}

pub(crate) fn is_monica_managed_field(key: &str) -> bool {
    let low = key.to_ascii_lowercase();
    key.starts_with("Monica")
        || low.starts_with("monica_")
        || low.starts_with("monica.")
        || low.starts_with("_etm_")
        || matches!(key, "Passkey" | FIELD_APP_PACKAGE_NAME | "App Name")
        || is_otp_field_key(key)
        || is_extra_url_field_key(key)
}

pub(crate) fn is_monica_favorite(entry: &EntryRef<'_>) -> bool {
    entry
        .get(FIELD_MONICA_IS_FAVORITE)
        .is_some_and(|v| v.trim().eq_ignore_ascii_case("true"))
}

pub(crate) fn is_monica_steam_entry(entry: &EntryRef<'_>) -> bool {
    if entry
        .get(FIELD_MONICA_LOGIN_TYPE)
        .is_some_and(|v| v.trim().eq_ignore_ascii_case("STEAM_MAFILE"))
    {
        return true;
    }
    if entry.get(FIELD_MONICA_TYPE).is_some_and(|v| {
        let low = v.trim().to_ascii_lowercase();
        low == "steam_mafile_v1" || low == "steam_mafile_pending_v1"
    }) {
        return true;
    }
    entry
        .attachments_named()
        .any(|(name, _)| name.trim().to_ascii_lowercase().ends_with(".mafile"))
}

const MAX_FALLBACK_MAFILE_BYTES: usize = 1024 * 1024;

/// Extract a `SteamMaFile` from a Vetra or Monica Steam Guard entry.
pub(crate) fn extract_steam_mafile_from_entry(entry: &EntryRef<'_>) -> Option<SteamMaFile> {
    if let Some(raw) = entry.get(FIELD_STEAM_RAW_MAFILE)
        && let Ok(ma) = parse_steam_mafile(raw.as_bytes(), None, None)
    {
        return Some(ma);
    }
    for (name, att) in entry.attachments_named() {
        if name.trim().to_ascii_lowercase().ends_with(".mafile")
            && let Ok(ma) = parse_steam_mafile(att.data.get(), None, None)
        {
            return Some(ma);
        }
    }
    // Fallback: inspect non-`.mafile` attachments (<= 1 MiB) when the entry is marked as a
    // Monica Steam entry or has a small JSON-like attachment containing a valid maFile payload.
    let marked_steam = is_monica_steam_entry(entry);
    for (name, att) in entry.attachments_named() {
        let trimmed_name = name.trim().to_ascii_lowercase();
        if trimmed_name.ends_with(".mafile") {
            continue;
        }
        let bytes = att.data.get();
        if bytes.is_empty() || bytes.len() > MAX_FALLBACK_MAFILE_BYTES {
            continue;
        }
        if (marked_steam || trimmed_name.contains("mafile") || trimmed_name.ends_with(".json"))
            && let Ok(ma) = parse_steam_mafile(bytes, None, None)
        {
            return Some(ma);
        }
    }
    None
}

pub(crate) fn find_steam_mafile_attachment_name(entry: &EntryRef<'_>) -> Option<String> {
    entry
        .attachments_named()
        .find(|(name, _)| name.trim().to_ascii_lowercase().ends_with(".mafile"))
        .map(|(name, _)| name.to_owned())
}

pub(crate) fn sanitize_mafile_attachment_name(account_name: &str, steam_id: &str) -> String {
    let base = if !account_name.trim().is_empty() {
        account_name.trim()
    } else if !steam_id.trim().is_empty() {
        steam_id.trim()
    } else {
        "steam"
    };
    let sanitized: String = base
        .chars()
        .map(|c| {
            if c.is_ascii_alphanumeric() || matches!(c, '_' | '-' | '.') {
                c
            } else {
                '_'
            }
        })
        .collect();
    let trimmed = sanitized.trim_matches('_');
    let stem = if trimmed.is_empty() { "steam" } else { trimmed };
    format!("{stem}.maFile")
}

/// Update or attach a Monica-compatible `*.maFile` JSON attachment on a Steam Guard entry.
pub(crate) fn sync_monica_steam_mafile_attachment(
    entry: &mut EntryMut<'_>,
    ma: &SteamMaFile,
    steam_id: &str,
) {
    let existing_name = find_steam_mafile_attachment_name(&entry.as_ref());
    let existing_bytes = existing_name.as_ref().and_then(|name| {
        entry
            .as_ref()
            .attachments_named()
            .find(|(n, _)| n == name)
            .map(|(_, att)| att.data.get().to_vec())
    });

    // Never overwrite an encrypted SDA/Monica .maFile attachment with plaintext JSON.
    if existing_bytes.as_deref().is_some_and(is_encrypted_mafile_payload) {
        return;
    }

    // Preserve any extra Monica-specific JSON fields (e.g. monica_display_name, steamLoginSecure)
    let mut obj = existing_bytes
        .as_deref()
        .and_then(|b| serde_json::from_slice::<JsonValue>(b).ok())
        .and_then(|v| v.as_object().cloned())
        .unwrap_or_default();

    obj.insert("shared_secret".to_owned(), JsonValue::String(ma.shared_secret.clone()));
    if !ma.identity_secret.is_empty() {
        obj.insert("identity_secret".to_owned(), JsonValue::String(ma.identity_secret.clone()));
    }
    if !ma.account_name.is_empty() {
        obj.insert("account_name".to_owned(), JsonValue::String(ma.account_name.clone()));
    }
    if !steam_id.is_empty() {
        obj.insert("steamid".to_owned(), JsonValue::String(steam_id.to_owned()));
    }
    if !ma.device_id.is_empty() {
        obj.insert("device_id".to_owned(), JsonValue::String(ma.device_id.clone()));
    }
    if !ma.revocation_code.is_empty() {
        obj.insert("revocation_code".to_owned(), JsonValue::String(ma.revocation_code.clone()));
    }
    if !ma.serial_number.is_empty() {
        obj.insert("serial_number".to_owned(), JsonValue::String(ma.serial_number.clone()));
    }
    if !ma.token_gid.is_empty() {
        obj.insert("token_gid".to_owned(), JsonValue::String(ma.token_gid.clone()));
    }
    if !ma.uri.is_empty() {
        obj.insert("uri".to_owned(), JsonValue::String(ma.uri.clone()));
    }

    if let Some(sess) = &ma.session {
        let mut sess_obj = obj
            .get("Session")
            .and_then(JsonValue::as_object)
            .cloned()
            .unwrap_or_default();
        if !steam_id.is_empty() {
            sess_obj.insert("SteamID".to_owned(), JsonValue::String(steam_id.to_owned()));
        }
        if !ma.account_name.is_empty() {
            sess_obj.insert("AccountName".to_owned(), JsonValue::String(ma.account_name.clone()));
        }
        if !ma.device_id.is_empty() {
            sess_obj.insert("DeviceID".to_owned(), JsonValue::String(ma.device_id.clone()));
        }
        match &sess.access_token {
            Some(at) if !at.is_empty() => {
                sess_obj.insert("AccessToken".to_owned(), JsonValue::String(at.clone()));
                obj.insert("access_token".to_owned(), JsonValue::String(at.clone()));
                let login_secure = if !steam_id.is_empty() {
                    format!("{steam_id}%7C%7C{at}")
                } else {
                    at.clone()
                };
                sess_obj.insert(
                    "SteamLoginSecure".to_owned(),
                    JsonValue::String(login_secure.clone()),
                );
                obj.insert("steamLoginSecure".to_owned(), JsonValue::String(login_secure));
                sess_obj.insert("OAuthToken".to_owned(), JsonValue::String(at.clone()));
            }
            _ => {
                sess_obj.remove("AccessToken");
                obj.remove("access_token");
                sess_obj.remove("SteamLoginSecure");
                obj.remove("steamLoginSecure");
                sess_obj.remove("OAuthToken");
            }
        }
        match &sess.refresh_token {
            Some(rt) if !rt.is_empty() => {
                sess_obj.insert("RefreshToken".to_owned(), JsonValue::String(rt.clone()));
                obj.insert("refresh_token".to_owned(), JsonValue::String(rt.clone()));
            }
            _ => {
                sess_obj.remove("RefreshToken");
                obj.remove("refresh_token");
            }
        }
        obj.insert("Session".to_owned(), JsonValue::Object(sess_obj));
    } else {
        obj.remove("access_token");
        obj.remove("refresh_token");
        obj.remove("steamLoginSecure");
        if let Some(sess_obj) = obj.get_mut("Session").and_then(JsonValue::as_object_mut) {
            sess_obj.remove("AccessToken");
            sess_obj.remove("RefreshToken");
            sess_obj.remove("SteamLoginSecure");
            sess_obj.remove("OAuthToken");
        }
    }

    if let Ok(json_bytes) = serde_json::to_vec_pretty(&JsonValue::Object(obj)) {
        let att_name = existing_name
            .unwrap_or_else(|| sanitize_mafile_attachment_name(&ma.account_name, steam_id));
        let existing_att_id = entry
            .as_ref()
            .attachment_ids()
            .find(|(n, _)| *n == att_name)
            .map(|(_, id)| id);
        if let Some(att_id) = existing_att_id {
            entry.remove_attachment_by_id(att_id);
        }
        // Match Monica SteamKeePassAccountStore: store .maFile as a protected binary attachment
        entry.add_attachment(att_name, Value::protected(json_bytes));
    }

    entry.set_unprotected(FIELD_MONICA_LOGIN_TYPE, "STEAM_MAFILE");
    if entry.as_ref().get(FIELD_MONICA_TYPE).is_none() {
        entry.set_unprotected(FIELD_MONICA_TYPE, "steam_mafile_v1");
    }
}

pub(crate) fn build_steam_mafile_from_entry(entry: &EntryRef<'_>) -> Option<SteamMaFile> {
    let mut ma = if let Some(parsed) = extract_steam_mafile_from_entry(entry) {
        parsed
    } else {
        let shared_secret = entry.get(FIELD_STEAM_SHARED_SECRET)?;
        SteamMaFile {
            shared_secret: shared_secret.to_owned(),
            serial_number: entry.get(FIELD_STEAM_SERIAL_NUMBER).unwrap_or_default().to_owned(),
            revocation_code: entry.get(FIELD_STEAM_REVOCATION_CODE).unwrap_or_default().to_owned(),
            uri: entry.get("otp").unwrap_or_default().to_owned(),
            server_time: None,
            account_name: entry
                .get(FIELD_STEAM_ACCOUNT_NAME)
                .or_else(|| entry.get_username())
                .unwrap_or_default()
                .to_owned(),
            token_gid: entry.get(FIELD_STEAM_TOKEN_GID).unwrap_or_default().to_owned(),
            identity_secret: entry.get(FIELD_STEAM_IDENTITY_SECRET).unwrap_or_default().to_owned(),
            secret_1: String::new(),
            status: 1,
            device_id: entry.get(FIELD_STEAM_DEVICE_ID).unwrap_or_default().to_owned(),
            fully_enrolled: true,
            session: None,
            extra: Default::default(),
        }
    };

    if let Some(ss) = entry.get(FIELD_STEAM_SHARED_SECRET)
        && !ss.is_empty()
    {
        ma.shared_secret = ss.to_owned();
    }
    if let Some(is) = entry.get(FIELD_STEAM_IDENTITY_SECRET)
        && !is.is_empty()
    {
        ma.identity_secret = is.to_owned();
    }
    if let Some(acc) = entry.get(FIELD_STEAM_ACCOUNT_NAME)
        && !acc.is_empty()
    {
        ma.account_name = acc.to_owned();
    }
    if let Some(dev) = entry.get(FIELD_STEAM_DEVICE_ID)
        && !dev.is_empty()
    {
        ma.device_id = dev.to_owned();
    }

    let access_token = entry
        .get(FIELD_STEAM_ACCESS_TOKEN)
        .map(ToOwned::to_owned)
        .or_else(|| ma.session.as_ref().and_then(|s| s.access_token.clone()));
    let refresh_token = entry
        .get(FIELD_STEAM_REFRESH_TOKEN)
        .map(ToOwned::to_owned)
        .or_else(|| ma.session.as_ref().and_then(|s| s.refresh_token.clone()));
    let steam_id = entry
        .get(FIELD_STEAM_ID)
        .filter(|s| !s.is_empty())
        .map(|s| JsonValue::String(s.to_owned()))
        .or_else(|| ma.session.as_ref().and_then(|s| s.steam_id.clone()));

    if access_token.is_some() || refresh_token.is_some() || steam_id.is_some() {
        let sess = ma.session.get_or_insert_with(SteamMaSession::default);
        if steam_id.is_some() {
            sess.steam_id = steam_id;
        }
        sess.access_token = access_token;
        sess.refresh_token = refresh_token;
    }

    Some(ma)
}

pub(crate) fn update_steam_mafile_tokens(
    entry: &mut EntryMut<'_>,
    access_token: Option<&str>,
    refresh_token: Option<&str>,
    clear_access: bool,
    clear_refresh: bool,
) {
    let is_monica = is_monica_steam_entry(&entry.as_ref());
    let has_raw = entry.as_ref().get(FIELD_STEAM_RAW_MAFILE).is_some();
    if !is_monica && !has_raw {
        return;
    }
    let Some(mut ma) = build_steam_mafile_from_entry(&entry.as_ref()) else {
        return;
    };
    let steam_id = entry
        .as_ref()
        .get(FIELD_STEAM_ID)
        .map(ToOwned::to_owned)
        .or_else(|| ma.session.as_ref().and_then(SteamMaSession::steam_id_string))
        .unwrap_or_default();
    let sess = ma.session.get_or_insert_with(SteamMaSession::default);
    if clear_access {
        sess.access_token = None;
    } else if let Some(at) = access_token {
        sess.access_token = Some(at.to_owned());
    }
    if clear_refresh {
        sess.refresh_token = None;
    } else if let Some(rt) = refresh_token {
        sess.refresh_token = Some(rt.to_owned());
    }

    if let Ok(raw) = export_steam_mafile(&ma)
        && let Ok(s) = std::str::from_utf8(&raw)
    {
        entry.set_protected(FIELD_STEAM_RAW_MAFILE, s);
    }
    if is_monica {
        sync_monica_steam_mafile_attachment(entry, &ma, &steam_id);
    }
}

/// Collect all URLs from an entry in canonical order:
/// `URL`, `KP2A_URL`, `KP2A_URL_1..N`, `URL_1..N`, deduplicated.
pub(crate) fn collect_entry_urls(
    primary_url: Option<&str>,
    fields: &std::collections::HashMap<String, Value<String>>,
) -> Vec<String> {
    let mut urls = Vec::new();
    let mut seen = HashSet::new();
    let mut push_unique = |raw: &str| {
        let trimmed = raw.trim();
        if !trimmed.is_empty() && seen.insert(trimmed.to_owned()) {
            urls.push(trimmed.to_owned());
        }
    };

    if let Some(u) = primary_url {
        push_unique(u);
    }
    if let Some(v) = fields.get(FIELD_KP2A_URL) {
        push_unique(v.get());
    }

    let mut kp2a_numbered: Vec<(usize, &str)> = Vec::new();
    let mut url_numbered: Vec<(usize, &str)> = Vec::new();
    for (k, v) in fields {
        if let Some(rest) = k.strip_prefix("KP2A_URL_")
            && let Ok(n) = rest.parse::<usize>()
        {
            kp2a_numbered.push((n, v.get()));
        } else if let Some(rest) = k.strip_prefix("URL_")
            && let Ok(n) = rest.parse::<usize>()
        {
            url_numbered.push((n, v.get()));
        }
    }
    kp2a_numbered.sort_by_key(|(n, _)| *n);
    for (_, val) in kp2a_numbered {
        push_unique(val);
    }
    url_numbered.sort_by_key(|(n, _)| *n);
    for (_, val) in url_numbered {
        push_unique(val);
    }
    urls
}

/// Write URLs back to an entry using Monica / Keepass2Android convention:
/// `urls[0]` -> `URL`, `urls[1]` -> `KP2A_URL`, `urls[2]` -> `KP2A_URL_1`, `urls[3]` -> `KP2A_URL_2`, ...
pub(crate) fn write_entry_urls(entry: &mut EntryMut<'_>, urls: &[String]) {
    let mut cleaned: Vec<String> = Vec::new();
    let mut seen = HashSet::new();
    for raw in urls {
        let trimmed = raw.trim();
        if !trimmed.is_empty() && seen.insert(trimmed.to_owned()) {
            cleaned.push(trimmed.to_owned());
        }
    }

    let existing = collect_entry_urls(entry.as_ref().get_url(), &entry.fields);
    if existing == cleaned {
        return;
    }

    let old_extra: Vec<String> = entry
        .fields
        .keys()
        .filter(|k| is_extra_url_field_key(k))
        .cloned()
        .collect();
    for k in old_extra {
        entry.fields.remove(&k);
    }

    if let Some(first) = cleaned.first() {
        entry.set_unprotected("URL", first);
    } else {
        entry.fields.remove("URL");
    }
    for (idx, extra) in cleaned.iter().skip(1).enumerate() {
        if idx == 0 {
            entry.set_unprotected(FIELD_KP2A_URL, extra);
        } else {
            entry.set_unprotected(format!("KP2A_URL_{idx}"), extra);
        }
    }
}

/// Check if an entry matches an Android package name via `App Package Name` field.
pub(crate) fn entry_matches_android_package(entry: &EntryRef<'_>, pkg_lower: &str) -> bool {
    let Some(raw) = entry.get(FIELD_APP_PACKAGE_NAME) else {
        return false;
    };
    raw.split([',', ';', ' ', '\n', '\t'])
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .any(|tok| tok.eq_ignore_ascii_case(pkg_lower))
}

/// Resolve OTP config from standard `otp`, `TOTP Seed`/`Settings`, KeePass 2.x `TimeOtp-*` / `HmacOtp-*`,
/// or a Monica Steam `.maFile` attachment.
pub(crate) fn resolve_otp_config(entry: &EntryRef<'_>) -> Option<OtpConfig> {
    if let Some(cfg) = parse_keepass_entry_otp_fields(|k| entry.get(k)) {
        return Some(cfg);
    }
    // Fallback: Steam Guard entry with shared_secret or Monica .maFile attachment
    let shared_secret_b64 = entry
        .get(FIELD_STEAM_SHARED_SECRET)
        .map(ToOwned::to_owned)
        .or_else(|| extract_steam_mafile_from_entry(entry).map(|ma| ma.shared_secret.clone()))?;
    let raw = BASE64_STD.decode(shared_secret_b64.trim()).ok()?;
    if raw.is_empty() {
        return None;
    }
    Some(OtpConfig {
        kind: OtpKind::Totp,
        secret: Zeroizing::new(raw),
        algorithm: OtpAlgorithm::Steam,
        digits: 5,
        period_sec: 30,
        counter: 0,
        pin: Zeroizing::new(String::new()),
    })
}

/// Check if an entry has any valid OTP configuration.
pub(crate) fn entry_has_otp(entry: &EntryRef<'_>) -> bool {
    entry.fields.contains_key("otp")
        || entry.fields.contains_key("TOTP Seed")
        || entry.fields.contains_key("TOTPSeed")
        || entry.fields.contains_key("TimeOtp-Secret")
        || entry.fields.contains_key("TimeOtp-Secret-Hex")
        || entry.fields.contains_key("TimeOtp-Secret-Base32")
        || entry.fields.contains_key("TimeOtp-Secret-Base64")
        || entry.fields.contains_key("HmacOtp-Secret")
        || entry.fields.contains_key("HmacOtp-Secret-Hex")
        || entry.fields.contains_key("HmacOtp-Secret-Base32")
        || entry.fields.contains_key("HmacOtp-Secret-Base64")
        || is_monica_steam_entry(entry)
}

/// Remove all existing KeePass / Monica OTP keys and apply a `KeePassOtpWritePlan`.
pub(crate) fn apply_otp_write_plan(
    entry: &mut EntryMut<'_>,
    plan: &KeePassOtpWritePlan,
    override_otp_uri: Option<&str>,
) {
    let otp_keys_to_remove: Vec<String> = entry
        .fields
        .keys()
        .filter(|existing| is_otp_field_key(existing))
        .cloned()
        .collect();
    for key in otp_keys_to_remove {
        entry.fields.remove(&key);
    }
    for field in &plan.fields {
        let value = if field.key == "otp" {
            override_otp_uri.unwrap_or(field.value.as_str())
        } else {
            field.value.as_str()
        };
        if field.protected {
            entry.set_protected(field.key, value);
        } else {
            entry.set_unprotected(field.key, value);
        }
    }
}

/// Keep `MonicaItemData` in sync if this entry is a Monica `TOTP` item.
pub(crate) fn sync_monica_totp_item_data(entry: &mut EntryMut<'_>, cfg: &OtpConfig) {
    let is_monica_totp = entry
        .as_ref()
        .get(FIELD_MONICA_ITEM_TYPE)
        .is_some_and(|t| t.eq_ignore_ascii_case("TOTP"));
    if is_monica_totp
        && let Some(raw_json) = entry
            .as_ref()
            .get(FIELD_MONICA_ITEM_DATA)
            .map(ToOwned::to_owned)
        && let Ok(JsonValue::Object(mut map)) = serde_json::from_str::<JsonValue>(&raw_json)
    {
        let secret_val = if cfg.kind == OtpKind::Motp {
            String::from_utf8_lossy(&cfg.secret).into_owned()
        } else {
            encode_base32(&cfg.secret).as_str().to_owned()
        };
        map.insert("secret".to_owned(), JsonValue::String(secret_val));
        map.insert("period".to_owned(), JsonValue::from(cfg.period_sec));
        map.insert("digits".to_owned(), JsonValue::from(cfg.digits));
        let alg = match cfg.algorithm {
            OtpAlgorithm::Sha1 | OtpAlgorithm::Steam => "SHA1",
            OtpAlgorithm::Sha256 => "SHA256",
            OtpAlgorithm::Sha512 => "SHA512",
        };
        map.insert("algorithm".to_owned(), JsonValue::String(alg.to_owned()));
        let otp_type = if cfg.algorithm == OtpAlgorithm::Steam {
            "STEAM"
        } else {
            match cfg.kind {
                OtpKind::Totp => "TOTP",
                OtpKind::Hotp => "HOTP",
                OtpKind::Yandex => "YANDEX",
                OtpKind::Motp => "MOTP",
            }
        };
        map.insert("otpType".to_owned(), JsonValue::String(otp_type.to_owned()));
        if cfg.kind == OtpKind::Hotp {
            map.insert("counter".to_owned(), JsonValue::from(cfg.counter));
        } else {
            map.remove("counter");
        }
        if matches!(cfg.kind, OtpKind::Motp | OtpKind::Yandex) && !cfg.pin.is_empty() {
            map.insert(
                "pin".to_owned(),
                JsonValue::String(cfg.pin.as_str().to_owned()),
            );
        } else {
            map.remove("pin");
        }
        if let Ok(serialized) = serde_json::to_string(&JsonValue::Object(map)) {
            entry.set_protected(FIELD_MONICA_ITEM_DATA, serialized);
        }
    }
}

/// Apply TOTP update or clear cleanly across ALL KeePass / Monica OTP keys.
pub(crate) fn apply_totp_update(entry: &mut EntryMut<'_>, totp_str: &str, draft_kind: EntryKind) {
    // Capture any existing mOTP PIN before scrubbing old OTP keys so PIN metadata
    // is preserved when updating an mOTP entry whose URI omits `pin=`.
    let existing_motp_pin: Option<String> = entry
        .as_ref()
        .get("otp")
        .and_then(|u| parse_otpauth_uri(u).ok())
        .filter(|c| c.kind == OtpKind::Motp && !c.pin.is_empty())
        .map(|c| c.pin.as_str().to_owned())
        .or_else(|| read_monica_json_str(&entry.as_ref(), &["pin"]));

    let trimmed = totp_str.trim();
    if trimmed.is_empty() {
        let otp_keys_to_remove: Vec<String> = entry
            .fields
            .keys()
            .filter(|existing| is_otp_field_key(existing))
            .cloned()
            .collect();
        for key in otp_keys_to_remove {
            entry.fields.remove(&key);
        }
        // If this was a Monica TOTP item, also scrub stale TOTP fields from MonicaItemData
        let is_monica_totp = entry
            .as_ref()
            .get(FIELD_MONICA_ITEM_TYPE)
            .is_some_and(|t| t.eq_ignore_ascii_case("TOTP"));
        if is_monica_totp {
            if let Some(raw_json) = entry
                .as_ref()
                .get(FIELD_MONICA_ITEM_DATA)
                .map(ToOwned::to_owned)
                && let Ok(JsonValue::Object(mut map)) = serde_json::from_str::<JsonValue>(&raw_json)
            {
                for k in [
                    "secret",
                    "issuer",
                    "accountName",
                    "period",
                    "digits",
                    "algorithm",
                    "otpType",
                    "counter",
                    "pin",
                    "link",
                ] {
                    map.remove(k);
                }
                if map.is_empty() {
                    entry.fields.remove(FIELD_MONICA_ITEM_DATA);
                } else if let Ok(serialized) = serde_json::to_string(&JsonValue::Object(map)) {
                    entry.set_protected(FIELD_MONICA_ITEM_DATA, serialized);
                }
            }
            if draft_kind != EntryKind::TotpOnly {
                entry.fields.remove(FIELD_MONICA_ITEM_TYPE);
            }
        }
        return;
    }

    if let Ok(mut cfg) = parse_otpauth_uri(trimmed) {
        let effective_uri: Zeroizing<String> = if cfg.kind == OtpKind::Motp
            && cfg.pin.is_empty()
            && let Some(prev_pin) = existing_motp_pin.filter(|p| !p.trim().is_empty())
        {
            cfg.pin = Zeroizing::new(prev_pin);
            let label = entry.as_ref().get_title().unwrap_or("Account").to_owned();
            format_otpauth_uri(&cfg, &label, None)
        } else {
            Zeroizing::new(trimmed.to_owned())
        };
        let plan = build_keepass_otp_write_plan(&cfg, Some(effective_uri.as_str()));
        apply_otp_write_plan(entry, &plan, Some(effective_uri.as_str()));
        sync_monica_totp_item_data(entry, &cfg);
    } else {
        let otp_keys_to_remove: Vec<String> = entry
            .fields
            .keys()
            .filter(|existing| is_otp_field_key(existing))
            .cloned()
            .collect();
        for key in otp_keys_to_remove {
            entry.fields.remove(&key);
        }
        entry.set_protected("otp", trimmed);
    }
}

/// Read effective notes for an entry, falling back to `MonicaItemNotes` or `MonicaItemData`
/// (`content` / `notes`) when `Notes` is empty.
pub(crate) fn read_effective_notes(entry: &EntryRef<'_>) -> String {
    if let Some(notes) = entry.get("Notes")
        && !notes.is_empty()
    {
        return notes.to_owned();
    }
    if let Some(monica_notes) = entry.get(FIELD_MONICA_ITEM_NOTES)
        && !monica_notes.is_empty()
    {
        return monica_notes.to_owned();
    }
    if let Some(raw_json) = entry.get(FIELD_MONICA_ITEM_DATA)
        && let Ok(JsonValue::Object(map)) = serde_json::from_str::<JsonValue>(raw_json)
    {
        if let Some(content) = map.get("content").and_then(JsonValue::as_str)
            && !content.is_empty()
        {
            return content.to_owned();
        }
        if let Some(notes) = map.get("notes").and_then(JsonValue::as_str)
            && !notes.is_empty()
        {
            return notes.to_owned();
        }
    }
    String::new()
}

/// Synchronize Secure Note fields (`MonicaItemType="NOTE"`, `MonicaItemNotes`, `MonicaItemData`)
/// so Monica never overwrites Vetra edits with stale `MonicaItemData`.
pub(crate) fn sync_monica_secure_note(entry: &mut EntryMut<'_>, draft: &EntryDraft) {
    let is_note = draft.kind == EntryKind::SecureNote
        || entry
            .as_ref()
            .get(FIELD_MONICA_ITEM_TYPE)
            .is_some_and(|t| t.eq_ignore_ascii_case("NOTE"));
    if !is_note {
        return;
    }

    entry.set_unprotected(FIELD_MONICA_ITEM_TYPE, "NOTE");
    entry.set_protected(FIELD_MONICA_ITEM_NOTES, &draft.notes);

    let mut map = entry
        .as_ref()
        .get(FIELD_MONICA_ITEM_DATA)
        .and_then(|raw| serde_json::from_str::<JsonValue>(raw).ok())
        .and_then(|v| v.as_object().cloned())
        .unwrap_or_default();

    map.insert("content".to_owned(), JsonValue::String(draft.notes.clone()));
    if map.contains_key("notes") {
        map.insert("notes".to_owned(), JsonValue::String(draft.notes.clone()));
    }
    if map.contains_key("title") {
        map.insert("title".to_owned(), JsonValue::String(draft.title.clone()));
    }
    let norm_tags = normalize_entry_tags(&draft.tags);
    map.insert(
        "tags".to_owned(),
        JsonValue::Array(norm_tags.into_iter().map(JsonValue::String).collect()),
    );
    let is_md = match draft.plain_custom_fields.get("VETRA_NOTE_FORMAT") {
        Some(v) if v.eq_ignore_ascii_case("markdown") => true,
        Some(v) if v.eq_ignore_ascii_case("plain") => false,
        _ => map.get("isMarkdown").and_then(JsonValue::as_bool).unwrap_or(false),
    };
    map.insert("isMarkdown".to_owned(), JsonValue::Bool(is_md));

    if let Ok(serialized) = serde_json::to_string(&JsonValue::Object(map)) {
        entry.set_protected(FIELD_MONICA_ITEM_DATA, serialized);
    }
}

/// Read bank card number from Vetra `CardNumber`, Monica `"Card Number"`, or `MonicaItemData`.
pub(crate) fn read_card_number(entry: &EntryRef<'_>) -> Option<String> {
    if let Some(v) = entry.get(FIELD_CARD_NUMBER).filter(|s| !s.trim().is_empty()) {
        return Some(v.to_owned());
    }
    if let Some(v) = entry.get(MONICA_CARD_NUMBER).filter(|s| !s.trim().is_empty()) {
        return Some(v.to_owned());
    }
    read_monica_json_str(entry, &["cardNumber"])
}

/// Read bank card CVV from Vetra `CardCvv`, Monica `"Card CVV"`, or `MonicaItemData`.
pub(crate) fn read_card_cvv(entry: &EntryRef<'_>) -> Option<String> {
    if let Some(v) = entry.get(FIELD_CARD_CVV).filter(|s| !s.trim().is_empty()) {
        return Some(v.to_owned());
    }
    if let Some(v) = entry.get(MONICA_CARD_CVV).filter(|s| !s.trim().is_empty()) {
        return Some(v.to_owned());
    }
    read_monica_json_str(entry, &["cvv"])
}

/// Read a protected custom field with Monica fallback aliases (`CardPin` -> `PIN`, `DocNumber` -> JSON).
pub(crate) fn read_protected_field_with_monica_fallback(
    entry: &EntryRef<'_>,
    key: &str,
) -> Option<String> {
    if let Some(v) = entry.get(key) {
        return Some(v.to_owned());
    }
    match key {
        FIELD_CARD_NUMBER => read_card_number(entry),
        FIELD_CARD_CVV => read_card_cvv(entry),
        FIELD_CARD_PIN => entry
            .get(MONICA_CARD_PIN)
            .map(ToOwned::to_owned)
            .or_else(|| read_monica_json_str(entry, &["pin"])),
        FIELD_DOC_NUMBER => read_monica_json_str(
            entry,
            &["documentNumber", "passportNumber", "licenseNumber", "ssn"],
        ),
        _ => None,
    }
}

/// Augment `custom_fields` in `EntryDetail` with virtual Vetra fields mapped from Monica
/// Bank Card spaced keys, Document `MonicaItemData` JSON, or Note `isMarkdown` flag.
pub(crate) fn augment_detail_custom_fields(
    entry: &EntryRef<'_>,
    kind: EntryKind,
    custom_fields: &mut Vec<CustomFieldMeta>,
) {
    let mut existing: HashSet<String> = custom_fields.iter().map(|f| f.key.clone()).collect();
    let add_plain = |existing: &mut HashSet<String>,
                     custom_fields: &mut Vec<CustomFieldMeta>,
                     key: &str,
                     val: Option<String>| {
        if let Some(v) = val
            && !v.trim().is_empty()
            && existing.insert(key.to_owned())
        {
            custom_fields.push(CustomFieldMeta {
                key: key.to_owned(),
                plain_value: Some(v),
                is_protected: false,
            });
        }
    };
    let add_protected = |existing: &mut HashSet<String>,
                         custom_fields: &mut Vec<CustomFieldMeta>,
                         key: &str,
                         present: bool| {
        if present && existing.insert(key.to_owned()) {
            custom_fields.push(CustomFieldMeta {
                key: key.to_owned(),
                plain_value: None,
                is_protected: true,
            });
        }
    };

    match kind {
        EntryKind::BankCard => {
            add_protected(&mut existing, custom_fields, FIELD_CARD_NUMBER, read_card_number(entry).is_some());
            add_protected(&mut existing, custom_fields, FIELD_CARD_CVV, read_card_cvv(entry).is_some());
            add_protected(&mut existing, custom_fields, 
                FIELD_CARD_PIN,
                entry.get(MONICA_CARD_PIN).is_some_and(|s| !s.trim().is_empty())
                    || read_monica_json_str(entry, &["pin"]).is_some(),
            );
            add_plain(&mut existing, custom_fields, 
                FIELD_CARD_HOLDER,
                entry
                    .get(MONICA_CARD_HOLDER)
                    .map(ToOwned::to_owned)
                    .or_else(|| read_monica_json_str(entry, &["cardholderName"])),
            );
            add_plain(&mut existing, custom_fields, 
                FIELD_CARD_BANK,
                entry
                    .get(MONICA_CARD_BANK)
                    .map(ToOwned::to_owned)
                    .or_else(|| read_monica_json_str(entry, &["bankName"])),
            );
            add_plain(&mut existing, custom_fields, 
                FIELD_CARD_BRAND,
                entry
                    .get(MONICA_CARD_BRAND)
                    .map(ToOwned::to_owned)
                    .or_else(|| read_monica_json_str(entry, &["brand"])),
            );
            add_plain(&mut existing, custom_fields, 
                FIELD_CARD_BILLING_ADDRESS,
                entry
                    .get(MONICA_CARD_BILLING_ADDRESS)
                    .map(ToOwned::to_owned)
                    .or_else(|| read_monica_json_str(entry, &["billingAddress"])),
            );
            let month = entry
                .get(MONICA_EXPIRY_MONTH)
                .map(ToOwned::to_owned)
                .or_else(|| read_monica_json_str(entry, &["expiryMonth"]));
            let year = entry
                .get(MONICA_EXPIRY_YEAR)
                .map(ToOwned::to_owned)
                .or_else(|| read_monica_json_str(entry, &["expiryYear"]));
            let combined_expiry = match (month, year) {
                (Some(m), Some(y)) if !m.trim().is_empty() && !y.trim().is_empty() => {
                    let m = m.trim();
                    let y = y.trim();
                    let mm = if m.len() == 1 { format!("0{m}") } else { m.to_owned() };
                    Some(format!("{mm}/{y}"))
                }
                _ => entry
                    .get(MONICA_CARD_EXPIRY)
                    .or_else(|| entry.get("Expiration Date"))
                    .or_else(|| entry.get("Expiry Date"))
                    .map(ToOwned::to_owned)
                    .or_else(|| read_monica_json_str(entry, &["expiryDate"])),
            };
            add_plain(&mut existing, custom_fields, FIELD_CARD_EXPIRY, combined_expiry);
        }
        EntryKind::IdentityDoc => {
            if let Some(map) = read_monica_json_map(entry) {
                let get_s = |keys: &[&str]| -> Option<String> {
                    keys.iter()
                        .find_map(|k| map.get(*k).and_then(JsonValue::as_str))
                        .map(str::trim)
                        .filter(|s| !s.is_empty())
                        .map(ToOwned::to_owned)
                };
                add_plain(&mut existing, custom_fields, FIELD_DOC_TYPE, get_s(&["documentType"]));
                add_protected(&mut existing, custom_fields, 
                    FIELD_DOC_NUMBER,
                    get_s(&["documentNumber", "passportNumber", "licenseNumber", "ssn"]).is_some(),
                );
                let full_name = get_s(&["fullName"]).or_else(|| {
                    let parts: Vec<String> = ["firstName", "middleName", "lastName"]
                        .iter()
                        .filter_map(|k| get_s(&[*k]))
                        .collect();
                    if parts.is_empty() {
                        None
                    } else {
                        Some(parts.join(" "))
                    }
                });
                add_plain(&mut existing, custom_fields, FIELD_DOC_FULL_NAME, full_name);
                add_plain(&mut existing, custom_fields, FIELD_DOC_ISSUING_COUNTRY, get_s(&["nationality", "country"]));
                add_plain(&mut existing, custom_fields, FIELD_DOC_ISSUING_AUTHORITY, get_s(&["issuedBy"]));
                add_plain(&mut existing, custom_fields, FIELD_DOC_ISSUE_DATE, get_s(&["issuedDate"]));
                add_plain(&mut existing, custom_fields, FIELD_DOC_EXPIRY_DATE, get_s(&["expiryDate"]));
                add_plain(&mut existing, custom_fields, FIELD_DOC_BIRTH_DATE, get_s(&["birthDate", "dateOfBirth"]));
            }
        }
        EntryKind::SecureNote => {
            if let Some(map) = read_monica_json_map(entry)
                && map.get("isMarkdown").and_then(JsonValue::as_bool) == Some(true)
            {
                add_plain(&mut existing, custom_fields, "VETRA_NOTE_FORMAT", Some("markdown".to_owned()));
            }
        }
        _ => {}
    }
}

/// Synchronize Vetra BankCard fields <-> Monica `BANK_CARD` spaced keys (+ `MonicaItemData` if present).
pub(crate) fn sync_monica_bank_card(entry: &mut EntryMut<'_>, draft: &EntryDraft) {
    if draft.kind != EntryKind::BankCard {
        return;
    }
    entry.set_unprotected(FIELD_MONICA_ITEM_TYPE, "BANK_CARD");

    let card_number = resolve_protected_card_field(
        &entry.as_ref(),
        draft,
        FIELD_CARD_NUMBER,
        MONICA_CARD_NUMBER,
        "cardNumber",
    );
    let card_cvv = resolve_protected_card_field(
        &entry.as_ref(),
        draft,
        FIELD_CARD_CVV,
        MONICA_CARD_CVV,
        "cvv",
    );
    let card_pin = resolve_protected_card_field(
        &entry.as_ref(),
        draft,
        FIELD_CARD_PIN,
        MONICA_CARD_PIN,
        "pin",
    );
    let card_holder = entry.as_ref().get(FIELD_CARD_HOLDER).map(ToOwned::to_owned);
    let card_expiry = entry.as_ref().get(FIELD_CARD_EXPIRY).map(ToOwned::to_owned);
    let card_brand = entry.as_ref().get(FIELD_CARD_BRAND).map(ToOwned::to_owned);
    let card_bank = entry.as_ref().get(FIELD_CARD_BANK).map(ToOwned::to_owned);
    let card_billing = entry
        .as_ref()
        .get(FIELD_CARD_BILLING_ADDRESS)
        .map(ToOwned::to_owned);

    sync_protected_pair(entry, MONICA_CARD_NUMBER, card_number.as_deref());
    sync_protected_pair(entry, MONICA_CARD_CVV, card_cvv.as_deref());
    sync_protected_pair(entry, MONICA_CARD_PIN, card_pin.as_deref());
    sync_plain_pair(entry, MONICA_CARD_HOLDER, card_holder.as_deref());
    sync_plain_pair(entry, MONICA_CARD_BRAND, card_brand.as_deref());
    sync_plain_pair(entry, MONICA_CARD_BANK, card_bank.as_deref());
    sync_plain_pair(entry, MONICA_CARD_BILLING_ADDRESS, card_billing.as_deref());

    let (exp_month, exp_year, exp_formatted) = match card_expiry.as_deref().map(str::trim) {
        Some(raw) if !raw.is_empty() => {
            if let Some((m, y)) = parse_card_expiry(raw) {
                let formatted = format!("{m}/{y}");
                (Some(m), Some(y), Some(formatted))
            } else {
                (None, None, Some(raw.to_owned()))
            }
        }
        _ => (None, None, None),
    };
    sync_plain_pair(entry, MONICA_EXPIRY_MONTH, exp_month.as_deref());
    sync_plain_pair(entry, MONICA_EXPIRY_YEAR, exp_year.as_deref());
    sync_plain_pair(entry, MONICA_CARD_EXPIRY, exp_formatted.as_deref());

    // Sync MonicaItemData JSON if already present on the entry
    if let Some(raw_json) = entry.as_ref().get(FIELD_MONICA_ITEM_DATA).map(ToOwned::to_owned)
        && let Ok(JsonValue::Object(mut map)) = serde_json::from_str::<JsonValue>(&raw_json)
    {
        set_or_remove_json_str(&mut map, "cardNumber", card_number.as_deref());
        set_or_remove_json_str(&mut map, "cardholderName", card_holder.as_deref());
        set_or_remove_json_str(&mut map, "expiryMonth", exp_month.as_deref());
        set_or_remove_json_str(&mut map, "expiryYear", exp_year.as_deref());
        set_or_remove_json_str(&mut map, "cvv", card_cvv.as_deref());
        set_or_remove_json_str(&mut map, "pin", card_pin.as_deref());
        set_or_remove_json_str(&mut map, "bankName", card_bank.as_deref());
        set_or_remove_json_str(&mut map, "brand", card_brand.as_deref());
        set_or_remove_json_str(&mut map, "billingAddress", card_billing.as_deref());
        if let Ok(serialized) = serde_json::to_string(&JsonValue::Object(map)) {
            entry.set_protected(FIELD_MONICA_ITEM_DATA, serialized);
        }
    }
}

/// Synchronize Vetra IdentityDoc `Doc*` fields -> Monica `DOCUMENT` + `MonicaItemData` JSON
/// (preserving unknown JSON keys).
pub(crate) fn sync_monica_document(entry: &mut EntryMut<'_>, draft: &EntryDraft) {
    if draft.kind != EntryKind::IdentityDoc {
        return;
    }
    entry.set_unprotected(FIELD_MONICA_ITEM_TYPE, "DOCUMENT");

    let mut map = entry
        .as_ref()
        .get(FIELD_MONICA_ITEM_DATA)
        .and_then(|raw| serde_json::from_str::<JsonValue>(raw).ok())
        .and_then(|v| v.as_object().cloned())
        .unwrap_or_default();

    let doc_type = entry.as_ref().get(FIELD_DOC_TYPE).map(ToOwned::to_owned);
    let doc_number = if let Some(v) = entry.as_ref().get(FIELD_DOC_NUMBER) {
        Some(v.to_owned())
    } else if draft.preserve_unlisted_protected_fields
        && !draft.protected_custom_fields_utf8.contains_key(FIELD_DOC_NUMBER)
    {
        map.get("documentNumber")
            .and_then(JsonValue::as_str)
            .map(ToOwned::to_owned)
    } else {
        None
    };
    let full_name = entry.as_ref().get(FIELD_DOC_FULL_NAME).map(ToOwned::to_owned);
    let country = entry.as_ref().get(FIELD_DOC_ISSUING_COUNTRY).map(ToOwned::to_owned);
    let issued_by = entry.as_ref().get(FIELD_DOC_ISSUING_AUTHORITY).map(ToOwned::to_owned);
    let issued_date = entry.as_ref().get(FIELD_DOC_ISSUE_DATE).map(ToOwned::to_owned);
    let expiry_date = entry.as_ref().get(FIELD_DOC_EXPIRY_DATE).map(ToOwned::to_owned);
    let birth_date = entry.as_ref().get(FIELD_DOC_BIRTH_DATE).map(ToOwned::to_owned);

    // Monica DocumentData requires non-null documentType (enum), documentNumber, and fullName
    let normalized_type = normalize_monica_document_type(doc_type.as_deref());
    map.insert(
        "documentType".to_owned(),
        JsonValue::String(normalized_type.to_owned()),
    );
    map.insert(
        "documentNumber".to_owned(),
        JsonValue::String(doc_number.as_deref().map(str::trim).unwrap_or_default().to_owned()),
    );
    map.insert(
        "fullName".to_owned(),
        JsonValue::String(full_name.as_deref().map(str::trim).unwrap_or_default().to_owned()),
    );

    set_or_remove_json_str(&mut map, "nationality", country.as_deref());
    if country.as_deref().map(str::trim).unwrap_or_default().is_empty() {
        map.remove("country");
    }
    set_or_remove_json_str(&mut map, "issuedBy", issued_by.as_deref());
    set_or_remove_json_str(&mut map, "issuedDate", issued_date.as_deref());
    set_or_remove_json_str(&mut map, "expiryDate", expiry_date.as_deref());
    set_or_remove_json_str(&mut map, "birthDate", birth_date.as_deref());
    if birth_date.as_deref().map(str::trim).unwrap_or_default().is_empty() {
        map.remove("dateOfBirth");
    }
    set_or_remove_json_str(&mut map, "additionalInfo", Some(draft.notes.as_str()));

    if let Ok(serialized) = serde_json::to_string(&JsonValue::Object(map)) {
        entry.set_protected(FIELD_MONICA_ITEM_DATA, serialized);
    }
}

fn resolve_protected_card_field(
    entry: &EntryRef<'_>,
    draft: &EntryDraft,
    vetra_key: &str,
    monica_key: &str,
    json_key: &str,
) -> Option<String> {
    if let Some(v) = entry.get(vetra_key) {
        return Some(v.to_owned());
    }
    if draft.preserve_unlisted_protected_fields
        && !draft.protected_custom_fields_utf8.contains_key(vetra_key)
    {
        if let Some(v) = entry.get(monica_key) {
            return Some(v.to_owned());
        }
        if let Some(v) = read_monica_json_str(entry, &[json_key]) {
            return Some(v);
        }
    }
    None
}

fn normalize_monica_document_type(raw: Option<&str>) -> &'static str {
    let norm = raw
        .map(str::trim)
        .unwrap_or_default()
        .to_ascii_uppercase()
        .replace('\'', "").replace([' ', '-'], "_");
    match norm.as_str() {
        "PASSPORT" => "PASSPORT",
        "ID_CARD" | "ID" | "NATIONAL_ID" | "IDENTITY_CARD" => "ID_CARD",
        "DRIVER_LICENSE" | "DRIVERS_LICENSE" | "DRIVER" | "DRIVING_LICENSE" | "LICENSE" => {
            "DRIVER_LICENSE"
        }
        "SOCIAL_SECURITY" | "SSN" | "SOCIAL_SECURITY_NUMBER" => "SOCIAL_SECURITY",
        _ => "OTHER",
    }
}

fn parse_card_expiry(raw: &str) -> Option<(String, String)> {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return None;
    }
    let (m_raw, y_raw) = trimmed
        .split_once('/')
        .or_else(|| trimmed.split_once('-'))
        .or_else(|| trimmed.split_once('.'))
        .or_else(|| {
            let mut parts = trimmed.split_ascii_whitespace();
            let first = parts.next()?;
            let second = parts.next()?;
            Some((first, second))
        })?;
    let m: String = m_raw.chars().filter(char::is_ascii_digit).collect();
    let y: String = y_raw.chars().filter(char::is_ascii_digit).collect();
    if m.is_empty() || y.is_empty() {
        return None;
    }
    let mm = if m.len() == 1 { format!("0{m}") } else { m };
    let yyyy = if y.len() == 2 { format!("20{y}") } else { y };
    Some((mm, yyyy))
}

fn sync_plain_pair(entry: &mut EntryMut<'_>, monica_key: &str, value: Option<&str>) {
    match value.map(str::trim).filter(|s| !s.is_empty()) {
        Some(v) => entry.set_unprotected(monica_key, v),
        None => {
            entry.fields.remove(monica_key);
        }
    }
}

fn sync_protected_pair(entry: &mut EntryMut<'_>, monica_key: &str, value: Option<&str>) {
    match value.map(str::trim).filter(|s| !s.is_empty()) {
        Some(v) => entry.set_protected(monica_key, v),
        None => {
            entry.fields.remove(monica_key);
        }
    }
}

fn set_or_remove_json_str(map: &mut JsonMap<String, JsonValue>, key: &str, value: Option<&str>) {
    match value.map(str::trim).filter(|s| !s.is_empty()) {
        Some(v) => {
            map.insert(key.to_owned(), JsonValue::String(v.to_owned()));
        }
        None => {
            map.remove(key);
        }
    }
}

fn read_monica_json_map(entry: &EntryRef<'_>) -> Option<JsonMap<String, JsonValue>> {
    let raw = entry.get(FIELD_MONICA_ITEM_DATA)?;
    serde_json::from_str::<JsonValue>(raw)
        .ok()
        .and_then(|v| v.as_object().cloned())
}

fn read_monica_json_str(entry: &EntryRef<'_>, keys: &[&str]) -> Option<String> {
    let map = read_monica_json_map(entry)?;
    keys.iter()
        .find_map(|k| map.get(*k).and_then(JsonValue::as_str))
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(ToOwned::to_owned)
}
