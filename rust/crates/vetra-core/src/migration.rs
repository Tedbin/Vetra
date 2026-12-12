use std::collections::HashMap;

use base64::Engine;
use base64::engine::general_purpose::{STANDARD as BASE64_STD, URL_SAFE, URL_SAFE_NO_PAD};
use vetra_crypto::totp::encode_base32;
use zeroize::Zeroizing;

use crate::models::{CsvImportFormat, EntryDraft, EntryKind, MigratedOtpAccount, VetraError};

/// Parses a Google Authenticator `otpauth-migration://offline?data=...` URI into
/// standard `otpauth://` accounts without any external protobuf or network dependencies.
const MAX_MIGRATION_URI_BYTES: usize = 512 * 1024;
const MAX_MIGRATION_PROTO_BYTES: usize = 512 * 1024;
const MAX_MIGRATION_ACCOUNTS: usize = 500;
const MAX_CSV_BYTES: usize = 4 * 1024 * 1024;
const MAX_CSV_ROWS: usize = 10_000;

pub fn parse_otpauth_migration_uri(uri_utf8: &[u8]) -> Result<Vec<MigratedOtpAccount>, VetraError> {
    if uri_utf8.len() > MAX_MIGRATION_URI_BYTES {
        return Err(VetraError::InternalFailure("migration URI exceeds 512 KiB limit".to_owned()));
    }
    let uri = std::str::from_utf8(uri_utf8)
        .map_err(|_| VetraError::InternalFailure("migration URI is not valid UTF-8".to_owned()))?
        .trim();
    if !uri.starts_with("otpauth-migration://") {
        return Err(VetraError::InternalFailure(
            "URI must start with otpauth-migration://".to_owned(),
        ));
    }
    let query = uri
        .split_once('?')
        .map(|(_, q)| q)
        .ok_or_else(|| VetraError::InternalFailure("missing query in migration URI".to_owned()))?;

    let encoded_data = query
        .split('&')
        .find_map(|pair| {
            let (k, v) = pair.split_once('=')?;
            if k == "data" { Some(v) } else { None }
        })
        .ok_or_else(|| VetraError::InternalFailure("missing data parameter".to_owned()))?;

    let percent_decoded = Zeroizing::new(percent_decode(encoded_data)?);
    let normalized = Zeroizing::new(percent_decoded.replace(' ', "+"));
    let raw_proto = Zeroizing::new(
        BASE64_STD
            .decode(normalized.as_bytes())
            .or_else(|_| URL_SAFE.decode(normalized.as_bytes()))
            .or_else(|_| URL_SAFE_NO_PAD.decode(normalized.as_bytes()))
            .map_err(|_| VetraError::InternalFailure("invalid base64 in migration data".to_owned()))?,
    );
    if raw_proto.len() > MAX_MIGRATION_PROTO_BYTES {
        return Err(VetraError::InternalFailure("migration payload exceeds 512 KiB limit".to_owned()));
    }

    decode_migration_payload(&raw_proto)
}

fn percent_decode(input: &str) -> Result<String, VetraError> {
    let bytes = input.as_bytes();
    let mut out = Vec::with_capacity(bytes.len());
    let mut i = 0;
    while i < bytes.len() {
        if bytes[i] == b'%' {
            if i + 2 >= bytes.len() {
                return Err(VetraError::InternalFailure("truncated percent-escape".to_owned()));
            }
            let hi = hex_val(bytes[i + 1])
                .ok_or_else(|| VetraError::InternalFailure("invalid hex escape".to_owned()))?;
            let lo = hex_val(bytes[i + 2])
                .ok_or_else(|| VetraError::InternalFailure("invalid hex escape".to_owned()))?;
            out.push((hi << 4) | lo);
            i += 3;
        } else {
            out.push(bytes[i]);
            i += 1;
        }
    }
    String::from_utf8(out)
        .map_err(|_| VetraError::InternalFailure("percent-decoded data is not UTF-8".to_owned()))
}

fn hex_val(b: u8) -> Option<u8> {
    match b {
        b'0'..=b'9' => Some(b - b'0'),
        b'a'..=b'f' => Some(b - b'a' + 10),
        b'A'..=b'F' => Some(b - b'A' + 10),
        _ => None,
    }
}

fn read_varint(buf: &[u8], pos: &mut usize) -> Result<u64, VetraError> {
    let mut result = 0u64;
    let mut shift = 0u32;
    loop {
        if *pos >= buf.len() || shift >= 64 {
            return Err(VetraError::InternalFailure("malformed protobuf varint".to_owned()));
        }
        let byte = buf[*pos];
        *pos += 1;
        result |= u64::from(byte & 0x7F) << shift;
        if (byte & 0x80) == 0 {
            return Ok(result);
        }
        shift += 7;
    }
}

fn read_slice<'a>(buf: &'a [u8], pos: &mut usize, len: usize, err_msg: &str) -> Result<&'a [u8], VetraError> {
    let end = pos
        .checked_add(len)
        .filter(|&e| e <= buf.len())
        .ok_or_else(|| VetraError::InternalFailure(err_msg.to_owned()))?;
    let slice = &buf[*pos..end];
    *pos = end;
    Ok(slice)
}

fn skip_field(buf: &[u8], pos: &mut usize, wire_type: u64) -> Result<(), VetraError> {
    match wire_type {
        0 => {
            let _ = read_varint(buf, pos)?;
            Ok(())
        }
        1 => {
            let _ = read_slice(buf, pos, 8, "truncated 64-bit field")?;
            Ok(())
        }
        2 => {
            let len = usize::try_from(read_varint(buf, pos)?)
                .map_err(|_| VetraError::InternalFailure("length overflow".to_owned()))?;
            let _ = read_slice(buf, pos, len, "truncated length-delimited field")?;
            Ok(())
        }
        5 => {
            let _ = read_slice(buf, pos, 4, "truncated 32-bit field")?;
            Ok(())
        }
        _ => Err(VetraError::InternalFailure("unsupported protobuf wire type".to_owned())),
    }
}

fn decode_migration_payload(buf: &[u8]) -> Result<Vec<MigratedOtpAccount>, VetraError> {
    let mut pos = 0usize;
    let mut accounts = Vec::new();
    while pos < buf.len() {
        let tag = read_varint(buf, &mut pos)?;
        let field_num = tag >> 3;
        let wire_type = tag & 0x07;
        if field_num == 1 && wire_type == 2 {
            let len = usize::try_from(read_varint(buf, &mut pos)?)
                .map_err(|_| VetraError::InternalFailure("otp_parameters length overflow".to_owned()))?;
            let slice = read_slice(buf, &mut pos, len, "truncated otp_parameters")?;
            if let Some(acc) = decode_otp_parameters(slice)? {
                if accounts.len() >= MAX_MIGRATION_ACCOUNTS {
                    return Err(VetraError::InternalFailure("migration account count exceeds limit".to_owned()));
                }
                accounts.push(acc);
            }
        } else {
            skip_field(buf, &mut pos, wire_type)?;
        }
    }
    Ok(accounts)
}

fn decode_otp_parameters(buf: &[u8]) -> Result<Option<MigratedOtpAccount>, VetraError> {
    let mut pos = 0usize;
    let mut secret = Zeroizing::new(Vec::<u8>::new());
    let mut name = String::new();
    let mut issuer = String::new();
    let mut algorithm: u64 = 1; // SHA1
    let mut digits: u64 = 1; // SIX
    let mut otp_type: u64 = 2; // TOTP
    let mut counter: u64 = 0;

    while pos < buf.len() {
        let tag = read_varint(buf, &mut pos)?;
        let field_num = tag >> 3;
        let wire_type = tag & 0x07;
        match (field_num, wire_type) {
            (1, 2) => {
                let len = usize::try_from(read_varint(buf, &mut pos)?)
                    .map_err(|_| VetraError::InternalFailure("secret length overflow".to_owned()))?;
                let slice = read_slice(buf, &mut pos, len, "truncated secret")?;
                secret.extend_from_slice(slice);
            }
            (2, 2) => {
                let len = usize::try_from(read_varint(buf, &mut pos)?)
                    .map_err(|_| VetraError::InternalFailure("name length overflow".to_owned()))?;
                let slice = read_slice(buf, &mut pos, len, "truncated name")?;
                name = String::from_utf8_lossy(slice).into_owned();
            }
            (3, 2) => {
                let len = usize::try_from(read_varint(buf, &mut pos)?)
                    .map_err(|_| VetraError::InternalFailure("issuer length overflow".to_owned()))?;
                let slice = read_slice(buf, &mut pos, len, "truncated issuer")?;
                issuer = String::from_utf8_lossy(slice).into_owned();
            }
            (4, 0) => algorithm = read_varint(buf, &mut pos)?,
            (5, 0) => digits = read_varint(buf, &mut pos)?,
            (6, 0) => otp_type = read_varint(buf, &mut pos)?,
            (7, 0) => counter = read_varint(buf, &mut pos)?,
            _ => skip_field(buf, &mut pos, wire_type)?,
        }
    }

    if secret.is_empty() {
        return Ok(None);
    }

    let secret_b32 = encode_base32(&secret);
    let algo_str = match algorithm {
        2 => "SHA256",
        3 => "SHA512",
        _ => "SHA1",
    };
    let digit_count = if digits == 2 { 8 } else { 6 };
    let scheme_type = if otp_type == 1 { "hotp" } else { "totp" };

    let label = if !issuer.is_empty() && !name.is_empty() && !name.starts_with(&format!("{issuer}:")) {
        format!("{}:{}", percent_encode(&issuer), percent_encode(&name))
    } else if !name.is_empty() {
        percent_encode(&name)
    } else {
        percent_encode(&issuer)
    };

    let mut uri = Zeroizing::new(format!(
        "otpauth://{scheme_type}/{label}?secret={}&algorithm={algo_str}&digits={digit_count}",
        secret_b32.as_str()
    ));
    if !issuer.is_empty() {
        uri.push_str("&issuer=");
        uri.push_str(&percent_encode(&issuer));
    }
    if otp_type == 1 {
        uri.push_str(&format!("&counter={counter}"));
    } else {
        uri.push_str("&period=30");
    }

    Ok(Some(MigratedOtpAccount {
        issuer,
        account_name: name,
        otpauth_uri_utf8: Zeroizing::new(uri.as_bytes().to_vec()),
    }))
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

/// Parses CSV export files from Chrome/Edge, Bitwarden, 1Password, KeePass, or Generic CSV
/// into `EntryDraft` records for direct insertion into KDBX.
pub(crate) fn parse_csv_to_drafts(
    csv_utf8: &[u8],
    format: CsvImportFormat,
    target_group_uuid: &str,
) -> Result<(Vec<EntryDraft>, u32), VetraError> {
    if csv_utf8.len() > MAX_CSV_BYTES {
        return Err(VetraError::InternalFailure("CSV payload exceeds 4 MiB limit".to_owned()));
    }
    let text = std::str::from_utf8(csv_utf8)
        .map_err(|_| VetraError::InternalFailure("CSV payload is not valid UTF-8".to_owned()))?;
    let stripped = text.strip_prefix('\u{FEFF}').unwrap_or(text);
    let mut rows = parse_rfc4180_csv(stripped, MAX_CSV_ROWS)?;
    if rows.is_empty() {
        return Ok((Vec::new(), 0));
    }

    let headers: Vec<String> = rows[0]
        .iter()
        .map(|h| h.trim().to_ascii_lowercase())
        .collect();
    let idx = |candidates: &[&str]| -> Option<usize> {
        candidates
            .iter()
            .find_map(|c| headers.iter().position(|h| h == c))
    };

    let (title_i, user_i, pass_i, url_i, notes_i, totp_i) = match format {
        CsvImportFormat::Chrome => (
            idx(&["name", "title"]),
            idx(&["username", "login_username"]),
            idx(&["password", "login_password"]),
            idx(&["url", "origin_url"]),
            idx(&["note", "notes"]),
            idx(&["totp", "otp"]),
        ),
        CsvImportFormat::Bitwarden => (
            idx(&["name", "title"]),
            idx(&["login_username", "username"]),
            idx(&["login_password", "password"]),
            idx(&["login_uri", "url"]),
            idx(&["notes", "note"]),
            idx(&["login_totp", "totp"]),
        ),
        CsvImportFormat::OnePassword => (
            idx(&["title", "name"]),
            idx(&["username", "email"]),
            idx(&["password"]),
            idx(&["url", "website"]),
            idx(&["notes", "notesplain"]),
            idx(&["otp", "totp", "one-time password"]),
        ),
        CsvImportFormat::KeePass | CsvImportFormat::Generic => (
            idx(&["title", "name", "account"]),
            idx(&["username", "user", "login_username", "login", "email"]),
            idx(&["password", "pass", "login_password"]),
            idx(&["url", "web site", "website", "login_uri"]),
            idx(&["notes", "note", "comments"]),
            idx(&["totp", "otp", "login_totp"]),
        ),
    };

    let mut drafts = Vec::new();
    let mut skipped = 0u32;

    for row in rows.iter().skip(1) {
        if row.iter().all(|c| c.trim().is_empty()) {
            continue;
        }
        let get = |i: Option<usize>| -> String {
            i.and_then(|pos| row.get(pos))
                .map(|s| s.trim().to_owned())
                .unwrap_or_default()
        };
        let title = get(title_i);
        let username = get(user_i);
        let password = Zeroizing::new(get(pass_i));
        let url = get(url_i);
        let notes = get(notes_i);
        let totp = Zeroizing::new(get(totp_i));

        if title.is_empty() && username.is_empty() && password.is_empty() && url.is_empty() {
            skipped = skipped.saturating_add(1);
            continue;
        }

        let resolved_title = if !title.is_empty() {
            title
        } else if !url.is_empty() {
            url.clone()
        } else {
            "Imported Entry".to_owned()
        };

        let urls = if url.is_empty() {
            Vec::new()
        } else {
            url.split([',', '\n'])
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .map(ToOwned::to_owned)
                .collect()
        };

        let totp_uri_utf8 = if totp.is_empty() {
            None
        } else if totp.starts_with("otpauth://") {
            Some(Zeroizing::new(totp.as_bytes().to_vec()))
        } else {
            let cleaned = Zeroizing::new(
                totp.chars()
                    .filter(|c| !c.is_whitespace() && *c != '-')
                    .map(|c| c.to_ascii_uppercase())
                    .collect::<String>(),
            );
            let is_valid_base32 = !cleaned.is_empty()
                && cleaned
                    .bytes()
                    .all(|b| matches!(b, b'A'..=b'Z' | b'2'..=b'7' | b'='));
            if is_valid_base32 {
                let built = Zeroizing::new(format!(
                    "otpauth://totp/{}?secret={}",
                    percent_encode(&resolved_title),
                    cleaned.as_str()
                ));
                Some(Zeroizing::new(built.as_bytes().to_vec()))
            } else {
                None
            }
        };

        drafts.push(EntryDraft {
            group_uuid: target_group_uuid.to_owned(),
            kind: EntryKind::Login,
            title: resolved_title,
            username,
            password_utf8: if password.is_empty() {
                None
            } else {
                Some(Zeroizing::new(password.as_bytes().to_vec()))
            },
            totp_uri_utf8,
            urls,
            tags: Vec::new(),
            notes,
            is_favorite: false,
            icon_key: None,
            plain_custom_fields: HashMap::new(),
            protected_custom_fields_utf8: HashMap::new(),
            preserve_unlisted_protected_fields: true,
            expires: false,
            expiry_time_epoch_sec: None,
        });
    }

    // Zeroize raw CSV row cells before dropping
    use zeroize::Zeroize;
    for row in &mut rows {
        for cell in row.iter_mut() {
            cell.zeroize();
        }
    }
    Ok((drafts, skipped))
}

fn parse_rfc4180_csv(input: &str, max_rows: usize) -> Result<Vec<Vec<String>>, VetraError> {
    let mut rows = Vec::new();
    let mut current_row = Vec::new();
    let mut field = String::new();
    let mut in_quotes = false;
    let mut chars = input.chars().peekable();

    while let Some(ch) = chars.next() {
        if in_quotes {
            if ch == '"' {
                if chars.peek() == Some(&'"') {
                    let _ = chars.next();
                    field.push('"');
                } else {
                    in_quotes = false;
                }
            } else {
                field.push(ch);
            }
        } else {
            match ch {
                '"' if field.is_empty() => in_quotes = true,
                ',' => {
                    current_row.push(std::mem::take(&mut field));
                }
                '\r' => {
                    if chars.peek() == Some(&'\n') {
                        let _ = chars.next();
                    }
                    current_row.push(std::mem::take(&mut field));
                    rows.push(std::mem::take(&mut current_row));
                }
                '\n' => {
                    current_row.push(std::mem::take(&mut field));
                    rows.push(std::mem::take(&mut current_row));
                    if rows.len() > max_rows {
                        return Err(VetraError::InternalFailure("CSV row count exceeds limit".to_owned()));
                    }
                }
                _ => field.push(ch),
            }
        }
    }
    if !field.is_empty() || !current_row.is_empty() {
        current_row.push(field);
        rows.push(current_row);
    }
    if rows.len() > max_rows {
        return Err(VetraError::InternalFailure("CSV row count exceeds limit".to_owned()));
    }
    Ok(rows)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn malformed_u64_max_protobuf_length_never_panics() {
        // Tag 0x0A (field 1, wire type 2) followed by varint u64::MAX (10 bytes: 9x 0xFF, 0x01)
        let malicious = vec![0x0A, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0x01];
        let encoded = BASE64_STD.encode(&malicious);
        let uri = format!("otpauth-migration://offline?data={encoded}");
        assert!(parse_otpauth_migration_uri(uri.as_bytes()).is_err());
    }
}
