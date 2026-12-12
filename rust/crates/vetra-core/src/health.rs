use std::collections::{HashMap, HashSet};

use keepass::Database;
use keepass::db::GroupId;
use uuid::Uuid;
use sha2::{Digest, Sha256};
use zeroize::Zeroizing;

use crate::models::{EntryKind, VaultHealthReport};
use crate::{infer_entry_kind, is_entry_in_recycle_bin};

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

    for entry in db.iter_all_entries() {
        if is_entry_in_recycle_bin(&entry, recycle_id) {
            continue;
        }
        let uuid = entry.id().uuid().to_string();
        let kind = infer_entry_kind(&entry);

        // Expiry check applies to all entry kinds
        if entry.times.expires == Some(true) {
            let expiry_sec = entry.times.expiry.and_utc().timestamp();
            if expiry_sec <= now_epoch_sec {
                expired_uuids.push(uuid.clone());
            } else if expiring_window_sec > 0 && expiry_sec <= now_epoch_sec.saturating_add(expiring_window_sec) {
                expiring_soon_uuids.push(uuid.clone());
            }
        }

        // Duplicate candidate detection across entries with matching normalized domain/title + username
        let title_norm = entry.get_title().unwrap_or_default().trim().to_ascii_lowercase();
        let user_norm = entry.get_username().unwrap_or_default().trim().to_ascii_lowercase();
        let host_norm = entry
            .get_url()
            .and_then(extract_normalized_host)
            .unwrap_or_else(|| title_norm.clone());
        if !host_norm.is_empty() && (!user_norm.is_empty() || !title_norm.is_empty()) {
            duplicate_buckets
                .entry((host_norm, user_norm))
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
                password_buckets.entry(digest).or_default().push(uuid.clone());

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

            let has_http = entry
                .get_url()
                .is_some_and(|u| u.trim().to_ascii_lowercase().starts_with("http://"))
                || entry.fields.iter().any(|(k, v)| {
                    k.starts_with("KP2A_URL_")
                        && v.get().trim().to_ascii_lowercase().starts_with("http://")
                });
            if has_http {
                insecure_http_uuids.push(uuid.clone());
            }

            let has_totp = entry.fields.contains_key("otp") || entry.fields.contains_key("TOTP Seed");
            let has_passkey = entry.fields.contains_key("KPEX_PASSKEY_CREDENTIAL_ID");
            if !has_totp && !has_passkey {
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
    // Penalize obvious low-diversity repetitions (e.g. "aaaaaaaaaaaa")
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
    let raw = 100.0 - (penalty_weak + penalty_reused + penalty_old + penalty_expired + penalty_http + penalty_2fa);
    raw.clamp(0.0, 100.0).round() as u32
}

fn extract_normalized_host(raw_url: &str) -> Option<String> {
    let trimmed = raw_url.trim().to_ascii_lowercase();
    if trimmed.is_empty() {
        return None;
    }
    let rest = trimmed.split_once("://").map(|(_, r)| r).unwrap_or(&trimmed);
    let host = rest
        .split(['/', '?', '#'])
        .next()
        .unwrap_or_default()
        .split(':')
        .next()
        .unwrap_or_default()
        .trim_start_matches("www.");
    if host.is_empty() {
        None
    } else {
        Some(host.to_owned())
    }
}
