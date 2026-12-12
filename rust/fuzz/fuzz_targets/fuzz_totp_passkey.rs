#![no_main]
use libfuzzer_sys::fuzz_target;

fuzz_target!(|data: &[u8]| {
    let s = String::from_utf8_lossy(data);
    let _ = vetra_crypto::totp::parse_otpauth_uri(&s);
    let _ = vetra_crypto::totp::parse_keepass_totp_fields(&s, Some(&s));
    let _ = vetra_crypto::passkey::sign_passkey_assertion(&s, "example.com", &[0u8; 32], true);
});
