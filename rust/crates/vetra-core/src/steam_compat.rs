use keepass::db::EntryRef;
use vetra_crypto::steam::{
    SteamMaSession, decode_steam_secret_bytes, parse_steam_uri_secret,
};
use vetra_crypto::totp::{
    OtpAlgorithm, OtpConfig, OtpKind, parse_keepass_entry_otp_fields, parse_otpauth_uri,
};
use zeroize::Zeroizing;

use crate::models::SteamGuardMetadata;
use crate::{
    FIELD_STEAM_ACCOUNT_NAME, FIELD_STEAM_DEVICE_ID, FIELD_STEAM_ID, FIELD_STEAM_IDENTITY_SECRET,
    FIELD_STEAM_REFRESH_TOKEN, FIELD_STEAM_SHARED_SECRET, monica_compat,
};

/// Returns `true` if the entry represents a Steam Guard authenticator in any supported format:
/// 1. Vetra `VETRA_STEAM_SHARED_SECRET` or Monica `Monica.Type = steam_mafile_v1` + `.maFile` attachment
/// 2. KeePassXC `otp` with `encoder=steam` (or `TOTP Settings` ending with `;S`)
/// 3. Bitwarden `steam://` secret URI
pub(crate) fn is_unified_steam_entry(entry: &EntryRef<'_>) -> bool {
    if entry
        .get(FIELD_STEAM_SHARED_SECRET)
        .is_some_and(|s| !s.trim().is_empty())
        || monica_compat::is_monica_steam_entry(entry)
    {
        return true;
    }
    extract_steam_otp_config(entry).is_some()
}

/// Extracts a canonical 5-char Steam Guard `OtpConfig` from any of the 3 unified formats,
/// safely decoding Base64 secrets containing `/`, `%2F`, `\/`, or URL-safe Base64.
pub(crate) fn extract_steam_otp_config(entry: &EntryRef<'_>) -> Option<OtpConfig> {
    if let Some(raw_secret) = entry.get(FIELD_STEAM_SHARED_SECRET)
        && let Ok(secret) = decode_steam_secret_bytes(raw_secret)
    {
        return Some(make_steam_otp_config(secret));
    }

    if let Some(ma) = monica_compat::extract_steam_mafile_from_entry(entry)
        && let Ok(secret) = decode_steam_secret_bytes(&ma.shared_secret)
    {
        return Some(make_steam_otp_config(secret));
    }

    if let Some(otp_uri) = entry.get("otp")
        && let Some(cfg) = parse_steam_otp_uri_config(otp_uri)
    {
        return Some(cfg);
    }

    if let Some(seed) = entry.get("TOTP Seed") {
        let is_steam_settings = entry
            .get("TOTP Settings")
            .is_some_and(|s| s.trim().to_ascii_uppercase().ends_with(";S"));
        if seed.trim().to_ascii_lowercase().starts_with("steam://") {
            if let Some(secret) = parse_steam_uri_secret(seed) {
                return Some(make_steam_otp_config(secret));
            }
        } else if is_steam_settings {
            if let Some(cfg) = parse_keepass_entry_otp_fields(|k| entry.get(k))
                && cfg.algorithm == OtpAlgorithm::Steam
            {
                return Some(cfg);
            }
            if let Ok(secret) = decode_steam_secret_bytes(seed) {
                return Some(make_steam_otp_config(secret));
            }
        }
    }

    None
}

/// Unified OTP resolver: prioritizes Steam Guard unified resolution (including `/` Base64
/// and Bitwarden `steam://` / KeePassXC `encoder=steam`), then falls back to standard KeePass/Monica OTP.
pub(crate) fn resolve_unified_otp_config(entry: &EntryRef<'_>) -> Option<OtpConfig> {
    if let Some(steam_cfg) = extract_steam_otp_config(entry) {
        return Some(steam_cfg);
    }
    monica_compat::resolve_otp_config(entry)
}

/// Returns `true` if the entry has any computable OTP (standard TOTP/HOTP or unified Steam Guard).
pub(crate) fn entry_has_unified_otp(entry: &EntryRef<'_>) -> bool {
    extract_steam_otp_config(entry).is_some() || monica_compat::entry_has_otp(entry)
}

/// Builds `SteamGuardMetadata` for any unified Steam Guard entry across all 3 formats.
pub(crate) fn build_steam_metadata(entry: &EntryRef<'_>) -> Option<SteamGuardMetadata> {
    let has_vetra_steam = entry
        .get(FIELD_STEAM_SHARED_SECRET)
        .is_some_and(|s| !s.trim().is_empty());
    let monica_ma = monica_compat::extract_steam_mafile_from_entry(entry);
    let has_unified_otp = extract_steam_otp_config(entry).is_some();

    if !has_vetra_steam && monica_ma.is_none() && !has_unified_otp {
        return None;
    }

    let steam_id = entry
        .get(FIELD_STEAM_ID)
        .filter(|s| !s.trim().is_empty())
        .map(ToOwned::to_owned)
        .or_else(|| {
            monica_ma
                .as_ref()
                .and_then(|m| m.session.as_ref())
                .and_then(SteamMaSession::steam_id_string)
        })
        .unwrap_or_default();

    let account_name = entry
        .get(FIELD_STEAM_ACCOUNT_NAME)
        .filter(|s| !s.trim().is_empty())
        .map(ToOwned::to_owned)
        .or_else(|| {
            monica_ma
                .as_ref()
                .map(|m| m.account_name.clone())
                .filter(|s| !s.trim().is_empty())
        })
        .or_else(|| entry.get("otp").and_then(extract_account_from_otp_uri))
        .or_else(|| {
            entry
                .get_username()
                .filter(|s| !s.trim().is_empty())
                .map(ToOwned::to_owned)
        })
        .or_else(|| {
            entry
                .get_title()
                .filter(|s| !s.trim().is_empty())
                .map(ToOwned::to_owned)
        })
        .unwrap_or_default();

    let device_id = entry
        .get(FIELD_STEAM_DEVICE_ID)
        .filter(|s| !s.trim().is_empty())
        .map(ToOwned::to_owned)
        .or_else(|| monica_ma.as_ref().map(|m| m.device_id.clone()))
        .unwrap_or_default();

    let has_identity_secret = entry
        .get(FIELD_STEAM_IDENTITY_SECRET)
        .is_some_and(|s| !s.trim().is_empty())
        || monica_ma
            .as_ref()
            .is_some_and(|m| !m.identity_secret.trim().is_empty());

    let has_refresh_token = entry
        .get(FIELD_STEAM_REFRESH_TOKEN)
        .is_some_and(|s| !s.trim().is_empty())
        || monica_ma
            .as_ref()
            .and_then(|m| m.session.as_ref())
            .and_then(|s| s.refresh_token.as_deref())
            .is_some_and(|s| !s.trim().is_empty());

    Some(SteamGuardMetadata {
        entry_uuid: entry.id().uuid().to_string(),
        steam_id,
        account_name,
        device_id,
        has_identity_secret,
        has_refresh_token,
    })
}

fn parse_steam_otp_uri_config(raw_uri: &str) -> Option<OtpConfig> {
    let trimmed = raw_uri.trim();
    let lower = trimmed.to_ascii_lowercase();
    let looks_like_steam = lower.starts_with("steam://")
        || (lower.starts_with("otpauth://")
            && (lower.contains("encoder=steam") || lower.contains("algorithm=steam")));
    if !looks_like_steam {
        return None;
    }

    if let Ok(cfg) = parse_otpauth_uri(trimmed)
        && cfg.algorithm == OtpAlgorithm::Steam
        && !cfg.secret.is_empty()
    {
        return Some(cfg);
    }

    let secret = parse_steam_uri_secret(trimmed)?;
    Some(make_steam_otp_config(secret))
}

fn extract_account_from_otp_uri(raw_uri: &str) -> Option<String> {
    let trimmed = raw_uri.trim();
    let rest = trimmed
        .strip_prefix("otpauth://totp/")
        .or_else(|| trimmed.strip_prefix("OTPAUTH://TOTP/"))?;
    let label = rest.split('?').next()?.trim();
    let account = label
        .split_once(':')
        .map(|(_, acc)| acc)
        .unwrap_or(label)
        .trim();
    if account.is_empty() {
        None
    } else {
        Some(account.to_owned())
    }
}

fn make_steam_otp_config(secret: Zeroizing<Vec<u8>>) -> OtpConfig {
    OtpConfig {
        kind: OtpKind::Totp,
        secret,
        algorithm: OtpAlgorithm::Steam,
        digits: 5,
        period_sec: 30,
        counter: 0,
        pin: Zeroizing::new(String::new()),
    }
}

#[cfg(test)]
mod tests {
    use keepass::db::Value;
    use vetra_crypto::KdfPreset;
    use vetra_crypto::steam::decode_steam_secret_bytes;
    use vetra_crypto::totp::{encode_base32, generate_totp};

    use crate::models::{CancelToken, EntryKind};
    use crate::{VaultHandle, create_empty_kdbx_to_path};

    fn create_test_vault() -> (VaultHandle, std::path::PathBuf) {
        let path = std::env::temp_dir().join(format!(
            "vetra_steam_compat_{}.kdbx",
            uuid::Uuid::new_v4()
        ));
        let path_str = path.to_string_lossy().into_owned();
        let handle = create_empty_kdbx_to_path(
            &path_str,
            "steam-compat-test",
            zeroize::Zeroizing::new(b"test".to_vec()),
            None,
            KdfPreset::Argon2idBalanced,
            &CancelToken::new(),
        )
        .unwrap_or_else(|e| panic!("create_empty_kdbx_to_path failed: {e}"));
        (handle, path)
    }

    #[test]
    fn unifies_monica_mafile_keepassxc_and_bitwarden_steam_formats_with_slash_secret() {
        let shared_b64_with_slash = "cnOgv/KdpLoP6Nbh0GMkXkPXALQ=";
        let raw_secret = decode_steam_secret_bytes(shared_b64_with_slash)
            .unwrap_or_else(|e| panic!("decode failed: {e}"));
        let shared_b32 = encode_base32(&raw_secret);
        let expected_cfg = super::make_steam_otp_config(raw_secret);
        let now_sec = 1_700_000_000_i64;
        let (expected_code, _, _) = generate_totp(&expected_cfg, now_sec, 0)
            .unwrap_or_else(|e| panic!("generate_totp failed: {e}"));
        assert_eq!(expected_code.len(), 5);

        let (handle, tmp_path) = create_test_vault();

        let monica_uuid = {
            let mut guard = handle.write_guard().unwrap_or_else(|e| panic!("{e}"));
            let session = guard.as_mut().unwrap_or_else(|| panic!("missing session"));
            let mut root = session.db.root_mut();
            let mut entry = root.add_entry();
            entry.set_unprotected("Title", "Steam Monica");
            entry.set_unprotected("UserName", "monica_gamer");
            entry.set_unprotected("Monica.Type", "steam_mafile_v1");
            let ma_json = format!(
                r#"{{"shared_secret":"{}","identity_secret":"aWRlbnRpdHkvMQ==","account_name":"monica_gamer","revocation_code":"R12345","device_id":"android:dev-1","serial_number":"123456","Session":{{"SteamID":"76561198000000001"}}}}"#,
                shared_b64_with_slash
            );
            entry.add_attachment("monica_gamer.maFile".to_owned(), Value::protected(ma_json.into_bytes()));
            entry.id().uuid().to_string()
        };

        let keepassxc_uuid = {
            let mut guard = handle.write_guard().unwrap_or_else(|e| panic!("{e}"));
            let session = guard.as_mut().unwrap_or_else(|| panic!("missing session"));
            let mut root = session.db.root_mut();
            let mut entry = root.add_entry();
            entry.set_unprotected("Title", "Steam KeePassXC");
            entry.set_unprotected("UserName", "kpxc_gamer");
            entry.set_protected(
                "otp",
                format!("otpauth://totp/Steam:kpxc_gamer?secret={}&issuer=Steam&encoder=steam", shared_b32.as_str()),
            );
            entry.id().uuid().to_string()
        };

        let bitwarden_b64_uuid = {
            let mut guard = handle.write_guard().unwrap_or_else(|e| panic!("{e}"));
            let session = guard.as_mut().unwrap_or_else(|| panic!("missing session"));
            let mut root = session.db.root_mut();
            let mut entry = root.add_entry();
            entry.set_unprotected("Title", "Steam Bitwarden B64");
            entry.set_unprotected("UserName", "bw_b64_gamer");
            entry.set_protected("otp", format!("steam://{shared_b64_with_slash}"));
            entry.id().uuid().to_string()
        };

        let bitwarden_pct_uuid = {
            let mut guard = handle.write_guard().unwrap_or_else(|e| panic!("{e}"));
            let session = guard.as_mut().unwrap_or_else(|| panic!("missing session"));
            let mut root = session.db.root_mut();
            let mut entry = root.add_entry();
            entry.set_unprotected("Title", "Steam Bitwarden Pct");
            entry.set_unprotected("UserName", "bw_pct_gamer");
            entry.set_protected("otp", "steam://cnOgv%2FKdpLoP6Nbh0GMkXkPXALQ%3D");
            entry.id().uuid().to_string()
        };

        let summaries = handle.list_entries(None, None, None, false).unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(summaries.len(), 4);
        for summary in &summaries {
            assert_eq!(summary.kind, EntryKind::SteamGuard, "entry {} should be SteamGuard", summary.title);
            assert!(summary.has_totp, "entry {} should have has_totp=true", summary.title);
        }

        let steam_accounts = handle.list_steam_accounts().unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(steam_accounts.len(), 4);

        let snapshots = handle
            .compute_otp_batch(
                vec![monica_uuid, keepassxc_uuid, bitwarden_b64_uuid, bitwarden_pct_uuid],
                now_sec,
                0,
            )
            .unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(snapshots.len(), 4);
        for snap in &snapshots {
            assert_eq!(snap.code, expected_code, "mismatch for {}", snap.entry_uuid);
            assert_eq!(snap.period_sec, 30);
        }
        let _ = std::fs::remove_file(tmp_path);
    }
}
