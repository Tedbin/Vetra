#![no_main]
use libfuzzer_sys::fuzz_target;

fuzz_target!(|data: &[u8]| {
    let _ = vetra_crypto::steam::parse_steam_mafile(data, Some(b"passphrase"), Some(data));
});
