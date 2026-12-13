//! XML (de)serialization for KeePass databases.
//!
//! This module provides types that mirror the ones in `crate::db`, but are tailored to closely fit
//! the XML structure of KeePass databases for easy `#[derive(Serialize, Deserialize)]`.
//!
//! See <https://keepass.info/help/download/KDBX_XML.xsd> for an XML schema.

pub mod custom_serde;
pub mod entry;
pub mod group;
pub mod meta;
mod protected;
pub mod tags;
pub mod times;
pub mod timestamp;
pub(crate) mod unknown;

use serde::{Deserialize, Serialize, Serializer};

use base64::{engine::general_purpose as base64_engine, Engine as _};
use std::collections::{HashMap, HashSet};
use thiserror::Error;
use uuid::Uuid;
#[cfg(feature = "save_kdbx4")]
use zeroize::Zeroizing;

use crate::{
    crypt::ciphers::Cipher,
    db::{GroupId, Value},
    format::xml_db::{
        custom_serde::cs_opt_string, entry::UnprotectError, group::Group, meta::Meta, timestamp::Timestamp,
    },
};
#[cfg(feature = "save_kdbx4")]
use crate::{crypt::CryptographyError, db::DatabaseSaveError};

pub fn parse_xml(
    data: &[u8],
    header_attachments: &[Value<Vec<u8>>],
    inner_decryptor: &mut dyn Cipher,
) -> Result<crate::db::Database, ParseXmlError> {
    let data = protected::unprotect_xml(data, inner_decryptor)?;
    let (unknown_xml, cleaned_xml) = unknown::extract_unknown_xml(data.as_slice());
    let kdbx: KeePassFile = quick_xml::de::from_reader(cleaned_xml.as_slice())?;
    let mut db = kdbx.xml_to_db(header_attachments)?;
    db.unknown_xml = unknown_xml;
    Ok(db)
}

/// Errors that can occur during parsing of the inner XML database of a KDBX file
#[derive(Debug, Error)]
#[non_exhaustive]
pub enum ParseXmlError {
    /// Errors related to XML deserialization or serialization.
    #[error("Error parsing XML inside KDBX: {0}")]
    Xml(#[from] quick_xml::DeError),

    /// Errors related to unprotecting entries, such as decryption failures or unsupported
    /// encryption methods.
    #[error("Error unprotecting entry: {0}")]
    Unprotect(#[from] UnprotectError),

    /// Two attachments have the same ID, in the inner header and `Meta/Binaries` or twice in
    /// `Meta/Binaries`.
    #[error("Attachment ID {0} is used more than once")]
    DuplicateAttachmentId(usize),
}

#[cfg(feature = "save_kdbx4")]
#[allow(clippy::type_complexity)]
pub fn to_xml(
    db: &crate::db::Database,
    inner_encryptor: &mut dyn Cipher,
) -> Result<(Zeroizing<Vec<u8>>, Vec<crate::db::Value<Vec<u8>>>), DatabaseSaveError> {
    // The file refers to attachments by their position in the inner header,
    // so the IDs must run 0..n; removing an attachment leaves a gap.
    let renumbered;
    let db = if db.has_dense_attachment_ids() {
        db
    } else {
        renumbered = db.with_dense_attachment_ids();
        &renumbered
    };
    // Serialize with PlainCipher first so all Protected="True" nodes remain base64 plaintext,
    // re-inject unknown XML (which may itself contain nested Protected="True" children), and
    // then encrypt every Protected="True" element in unified document order.
    let mut plain_cipher = crate::crypt::ciphers::PlainCipher::new(&[])?;
    let kdbx = KeePassFile::db_to_xml(db, &mut plain_cipher)?;
    let serialized = Zeroizing::new(quick_xml::se::to_string_with_root("KeePassFile", &kdbx)?);
    let reinjected = unknown::reinject_unknown_xml(serialized.as_bytes(), &db.unknown_xml)
        .map_err(|e| DatabaseSaveError::from(quick_xml::SeError::Custom(e.to_string())))?;
    let xml = protected::protect_xml(reinjected.as_slice(), inner_encryptor)?;

    let mut attachments: Vec<(usize, Value<Vec<u8>>)> = db
        .attachments
        .iter()
        .map(|(id, attachment)| (id.id(), attachment.data.clone()))
        .collect();

    attachments.sort_by_key(|(id, _)| *id);

    let attachments = attachments.into_iter().map(|(_, data)| data).collect();

    Ok((xml, attachments))
}

#[cfg(feature = "save_kdbx4")]
pub fn to_xml_kdbx3(
    db: &crate::db::Database,
    inner_encryptor: &mut dyn Cipher,
    header_hash: Option<String>,
) -> Result<Zeroizing<Vec<u8>>, DatabaseSaveError> {
    use crate::compression::Compression;

    let deduped;
    let db = if let Some(d) = crate::db::Attachment::deduplicate_database(db) {
        deduped = d;
        &deduped
    } else {
        db
    };
    let mut plain_cipher = crate::crypt::ciphers::PlainCipher::new(&[])?;
    let mut kdbx = KeePassFile::db_to_xml(db, &mut plain_cipher)?;
    kdbx.set_timestamp_mode(timestamp::TimestampMode::Iso8601);
    kdbx.meta.header_hash = header_hash;

    if !db.attachments.is_empty() {
        let mut atts: Vec<(usize, Value<Vec<u8>>)> = db
            .attachments
            .iter()
            .map(|(id, attachment)| (id.id(), attachment.data.clone()))
            .collect();
        atts.sort_by_key(|(id, _)| *id);
        let mut binaries = Vec::with_capacity(atts.len());
        for (id, data) in atts {
            // Compress all attachments (including 0-byte payloads) as valid RFC 1952 GZip + Base64
            // so strict KDBX 3.1 parsers (e.g. Monica kotpass) never encounter an empty <Binary/> body,
            // and never emit Protected="True" on <Meta><Binaries><Binary> to avoid InnerRandomStream desync.
            let gz = crate::compression::GZipCompression.compress(data.get())?;
            let value = base64_engine::STANDARD.encode(gz);
            binaries.push(meta::Binary {
                value,
                id,
                compressed: Some(true),
                protected: None,
            });
        }
        kdbx.meta.binaries = Some(meta::Binaries { binaries });
    }

    let serialized = Zeroizing::new(quick_xml::se::to_string_with_root("KeePassFile", &kdbx)?);
    let reinjected = unknown::reinject_unknown_xml(serialized.as_bytes(), &db.unknown_xml)
        .map_err(|e| DatabaseSaveError::from(quick_xml::SeError::Custom(e.to_string())))?;
    let xml = protected::protect_xml(reinjected.as_slice(), inner_encryptor)?;
    Ok(xml)
}

#[derive(Debug, Serialize, Deserialize)]
#[serde(rename_all = "PascalCase")]
struct KeePassFile {
    meta: Meta,
    root: Root,
}

impl KeePassFile {
    #[cfg(feature = "save_kdbx4")]
    fn set_timestamp_mode(&mut self, mode: timestamp::TimestampMode) {
        self.meta.set_timestamp_mode(mode);
        self.root.group.set_timestamp_mode(mode);
        if let Some(ref mut del) = self.root.deleted_objects {
            for obj in &mut del.objects {
                if let Some(ref mut t) = obj.deletion_time {
                    t.mode = mode;
                }
            }
        }
    }

    /// Convert from XML representation, with its protected values already decrypted, to database
    /// representation.
    fn xml_to_db(
        mut self,
        header_attachments: &[Value<Vec<u8>>],
    ) -> Result<crate::db::Database, ParseXmlError> {
        let mut db = crate::db::Database::new_with_root_id(GroupId::from_uuid(self.root.group.uuid.0));

        let mut attachments = HashMap::new();

        // convert header attachments (KDBX4-style) to database attachments
        for (i, header_attachment) in header_attachments.iter().enumerate() {
            let attachment = crate::db::Attachment {
                id: crate::db::AttachmentId::new(i),
                entries: HashSet::new(),
                data: header_attachment.clone(),
            };
            attachments.insert(attachment.id, attachment);
        }

        // convert XML attachments (KDBX3-style) to database attachments
        if let Some(binaries) = self.meta.binaries.take() {
            for binary in binaries.binaries {
                // Entries point at the pool by the ID attribute (`<Value Ref="N"/>`),
                // so the attachment has to keep that ID.
                let id = crate::db::AttachmentId::new(binary.id);
                if attachments.contains_key(&id) {
                    return Err(ParseXmlError::DuplicateAttachmentId(binary.id));
                }
                let data = binary.xml_to_db()?;

                attachments.insert(
                    id,
                    crate::db::Attachment {
                        id,
                        entries: HashSet::new(),
                        data,
                    },
                );
            }
        }

        let custom_icons = self
            .meta
            .custom_icons
            .take()
            .map(|ci| {
                ci.icons
                    .into_iter()
                    .map(|icon| {
                        let ci: crate::db::CustomIcon = icon.into();
                        (ci.id, ci)
                    })
                    .collect()
            })
            .unwrap_or_default();

        db.meta = self.meta.into();

        db.deleted_objects = self
            .root
            .deleted_objects
            .map(|del_objs| {
                del_objs
                    .objects
                    .into_iter()
                    .map(|obj| (obj.uuid.0, obj.deletion_time.map(|ts| ts.time)))
                    .collect()
            })
            .unwrap_or_default();

        self.root
            .group
            .xml_to_db_handle(db.root_mut(), &attachments, &custom_icons)?;

        db.attachments = attachments;
        db.custom_icons = custom_icons;

        // Populate Attachment back-reference sets from the entries that refer to them, current
        // versions and history alike. Without them, removing an attachment from one version
        // would drop the data every other version and entry still uses.
        let entry_ids: Vec<crate::db::EntryId> = db.entries.keys().copied().collect();
        for entry_id in entry_ids {
            let attachment_ids = db.entry_attachment_ids(entry_id);
            db.sync_attachment_refs(entry_id, attachment_ids);
        }

        // Re-populate CustomIcon back-reference sets.
        //
        // The XML parser creates CustomIcon values with empty `entries` and `groups` sets
        // because icon data and entry/group data live in separate parts of the XML file.
        // We perform a single pass here to reconstruct all back-references from the icon
        // fields that were already set on each entry and group during xml_to_db_handle.
        let entry_ids: Vec<crate::db::EntryId> = db.entries.keys().copied().collect();
        for entry_id in entry_ids {
            // current version
            if let Some(crate::db::Icon::Custom(icon_id)) =
                db.entries.get(&entry_id).and_then(|e| e.icon.as_ref())
            {
                if let Some(icon) = db.custom_icons.get_mut(icon_id) {
                    icon.entries.insert((entry_id, None));
                }
            }

            // historical versions
            if let Some(entry) = db.entries.get(&entry_id) {
                let history_len = entry.history.as_ref().map_or(0, |h| h.entries.len());

                for i in 0..history_len {
                    #[allow(clippy::indexing_slicing)] // We just checked that the index is in bounds
                    if let Some(crate::db::Icon::Custom(icon_id)) =
                        entry.history.as_ref().and_then(|h| h.entries[i].icon.as_ref())
                    {
                        if let Some(icon) = db.custom_icons.get_mut(icon_id) {
                            icon.entries.insert((entry_id, Some(i)));
                        }
                    }
                }
            }
        }

        let group_ids: Vec<crate::db::GroupId> = db.groups.keys().copied().collect();
        for group_id in group_ids {
            if let Some(crate::db::Icon::Custom(icon_id)) =
                db.groups.get(&group_id).and_then(|g| g.icon.as_ref())
            {
                if let Some(icon) = db.custom_icons.get_mut(icon_id) {
                    icon.groups.insert(group_id);
                }
            }
        }

        Ok(db)
    }

    /// Convert from database representation to XML representation.
    #[cfg(feature = "save_kdbx4")]
    fn db_to_xml(db: &crate::db::Database, inner_cipher: &mut dyn Cipher) -> Result<Self, CryptographyError> {
        use crate::format::xml_db::meta::Icon;

        let group = Group::db_to_xml(db.root(), inner_cipher)?;

        let mut meta: Meta = db.meta.clone().into();
        meta.custom_icons.get_or_insert_default().icons =
            db.custom_icons.values().cloned().map(Icon::from).collect();

        let deleted_objects = if db.deleted_objects.is_empty() {
            None
        } else {
            Some(DeletedObjects {
                objects: db
                    .deleted_objects
                    .iter()
                    .map(|(uuid, deletion_time)| DeletedObject {
                        uuid: UUID(*uuid),
                        deletion_time: deletion_time.map(Timestamp::from),
                    })
                    .collect(),
            })
        };

        Ok(KeePassFile {
            meta,
            root: Root {
                group,
                deleted_objects,
            },
        })
    }
}

/// A UUID deserialized from a Base64 string.
#[allow(clippy::upper_case_acronyms)] // Keep the name consistent with KeePass XML schema
#[derive(Debug, PartialEq, Eq, Clone, Copy)]
pub struct UUID(Uuid);

impl<'de> Deserialize<'de> for UUID {
    fn deserialize<D>(deserializer: D) -> Result<Self, D::Error>
    where
        D: serde::Deserializer<'de>,
    {
        let input = String::deserialize(deserializer)?;

        let v = base64_engine::STANDARD
            .decode(input)
            .map_err(serde::de::Error::custom)?;

        let uuid = Uuid::from_slice(&v).map_err(serde::de::Error::custom)?;
        Ok(UUID(uuid))
    }
}

impl Serialize for UUID {
    fn serialize<S>(&self, serializer: S) -> Result<S::Ok, S::Error>
    where
        S: Serializer,
    {
        let b64 = base64_engine::STANDARD.encode(self.0.as_bytes());
        serializer.serialize_str(&b64)
    }
}

#[derive(Debug, Serialize, Deserialize)]
pub struct Root {
    #[serde(rename = "Group")]
    pub group: Group,

    #[serde(default, rename = "DeletedObjects")]
    pub deleted_objects: Option<DeletedObjects>,
}

#[derive(Debug, Serialize, Deserialize)]
pub struct DeletedObjects {
    #[serde(default, rename = "DeletedObject")]
    pub objects: Vec<DeletedObject>,
}

#[derive(Debug, Serialize, Deserialize)]
pub struct DeletedObject {
    #[serde(rename = "UUID")]
    uuid: UUID,

    #[serde(
        default,
        rename = "DeletionTime",
        alias = "deletion_time",
        with = "cs_opt_string"
    )]
    deletion_time: Option<Timestamp>,
}

#[allow(clippy::unwrap_used)]
#[cfg(test)]
mod tests {

    use super::*;

    #[derive(Serialize, Deserialize)]
    struct Test<T>(T);

    #[test]
    fn test_deserialize_uuid() {
        let uuid_str = "AAECAwQFBgcICQoLDA0ODw==";
        let uuid: UUID = quick_xml::de::from_str(uuid_str).unwrap();
        assert_eq!(
            uuid.0.as_bytes(),
            &[0x00, 0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09, 0x0a, 0x0b, 0x0c, 0x0d, 0x0e, 0x0f]
        );
    }

    #[test]
    fn test_serialize_uuid() {
        let uuid = UUID(Uuid::from_bytes([
            0x00, 0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09, 0x0a, 0x0b, 0x0c, 0x0d, 0x0e, 0x0f,
        ]));
        let serialized = quick_xml::se::to_string(&Test(uuid)).unwrap();
        assert_eq!(serialized, "<Test>AAECAwQFBgcICQoLDA0ODw==</Test>");
    }

    #[test]
    fn test_serialize_deleted_object_deletion_time() {
        let deleted_object = DeletedObject {
            uuid: UUID(Uuid::nil()),
            deletion_time: Some(Timestamp::new_iso8601(
                chrono::NaiveDateTime::parse_from_str("2026-08-15T12:34:56", "%Y-%m-%dT%H:%M:%S").unwrap(),
            )),
        };

        let serialized = quick_xml::se::to_string_with_root("DeletedObject", &deleted_object).unwrap();

        assert!(serialized.contains("<DeletionTime>"));
        assert!(!serialized.contains("<deletion_time>"));
    }

    fn parse_binaries(
        binaries: &str,
        header_attachments: &[Value<Vec<u8>>],
    ) -> Result<crate::db::Database, ParseXmlError> {
        let xml = format!(
            "<KeePassFile><Meta><Binaries>{binaries}</Binaries></Meta><Root><Group>\
             <UUID>tP/vJ/3uSHyomfPZ4dXVlg==</UUID><Name></Name></Group></Root></KeePassFile>"
        );
        let mut cipher = crate::config::InnerCipherConfig::Plain.get_cipher(&[]).unwrap();
        parse_xml(xml.as_bytes(), header_attachments, &mut *cipher)
    }

    #[test]
    fn attachment_ids_are_unique() {
        let header = [Value::unprotected(b"header".to_vec())];

        // "eG1s" is "xml"
        let res = parse_binaries(r#"<Binary ID="0">eG1s</Binary>"#, &header);
        assert!(matches!(res, Err(ParseXmlError::DuplicateAttachmentId(0))));

        let res = parse_binaries(r#"<Binary ID="1">eG1s</Binary><Binary ID="1">eG1s</Binary>"#, &[]);
        assert!(matches!(res, Err(ParseXmlError::DuplicateAttachmentId(1))));

        let db = parse_binaries(r#"<Binary ID="1">eG1s</Binary>"#, &header).unwrap();
        let data = |id| {
            db.attachments
                .get(&crate::db::AttachmentId::new(id))
                .map(|a| a.data.get().clone())
        };
        assert_eq!(data(0), Some(b"header".to_vec()));
        assert_eq!(data(1), Some(b"xml".to_vec()));
    }

    /// The protected values of a file are encrypted with one key stream, in the order they have in
    /// the document. pykeepass adds new fields to the end of `<Entry>`, after `<History>`.
    #[test]
    fn protected_values_are_decrypted_in_document_order() {
        let cipher = || {
            crate::config::InnerCipherConfig::ChaCha20
                .get_cipher(b"key")
                .unwrap()
        };

        let mut encryptor = cipher();
        // decrypting and encrypting are the same for a stream cipher
        let mut protect =
            |value: &str| base64_engine::STANDARD.encode(encryptor.decrypt(value.as_bytes()).unwrap());

        let xml = format!(
            r#"<KeePassFile><Meta></Meta><Root><Group>
                <UUID>tP/vJ/3uSHyomfPZ4dXVlg==</UUID><Name></Name>
                <Entry>
                    <UUID>AAECAwQFBgcICQoLDA0ODw==</UUID>
                    <String><Key>PIN</Key><Value Protected="True">{}</Value></String>
                    <History><Entry>
                        <UUID>AAECAwQFBgcICQoLDA0ODw==</UUID>
                        <String><Key>Password</Key><Value Protected="True">{}</Value></String>
                    </Entry></History>
                    <String><Key>Empty</Key><Value Protected="True"/></String>
                    <Unknown Protected="True">{}</Unknown>
                    <String><Key>Password</Key><Value Protected="True">{}</Value></String>
                </Entry>
            </Group></Root></KeePassFile>"#,
            protect("1234"),
            protect("old password"),
            protect("not read"),
            protect("new password"),
        );

        // with and without a byte order mark
        for xml in [xml.clone(), format!("\u{feff}{xml}")] {
            let db = parse_xml(xml.as_bytes(), &[], &mut *cipher()).unwrap();
            let entry = db.entries.values().next().unwrap();

            assert_eq!(entry.get("PIN"), Some("1234"));
            assert_eq!(entry.get("Empty"), Some(""));
            assert_eq!(entry.get("Password"), Some("new password"));
            assert!(entry.fields.get("Password").unwrap().is_protected());

            let old = &entry.history.as_ref().unwrap().entries[0];
            assert_eq!(old.get("Password"), Some("old password"));
        }
    }

    #[test]
    fn test_deserialize_legacy_deleted_object_deletion_time() {
        let deleted_object: DeletedObject = quick_xml::de::from_str(
            "<DeletedObject><UUID>AAAAAAAAAAAAAAAAAAAAAA==</UUID><deletion_time>2026-08-15T12:34:56Z</deletion_time></DeletedObject>",
        )
        .unwrap();

        assert!(deleted_object.deletion_time.is_some());
    }

    #[cfg(feature = "save_kdbx4")]
    #[test]
    fn test_serialize_deletion_time_mode() {
        let xml = r#"<KeePassFile>
            <Meta></Meta>
            <Root>
               <Group><UUID>tP/vJ/3uSHyomfPZ4dXVlg==</UUID><Name></Name></Group>
               <DeletedObjects>
                   <DeletedObject>
                       <UUID>30lsaI9KSYefuJb0PHSRiw==</UUID>
                       <DeletionTime>io8Y4g4AAAA=</DeletionTime>
                   </DeletedObject>
               </DeletedObjects>
            </Root>
        </KeePassFile>"#;
        let mut cipher = crate::config::InnerCipherConfig::Plain.get_cipher(&[]).unwrap();
        let db = parse_xml(xml.as_bytes(), &[], &mut *cipher).unwrap();
        let kdbx = KeePassFile::db_to_xml(&db, &mut *cipher).unwrap();
        let xml = quick_xml::se::to_string_with_root("DeletedObjects", &kdbx.root.deleted_objects).unwrap();
        assert!(xml.contains("<DeletionTime>io8Y4g4AAAA=</DeletionTime>"));
    }

    #[cfg(feature = "save_kdbx4")]
    #[test]
    fn nested_protected_inside_unknown_xml_reencrypts_without_desync() {
        let key1 = b"vetra-nested-protected-stream-key";
        let mut enc1 = crate::config::InnerCipherConfig::ChaCha20.get_cipher(key1).unwrap();
        let mut prot = |s: &str| base64_engine::STANDARD.encode(enc1.decrypt(s.as_bytes()).unwrap());

        let raw_xml = format!(
            r#"<KeePassFile><Meta></Meta><Root><Group>
                <UUID>tP/vJ/3uSHyomfPZ4dXVlg==</UUID><Name>Root</Name>
                <Entry>
                    <UUID>AAECAwQFBgcICQoLDA0ODw==</UUID>
                    <String><Key>Title</Key><Value>PluginEntry</Value></String>
                    <String><Key>Password</Key><Value Protected="True">{}</Value></String>
                    <CustomPluginData><Secret Protected="True">{}</Secret></CustomPluginData>
                </Entry>
                <Entry>
                    <UUID>AQIDBAUGBwgJCgsMDQ4PEA==</UUID>
                    <String><Key>Title</Key><Value>AfterEntry</Value></String>
                    <String><Key>Password</Key><Value Protected="True">{}</Value></String>
                </Entry>
            </Group></Root></KeePassFile>"#,
            prot("first-pw"),
            prot("plugin-secret-value"),
            prot("after-pw"),
        );

        let mut dec1 = crate::config::InnerCipherConfig::ChaCha20.get_cipher(key1).unwrap();
        let db1 = parse_xml(raw_xml.as_bytes(), &[], &mut *dec1).unwrap();

        let key2 = b"vetra-resave-stream-key-2";
        let mut enc2 = crate::config::InnerCipherConfig::ChaCha20.get_cipher(key2).unwrap();
        let (saved_xml, _) = to_xml(&db1, &mut *enc2).unwrap();
        let saved_str = std::str::from_utf8(saved_xml.as_slice()).unwrap();

        let plaintext_b64 = base64_engine::STANDARD.encode(b"plugin-secret-value");
        assert!(
            !saved_str.contains(&plaintext_b64),
            "Nested Protected=True inside unknown XML must be re-encrypted, not written in plaintext"
        );

        let mut dec2 = crate::config::InnerCipherConfig::ChaCha20.get_cipher(key2).unwrap();
        let db2 = parse_xml(saved_xml.as_slice(), &[], &mut *dec2).unwrap();
        let mut found_first = false;
        let mut found_after = false;
        for entry in db2.entries.values() {
            match entry.get_title() {
                Some("PluginEntry") => {
                    assert_eq!(entry.get_password(), Some("first-pw"));
                    found_first = true;
                }
                Some("AfterEntry") => {
                    assert_eq!(entry.get_password(), Some("after-pw"));
                    found_after = true;
                }
                _ => {}
            }
        }
        assert!(found_first && found_after);
    }
}
