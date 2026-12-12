use std::io::Cursor;

use vetra_crypto::passkey::sign_passkey_assertion;
use vetra_crypto::steam::parse_steam_mafile;
use vetra_crypto::totp::{parse_keepass_totp_fields, parse_otpauth_uri};
use vetra_kdbx::inspect_kdbx_header_reader;

/// Deterministic PRNG (xorshift64*) for reproducible zero-panic fuzz verification
/// across KDBX header parser, maFile parser, TOTP parser, and Passkey PEM parser.
struct XorShift64(u64);

impl XorShift64 {
    fn next_u64(&mut self) -> u64 {
        let mut x = self.0;
        x ^= x >> 12;
        x ^= x << 25;
        x ^= x >> 27;
        self.0 = x;
        x.wrapping_mul(0x2545_F491_4F6C_DD1D)
    }

    fn fill_bytes(&mut self, buf: &mut [u8]) {
        for chunk in buf.chunks_mut(8) {
            let v = self.next_u64().to_le_bytes();
            chunk.copy_from_slice(&v[..chunk.len()]);
        }
    }
}

#[test]
fn fuzz_smoke_2000_inputs_zero_panics_across_all_parsers() {
    let mut rng = XorShift64(0xCAFE_BABE_DEAD_BEEF);

    for i in 0..500usize {
        let len = (rng.next_u64() as usize) % 256;
        let mut buf = vec![0u8; len];
        rng.fill_bytes(&mut buf);

        // Inject valid KDBX4 magic prefix on half the iterations to deeply exercise header TLV parsing
        if i % 2 == 0 && buf.len() >= 12 {
            buf[0..4].copy_from_slice(&0x9AA2_D903u32.to_le_bytes());
            buf[4..8].copy_from_slice(&0xB54B_FB67u32.to_le_bytes());
            buf[8..10].copy_from_slice(&1u16.to_le_bytes());
            buf[10..12].copy_from_slice(&4u16.to_le_bytes());
        }
        let mut cursor = Cursor::new(&buf);
        let _ = inspect_kdbx_header_reader(&mut cursor);

        // Fuzz Steam 3-format maFile parser (plain / SDA encrypted / Monica encrypted)
        let _ = parse_steam_mafile(&buf, Some(b"pass"), Some(&buf));

        // Fuzz TOTP parsers
        let as_str = String::from_utf8_lossy(&buf);
        let _ = parse_otpauth_uri(&as_str);
        let _ = parse_keepass_totp_fields(&as_str, Some(&as_str));

        // Fuzz Passkey PEM parser
        let _ = sign_passkey_assertion(&as_str, "example.com", &[0u8; 32], true);
    }
}

#[test]
fn fuzz_smoke_malformed_kdbx_header_fields_zero_panic() {
    use keepass::{Database, DatabaseKey};

    let mut bad_comp = vec![
        0x03, 0xD9, 0xA2, 0x9A,
        0x67, 0xFB, 0x4B, 0xB5,
        0x00, 0x00, 0x04, 0x00,
        0x03, 0x02, 0x00, 0x00, 0x00,
        0x01, 0x00,
        0x00, 0x00, 0x00, 0x00, 0x00,
    ];
    let key = DatabaseKey::new().with_password("pw");
    assert!(Database::parse(&bad_comp, key).is_err());

    let bad_vd = vec![
        0x03, 0xD9, 0xA2, 0x9A,
        0x67, 0xFB, 0x4B, 0xB5,
        0x00, 0x00, 0x04, 0x00,
        0x0B, 0x10, 0x00, 0x00, 0x00,
        0x00, 0x01,
        0x04,
        0x01, 0x00, 0x00, 0x00,
        b'k',
        0x01, 0x00, 0x00, 0x00,
        0x42,
        0x00, 0x00, 0x00,
    ];
    let key2 = DatabaseKey::new().with_password("pw");
    assert!(Database::parse(&bad_vd, key2).is_err());

    bad_comp[10] = 0x03;
    bad_comp[12] = 0x06;
    bad_comp[13] = 0x01;
    bad_comp[14] = 0x00;
    let key3 = DatabaseKey::new().with_password("pw");
    assert!(Database::parse(&bad_comp, key3).is_err());
}
