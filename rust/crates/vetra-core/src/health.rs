use std::collections::{HashMap, HashSet};
use std::net::{Ipv4Addr, Ipv6Addr};

use keepass::Database;
use keepass::db::{CustomDataValue, EntryRef, GroupId};
use sha2::{Digest, Sha256};
use uuid::Uuid;
use zeroize::Zeroizing;

use crate::models::{EntryKind, VaultHealthReport};
use crate::{FIELD_STEAM_ACCOUNT_NAME, infer_entry_kind, is_entry_in_recycle_bin};

/// Custom field key allowing a user to explicitly exempt an entry from insecure HTTP warnings.
pub(crate) const FIELD_AUDIT_IGNORE_HTTP: &str = "VETRA_AUDIT_IGNORE_HTTP";
/// Group custom_data key excluding all entries in that group (and descendants) from Security Center audit.
pub(crate) const GROUP_CUSTOM_DATA_EXCLUDE_AUDIT: &str = "VETRA_EXCLUDE_SECURITY_AUDIT";

/// Zero-plaintext Rust-heap vault health audit.
/// Computes password entropy, reuse clusters (via SHA-256 digest of UTF-8 password bytes),
/// password age, expiry status, insecure HTTP URLs, missing 2FA, and duplicate candidates
/// without ever returning any password plaintext across FFI.
pub(crate) fn audit_vault_health(
    db: &Database,
    now_epoch_sec: i64,
    old_days: u32,
    expiring_days: u32,
) -> VaultHealthReport {
    let recycle_id = db.meta.recyclebin_uuid.map(GroupId::from_uuid);
    let old_threshold_sec = i64::from(old_days) * 86_400;
    let expiring_window_sec = i64::from(expiring_days) * 86_400;

    // Pass 1: Index standalone Authenticator TOTP/Steam entries and Passkey RP domains
    // so Login entries protected by a separate 2FA/Passkey entry are not falsely flagged.
    let mut standalone_otp_domain_users: HashSet<(String, String)> = HashSet::new();
    let mut standalone_otp_service_users: HashSet<(String, String)> = HashSet::new();
    let mut passkey_rp_domains: HashSet<String> = HashSet::new();

    for entry in db.iter_all_entries() {
        if is_entry_excluded_from_audit(db, &entry, recycle_id) {
            continue;
        }
        let kind = infer_entry_kind(&entry);
        if matches!(kind, EntryKind::TotpOnly | EntryKind::SteamGuard)
            || entry_has_effective_otp(&entry)
        {
            index_standalone_otp_entry(
                &entry,
                kind,
                &mut standalone_otp_domain_users,
                &mut standalone_otp_service_users,
            );
        }
        if entry_has_passkey(&entry) {
            for rp in collect_passkey_rp_domains(&entry) {
                passkey_rp_domains.insert(rp);
            }
        }
    }

    let mut total_login_entries: u32 = 0;
    let mut weak_password_uuids: Vec<String> = Vec::new();
    let mut scan_salt = Zeroizing::new([0u8; 32]);
    scan_salt[..16].copy_from_slice(Uuid::new_v4().as_bytes());
    scan_salt[16..].copy_from_slice(Uuid::new_v4().as_bytes());
    let mut password_buckets: HashMap<[u8; 32], Vec<String>> = HashMap::new();
    let mut old_password_uuids: Vec<String> = Vec::new();
    let mut expired_uuids: Vec<String> = Vec::new();
    let mut expiring_soon_uuids: Vec<String> = Vec::new();
    let mut insecure_http_uuids: Vec<String> = Vec::new();
    let mut missing_2fa_uuids: Vec<String> = Vec::new();
    let mut duplicate_buckets: HashMap<(String, String), Vec<String>> = HashMap::new();

    // Pass 2: Audit all non-recycle-bin entries
    for entry in db.iter_all_entries() {
        if is_entry_excluded_from_audit(db, &entry, recycle_id) {
            continue;
        }
        let uuid = entry.id().uuid().to_string();
        let kind = infer_entry_kind(&entry);

        // Expiry check applies to all entry kinds
        if entry.times.expires == Some(true) {
            let expiry_sec = entry.times.expiry.and_utc().timestamp();
            if expiry_sec <= now_epoch_sec {
                expired_uuids.push(uuid.clone());
            } else if expiring_window_sec > 0
                && expiry_sec <= now_epoch_sec.saturating_add(expiring_window_sec)
            {
                expiring_soon_uuids.push(uuid.clone());
            }
        }

        // Duplicate candidate detection across entries with matching normalized domain/title + username
        let title_norm = entry
            .get_title()
            .unwrap_or_default()
            .trim()
            .to_ascii_lowercase();
        let user_norm = entry
            .get_username()
            .unwrap_or_default()
            .trim()
            .to_ascii_lowercase();
        let host_norm = entry
            .get_url()
            .and_then(extract_normalized_host)
            .unwrap_or_else(|| title_norm.clone());
        if !host_norm.is_empty() && (!user_norm.is_empty() || !title_norm.is_empty()) {
            duplicate_buckets
                .entry((host_norm, user_norm.clone()))
                .or_default()
                .push(uuid.clone());
        }

        // Login-specific password / URL / 2FA checks
        if kind == EntryKind::Login {
            total_login_entries = total_login_entries.saturating_add(1);

            if let Some(pw) = entry.get_password()
                && !pw.is_empty()
            {
                if estimate_entropy_bits(pw) < 50.0 {
                    weak_password_uuids.push(uuid.clone());
                }
                let mut hasher = Sha256::new();
                hasher.update(*scan_salt);
                hasher.update(pw.as_bytes());
                let digest: [u8; 32] = hasher.finalize().into();
                password_buckets
                    .entry(digest)
                    .or_default()
                    .push(uuid.clone());

                if old_days > 0 {
                    let mod_sec = entry
                        .times
                        .last_modification
                        .map(|dt| dt.and_utc().timestamp())
                        .unwrap_or(0);
                    if mod_sec > 0 && now_epoch_sec.saturating_sub(mod_sec) >= old_threshold_sec {
                        old_password_uuids.push(uuid.clone());
                    }
                }
            }

            let urls = crate::monica_compat::collect_entry_urls(entry.get_url(), &entry.fields);
            let ignore_http = is_http_audit_ignored(&entry);
            let has_insecure_http =
                !ignore_http && urls.iter().any(|u| is_insecure_public_http_url(u));
            if has_insecure_http {
                insecure_http_uuids.push(uuid.clone());
            }

            let has_2fa = entry_has_effective_otp(&entry)
                || entry_has_passkey(&entry)
                || has_matching_standalone_otp(
                    &entry,
                    &urls,
                    &user_norm,
                    &standalone_otp_domain_users,
                    &standalone_otp_service_users,
                )
                || has_matching_passkey_rp(&urls, &passkey_rp_domains);
            if !has_2fa {
                missing_2fa_uuids.push(uuid);
            }
        }
    }

    let mut reused_password_groups: Vec<Vec<String>> = password_buckets
        .into_values()
        .filter(|group| group.len() > 1)
        .collect();
    for g in &mut reused_password_groups {
        g.sort();
    }
    reused_password_groups.sort();

    let mut duplicate_candidate_groups: Vec<Vec<String>> = duplicate_buckets
        .into_values()
        .filter(|group| group.len() > 1)
        .collect();
    for g in &mut duplicate_candidate_groups {
        g.sort();
    }
    duplicate_candidate_groups.sort();

    let reused_entry_count: usize = reused_password_groups
        .iter()
        .flat_map(|g| g.iter())
        .collect::<HashSet<_>>()
        .len();

    let score = compute_health_score(
        total_login_entries,
        weak_password_uuids.len(),
        reused_entry_count,
        old_password_uuids.len(),
        expired_uuids.len(),
        insecure_http_uuids.len(),
        missing_2fa_uuids.len(),
    );

    VaultHealthReport {
        score,
        total_login_entries,
        weak_password_uuids,
        reused_password_groups,
        old_password_uuids,
        expired_uuids,
        expiring_soon_uuids,
        insecure_http_uuids,
        missing_2fa_uuids,
        duplicate_candidate_groups,
    }
}

fn is_entry_excluded_from_audit(
    db: &Database,
    entry: &EntryRef<'_>,
    recycle_id: Option<GroupId>,
) -> bool {
    if is_entry_in_recycle_bin(entry, recycle_id) {
        return true;
    }
    let mut current_id = Some(entry.parent().id());
    while let Some(gid) = current_id {
        let Some(group) = db.group(gid) else {
            break;
        };
        if is_group_marked_exclude_audit(&group) {
            return true;
        }
        current_id = group.parent().map(|parent| parent.id());
    }
    false
}


pub(crate) fn is_group_marked_exclude_audit(group: &keepass::db::GroupRef<'_>) -> bool {
    group
        .custom_data
        .get(GROUP_CUSTOM_DATA_EXCLUDE_AUDIT)
        .is_some_and(|item| match item.value.as_ref() {
            Some(CustomDataValue::String(v)) => {
                let trimmed = v.trim();
                trimmed == "1" || trimmed.eq_ignore_ascii_case("true")
            }
            // keepass-rs eagerly base64-decodes 4-char ASCII strings like "true"/"True"/"TRUE" into Binary.
            Some(CustomDataValue::Binary(b)) => matches!(
                b.as_slice(),
                b"1" | b"true"
                    | b"TRUE"
                    | b"True"
                    | [0xb6, 0xbb, 0x9e]
                    | [0x4d, 0x11, 0x14]
                    | [0x4e, 0xbb, 0x9e]
            ),
            None => false,
        })
}

fn is_http_audit_ignored(entry: &EntryRef<'_>) -> bool {
    entry.get(FIELD_AUDIT_IGNORE_HTTP).is_some_and(|v| {
        let trimmed = v.trim();
        trimmed == "1" || trimmed.eq_ignore_ascii_case("true")
    })
}

/// Checks whether an entry directly carries a valid non-empty OTP secret
/// (standard `otp`, KeePass 2.x `TimeOtp-Secret*` / `HmacOtp-Secret*`, `TOTP Seed`, or Steam Guard).
fn entry_has_effective_otp(entry: &EntryRef<'_>) -> bool {
    const OTP_SECRET_KEYS: &[&str] = &[
        "otp",
        "TOTP Seed",
        "TOTPSeed",
        "TimeOtp-Secret",
        "TimeOtp-Secret-Hex",
        "TimeOtp-Secret-Base32",
        "TimeOtp-Secret-Base64",
        "HmacOtp-Secret",
        "HmacOtp-Secret-Hex",
        "HmacOtp-Secret-Base32",
        "HmacOtp-Secret-Base64",
        crate::FIELD_STEAM_SHARED_SECRET,
    ];
    let has_non_empty_key = OTP_SECRET_KEYS
        .iter()
        .any(|k| entry.get(k).is_some_and(|v| !v.trim().is_empty()));
    has_non_empty_key || crate::monica_compat::is_monica_steam_entry(entry)
}

/// Checks whether an entry directly holds a KeePassXC (`KPEX_PASSKEY_*`) or Monica (`MonicaPasskey*`) Passkey.
fn entry_has_passkey(entry: &EntryRef<'_>) -> bool {
    if entry
        .get("KPEX_PASSKEY_CREDENTIAL_ID")
        .is_some_and(|v| !v.trim().is_empty())
    {
        return true;
    }
    if entry
        .get("KPEX_PASSKEY_RELYING_PARTY")
        .is_some_and(|v| !v.trim().is_empty())
    {
        return true;
    }
    if entry
        .get(crate::monica_compat::FIELD_MONICA_ITEM_TYPE)
        .is_some_and(|v| v.trim().eq_ignore_ascii_case("PASSKEY"))
    {
        return true;
    }
    entry.fields.iter().any(|(k, v)| {
        (k.starts_with("MonicaPasskey") || k == "Passkey") && !v.get().trim().is_empty()
    })
}

fn collect_passkey_rp_domains(entry: &EntryRef<'_>) -> Vec<String> {
    let mut domains = Vec::new();
    for key in [
        "KPEX_PASSKEY_RELYING_PARTY",
        "KPEX_PASSKEY_ORIGIN",
        "MonicaPasskeyRpId",
        "MonicaPasskeyRelyingParty",
        "MonicaPasskeyDomain",
    ] {
        if let Some(raw) = entry.get(key)
            && let Some(host) = extract_normalized_host(raw)
        {
            domains.push(host);
        }
    }
    for json_key in [
        "MonicaPasskeyData",
        "Passkey",
        crate::monica_compat::FIELD_MONICA_ITEM_DATA,
    ] {
        if let Some(raw) = entry.get(json_key)
            && let Ok(val) = serde_json::from_str::<serde_json::Value>(raw)
        {
            for field in ["rpId", "rp_id", "relyingParty", "relyingPartyId", "domain"] {
                if let Some(s) = val.get(field).and_then(|v| v.as_str())
                    && let Some(host) = extract_normalized_host(s)
                {
                    domains.push(host);
                }
            }
        }
    }
    for url in crate::monica_compat::collect_entry_urls(entry.get_url(), &entry.fields) {
        if let Some(host) = extract_normalized_host(&url) {
            domains.push(host);
        }
    }
    domains
}

fn index_standalone_otp_entry(
    entry: &EntryRef<'_>,
    kind: EntryKind,
    domain_users: &mut HashSet<(String, String)>,
    service_users: &mut HashSet<(String, String)>,
) {
    let mut usernames: Vec<String> = Vec::new();
    for raw_u in [entry.get_username(), entry.get(FIELD_STEAM_ACCOUNT_NAME)]
        .into_iter()
        .flatten()
    {
        let u = raw_u.trim().to_ascii_lowercase();
        if !u.is_empty() && !usernames.contains(&u) {
            usernames.push(u);
        }
    }

    let mut services: Vec<String> = Vec::new();
    if let Some(otp_uri) = entry.get("otp") {
        let (uri_issuer, uri_account) = parse_otpauth_issuer_and_account(otp_uri);
        if let Some(iss) = uri_issuer
            && !iss.is_empty()
        {
            services.push(iss);
        }
        if let Some(acc) = uri_account
            && !acc.is_empty()
            && !usernames.contains(&acc)
        {
            usernames.push(acc);
        }
    }

    if usernames.is_empty() {
        return;
    }

    let mut domains: Vec<String> = Vec::new();
    for url in crate::monica_compat::collect_entry_urls(entry.get_url(), &entry.fields) {
        if let Some(host) = extract_normalized_host(&url) {
            domains.push(host);
        }
    }
    if kind == EntryKind::SteamGuard || crate::monica_compat::is_monica_steam_entry(entry) {
        domains.push("steampowered.com".to_owned());
        domains.push("steamcommunity.com".to_owned());
        services.push("steam".to_owned());
    }
    if let Some(title) = entry.get_title() {
        let t = title.trim().to_ascii_lowercase();
        if !t.is_empty() {
            if let Some(host) = extract_normalized_host(&t)
                && host.contains('.')
            {
                domains.push(host);
            }
            if let Some(tok) = normalize_service_token(&t) {
                services.push(tok);
            }
        }
    }

    for user in &usernames {
        for domain in &domains {
            domain_users.insert((domain.clone(), user.clone()));
            if let Some(base) = registrable_domain(domain) {
                domain_users.insert((base.to_owned(), user.clone()));
            }
        }
        for svc in &services {
            service_users.insert((svc.clone(), user.clone()));
        }
    }
}

fn has_matching_standalone_otp(
    entry: &EntryRef<'_>,
    urls: &[String],
    user_norm: &str,
    domain_users: &HashSet<(String, String)>,
    service_users: &HashSet<(String, String)>,
) -> bool {
    if user_norm.is_empty() {
        return false;
    }
    for url in urls {
        if let Some(host) = extract_normalized_host(url) {
            if domain_users.contains(&(host.clone(), user_norm.to_owned())) {
                return true;
            }
            if let Some(base) = registrable_domain(&host) {
                if domain_users.contains(&(base.to_owned(), user_norm.to_owned())) {
                    return true;
                }
                if let Some(label) = base.split('.').next()
                    && !label.is_empty()
                    && service_users.contains(&(label.to_owned(), user_norm.to_owned()))
                {
                    return true;
                }
            }
        }
    }
    if let Some(title) = entry.get_title()
        && let Some(tok) = normalize_service_token(&title.trim().to_ascii_lowercase())
        && service_users.contains(&(tok, user_norm.to_owned()))
    {
        return true;
    }
    false
}

fn has_matching_passkey_rp(urls: &[String], passkey_rp_domains: &HashSet<String>) -> bool {
    if passkey_rp_domains.is_empty() {
        return false;
    }
    for url in urls {
        if let Some(host) = extract_normalized_host(url) {
            if passkey_rp_domains.contains(&host) {
                return true;
            }
            for rp in passkey_rp_domains {
                if host_matches_rp_domain(&host, rp) {
                    return true;
                }
            }
        }
    }
    false
}

fn host_matches_rp_domain(host: &str, rp_domain: &str) -> bool {
    if host == rp_domain {
        return true;
    }
    host.len() > rp_domain.len()
        && host.ends_with(rp_domain)
        && host.as_bytes().get(host.len() - rp_domain.len() - 1) == Some(&b'.')
}

fn parse_otpauth_issuer_and_account(raw_uri: &str) -> (Option<String>, Option<String>) {
    let trimmed = raw_uri.trim();
    let lower = trimmed.to_ascii_lowercase();
    if !lower.starts_with("otpauth://") {
        return (None, None);
    }
    let after_scheme = &trimmed["otpauth://".len()..];
    let Some((_, rest)) = after_scheme.split_once('/') else {
        return (None, None);
    };
    let (label_raw, query_opt) = match rest.split_once('?') {
        Some((l, q)) => (l, Some(q)),
        None => (rest, None),
    };
    let label = simple_percent_decode(label_raw);
    let (mut issuer, account) = match label.split_once(':') {
        Some((iss, acc)) => (
            normalize_service_token(&iss.trim().to_ascii_lowercase()),
            Some(acc.trim().to_ascii_lowercase()).filter(|s| !s.is_empty()),
        ),
        None => (
            None,
            Some(label.trim().to_ascii_lowercase()).filter(|s| !s.is_empty()),
        ),
    };
    if let Some(query) = query_opt {
        for pair in query.split('&') {
            if let Some((k, v)) = pair.split_once('=')
                && k.eq_ignore_ascii_case("issuer")
            {
                let decoded = simple_percent_decode(v);
                if let Some(tok) = normalize_service_token(&decoded.trim().to_ascii_lowercase()) {
                    issuer = Some(tok);
                }
            }
        }
    }
    (issuer, account)
}

fn simple_percent_decode(input: &str) -> String {
    let bytes = input.as_bytes();
    let mut out = Vec::with_capacity(bytes.len());
    let mut i = 0;
    while i < bytes.len() {
        if bytes[i] == b'%'
            && i + 2 < bytes.len()
            && let (Some(hi), Some(lo)) = (hex_val(bytes[i + 1]), hex_val(bytes[i + 2]))
        {
            out.push((hi << 4) | lo);
            i += 3;
            continue;
        }
        out.push(bytes[i]);
        i += 1;
    }
    String::from_utf8_lossy(&out).into_owned()
}

fn hex_val(b: u8) -> Option<u8> {
    match b {
        b'0'..=b'9' => Some(b - b'0'),
        b'a'..=b'f' => Some(b - b'a' + 10),
        b'A'..=b'F' => Some(b - b'A' + 10),
        _ => None,
    }
}

fn normalize_service_token(raw: &str) -> Option<String> {
    let cleaned: String = raw
        .chars()
        .take_while(|c| !matches!(c, '(' | '[' | ':' | '/' | '·' | '-'))
        .collect::<String>()
        .trim()
        .to_owned();
    let token = cleaned.split_whitespace().next().unwrap_or_default();
    if token.len() >= 2 {
        Some(token.to_owned())
    } else {
        None
    }
}

fn registrable_domain(host: &str) -> Option<&str> {
    let parts: Vec<&str> = host.split('.').collect();
    if parts.len() < 2 {
        return None;
    }
    let last_two = &parts[parts.len() - 2..];
    let suffix_len = last_two[0].len() + 1 + last_two[1].len();
    host.get(host.len().saturating_sub(suffix_len)..)
}

/// Returns true only when `raw_url` uses plaintext `http://` targeting a non-exempt public host.
/// Exempts `localhost`, `*.localhost`, `*.local`, loopback (`127.0.0.0/8`, `::1`),
/// RFC1918 private IPv4 (`10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`), link-local, and ULA IPv6.
pub(crate) fn is_insecure_public_http_url(raw_url: &str) -> bool {
    let trimmed = raw_url.trim();
    if trimmed.len() < 7 || !trimmed[..7].eq_ignore_ascii_case("http://") {
        return false;
    }
    let Some(host) = extract_raw_host(&trimmed[7..]) else {
        return false;
    };
    !is_exempt_local_or_private_host(&host)
}

fn extract_raw_host(after_scheme: &str) -> Option<String> {
    let authority = after_scheme.split(['/', '?', '#']).next().unwrap_or_default();
    let host_port = authority
        .rsplit_once('@')
        .map(|(_, h)| h)
        .unwrap_or(authority)
        .trim();
    if host_port.is_empty() {
        return None;
    }
    let host = if let Some(rest) = host_port.strip_prefix('[') {
        rest.split(']').next().unwrap_or_default()
    } else {
        host_port.split(':').next().unwrap_or_default()
    };
    let normalized = host.trim().trim_end_matches('.').to_ascii_lowercase();
    if normalized.is_empty() {
        None
    } else {
        Some(normalized)
    }
}

fn is_exempt_local_or_private_host(host: &str) -> bool {
    if host == "localhost" || host.ends_with(".localhost") || host.ends_with(".local") {
        return true;
    }
    if let Ok(v4) = host.parse::<Ipv4Addr>() {
        return is_private_or_local_ipv4(v4);
    }
    if let Ok(v6) = host.parse::<Ipv6Addr>() {
        if v6.is_loopback() || v6.is_unspecified() {
            return true;
        }
        let seg0 = v6.segments()[0];
        if (seg0 & 0xfe00) == 0xfc00 || (seg0 & 0xffc0) == 0xfe80 {
            return true;
        }
        if let Some(mapped) = v6.to_ipv4_mapped() {
            return is_private_or_local_ipv4(mapped);
        }
    }
    false
}

fn is_private_or_local_ipv4(ip: Ipv4Addr) -> bool {
    ip.is_private() || ip.is_loopback() || ip.is_link_local() || ip.is_unspecified()
}

fn estimate_entropy_bits(password: &str) -> f64 {
    let char_count = password.chars().count();
    if char_count == 0 {
        return 0.0;
    }
    let mut has_lower = false;
    let mut has_upper = false;
    let mut has_digit = false;
    let mut has_symbol = false;
    let mut has_non_ascii = false;
    for ch in password.chars() {
        if ch.is_ascii_lowercase() {
            has_lower = true;
        } else if ch.is_ascii_uppercase() {
            has_upper = true;
        } else if ch.is_ascii_digit() {
            has_digit = true;
        } else if ch.is_ascii() {
            has_symbol = true;
        } else {
            has_non_ascii = true;
        }
    }
    let mut pool = 0usize;
    if has_lower {
        pool += 26;
    }
    if has_upper {
        pool += 26;
    }
    if has_digit {
        pool += 10;
    }
    if has_symbol {
        pool += 33;
    }
    if has_non_ascii {
        pool += 64;
    }
    if pool <= 1 {
        return 0.0;
    }
    let unique_chars: HashSet<char> = password.chars().collect();
    let effective_len = (char_count as f64).min((unique_chars.len() as f64) * 2.5);
    effective_len * (pool as f64).log2()
}

fn compute_health_score(
    total_logins: u32,
    weak: usize,
    reused: usize,
    old: usize,
    expired: usize,
    http: usize,
    missing_2fa: usize,
) -> u32 {
    if total_logins == 0 && expired == 0 {
        return 100;
    }
    let denom = f64::from(total_logins.max(1));
    let penalty_weak = ((weak as f64) / denom) * 40.0;
    let penalty_reused = ((reused as f64) / denom) * 30.0;
    let penalty_old = ((old as f64) / denom) * 10.0;
    let penalty_expired = ((expired as f64) / denom).min(1.0) * 10.0;
    let penalty_http = ((http as f64) / denom) * 5.0;
    let penalty_2fa = ((missing_2fa as f64) / denom) * 5.0;
    let raw = 100.0
        - (penalty_weak
            + penalty_reused
            + penalty_old
            + penalty_expired
            + penalty_http
            + penalty_2fa);
    raw.clamp(0.0, 100.0).round() as u32
}

fn extract_normalized_host(raw_url: &str) -> Option<String> {
    let trimmed = raw_url.trim().to_ascii_lowercase();
    if trimmed.is_empty() {
        return None;
    }
    let rest = trimmed.split_once("://").map(|(_, r)| r).unwrap_or(&trimmed);
    let host = extract_raw_host(rest)?;
    let normalized = host.trim_start_matches("www.");
    if normalized.is_empty() {
        None
    } else {
        Some(normalized.to_owned())
    }
}
