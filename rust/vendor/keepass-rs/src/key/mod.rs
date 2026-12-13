use std::io::Read;

use base64::{engine::general_purpose as base64_engine, Engine as _};
use quick_xml::{encoding::EncodingError, events::Event, reader::Reader, XmlVersion};
use thiserror::Error;
use zeroize::{Zeroize, ZeroizeOnDrop, Zeroizing};

use crate::crypt::calculate_sha256;

pub type KeyElement = Vec<u8>;
pub type KeyElements = Vec<KeyElement>;

#[cfg(feature = "challenge_response")]
mod yubikey;

#[cfg(feature = "challenge_response")]
pub use yubikey::{ChallengeResponseKey, ChallengeResponseKeyError};

/// Returns `true` when `buffer` starts with an XML `<KeyFile>` root element
/// (ignoring an optional UTF-8 BOM, leading ASCII whitespace, XML declarations,
/// and XML comments).
fn looks_like_xml_keyfile(buffer: &[u8]) -> bool {
    let mut s = buffer;
    if let Some(rest) = s.strip_prefix(&[0xEF, 0xBB, 0xBF]) {
        s = rest;
    }
    loop {
        while let Some((&b, rest)) = s.split_first() {
            if b.is_ascii_whitespace() {
                s = rest;
            } else {
                break;
            }
        }
        if let Some(rest) = s.strip_prefix(b"<?") {
            if let Some(end) = rest.windows(2).position(|w| w == b"?>") {
                s = &rest[end + 2..];
                continue;
            }
            return false;
        }
        if let Some(rest) = s.strip_prefix(b"<!--") {
            if let Some(end) = rest.windows(3).position(|w| w == b"-->") {
                s = &rest[end + 3..];
                continue;
            }
            return false;
        }
        break;
    }
    if let Some(rest) = s.strip_prefix(b"<KeyFile") {
        matches!(
            rest.first(),
            Some(b'>') | Some(b'/') | Some(b' ') | Some(b'\t') | Some(b'\r') | Some(b'\n')
        )
    } else {
        false
    }
}

fn parse_xml_keyfile(xml: &[u8]) -> Result<KeyElement, ParseXmlKeyFileError> {
    let mut tag_stack = Vec::new();

    let mut key_version: Option<String> = None;
    let mut key_value: Option<Zeroizing<String>> = None;
    let mut data_hash: Option<String> = None;

    let mut reader = Reader::from_reader(xml);
    let mut buf = Zeroizing::new(Vec::new());
    let mut xml_version = XmlVersion::Implicit1_0;

    loop {
        match reader.read_event_into(&mut buf)? {
            Event::Eof => break,

            Event::Decl(e) => {
                xml_version = e.xml_version()?;
            }

            Event::Start(e) => {
                tag_stack.push(e.name().as_ref().to_string());
                if tag_stack == ["KeyFile", "Key", "Data"] {
                    for attr in e.attributes().flatten() {
                        if attr.key.as_ref().eq_ignore_ascii_case("Hash") {
                            data_hash = Some(attr.value.trim().to_owned());
                        }
                    }
                }
            }

            Event::End(_) => {
                tag_stack.pop();
            }

            Event::Text(e) => {
                let s = Zeroizing::new(e.xml_content(xml_version).into_owned());

                if tag_stack == ["KeyFile", "Meta", "Version"] {
                    key_version = Some(s.trim().to_owned());
                    continue;
                }

                if tag_stack == ["KeyFile", "Key", "Data"] {
                    key_value = Some(s);
                    continue;
                }
            }

            _ => (),
        }
    }

    if !tag_stack.is_empty() {
        return Err(ParseXmlKeyFileError::InvalidKeyData);
    }

    let key_value = key_value.ok_or(ParseXmlKeyFileError::EmptyKey)?;

    if let Some(ref version) = key_version {
        if version == "2.0" || version == "2.00" {
            let hash_hex = data_hash.ok_or(ParseXmlKeyFileError::InvalidHash)?;
            let expected_hash = hex::decode(
                hash_hex
                    .chars()
                    .filter(|c| !c.is_ascii_whitespace())
                    .collect::<String>(),
            )
            .map_err(|_| ParseXmlKeyFileError::InvalidHash)?;
            if expected_hash.len() != 4 {
                return Err(ParseXmlKeyFileError::InvalidHash);
            }

            let trimmed_key = Zeroizing::new(
                key_value
                    .chars()
                    .filter(|c| !c.is_ascii_whitespace())
                    .collect::<String>(),
            );
            if trimmed_key.is_empty() {
                return Err(ParseXmlKeyFileError::EmptyKey);
            }
            let key = hex::decode(trimmed_key.as_str())
                .map_err(|_| ParseXmlKeyFileError::InvalidKeyData)?;
            if key.is_empty() {
                return Err(ParseXmlKeyFileError::EmptyKey);
            }

            let digest = calculate_sha256(&[key.as_slice()]);
            if digest[..4] != expected_hash[..] {
                return Err(ParseXmlKeyFileError::InvalidHash);
            }
            return Ok(key);
        } else if version != "1.0" && version != "1.00" {
            return Err(ParseXmlKeyFileError::UnsupportedVersion(version.clone()));
        }
    }

    let mut key_bytes = Zeroizing::new(key_value.as_bytes().to_vec());
    let trimmed_b64 = key_value.trim();
    if let Ok(key) = base64_engine::STANDARD.decode(trimmed_b64.as_bytes()) {
        Ok(key)
    } else {
        Ok(std::mem::take(&mut *key_bytes))
    }
}

/// Errors that can occur when parsing an XML keyfile
#[derive(Debug, Error)]
#[non_exhaustive]
pub enum ParseXmlKeyFileError {
    /// No key data element was found in the XML keyfile
    #[error("The XML keyfile is missing a key data element")]
    EmptyKey,

    /// XML v2.0 keyfile `<Data Hash="...">` attribute is missing, malformed, or does not match SHA-256(key)[0..4]
    #[error("The XML v2.0 keyfile hash attribute is missing or does not match key data")]
    InvalidHash,

    /// XML keyfile `<Data>` contents could not be decoded or XML structure was truncated
    #[error("The XML keyfile contains invalid key data")]
    InvalidKeyData,

    /// XML keyfile `<Meta><Version>` is not supported
    #[error("Unsupported XML keyfile version: {0}")]
    UnsupportedVersion(String),

    /// A tag in the XML keyfile contains text that cannot be decoded as UTF-8
    #[error(transparent)]
    Encoding(#[from] EncodingError),

    /// An error occurred while reading the XML keyfile
    #[error(transparent)]
    Xml(#[from] quick_xml::Error),
}

fn parse_keyfile(buffer: &[u8]) -> Result<KeyElement, DatabaseKeyError> {
    if looks_like_xml_keyfile(buffer) {
        return parse_xml_keyfile(buffer).map_err(DatabaseKeyError::from);
    }

    // legacy binary key format
    if buffer.len() == 32 {
        return Ok(buffer.to_vec());
    }

    // legacy 64-byte hex key format (aligned with KeePass 2.x / kotpass)
    if buffer.len() == 64 {
        return hex::decode(buffer).map_err(|_| DatabaseKeyError::InvalidHexKeyFile);
    }

    // interpret as a "bare" keyfile and hash the entire file contents
    Ok(calculate_sha256(&[buffer]).as_slice().to_vec())
}

/// A KeePass key, which might consist of a password and/or a keyfile
#[derive(Debug, Clone, Default, PartialEq, Zeroize, ZeroizeOnDrop)]
pub struct DatabaseKey {
    password: Option<String>,
    keyfile: Option<Vec<u8>>,
    raw_composite_key: Option<Vec<u8>>,
    #[cfg(feature = "challenge_response")]
    challenge_response_key: Option<ChallengeResponseKey>,
    #[cfg(feature = "challenge_response")]
    challenge_response_result: Option<KeyElement>,
}

impl DatabaseKey {
    /// Modify the database key to include a password
    pub fn with_password(mut self, password: &str) -> Self {
        self.password = Some(password.to_string());
        self
    }

    /// Modify the database key to include a password, which is read from a prompt
    #[cfg(feature = "utilities")]
    pub fn with_password_from_prompt(mut self, prompt_message: &str) -> Result<Self, std::io::Error> {
        self.password = Some(rpassword::prompt_password(prompt_message)?);
        Ok(self)
    }

    /// Modify the database key to include a challenge-response key, where the secret is read from
    /// a prompt
    #[cfg(all(feature = "challenge_response", feature = "utilities"))]
    pub fn with_hmac_sha1_secret_from_prompt(mut self, prompt_message: &str) -> Result<Self, std::io::Error> {
        self.challenge_response_key = Some(ChallengeResponseKey::LocalChallenge(rpassword::prompt_password(
            prompt_message,
        )?));
        Ok(self)
    }

    /// Modify the database key to include a keyfile
    ///
    /// The keyfile is only read as raw data but not parsed until the actual key elements are
    /// requested, so errors with keyfile parsing will only be raised at that point, not when
    /// calling this method.
    pub fn with_keyfile(mut self, keyfile: &mut dyn Read) -> Result<Self, std::io::Error> {
        let mut buf = Vec::new();
        keyfile.read_to_end(&mut buf)?;

        self.keyfile = Some(buf);

        Ok(self)
    }

    /// Modify the database key to include a challenge-response key
    #[cfg(feature = "challenge_response")]
    pub fn with_challenge_response_key(mut self, challenge_response_key: ChallengeResponseKey) -> Self {
        self.challenge_response_key = Some(challenge_response_key);
        self
    }

    /// Perform the challenge-response operation for the database key, if a challenge-response key
    /// is present.
    #[cfg(feature = "challenge_response")]
    pub fn perform_challenge(mut self, kdf_seed: &[u8]) -> Result<Self, DatabaseKeyError> {
        if let Some(challenge_response_key) = &self.challenge_response_key {
            let response = challenge_response_key.perform_challenge(kdf_seed)?;
            self.challenge_response_result = Some(response);
        }

        Ok(self)
    }

    /// Modify the database key to use a pre-KDF 32-byte raw composite key directly.
    pub fn with_raw_composite_key(mut self, raw_composite_key: Vec<u8>) -> Self {
        self.raw_composite_key = Some(raw_composite_key);
        self
    }

    /// Compute the 32-byte pre-KDF composite key wrapped in `Zeroizing`.
    pub fn compute_composite_key(&self) -> Result<Zeroizing<Vec<u8>>, DatabaseKeyError> {
        if let Some(raw) = &self.raw_composite_key {
            if raw.len() != 32 {
                return Err(DatabaseKeyError::IncorrectKey);
            }
            return Ok(Zeroizing::new(raw.clone()));
        }
        let mut key_elements = self.get_key_elements()?;
        let slices: Vec<&[u8]> = key_elements.iter().map(|v| &v[..]).collect();
        let composite = Zeroizing::new(calculate_sha256(&slices).to_vec());
        for elem in &mut key_elements {
            elem.zeroize();
        }
        Ok(composite)
    }

    /// Create a new, empty database key
    pub fn new() -> Self {
        Default::default()
    }

    pub(crate) fn get_key_elements(&self) -> Result<KeyElements, DatabaseKeyError> {
        let mut out = Vec::new();

        if let Some(p) = &self.password {
            out.push(calculate_sha256(&[p.as_bytes()]).to_vec());
        }

        if let Some(ref f) = self.keyfile {
            out.push(parse_keyfile(f)?);
        }

        if out.is_empty() {
            return Err(DatabaseKeyError::EmptyKey);
        }

        #[cfg(feature = "challenge_response")]
        if let Some(result) = &self.challenge_response_result {
            out.push(calculate_sha256(&[result]).as_slice().to_vec());
        } else if self.challenge_response_key.is_some() {
            return Err(DatabaseKeyError::ChallengeResponse(
                crate::key::yubikey::ChallengeResponseKeyError::NotPerformed,
            ));
        }

        Ok(out)
    }

    /// Returns true if the database key is not associated with any key component.
    pub fn is_empty(&self) -> bool {
        if self.password.is_some() || self.keyfile.is_some() || self.raw_composite_key.is_some() {
            return false;
        }
        #[cfg(feature = "challenge_response")]
        if self.challenge_response_key.is_some() {
            return false;
        }
        true
    }
}

/// Errors that can occur when working with database keys
#[derive(Debug, Error)]
#[non_exhaustive]
pub enum DatabaseKeyError {
    /// The database key contains no components, i.e. no password, keyfile or challenge-response key
    #[error("The key contains no components")]
    EmptyKey,

    /// The database key is incorrect
    #[error("Incorrect key")]
    IncorrectKey,

    /// An I/O error occurred while reading the keyfile
    #[error("I/O error reading keyfile: {0}")]
    Io(#[from] std::io::Error),

    /// An error occurred while parsing the XML keyfile
    #[error("XML error reading keyfile: {0}")]
    Xml(#[from] quick_xml::Error),

    /// Semantic or integrity error in an XML `<KeyFile>` document
    #[error("Invalid XML keyfile: {0}")]
    XmlKeyFile(#[from] ParseXmlKeyFileError),

    /// A 64-byte keyfile contained non-hexadecimal bytes
    #[error("Invalid 64-byte hex keyfile")]
    InvalidHexKeyFile,

    /// An error occurred while parsing the non-XML keyfile
    #[error("Invalid keyfile format")]
    InvalidKeyFile,

    /// An error occurred during challenge-response authentication
    #[cfg(feature = "challenge_response")]
    #[error("Challenge-response key error: {0}")]
    ChallengeResponse(#[from] crate::key::yubikey::ChallengeResponseKeyError),
}

#[cfg(test)]
mod key_tests {

    use super::{DatabaseKey, DatabaseKeyError, ParseXmlKeyFileError};

    #[test]
    fn test_key() -> Result<(), DatabaseKeyError> {
        let ke = DatabaseKey::new().with_password("asdf").get_key_elements()?;
        assert_eq!(ke.len(), 1);

        let ke = DatabaseKey::new()
            .with_keyfile(&mut "bare-key-file".as_bytes())?
            .get_key_elements()?;
        assert_eq!(ke.len(), 1);

        let ke = DatabaseKey::new()
            .with_keyfile(&mut "0123456789ABCDEF0123456789ABCDEF".as_bytes())?
            .get_key_elements()?;
        assert_eq!(ke.len(), 1);

        let ke = DatabaseKey::new()
            .with_password("asdf")
            .with_keyfile(&mut "bare-key-file".as_bytes())?
            .get_key_elements()?;
        assert_eq!(ke.len(), 2);

        let ke = DatabaseKey::new()
            .with_keyfile(
                &mut "<KeyFile><Key><Data>0!23456789ABCDEF0123456789ABCDEF</Data></Key></KeyFile>".as_bytes(),
            )?
            .get_key_elements()?;
        assert_eq!(ke.len(), 1);

        let ke = DatabaseKey::new()
            .with_keyfile(
                &mut "<KeyFile><Key><Data>NXyYiJMHg3ls+eBmjbAjWec9lcOToJiofbhNiFMTJMw=</Data></Key></KeyFile>"
                    .as_bytes(),
            )?
            .get_key_elements()?;
        assert_eq!(ke.len(), 1);

        let xml_keyfile_v2 = r###"
            <?xml version="1.0" encoding="utf-8"?>
            <KeyFile>
                <Meta>
                    <Version>2.0</Version>
                </Meta>
                <Key>
                    <Data Hash="A65F0C2D">
                        36057B1C 35037FD9 62257893 C0A22403
                        EE3F8FBB 504D9981 08B821CB 00D28F89
                    </Data>
                </Key>
            </KeyFile>
        "###;
        let ke = DatabaseKey::new()
            .with_keyfile(&mut xml_keyfile_v2.trim().as_bytes())?
            .get_key_elements()?;
        assert_eq!(ke.len(), 1);

        // Tampered v2.0 Hash must fail explicitly
        let tampered_v2 = xml_keyfile_v2.replace("A65F0C2D", "DEADBEEF");
        let err = DatabaseKey::new()
            .with_keyfile(&mut tampered_v2.trim().as_bytes())?
            .get_key_elements();
        assert!(matches!(
            err,
            Err(DatabaseKeyError::XmlKeyFile(ParseXmlKeyFileError::InvalidHash))
        ));

        // Truncated <KeyFile> XML must fail explicitly instead of hashing as bare file
        let truncated = DatabaseKey::new()
            .with_keyfile(&mut "<KeyFile><Meta><Version>2.0</Version></Meta><Key><Data>AABB".as_bytes())?
            .get_key_elements();
        assert!(truncated.is_err());

        // other XML files will just be hashed as a "bare" keyfile
        let ke = DatabaseKey::new()
            .with_keyfile(&mut "<Not><A><KeyFile></KeyFile></A></Not>".as_bytes())?
            .get_key_elements()?;

        assert_eq!(ke.len(), 1);

        assert!(DatabaseKey {
            password: None,
            keyfile: None,
            raw_composite_key: None,
            #[cfg(feature = "challenge_response")]
            challenge_response_key: None,
            #[cfg(feature = "challenge_response")]
            challenge_response_result: None,
        }
        .get_key_elements()
        .is_err());

        Ok(())
    }
}
