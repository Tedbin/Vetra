use base64::{engine::general_purpose as base64_engine, Engine as _};
use chrono::{DateTime, NaiveDateTime};
use serde::{Deserialize, Serialize, Serializer};

/// In KDBX4, timestamps are stored as seconds, Base64 encoded, since 0001-01-01 00:00:00.
/// This function returns the epoch baseline used by KDBX for date serialization.
pub fn get_epoch_baseline() -> chrono::NaiveDateTime {
    #[allow(clippy::unwrap_used)] // This is a known constant, so unwrap is safe here.
    chrono::NaiveDateTime::parse_from_str("0001-01-01T00:00:00", "%Y-%m-%dT%H:%M:%S").unwrap()
}

#[derive(Debug, Clone, Copy)]
pub enum TimestampMode {
    Base64,
    Iso8601,
}

#[derive(Debug)]
pub struct Timestamp {
    pub mode: TimestampMode,
    pub time: NaiveDateTime,
}

impl Timestamp {
    pub fn new_base64(time: NaiveDateTime) -> Self {
        Timestamp {
            mode: TimestampMode::Base64,
            time,
        }
    }

    pub fn new_iso8601(time: NaiveDateTime) -> Self {
        Timestamp {
            mode: TimestampMode::Iso8601,
            time,
        }
    }
}

impl Default for Timestamp {
    fn default() -> Self {
        Timestamp::new_base64(NaiveDateTime::default())
    }
}

impl From<Timestamp> for NaiveDateTime {
    fn from(t: Timestamp) -> Self {
        t.time
    }
}

impl From<NaiveDateTime> for Timestamp {
    fn from(t: NaiveDateTime) -> Self {
        // always use base64 for serialization since that seems to be most compatible with keepass
        Timestamp::new_base64(t)
    }
}

fn decode_kdbx4_binary_timestamp(raw_value: i64) -> Option<NaiveDateTime> {
    // Some third-party KDBX4 writers erroneously store Unix epoch milliseconds (2000..2100)
    // or Unix epoch seconds (2000..2100) instead of seconds since 0001-01-01.
    const UNIX_SEC_2000: i64 = 946_684_800;
    const UNIX_SEC_2100: i64 = 4_102_444_800;
    const UNIX_MS_2000: i64 = UNIX_SEC_2000 * 1_000;
    const UNIX_MS_2100: i64 = UNIX_SEC_2100 * 1_000;

    if (UNIX_MS_2000..=UNIX_MS_2100).contains(&raw_value) {
        return DateTime::from_timestamp_millis(raw_value).map(|dt| dt.naive_utc());
    }
    if (UNIX_SEC_2000..=UNIX_SEC_2100).contains(&raw_value) {
        return DateTime::from_timestamp(raw_value, 0).map(|dt| dt.naive_utc());
    }
    let delta = chrono::Duration::try_seconds(raw_value)?;
    get_epoch_baseline().checked_add_signed(delta)
}

impl<'de> Deserialize<'de> for Timestamp {
    fn deserialize<D>(deserializer: D) -> Result<Self, D::Error>
    where
        D: serde::Deserializer<'de>,
    {
        let t = String::deserialize(deserializer)?;
        let trimmed = t.trim();

        // Some writers leave a timestamp empty when it does not apply: Passbolt's
        // KDBX export puts `<ExpiryTime></ExpiryTime>` on every entry that never
        // expires. KeePass reads that as the epoch baseline, so do the same here
        // instead of slicing an empty buffer below.
        if trimmed.is_empty() {
            return Ok(Timestamp::new_base64(get_epoch_baseline()));
        }

        if let Ok(dt) = chrono::DateTime::parse_from_rfc3339(trimmed) {
            return Ok(Timestamp::new_iso8601(dt.naive_utc()));
        }

        if let Ok(ndt) = chrono::NaiveDateTime::parse_from_str(trimmed, "%Y-%m-%dT%H:%M:%SZ")
            .or_else(|_| chrono::NaiveDateTime::parse_from_str(trimmed, "%Y-%m-%dT%H:%M:%S"))
        {
            return Ok(Timestamp::new_iso8601(ndt));
        }

        // If we don't have a valid ISO 8601 string, assume we have found a Base64 encoded int.
        let v = base64_engine::STANDARD
            .decode(trimmed)
            .map_err(serde::de::Error::custom)?;

        // Cast the decoded base64 Vec into the array expected by i64::from_le_bytes
        let mut a: [u8; 8] = [0, 0, 0, 0, 0, 0, 0, 0];
        if v.len() < a.len() {
            return Err(serde::de::Error::custom(
                "timestamp: the base64 value is shorter than 8 bytes",
            ));
        }
        #[allow(clippy::indexing_slicing)] // checked above: at least 8 bytes
        a.copy_from_slice(&v[0..8]);
        let ndt = decode_kdbx4_binary_timestamp(i64::from_le_bytes(a))
            .ok_or_else(|| serde::de::Error::custom("timestamp: out-of-range binary value"))?;

        Ok(Timestamp::new_base64(ndt))
    }
}

impl Serialize for Timestamp {
    fn serialize<S>(&self, serializer: S) -> Result<S::Ok, S::Error>
    where
        S: Serializer,
    {
        match self.mode {
            TimestampMode::Iso8601 => {
                let s = self.time.format("%Y-%m-%dT%H:%M:%SZ").to_string();
                serializer.serialize_str(&s)
            }
            TimestampMode::Base64 => {
                let duration = self.time - get_epoch_baseline();
                let seconds = duration.num_seconds();
                let b = seconds.to_le_bytes();
                let b64 = base64_engine::STANDARD.encode(b);
                serializer.serialize_str(&b64)
            }
        }
    }
}

#[allow(clippy::unwrap_used)]
#[cfg(test)]
mod tests {
    use super::*;

    #[derive(Serialize, Deserialize)]
    struct Test<T>(T);

    #[test]
    fn test_deserialize_timestamp_iso8601() {
        let ts_str = "2023-10-05T12:34:56Z";
        let ts: Timestamp = quick_xml::de::from_str(ts_str).unwrap();
        assert_eq!(
            ts.time,
            NaiveDateTime::parse_from_str("2023-10-05T12:34:56", "%Y-%m-%dT%H:%M:%S").unwrap()
        );
        match ts.mode {
            TimestampMode::Iso8601 => (),
            _ => panic!("Expected Iso8601 mode"),
        }
    }

    #[test]
    fn test_deserialize_timestamp_base64() {
        let ts_str = "AQAAAAAAAAA="; // Base64 for 1 second since epoch
        let ts: Timestamp = quick_xml::de::from_str(ts_str).unwrap();
        assert_eq!(ts.time, get_epoch_baseline() + chrono::Duration::seconds(1));
        match ts.mode {
            TimestampMode::Base64 => (),
            _ => panic!("Expected Base64 mode"),
        }
    }

    #[test]
    fn test_deserialize_empty_timestamp_is_the_baseline() {
        use serde::de::value::{Error, StrDeserializer};
        use serde::de::IntoDeserializer;

        let de: StrDeserializer<'_, Error> = "".into_deserializer();
        let ts = Timestamp::deserialize(de).unwrap();
        assert_eq!(ts.time, get_epoch_baseline());
        match ts.mode {
            TimestampMode::Base64 => (),
            _ => panic!("Expected Base64 mode"),
        }
    }

    #[test]
    fn test_deserialize_short_base64_timestamp_is_an_error() {
        use serde::de::value::{Error, StrDeserializer};
        use serde::de::IntoDeserializer;

        // Four bytes, not the eight an i64 needs: an error, never a panic.
        let de: StrDeserializer<'_, Error> = "AQAAAA==".into_deserializer();
        assert!(Timestamp::deserialize(de).is_err());
    }

    #[test]
    fn test_serialize_timestamp_iso8601() {
        let ts = Timestamp {
            mode: TimestampMode::Iso8601,
            time: NaiveDateTime::parse_from_str("2023-10-05T12:34:56", "%Y-%m-%dT%H:%M:%S").unwrap(),
        };
        let serialized = quick_xml::se::to_string(&Test(ts)).unwrap();
        assert_eq!(serialized, "<Test>2023-10-05T12:34:56Z</Test>");
    }

    #[test]
    fn test_serialize_timestamp_base64() {
        let ts = Timestamp {
            mode: TimestampMode::Base64,
            time: get_epoch_baseline() + chrono::Duration::seconds(1),
        };

        let serialized = quick_xml::se::to_string(&Test(ts)).unwrap();
        assert_eq!(serialized, "<Test>AQAAAAAAAAA=</Test>");
    }

    #[test]
    fn test_deserialize_timestamp_iso8601_subsecond_millis() {
        let ts: Timestamp = quick_xml::de::from_str("2026-01-01T12:00:00.123Z").unwrap();
        let expected = chrono::NaiveDate::from_ymd_opt(2026, 1, 1)
            .unwrap()
            .and_hms_milli_opt(12, 0, 0, 123)
            .unwrap();
        assert_eq!(ts.time, expected);
        assert!(matches!(ts.mode, TimestampMode::Iso8601));
    }

    #[test]
    fn test_deserialize_timestamp_iso8601_subsecond_nanos() {
        let ts: Timestamp = quick_xml::de::from_str("2026-01-01T12:00:00.123456789Z").unwrap();
        let expected = chrono::NaiveDate::from_ymd_opt(2026, 1, 1)
            .unwrap()
            .and_hms_nano_opt(12, 0, 0, 123_456_789)
            .unwrap();
        assert_eq!(ts.time, expected);
        assert!(matches!(ts.mode, TimestampMode::Iso8601));
    }

    #[test]
    fn test_deserialize_timestamp_iso8601_whole_seconds_2026() {
        let ts: Timestamp = quick_xml::de::from_str("2026-01-01T12:00:00Z").unwrap();
        let expected = chrono::NaiveDate::from_ymd_opt(2026, 1, 1)
            .unwrap()
            .and_hms_opt(12, 0, 0)
            .unwrap();
        assert_eq!(ts.time, expected);
        assert!(matches!(ts.mode, TimestampMode::Iso8601));
    }

    #[test]
    fn test_deserialize_timestamp_rfc3339_timezone_offsets() {
        let ts_utc: Timestamp = quick_xml::de::from_str("2026-01-01T12:00:00.500+00:00").unwrap();
        let ts_cst: Timestamp = quick_xml::de::from_str("2026-01-01T20:00:00.500+08:00").unwrap();
        let expected = chrono::NaiveDate::from_ymd_opt(2026, 1, 1)
            .unwrap()
            .and_hms_milli_opt(12, 0, 0, 500)
            .unwrap();
        assert_eq!(ts_utc.time, expected);
        assert_eq!(ts_cst.time, expected);
        assert!(matches!(ts_utc.mode, TimestampMode::Iso8601));
        assert!(matches!(ts_cst.mode, TimestampMode::Iso8601));
    }

    #[test]
    fn test_roundtrip_base64_2026_and_unix_epoch_fallback() {
        let dt_2026 = chrono::NaiveDate::from_ymd_opt(2026, 12, 13)
            .unwrap()
            .and_hms_opt(9, 30, 0)
            .unwrap();
        let ts = Timestamp::new_base64(dt_2026);
        let xml = quick_xml::se::to_string(&Test(ts)).unwrap();
        let parsed: Test<Timestamp> = quick_xml::de::from_str(&xml).unwrap();
        assert_eq!(parsed.0.time, dt_2026);

        let unix_sec_2026 = dt_2026.and_utc().timestamp();
        let b64_unix_sec = base64_engine::STANDARD.encode(unix_sec_2026.to_le_bytes());
        let parsed_sec: Timestamp = quick_xml::de::from_str(&b64_unix_sec).unwrap();
        assert_eq!(parsed_sec.time, dt_2026);

        let b64_unix_ms = base64_engine::STANDARD.encode((unix_sec_2026 * 1_000).to_le_bytes());
        let parsed_ms: Timestamp = quick_xml::de::from_str(&b64_unix_ms).unwrap();
        assert_eq!(parsed_ms.time, dt_2026);
    }
}
