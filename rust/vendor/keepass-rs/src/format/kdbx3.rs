use std::convert::TryInto;
use crate::{
    config::{CompressionConfig, DatabaseConfig, InnerCipherConfig, KdfConfig, OuterCipherConfig},
    crypt::{calculate_sha256, ciphers::Cipher},
    db::{Database, DatabaseFormatError, DatabaseOpenError},
    format::DatabaseVersion,
    key::{DatabaseKey, DatabaseKeyError},
};

use byteorder::{ByteOrder, LittleEndian};
use thiserror::Error;
use hybrid_array::{typenum::U32, Array as GenericArray};
use zeroize::{Zeroize, Zeroizing};

use std::convert::TryFrom;

#[derive(Debug)]
struct KDBX3Header {
    // https://gist.github.com/msmuenchen/9318327
    outer_cipher: OuterCipherConfig,
    compression: CompressionConfig,
    master_seed: Vec<u8>,

    transform_seed: Vec<u8>,
    kdf_config: KdfConfig,

    outer_iv: Vec<u8>,
    protected_stream_key: Zeroizing<Vec<u8>>,
    stream_start: Vec<u8>,
    inner_cipher: InnerCipherConfig,
    body_start: usize,
}

fn parse_outer_header(data: &[u8]) -> Result<KDBX3Header, Kdbx3OuterHeaderError> {
    let mut outer_cipher: Option<OuterCipherConfig> = None;
    let mut compression: Option<CompressionConfig> = None;
    let mut master_seed: Option<Vec<u8>> = None;
    let mut transform_seed: Option<Vec<u8>> = None;
    let mut transform_rounds: Option<u64> = None;
    let mut outer_iv: Option<Vec<u8>> = None;
    let mut protected_stream_key: Option<Zeroizing<Vec<u8>>> = None;
    let mut stream_start: Option<Vec<u8>> = None;
    let mut inner_cipher: Option<InnerCipherConfig> = None;

    // skip over the version header
    let mut pos = DatabaseVersion::get_version_header_size();

    // parse header
    loop {
        // parse header blocks.
        //
        // every block is a triplet of (3 + entry_length) bytes with this structure:
        //
        // (
        //   entry_type: u8,                        // a numeric entry type identifier
        //   entry_length: u16,                     // length of the entry buffer
        //   entry_buffer: [u8; entry_length]       // the entry buffer
        // )

        let entry_type = *data.get(pos).ok_or(Kdbx3OuterHeaderError::UnexpectedEof)?;
        let len_start = pos.checked_add(1).ok_or(Kdbx3OuterHeaderError::UnexpectedEof)?;
        let body_start = pos.checked_add(3).ok_or(Kdbx3OuterHeaderError::UnexpectedEof)?;
        let entry_length = data
            .get(len_start..body_start)
            .ok_or(Kdbx3OuterHeaderError::UnexpectedEof)?;
        let entry_length: usize = LittleEndian::read_u16(entry_length) as usize;
        let body_end = body_start
            .checked_add(entry_length)
            .ok_or(Kdbx3OuterHeaderError::UnexpectedEof)?;

        let entry_buffer = data
            .get(body_start..body_end)
            .ok_or(Kdbx3OuterHeaderError::UnexpectedEof)?;

        pos = body_end;

        match entry_type {
            // END - finished parsing header
            0 => {
                break;
            }

            // COMMENT
            1 => {}

            // CIPHERID - a UUID specifying which cipher suite
            //            should be used to encrypt the payload
            2 => {
                outer_cipher = Some(OuterCipherConfig::try_from(entry_buffer)?);
            }

            // COMPRESSIONFLAGS - first byte determines compression of payload
            3 => {
                let b: [u8; 4] = entry_buffer
                    .try_into()
                    .map_err(|_| Kdbx3OuterHeaderError::UnexpectedEof)?;
                compression = Some(CompressionConfig::try_from(u32::from_le_bytes(b))?);
            }

            // MASTERSEED - Master seed for deriving the master key
            4 => master_seed = Some(entry_buffer.to_vec()),

            // TRANSFORMSEED - Seed used in deriving the transformed key
            5 => transform_seed = Some(entry_buffer.to_vec()),

            // TRANSFORMROUNDS - Number of rounds used in derivation of transformed key
            6 => {
                let b: [u8; 8] = entry_buffer
                    .try_into()
                    .map_err(|_| Kdbx3OuterHeaderError::UnexpectedEof)?;
                transform_rounds = Some(u64::from_le_bytes(b));
            }

            // ENCRYPTIONIV - Initialization Vector for decrypting the payload
            7 => outer_iv = Some(entry_buffer.to_vec()),

            // PROTECTEDSTREAMKEY - Key for decrypting the inner protected values
            8 => protected_stream_key = Some(Zeroizing::new(entry_buffer.to_vec())),

            // STREAMSTARTBYTES - First bytes of decrypted payload (to check correct decryption)
            9 => stream_start = Some(entry_buffer.to_vec()),

            // INNERRANDOMSTREAMID - specifies which cipher suite
            //                       to use for decrypting the inner protected values
            10 => {
                let b: [u8; 4] = entry_buffer
                    .try_into()
                    .map_err(|_| Kdbx3OuterHeaderError::UnexpectedEof)?;
                inner_cipher = Some(InnerCipherConfig::try_from(u32::from_le_bytes(b))?);
            }

            _ => {
                return Err(Kdbx3OuterHeaderError::InvalidOuterHeaderEntry(entry_type));
            }
        };
    }

    // at this point, the header needs to be fully defined - unwrap options and return errors if
    // something is missing

    fn get_or_err<T>(v: Option<T>, err: &'static str) -> Result<T, Kdbx3OuterHeaderError> {
        v.ok_or(Kdbx3OuterHeaderError::IncompleteOuterHeader(err))
    }

    let outer_cipher = get_or_err(outer_cipher, "Outer Cipher ID")?;
    let compression = get_or_err(compression, "Compression ID")?;
    let master_seed = get_or_err(master_seed, "Master seed")?;
    let transform_seed = get_or_err(transform_seed, "Transform seed")?;
    let transform_rounds = get_or_err(transform_rounds, "Number of transformation rounds")?;
    let outer_iv = get_or_err(outer_iv, "Outer cipher IV")?;
    let protected_stream_key = get_or_err(protected_stream_key, "Protected stream key")?;
    let stream_start = get_or_err(stream_start, "Stream start bytes")?;
    let inner_cipher = get_or_err(inner_cipher, "Inner cipher ID")?;

    // KDF type is always AES for KDBX3
    let kdf_config = KdfConfig::Aes {
        rounds: transform_rounds,
    };

    Ok(KDBX3Header {
        outer_cipher,
        compression,
        master_seed,
        transform_seed,
        kdf_config,
        outer_iv,
        protected_stream_key,
        stream_start,
        inner_cipher,
        body_start: pos,
    })
}

/// Errors related to parsing the outer header of a KDBX3 database
#[derive(Debug, Error)]
#[non_exhaustive]
pub enum Kdbx3OuterHeaderError {
    /// Errors related to parsing the inner cipher configuration
    #[error(transparent)]
    InnerCipher(#[from] crate::config::InnerCipherConfigError),

    /// Errors related to parsing the outer cipher configuration
    #[error(transparent)]
    OuterCipher(#[from] crate::config::OuterCipherConfigError),

    /// Errors related to parsing the compression configuration
    #[error(transparent)]
    Compression(#[from] crate::config::CompressionConfigError),

    /// An outer header entry has an invalid type identifier
    #[error("Encountered invalid outer header entry with type {0}")]
    InvalidOuterHeaderEntry(u8),

    /// The outer header is missing a required entry
    #[error("Outer header is missing {0}")]
    IncompleteOuterHeader(&'static str),

    /// Encountered an unexpected end of file while reading the outer header
    #[error("Unexpected end of file while reading outer header")]
    UnexpectedEof,
}

/// Open, decrypt and parse a KeePass database from a source and a password
pub(crate) fn parse_kdbx3(data: &[u8], db_key: &DatabaseKey) -> Result<Database, DatabaseOpenError> {
    let (config, mut inner_decryptor, xml) = decrypt_kdbx3(data, db_key)?;

    // Parse XML data blocks
    let mut db = crate::format::xml_db::parse_xml(&xml, &[], &mut *inner_decryptor)
        .map_err(|e| DatabaseOpenError::Format(DatabaseFormatError::Kdbx3(Kdbx3OpenError::Xml(e))))?;

    db.config = config;

    Ok(db)
}

/// Open and decrypt a KeePass KDBX3 database from a source and a password
#[allow(clippy::type_complexity)]
pub(crate) fn decrypt_kdbx3(
    data: &[u8],
    db_key: &DatabaseKey,
) -> Result<(DatabaseConfig, Box<dyn Cipher>, Zeroizing<Vec<u8>>), DatabaseOpenError> {
    let version = DatabaseVersion::parse(data)?;
    let header = parse_outer_header(data)
        .map_err(|e| DatabaseOpenError::Format(DatabaseFormatError::Kdbx3(Kdbx3OpenError::OuterHeader(e))))?;

    let inner_decryptor = header.inner_cipher.get_cipher(&header.protected_stream_key)?;

    let config = DatabaseConfig {
        version,
        outer_cipher_config: header.outer_cipher,
        compression_config: header.compression,
        inner_cipher_config: header.inner_cipher,
        kdf_config: header.kdf_config,
        public_custom_data: Default::default(),
    };

    let mut pos = header.body_start;

    // Turn enums into appropriate trait objects
    let compression = config.compression_config.get_compression();

    // Rest of file after header is payload
    let payload_encrypted = data.get(pos..).ok_or(DatabaseOpenError::UnexpectedEof)?;

    // derive master key from composite key, transform_seed, transform_rounds and master_seed
    let composite_key = db_key.compute_composite_key()?;
    let mut composite_arr = GenericArray::<u8, U32>::try_from(composite_key.as_slice())
        .map_err(|_| DatabaseKeyError::IncorrectKey)?;

    // transform the key
    let transformed_res = config
        .kdf_config
        .get_kdf_seeded(&header.transform_seed)
        .transform_key(&composite_arr);
    composite_arr.as_mut_slice().zeroize();
    let transformed_key = Zeroizing::new(transformed_res?.to_vec());

    let master_key = Zeroizing::new(
        calculate_sha256(&[header.master_seed.as_ref(), transformed_key.as_slice()]).to_vec(),
    );

    // Decrypt payload
    let payload = Zeroizing::new(
        config
            .outer_cipher_config
            .get_cipher(master_key.as_slice(), header.outer_iv.as_ref())?
            .decrypt(payload_encrypted)?,
    );

    // Check if we decrypted correctly
    let payload_start = payload
        .get(0..header.stream_start.len())
        .ok_or(DatabaseOpenError::UnexpectedEof)?;
    if !crate::crypt::constant_time_eq(payload_start, header.stream_start.as_slice()) {
        return Err(DatabaseKeyError::IncorrectKey.into());
    }

    let mut buf = Zeroizing::new(Vec::new());

    pos = header.stream_start.len();
    let mut block_index = 0;
    loop {
        let hash_start = pos.checked_add(4).ok_or(DatabaseOpenError::UnexpectedEof)?;
        let hash_end = pos.checked_add(36).ok_or(DatabaseOpenError::UnexpectedEof)?;
        let size_end = pos.checked_add(40).ok_or(DatabaseOpenError::UnexpectedEof)?;

        let block_hash = payload
            .get(hash_start..hash_end)
            .ok_or(DatabaseOpenError::UnexpectedEof)?;

        let block_size = payload
            .get(hash_end..size_end)
            .ok_or(DatabaseOpenError::UnexpectedEof)?;
        let block_size = LittleEndian::read_u32(block_size) as usize;

        // A block with size 0 means we have hit EOF
        if block_size == 0 {
            break;
        }

        let block_end = size_end.checked_add(block_size).ok_or(DatabaseOpenError::UnexpectedEof)?;
        let block_buffer_compressed = payload
            .get(size_end..block_end)
            .ok_or(DatabaseOpenError::UnexpectedEof)?;

        // Test block hash
        let block_hash_check = calculate_sha256(&[block_buffer_compressed]);
        if block_hash != block_hash_check.as_slice() {
            return Err(DatabaseOpenError::Format(DatabaseFormatError::Kdbx3(
                Kdbx3OpenError::BlockHashMismatch(block_index),
            )));
        }

        buf.extend_from_slice(block_buffer_compressed);

        pos = block_end;
        block_index += 1;
    }

    let xml = Zeroizing::new(compression.decompress(&buf)?);

    Ok((config, inner_decryptor, xml))
}

/// Errors related to opening a KDBX3 database
#[derive(Debug, Error)]
#[non_exhaustive]
pub enum Kdbx3OpenError {
    /// Errors related to parsing the outer header of the KDBX3 database
    #[error(transparent)]
    OuterHeader(#[from] Kdbx3OuterHeaderError),

    /// A data block has a hash that does not match the expected hash, indicating possible corruption
    #[error("block hash mismatch at block index {0}")]
    BlockHashMismatch(usize),

    /// Errors related to parsing the inner XML database of the KDBX3 file
    #[error(transparent)]
    Xml(#[from] crate::format::xml_db::ParseXmlError),
}

#[cfg(feature = "save_kdbx4")]
pub(crate) fn dump_kdbx3(
    db: &Database,
    db_key: &DatabaseKey,
    writer: &mut dyn std::io::Write,
) -> Result<(), crate::db::DatabaseSaveError> {
    use byteorder::WriteBytesExt;
    use std::io::Write;

    if !matches!(db.config.version, DatabaseVersion::KDB3(_)) {
        return Err(crate::db::DatabaseSaveError::UnsupportedVersion(
            db.config.version.clone(),
        ));
    }

    let transform_rounds: u64 = match db.config.kdf_config {
        KdfConfig::Aes { rounds } => rounds.max(1),
        _ => 60_000,
    };

    let mut master_seed = vec![0u8; 32];
    getrandom::fill(&mut master_seed)?;

    let mut transform_seed = vec![0u8; 32];
    getrandom::fill(&mut transform_seed)?;

    let mut outer_iv = vec![0u8; db.config.outer_cipher_config.get_iv_size()];
    getrandom::fill(&mut outer_iv)?;

    let inner_cipher_config = db.config.inner_cipher_config.clone();
    let mut protected_stream_key = Zeroizing::new(vec![0u8; inner_cipher_config.get_key_size().max(32)]);
    getrandom::fill(&mut protected_stream_key)?;

    let mut stream_start = vec![0u8; 32];
    getrandom::fill(&mut stream_start)?;

    fn write_kdbx3_field(
        out: &mut Vec<u8>,
        field_id: u8,
        data: &[u8],
    ) -> Result<(), std::io::Error> {
        out.write_u8(field_id)?;
        out.write_u16::<LittleEndian>(data.len() as u16)?;
        out.write_all(data)?;
        Ok(())
    }

    let mut header_data = Vec::new();
    db.config.version.dump(&mut header_data)?;
    write_kdbx3_field(&mut header_data, 2, &db.config.outer_cipher_config.dump())?;
    write_kdbx3_field(&mut header_data, 3, &db.config.compression_config.dump())?;
    write_kdbx3_field(&mut header_data, 4, &master_seed)?;
    write_kdbx3_field(&mut header_data, 5, &transform_seed)?;
    write_kdbx3_field(&mut header_data, 6, &transform_rounds.to_le_bytes())?;
    write_kdbx3_field(&mut header_data, 7, &outer_iv)?;
    write_kdbx3_field(&mut header_data, 8, protected_stream_key.as_slice())?;
    write_kdbx3_field(&mut header_data, 9, &stream_start)?;
    write_kdbx3_field(&mut header_data, 10, &inner_cipher_config.dump().to_le_bytes())?;
    write_kdbx3_field(&mut header_data, 0, &[0x0d, 0x0a, 0x0d, 0x0a])?;

    let kdf = KdfConfig::Aes {
        rounds: transform_rounds,
    }
    .get_kdf_seeded(&transform_seed);

    let composite_key = db_key.compute_composite_key()?;
    let mut composite_arr = GenericArray::<u8, U32>::try_from(composite_key.as_slice())
        .map_err(|_| DatabaseKeyError::IncorrectKey)?;
    let transformed_res = kdf.transform_key(&composite_arr);
    composite_arr.as_mut_slice().zeroize();
    let transformed_key = Zeroizing::new(transformed_res?.to_vec());
    let master_key = Zeroizing::new(
        calculate_sha256(&[master_seed.as_slice(), transformed_key.as_slice()]).to_vec(),
    );

    use base64::Engine as _;
    let header_hash_b64 = base64::engine::general_purpose::STANDARD
        .encode(calculate_sha256(&[header_data.as_slice()]));
    let mut inner_cipher = inner_cipher_config.get_cipher(protected_stream_key.as_slice())?;
    let xml = crate::format::xml_db::to_xml_kdbx3(db, &mut *inner_cipher, Some(header_hash_b64))?;
    let compressed_xml = Zeroizing::new(
        db.config
            .compression_config
            .get_compression()
            .compress(xml.as_slice())?,
    );

    // Build KDBX 3.1 hashed block stream prefixed with stream_start
    const BLOCK_SIZE: usize = 1024 * 1024;
    let mut payload_plain = Zeroizing::new(Vec::with_capacity(stream_start.len() + compressed_xml.len() + 128));
    payload_plain.extend_from_slice(&stream_start);
    let mut block_index: u32 = 0;
    for chunk in compressed_xml.chunks(BLOCK_SIZE) {
        let block_hash = calculate_sha256(&[chunk]);
        payload_plain.extend_from_slice(&block_index.to_le_bytes());
        payload_plain.extend_from_slice(&block_hash);
        payload_plain.extend_from_slice(&(chunk.len() as u32).to_le_bytes());
        payload_plain.extend_from_slice(chunk);
        block_index = block_index.wrapping_add(1);
    }
    // Terminator block (size = 0, hash = all zeros)
    payload_plain.extend_from_slice(&block_index.to_le_bytes());
    payload_plain.extend_from_slice(&[0u8; 32]);
    payload_plain.extend_from_slice(&0u32.to_le_bytes());

    let payload_encrypted = Zeroizing::new(
        db.config
            .outer_cipher_config
            .get_cipher(master_key.as_slice(), outer_iv.as_slice())?
            .encrypt(payload_plain.as_slice())?,
    );

    writer.write_all(&header_data)?;
    writer.write_all(payload_encrypted.as_slice())?;
    Ok(())
}

#[cfg(all(test, feature = "save_kdbx4"))]
mod kdbx3_save_tests {
    use std::io::Cursor;

    use crate::{
        config::{CompressionConfig, DatabaseConfig, InnerCipherConfig, KdfConfig, OuterCipherConfig},
        db::{CustomDataItem, CustomDataValue, Database, Value},
        format::{kdbx3, xml_db, DatabaseVersion},
        DatabaseKey,
    };

    #[test]
    fn kdbx3_save_binaries_no_inner_stream_desync_zero_byte_and_timestamps() {
        let mut cfg = DatabaseConfig::default();
        cfg.version = DatabaseVersion::KDB3(1);
        cfg.outer_cipher_config = OuterCipherConfig::AES256;
        cfg.compression_config = CompressionConfig::GZip;
        cfg.inner_cipher_config = InnerCipherConfig::Salsa20;
        cfg.kdf_config = KdfConfig::Aes { rounds: 100 };

        let mut db = Database::with_config(cfg);
        let ts = chrono::NaiveDate::from_ymd_opt(2026, 3, 15)
            .unwrap()
            .and_hms_opt(12, 30, 45)
            .unwrap();
        {
            let mut root = db.root_mut();
            root.custom_data.insert(
                "grp_key".to_owned(),
                CustomDataItem {
                    value: Some(CustomDataValue::String("grp_val".to_owned())),
                    last_modification_time: Some(ts),
                },
            );
            let mut e = root.add_entry();
            e.set_unprotected("Title", "KDBX3 Compat Entry");
            e.set_protected("Password", "Salsa20-Must-Not-Desync!");
            e.custom_data.insert(
                "ent_key".to_owned(),
                CustomDataItem {
                    value: Some(CustomDataValue::String("ent_val".to_owned())),
                    last_modification_time: Some(ts),
                },
            );
            e.add_attachment("secret.maFile", Value::protected(br#"{"shared_secret":"xyz"}"#.to_vec()));
            e.add_attachment("plain.txt", Value::Unprotected(b"hello".to_vec()));
            e.add_attachment("empty.bin", Value::Unprotected(Vec::new()));
        }

        // Verify raw XML emitted by to_xml_kdbx3
        let mut inner = InnerCipherConfig::Salsa20.get_cipher(&[0x42u8; 32]).unwrap();
        let xml_bytes = xml_db::to_xml_kdbx3(&db, &mut *inner, Some("dGVzdGhhc2g=".to_owned())).unwrap();
        let xml_str = std::str::from_utf8(xml_bytes.as_slice()).unwrap();
        assert!(!xml_str.contains(r#"Protected="null""#), "XML must not contain Protected=null: {}", xml_str);
        assert!(!xml_str.contains(r#"Compressed="null""#), "XML must not contain Compressed=null: {}", xml_str);
        assert!(xml_str.contains("<HeaderHash>dGVzdGhhc2g=</HeaderHash>"), "XML must include <HeaderHash>");
        assert!(xml_str.contains("2026-03-15T12:30:45Z"), "CustomData timestamps must be ISO-8601 in KDBX 3.1");

        // <Meta><Binaries> must never emit Protected="True" and must never have an empty <Binary/> body
        let bin_start = xml_str.find("<Binaries>").expect("<Binaries>");
        let bin_end = xml_str.find("</Binaries>").expect("</Binaries>");
        let binaries_section = &xml_str[bin_start..bin_end];
        assert!(
            !binaries_section.contains("Protected="),
            "KDBX 3.1 <Meta><Binaries> must not emit Protected attribute: {}", binaries_section
        );
        assert!(
            !binaries_section.contains("/>") && !binaries_section.contains("></Binary>"),
            "0-byte attachment must be encoded as non-empty GZip Base64: {}", binaries_section
        );

        // Full KDBX 3.1 save + reopen round-trip
        let key = DatabaseKey::new().with_password("pw");
        let mut buf = Vec::new();
        kdbx3::dump_kdbx3(&db, &key, &mut buf).expect("dump_kdbx3");

        let reopened = Database::open(&mut Cursor::new(&buf), key).expect("reopen kdbx3");
        let entry = reopened.iter_all_entries().next().expect("entry");
        assert_eq!(entry.get_password(), Some("Salsa20-Must-Not-Desync!"));
        let sec_id = entry.attachment_ids().find(|(n, _)| *n == "secret.maFile").expect("secret.maFile").1;
        let att_sec = entry.attachment(sec_id).expect("secret.maFile att");
        assert!(!att_sec.data.is_protected());
        assert_eq!(att_sec.data.get(), br#"{"shared_secret":"xyz"}"#);
        let plain_id = entry.attachment_ids().find(|(n, _)| *n == "plain.txt").expect("plain.txt").1;
        assert_eq!(entry.attachment(plain_id).expect("plain.txt att").data.get(), b"hello");
        let empty_id = entry.attachment_ids().find(|(n, _)| *n == "empty.bin").expect("empty.bin").1;
        assert!(entry.attachment(empty_id).expect("empty.bin att").data.get().is_empty());
        assert_eq!(
            reopened.root().custom_data.get("grp_key").and_then(|c| c.last_modification_time),
            Some(ts)
        );
        assert_eq!(
            entry.custom_data.get("ent_key").and_then(|c| c.last_modification_time),
            Some(ts)
        );
    }

    #[test]
    fn kdbx3_save_deduplicates_attachments_by_sha256_across_entries_and_history() {
        let mut cfg = DatabaseConfig::default();
        cfg.version = DatabaseVersion::KDB3(1);
        cfg.outer_cipher_config = OuterCipherConfig::AES256;
        cfg.compression_config = CompressionConfig::GZip;
        cfg.inner_cipher_config = InnerCipherConfig::Salsa20;
        cfg.kdf_config = KdfConfig::Aes { rounds: 100 };

        let mut db = Database::with_config(cfg);
        let shared = b"kdbx3-shared-payload".to_vec();
        let e1 = db.root_mut().add_entry().edit(|e| {
            e.set_unprotected("Title", "E1");
            e.add_attachment("a.bin", Value::unprotected(shared.clone()));
        }).id();
        db.entry_mut(e1).unwrap().edit_tracking(|t| {
            t.set_unprotected("Title", "E1 v2");
        });
        let dup_id = crate::db::AttachmentId::new(9);
        db.attachments.insert(
            dup_id,
            crate::db::Attachment {
                id: dup_id,
                entries: std::collections::HashSet::new(),
                data: Value::protected(shared.clone()),
            },
        );
        let e2 = db.root_mut().add_entry().edit(|e| {
            e.set_unprotected("Title", "E2");
        }).id();
        db.entries.get_mut(&e2).unwrap().attachments.insert("b.bin".to_owned(), dup_id);

        let key = DatabaseKey::new().with_password("pw");
        let mut buf = Vec::new();
        kdbx3::dump_kdbx3(&db, &key, &mut buf).expect("dump_kdbx3");

        let reopened = Database::open(&mut Cursor::new(&buf), key).expect("reopen kdbx3");
        assert_eq!(reopened.num_attachments(), 1);
        let root = reopened.root();
        let re1 = root.entry_by_name("E1 v2").unwrap();
        let re2 = root.entry_by_name("E2").unwrap();
        assert_eq!(re1.attachment_by_name("a.bin").unwrap().id(), re2.attachment_by_name("b.bin").unwrap().id());
        assert_eq!(
            re1.historical(0).unwrap().attachment_by_name("a.bin").unwrap().id(),
            re2.attachment_by_name("b.bin").unwrap().id()
        );
    }
}
