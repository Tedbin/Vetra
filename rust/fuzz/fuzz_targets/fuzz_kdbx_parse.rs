#![no_main]

use keepass::{Database, DatabaseKey};
use libfuzzer_sys::fuzz_target;

fuzz_target!(|data: &[u8]| {
    let key = DatabaseKey::new().with_password("fuzz-password");
    let _ = Database::parse(data, key);
});
