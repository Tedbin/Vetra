#![no_main]
use std::io::Cursor;
use libfuzzer_sys::fuzz_target;

fuzz_target!(|data: &[u8]| {
    let mut cursor = Cursor::new(data);
    let _ = vetra_kdbx::inspect_kdbx_header_reader(&mut cursor);
});
