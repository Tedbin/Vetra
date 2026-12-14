use std::fs::File;
use std::io::Read;
use std::time::Instant;

use keepass::{Database, DatabaseVersion};
use vetra_crypto::sha256_bytes_hex;
use zeroize::Zeroizing;

use crate::{KdbxAdapterError, MergeReport, merge_databases};

pub const KEYFILE_V2_KEY_BYTES: usize = 32;
pub const KEYFILE_V2_HEX_LEN: usize = 64;
const KEYFILE_V2_HASH_HEX_LEN: usize = 8;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Argon2BenchmarkResult {
    pub memory_bytes: u64,
    pub parallelism: u32,
    pub measured_ms_per_iteration: u64,
    pub recommended_iterations: u64,
    pub estimated_unlock_ms: u64,
}

/// Generates a KeePass 2.x XML v2.0 `.keyx` keyfile containing 32 cryptographically random bytes
/// (64 uppercase hex characters) and its SHA-256 first-4-byte `<Data Hash="...">` integrity tag.
pub fn generate_xml_v2_keyx() -> Result<Zeroizing<Vec<u8>>, KdbxAdapterError> {
    let mut key_bytes = Zeroizing::new([0u8; KEYFILE_V2_KEY_BYTES]);
    let mut urandom = File::open("/dev/urandom")?;
    urandom.read_exact(&mut *key_bytes)?;
    Ok(format_xml_v2_keyx(&key_bytes))
}

/// Formats an exact 32-byte key into a KeePass 2.x XML v2.0 `.keyx` document with
/// `<Data Hash="XXXXXXXX">` (first 4 bytes of SHA-256 in uppercase hex) and 64 hex chars.
pub fn format_xml_v2_keyx(key_bytes: &[u8; KEYFILE_V2_KEY_BYTES]) -> Zeroizing<Vec<u8>> {
    let full_sha_hex = sha256_bytes_hex(key_bytes).to_ascii_uppercase();
    let hash_prefix = &full_sha_hex[..KEYFILE_V2_HASH_HEX_LEN.min(full_sha_hex.len())];

    let mut hex_upper = Zeroizing::new(String::with_capacity(KEYFILE_V2_HEX_LEN));
    for byte in key_bytes {
        use std::fmt::Write as _;
        let _ = write!(&mut *hex_upper, "{byte:02X}");
    }

    let line1 = format!(
        "{} {} {} {}",
        &hex_upper[0..8],
        &hex_upper[8..16],
        &hex_upper[16..24],
        &hex_upper[24..32],
    );
    let line2 = format!(
        "{} {} {} {}",
        &hex_upper[32..40],
        &hex_upper[40..48],
        &hex_upper[48..56],
        &hex_upper[56..64],
    );

    let xml = format!(
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n\
         <KeyFile>\n\
         \t<Meta>\n\
         \t\t<Version>2.0</Version>\n\
         \t</Meta>\n\
         \t<Key>\n\
         \t\t<Data Hash=\"{hash_prefix}\">\n\
         \t\t\t{line1}\n\
         \t\t\t{line2}\n\
         \t\t</Data>\n\
         \t</Key>\n\
         </KeyFile>\n"
    );
    Zeroizing::new(xml.into_bytes())
}

/// Validates a KeePass XML v2.0 `.keyx` payload: enforces `<Version>2.0</Version>`,
/// exact 32-byte (64-hex-char) key material, and `<Data Hash="...">` SHA-256 prefix integrity.
pub fn verify_xml_v2_keyx(xml_bytes: &[u8]) -> Result<Zeroizing<[u8; KEYFILE_V2_KEY_BYTES]>, KdbxAdapterError> {
    let text = std::str::from_utf8(xml_bytes)
        .map_err(|_| KdbxAdapterError::CorruptedKdbx("keyx is not valid UTF-8".to_owned()))?;
    if !text.contains("<Version>2.0</Version>") && !text.contains("<Version>2.00</Version>") {
        return Err(KdbxAdapterError::CorruptedKdbx(
            "keyx missing <Version>2.0</Version>".to_owned(),
        ));
    }

    let hash_attr_marker = "Hash=\"";
    let hash_start = text
        .find(hash_attr_marker)
        .ok_or_else(|| KdbxAdapterError::CorruptedKdbx("keyx missing Data Hash attribute".to_owned()))?
        + hash_attr_marker.len();
    let hash_rest = text
        .get(hash_start..)
        .ok_or_else(|| KdbxAdapterError::CorruptedKdbx("keyx truncated Hash attribute".to_owned()))?;
    let hash_end = hash_rest
        .find('"')
        .ok_or_else(|| KdbxAdapterError::CorruptedKdbx("keyx unterminated Hash attribute".to_owned()))?;
    let expected_hash = &hash_rest[..hash_end];
    if expected_hash.len() != KEYFILE_V2_HASH_HEX_LEN {
        return Err(KdbxAdapterError::CorruptedKdbx(
            "keyx Data Hash must be 8 hex characters".to_owned(),
        ));
    }

    let data_open_end = hash_rest
        .find('>')
        .ok_or_else(|| KdbxAdapterError::CorruptedKdbx("keyx malformed <Data> tag".to_owned()))?
        + 1;
    let body_rest = hash_rest
        .get(data_open_end..)
        .ok_or_else(|| KdbxAdapterError::CorruptedKdbx("keyx truncated <Data> body".to_owned()))?;
    let data_close = body_rest
        .find("</Data>")
        .ok_or_else(|| KdbxAdapterError::CorruptedKdbx("keyx missing </Data> closing tag".to_owned()))?;

    let compact_hex: Zeroizing<String> = Zeroizing::new(
        body_rest[..data_close]
            .chars()
            .filter(|c| !c.is_ascii_whitespace())
            .collect(),
    );
    if compact_hex.len() != KEYFILE_V2_HEX_LEN {
        return Err(KdbxAdapterError::CorruptedKdbx(format!(
            "keyx Data must be {} hex characters (32 bytes), got {}",
            KEYFILE_V2_HEX_LEN,
            compact_hex.len()
        )));
    }

    let mut decoded = Zeroizing::new([0u8; KEYFILE_V2_KEY_BYTES]);
    for (idx, chunk) in compact_hex.as_bytes().as_chunks::<2>().0.iter().enumerate() {
        let hex_pair = std::str::from_utf8(chunk)
            .map_err(|_| KdbxAdapterError::CorruptedKdbx("keyx non-ASCII hex".to_owned()))?;
        decoded[idx] = u8::from_str_radix(hex_pair, 16)
            .map_err(|_| KdbxAdapterError::CorruptedKdbx("keyx invalid hex digit".to_owned()))?;
    }

    let actual_sha = sha256_bytes_hex(&*decoded);
    let actual_prefix = &actual_sha[..KEYFILE_V2_HASH_HEX_LEN.min(actual_sha.len())];
    if !actual_prefix.eq_ignore_ascii_case(expected_hash) {
        return Err(KdbxAdapterError::CorruptedKdbx(
            "keyx Data Hash SHA-256 verification failed".to_owned(),
        ));
    }

    Ok(decoded)
}

/// Returns `true` when the database uses KDBX 3.x or KDBX 4.0 so callers never silently
/// upgrade the container version without explicit user confirmation.
pub fn is_legacy_or_v40_format(db: &Database) -> bool {
    matches!(
        db.config.version,
        DatabaseVersion::KDB3(_) | DatabaseVersion::KDB4(0)
    )
}

/// Performs KeePass 2.x standard three-way conflict merge (UUID + `LastModificationTime`
/// precedence, overwritten versions archived into `<History>`, and `DeletedObjects` tombstones).
pub fn three_way_merge_databases(
    local: &mut Database,
    remote: &Database,
) -> Result<MergeReport, KdbxAdapterError> {
    merge_databases(local, remote)
}

/// Benchmarks Argon2id v13 on the current device and recommends an iteration count targeting
/// `target_ms` (typically 1000 ms for 1-second unlock calibration).
pub fn benchmark_argon2id_one_second(
    memory_bytes: u64,
    parallelism: u32,
    target_ms: u64,
) -> Result<Argon2BenchmarkResult, KdbxAdapterError> {
    let mem_kib = (memory_bytes / 1024).clamp(1024, 256 * 1024) as u32;
    let lanes = parallelism.clamp(1, 8);
    let target = target_ms.clamp(200, 10_000);
    let probe_config = argon2::Config {
        variant: argon2::Variant::Argon2id,
        version: argon2::Version::Version13,
        mem_cost: mem_kib,
        time_cost: 1,
        lanes,
        hash_length: 32,
        ..argon2::Config::default()
    };
    let start = Instant::now();
    let _ = argon2::hash_raw(b"vetra-argon2id-benchmark-probe", b"0123456789abcdef", &probe_config)
        .map_err(|e| KdbxAdapterError::Crypto(format!("argon2id benchmark failed: {e}")))?;
    let elapsed_ms = (start.elapsed().as_millis() as u64).max(1);
    let recommended_iterations = (target / elapsed_ms).clamp(1, 64);
    let estimated_unlock_ms = recommended_iterations.saturating_mul(elapsed_ms);
    Ok(Argon2BenchmarkResult {
        memory_bytes: u64::from(mem_kib) * 1024,
        parallelism: lanes,
        measured_ms_per_iteration: elapsed_ms,
        recommended_iterations,
        estimated_unlock_ms,
    })
}
