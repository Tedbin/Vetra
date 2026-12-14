pub mod merge_and_keyx;
pub use merge_and_keyx::{
    Argon2BenchmarkResult, KEYFILE_V2_HEX_LEN, KEYFILE_V2_KEY_BYTES,
    benchmark_argon2id_one_second, format_xml_v2_keyx, generate_xml_v2_keyx,
    is_legacy_or_v40_format, three_way_merge_databases, verify_xml_v2_keyx,
};

use std::collections::HashMap;
use std::fs::File;
use std::io::{Cursor, Read};
use std::path::Path;

use keepass::config::{DatabaseConfig, KdfConfig};
use keepass::db::merge::{MergeEventTarget, MergeEventType};
use keepass::db::{EntryId, GroupRef};
use keepass::error::{DatabaseKeyError, DatabaseOpenError, DatabaseSaveError};
use keepass::{Database, DatabaseKey, DatabaseVersion};
use thiserror::Error;
use vetra_crypto::KdfPreset;
use zeroize::Zeroizing;

const KDBX_SIG1: u32 = 0x9AA2_D903;
const KDBX_SIG2: u32 = 0xB54B_FB67;
const KDBX4_HEADER_END: u8 = 0;
const KDBX4_HEADER_KDF_PARAMS: u8 = 11;
const MAX_HEADER_FIELDS: usize = 64;
const MAX_TOTAL_HEADER_BYTES: usize = 16 * 1024 * 1024;
pub const MAX_KEYFILE_BYTES: usize = 10 * 1024 * 1024;
pub const RAW_COMPOSITE_KEY_LEN: usize = 32;

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct KdbxHeaderInfo {
    pub format_major: u32,
    pub format_minor: u32,
    pub kdf_memory_bytes: u64,
    pub kdf_iterations: u64,
    pub kdf_parallelism: u32,
}

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct MergeReport {
    pub added_entries: u32,
    pub updated_entries: u32,
    pub deleted_entries: u32,
    pub conflicted_entries_preserved_in_history: u32,
}

#[derive(Debug, Error)]
pub enum KdbxAdapterError {
    #[error("invalid credentials")]
    InvalidCredentials,
    #[error("corrupted kdbx: {0}")]
    CorruptedKdbx(String),
    #[error("read-only legacy kdbx 3.x format")]
    ReadOnlyLegacyFormat,
    #[error("io failure: {0}")]
    Io(#[from] std::io::Error),
    #[error("crypto failure: {0}")]
    Crypto(String),
}

/// Inspects KDBX header metadata (version and Argon2 KDF parameters) without decrypting.
pub fn inspect_kdbx_header(path: &Path) -> Result<KdbxHeaderInfo, KdbxAdapterError> {
    let mut file = File::open(path)?;
    inspect_kdbx_header_reader(&mut file)
}

/// Inspects KDBX header metadata from an arbitrary reader (also used by fuzz targets).
pub fn inspect_kdbx_header_reader<R: Read>(
    reader: &mut R,
) -> Result<KdbxHeaderInfo, KdbxAdapterError> {
    let mut prefix = [0u8; 12];
    reader
        .read_exact(&mut prefix)
        .map_err(|e| KdbxAdapterError::CorruptedKdbx(format!("truncated header: {e}")))?;

    let sig1 = u32::from_le_bytes([prefix[0], prefix[1], prefix[2], prefix[3]]);
    let sig2 = u32::from_le_bytes([prefix[4], prefix[5], prefix[6], prefix[7]]);
    if sig1 != KDBX_SIG1 || sig2 != KDBX_SIG2 {
        return Err(KdbxAdapterError::CorruptedKdbx(
            "invalid KDBX magic signature".to_owned(),
        ));
    }

    let format_minor = u32::from(u16::from_le_bytes([prefix[8], prefix[9]]));
    let format_major = u32::from(u16::from_le_bytes([prefix[10], prefix[11]]));

    let mut kdf_memory_bytes = 0u64;
    let mut kdf_iterations = 0u64;
    let mut kdf_parallelism = 0u32;

    if format_major == 4 {
        let mut field_count = 0usize;
        let mut total_header_bytes = 12usize;
        loop {
            field_count += 1;
            if field_count > MAX_HEADER_FIELDS {
                return Err(KdbxAdapterError::CorruptedKdbx(
                    "too many KDBX4 header fields".to_owned(),
                ));
            }

            let mut field_id_buf = [0u8; 1];
            reader
                .read_exact(&mut field_id_buf)
                .map_err(|e| KdbxAdapterError::CorruptedKdbx(format!("header field id: {e}")))?;
            let field_id = field_id_buf[0];

            let mut len_buf = [0u8; 4];
            reader
                .read_exact(&mut len_buf)
                .map_err(|e| KdbxAdapterError::CorruptedKdbx(format!("header field len: {e}")))?;
            let field_len = u32::from_le_bytes(len_buf) as usize;

            total_header_bytes = total_header_bytes
                .checked_add(5)
                .and_then(|n| n.checked_add(field_len))
                .ok_or_else(|| {
                    KdbxAdapterError::CorruptedKdbx("header size overflow".to_owned())
                })?;
            if total_header_bytes > MAX_TOTAL_HEADER_BYTES {
                return Err(KdbxAdapterError::CorruptedKdbx(
                    "unreasonable total KDBX4 header length".to_owned(),
                ));
            }

            // Stream with take() so a crafted tiny file cannot force an upfront huge allocation.
            let mut data = Vec::with_capacity(field_len.min(4096));
            let bytes_read = reader
                .by_ref()
                .take(field_len as u64)
                .read_to_end(&mut data)
                .map_err(|e| KdbxAdapterError::CorruptedKdbx(format!("header field body: {e}")))?;
            if bytes_read != field_len {
                return Err(KdbxAdapterError::CorruptedKdbx(
                    "truncated KDBX4 header field body".to_owned(),
                ));
            }

            if field_id == KDBX4_HEADER_KDF_PARAMS {
                parse_kdf_variant_dictionary(
                    &data,
                    &mut kdf_memory_bytes,
                    &mut kdf_iterations,
                    &mut kdf_parallelism,
                )?;
            }
            if field_id == KDBX4_HEADER_END {
                break;
            }
        }
    }

    Ok(KdbxHeaderInfo {
        format_major,
        format_minor,
        kdf_memory_bytes,
        kdf_iterations,
        kdf_parallelism,
    })
}

fn parse_kdf_variant_dictionary(
    bytes: &[u8],
    memory_bytes: &mut u64,
    iterations: &mut u64,
    parallelism: &mut u32,
) -> Result<(), KdbxAdapterError> {
    if bytes.len() < 2 {
        return Err(KdbxAdapterError::CorruptedKdbx(
            "truncated KDF variant dictionary".to_owned(),
        ));
    }
    let mut pos = 2usize; // skip 2-byte version
    while pos < bytes.len() {
        let value_type = bytes[pos];
        pos += 1;
        if value_type == 0 {
            break;
        }
        let key_len_end = pos.checked_add(4).ok_or_else(|| {
            KdbxAdapterError::CorruptedKdbx("variant key length overflow".to_owned())
        })?;
        if key_len_end > bytes.len() {
            return Err(KdbxAdapterError::CorruptedKdbx(
                "truncated variant key length".to_owned(),
            ));
        }
        let key_len = u32::from_le_bytes([
            bytes[pos],
            bytes[pos + 1],
            bytes[pos + 2],
            bytes[pos + 3],
        ]) as usize;
        pos = key_len_end;

        let key_end = pos.checked_add(key_len).ok_or_else(|| {
            KdbxAdapterError::CorruptedKdbx("variant key length overflow".to_owned())
        })?;
        let val_len_end = key_end.checked_add(4).ok_or_else(|| {
            KdbxAdapterError::CorruptedKdbx("variant value length overflow".to_owned())
        })?;
        if val_len_end > bytes.len() {
            return Err(KdbxAdapterError::CorruptedKdbx(
                "truncated variant key/value".to_owned(),
            ));
        }
        let key = std::str::from_utf8(&bytes[pos..key_end]).unwrap_or_default();
        pos = key_end;

        let val_len = u32::from_le_bytes([
            bytes[pos],
            bytes[pos + 1],
            bytes[pos + 2],
            bytes[pos + 3],
        ]) as usize;
        pos = val_len_end;

        let val_end = pos.checked_add(val_len).ok_or_else(|| {
            KdbxAdapterError::CorruptedKdbx("variant value length overflow".to_owned())
        })?;
        if val_end > bytes.len() {
            return Err(KdbxAdapterError::CorruptedKdbx(
                "truncated variant value body".to_owned(),
            ));
        }
        let val = &bytes[pos..val_end];
        pos = val_end;

        match (key, val_len) {
            ("M", 8) => {
                *memory_bytes = u64::from_le_bytes([
                    val[0], val[1], val[2], val[3], val[4], val[5], val[6], val[7],
                ]);
            }
            ("I", 8) => {
                *iterations = u64::from_le_bytes([
                    val[0], val[1], val[2], val[3], val[4], val[5], val[6], val[7],
                ]);
            }
            ("P", 4) => {
                *parallelism = u32::from_le_bytes([val[0], val[1], val[2], val[3]]);
            }
            _ => {}
        }
    }
    Ok(())
}

pub fn build_database_key(
    password_utf8: &[u8],
    keyfile_bytes: Option<&[u8]>,
) -> Result<DatabaseKey, KdbxAdapterError> {
    let has_password = !password_utf8.is_empty();
    let has_keyfile = keyfile_bytes.is_some_and(|kf| !kf.is_empty());
    if !has_password && !has_keyfile {
        return Err(KdbxAdapterError::InvalidCredentials);
    }

    let mut key = DatabaseKey::new();
    if has_password {
        // Non-normalized raw UTF-8 passthrough (KeePass 2.x / KeePassXC / KeePassDX parity)
        let password =
            std::str::from_utf8(password_utf8).map_err(|_| KdbxAdapterError::InvalidCredentials)?;
        key = key.with_password(password);
    }
    if let Some(kf) = keyfile_bytes
        && !kf.is_empty()
    {
        if kf.len() > MAX_KEYFILE_BYTES {
            return Err(KdbxAdapterError::InvalidCredentials);
        }
        let mut cursor = Cursor::new(kf);
        key = key.with_keyfile(&mut cursor)?;
    }
    Ok(key)
}

/// Builds a `DatabaseKey` combining an explicit empty password (`""`) with a keyfile,
/// matching KeePass 2.x / Monica databases created with empty password + keyfile.
pub fn build_database_key_with_empty_password(
    keyfile_bytes: &[u8],
) -> Result<DatabaseKey, KdbxAdapterError> {
    if keyfile_bytes.is_empty() || keyfile_bytes.len() > MAX_KEYFILE_BYTES {
        return Err(KdbxAdapterError::InvalidCredentials);
    }
    let mut cursor = Cursor::new(keyfile_bytes);
    let key = DatabaseKey::new()
        .with_password("")
        .with_keyfile(&mut cursor)?;
    Ok(key)
}

/// Builds a `DatabaseKey` directly from a 32-byte pre-KDF raw composite key.
pub fn build_database_key_from_raw_composite(
    raw_composite_key: &[u8],
) -> Result<DatabaseKey, KdbxAdapterError> {
    if raw_composite_key.len() != RAW_COMPOSITE_KEY_LEN {
        return Err(KdbxAdapterError::InvalidCredentials);
    }
    Ok(DatabaseKey::new().with_raw_composite_key(
        raw_composite_key.to_vec(),
    ))
}

/// Exports the 32-byte pre-KDF raw composite key for StrongBox/TEE biometric binding.
pub fn export_raw_composite_key(
    key: &DatabaseKey,
) -> Result<Zeroizing<Vec<u8>>, KdbxAdapterError> {
    key.compute_composite_key()
        .map_err(|_| KdbxAdapterError::InvalidCredentials)
}

pub fn config_for_preset(preset: KdfPreset) -> DatabaseConfig {
    let params = preset.parameters();
    let mut config = DatabaseConfig::default();
    config.version = DatabaseVersion::KDB4(1);
    config.kdf_config = if params.is_argon2id {
        KdfConfig::Argon2id {
            iterations: params.iterations,
            memory: params.memory_bytes,
            parallelism: params.parallelism,
            version: argon2::Version::Version13,
            secret: None,
            associated_data: None,
        }
    } else {
        KdfConfig::Argon2 {
            iterations: params.iterations,
            memory: params.memory_bytes,
            parallelism: params.parallelism,
            version: argon2::Version::Version13,
            secret: None,
            associated_data: None,
        }
    };
    config
}

pub fn create_empty_kdbx(
    output_path: &Path,
    vault_name: &str,
    key: DatabaseKey,
    preset: KdfPreset,
) -> Result<Database, KdbxAdapterError> {
    let config = config_for_preset(preset);
    let mut db = Database::with_config(config);
    db.root_mut().name = vault_name.to_owned();
    save_kdbx(&db, key, output_path)?;
    Ok(db)
}

pub fn open_kdbx(path: &Path, key: DatabaseKey) -> Result<(Database, bool), KdbxAdapterError> {
    let mut file = File::open(path)?;
    let db = Database::open(&mut file, key).map_err(map_open_error)?;
    let is_legacy_kdbx3 = matches!(db.config.version, DatabaseVersion::KDB3(_));
    Ok((db, is_legacy_kdbx3))
}

pub fn verify_kdbx_password(path: &Path, key: DatabaseKey) -> Result<bool, KdbxAdapterError> {
    match open_kdbx(path, key) {
        Ok(_) => Ok(true),
        Err(KdbxAdapterError::InvalidCredentials) => Ok(false),
        Err(other) => Err(other),
    }
}

pub fn save_kdbx(
    db: &Database,
    key: DatabaseKey,
    output_path: &Path,
) -> Result<(), KdbxAdapterError> {
    let mut file = File::create(output_path)?;
    db.save(&mut file, key).map_err(map_save_error)?;
    file.sync_all()?;
    Ok(())
}

/// Encodes a KDBX 3.1 database as KDBX 4.1 to `output_path` without mutating the in-memory
/// `db` (so the session remains read-only until remote SAF writeback succeeds and the caller
/// invokes `commit_kdbx4_upgrade_in_memory`).
pub fn save_kdbx_upgraded_v41(
    db: &Database,
    key: DatabaseKey,
    preset: KdfPreset,
    output_path: &Path,
) -> Result<DatabaseConfig, KdbxAdapterError> {
    let upgraded_config = config_for_preset(preset);
    let mut cloned = db.clone();
    cloned.config = upgraded_config.clone();
    save_kdbx(&cloned, key, output_path)?;
    Ok(upgraded_config)
}

/// Performs lossless bidirectional UUID + timestamp merge from `remote` into `local`,
/// preserving conflicting revisions in each entry's `History`.
pub fn merge_databases(
    local: &mut Database,
    remote: &Database,
) -> Result<MergeReport, KdbxAdapterError> {
    let mut before_history_counts: HashMap<EntryId, usize> = HashMap::new();
    collect_entry_history_counts(local.root(), &mut before_history_counts);

    let log = local
        .merge(remote)
        .map_err(|e| KdbxAdapterError::CorruptedKdbx(format!("merge failed: {e}")))?;

    let mut after_history_counts: HashMap<EntryId, usize> = HashMap::new();
    collect_entry_history_counts(local.root(), &mut after_history_counts);

    let mut report = MergeReport::default();
    for event in &log.events {
        if let MergeEventTarget::Entry(_) = event.target {
            match event.event_type {
                MergeEventType::Created => report.added_entries += 1,
                MergeEventType::Updated | MergeEventType::LocationUpdated => {
                    report.updated_entries += 1;
                }
                MergeEventType::Deleted => report.deleted_entries += 1,
                _ => {}
            }
        }
    }

    for (entry_id, before_count) in &before_history_counts {
        if let Some(&after_count) = after_history_counts.get(entry_id)
            && after_count > *before_count
        {
            report.conflicted_entries_preserved_in_history += 1;
        }
    }

    Ok(report)
}

fn collect_entry_history_counts(group: GroupRef<'_>, out: &mut HashMap<EntryId, usize>) {
    for entry in group.entries() {
        let count = entry.history.as_ref().map_or(0, |h| h.get_entries().len());
        out.insert(entry.id(), count);
    }
    for child in group.groups() {
        collect_entry_history_counts(child, out);
    }
}

fn map_open_error(err: DatabaseOpenError) -> KdbxAdapterError {
    match err {
        DatabaseOpenError::Key(DatabaseKeyError::IncorrectKey | DatabaseKeyError::EmptyKey) => {
            KdbxAdapterError::InvalidCredentials
        }
        DatabaseOpenError::Io(io_err) => KdbxAdapterError::Io(io_err),
        other => KdbxAdapterError::CorruptedKdbx(other.to_string()),
    }
}

fn map_save_error(err: DatabaseSaveError) -> KdbxAdapterError {
    match err {
        DatabaseSaveError::Io(io_err) => KdbxAdapterError::Io(io_err),
        other => KdbxAdapterError::Crypto(other.to_string()),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;

    #[test]
    fn rejects_empty_credentials() {
        assert!(matches!(
            build_database_key(b"", None),
            Err(KdbxAdapterError::InvalidCredentials)
        ));
        assert!(matches!(
            build_database_key(b"", Some(b"")),
            Err(KdbxAdapterError::InvalidCredentials)
        ));
    }

    #[test]
    fn rejects_oversized_keyfile() {
        let oversized = vec![0x42u8; MAX_KEYFILE_BYTES + 1];
        assert!(matches!(
            build_database_key(b"pass", Some(&oversized)),
            Err(KdbxAdapterError::InvalidCredentials)
        ));
    }

    #[test]
    fn rejects_crafted_tiny_file_with_huge_field_len() {
        let path = std::env::temp_dir().join("vetra_kdbx_crafted_header.kdbx");
        {
            let mut f = File::create(&path).unwrap_or_else(|e| panic!("create temp failed: {e}"));
            let _ = f.write_all(&KDBX_SIG1.to_le_bytes());
            let _ = f.write_all(&KDBX_SIG2.to_le_bytes());
            let _ = f.write_all(&0u16.to_le_bytes()); // minor = 0
            let _ = f.write_all(&4u16.to_le_bytes()); // major = 4
            let _ = f.write_all(&[11u8]); // KDF params field
            let _ = f.write_all(&(10u32 * 1024 * 1024).to_le_bytes()); // claims 10 MiB on 17-byte file
        }
        let result = inspect_kdbx_header(&path);
        let _ = std::fs::remove_file(&path);
        assert!(matches!(result, Err(KdbxAdapterError::CorruptedKdbx(_))));
    }

    #[test]
    fn rejects_variant_dictionary_with_max_u32_lengths() {
        let mut mem = 0u64;
        let mut iter = 0u64;
        let mut par = 0u32;

        // Crafted key_len = u32::MAX
        let mut bad_key = vec![0x00, 0x01, 0x04];
        bad_key.extend_from_slice(&u32::MAX.to_le_bytes());
        assert!(matches!(
            parse_kdf_variant_dictionary(&bad_key, &mut mem, &mut iter, &mut par),
            Err(KdbxAdapterError::CorruptedKdbx(_))
        ));

        // Crafted val_len = u32::MAX
        let mut bad_val = vec![0x00, 0x01, 0x04];
        bad_val.extend_from_slice(&1u32.to_le_bytes());
        bad_val.push(b'M');
        bad_val.extend_from_slice(&u32::MAX.to_le_bytes());
        assert!(matches!(
            parse_kdf_variant_dictionary(&bad_val, &mut mem, &mut iter, &mut par),
            Err(KdbxAdapterError::CorruptedKdbx(_))
        ));
    }

    #[test]
    fn detects_kdbx3_header() {
        let path = std::env::temp_dir().join("vetra_kdbx3_header.kdbx");
        {
            let mut f = File::create(&path).unwrap_or_else(|e| panic!("create temp failed: {e}"));
            let _ = f.write_all(&KDBX_SIG1.to_le_bytes());
            let _ = f.write_all(&KDBX_SIG2.to_le_bytes());
            let _ = f.write_all(&1u16.to_le_bytes()); // minor = 1
            let _ = f.write_all(&3u16.to_le_bytes()); // major = 3
        }
        let info = inspect_kdbx_header(&path);
        let _ = std::fs::remove_file(&path);
        assert!(matches!(
            info,
            Ok(KdbxHeaderInfo {
                format_major: 3,
                format_minor: 1,
                ..
            })
        ));
    }

    #[test]
    fn raw_composite_key_opens_created_vault() {
        let path = std::env::temp_dir().join("vetra_raw_composite_test.kdbx");
        let key = build_database_key(b"my-master-pass", None).unwrap_or_else(|e| panic!("{e}"));
        let raw_composite = export_raw_composite_key(&key).unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(raw_composite.len(), RAW_COMPOSITE_KEY_LEN);

        let _ = create_empty_kdbx(&path, "Composite Test", key, KdfPreset::Argon2idBalanced)
            .unwrap_or_else(|e| panic!("{e}"));

        let composite_key = build_database_key_from_raw_composite(&raw_composite)
            .unwrap_or_else(|e| panic!("{e}"));
        let opened = open_kdbx(&path, composite_key);
        let _ = std::fs::remove_file(&path);
        assert!(opened.is_ok());
    }
}
