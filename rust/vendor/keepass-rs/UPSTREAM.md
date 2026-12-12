# Upstream Tracking: `keepass-rs`

- **Upstream Repository**: https://github.com/sseemayer/keepass-rs
- **License**: MIT (see `LICENSE` in this directory; NOT overridden by Vetra's workspace GPL-3.0-or-later license)
- **Baseline Commit**: `65e77b5513b79acba60b4fce3a2d3095e7b776b4`
- **Baseline Date**: `2026-12-06 18:51:00 +0100`
- **Quarterly Sync Cadence**: Check upstream security fixes and KDBX 4.1 updates every quarter.

## Local Patches
- **M0 baseline patch (`Cargo.toml`)**:
  1. Removed unused legacy dev-dependency `rustfmt = "0.10.0"` (which transitively pulled vulnerable 2022 crates `regex 0.2.11` and `thread_local 0.3.6` flagged by `cargo-audit` / `cargo-deny`).
  2. Removed duplicate `homepage` key in `Cargo.toml` to satisfy strict workspace manifest parsing.
- **M1 patches**:
  1. Wrapped whole-DB XML plaintext buffers, compressed/encrypted intermediate payloads, HMAC block stream buffers, `KDBX4InnerHeader` stream keys, and derived KDF/master/HMAC keys in `Zeroizing` / `ZeroizeOnDrop` across `kdbx4/parse.rs`, `kdbx4/dump.rs`, `kdbx3.rs`, `hmac_block_stream.rs`, `xml_db/mod.rs`, and `key/mod.rs`.
  2. Added DOM-preserving unknown XML element and custom attribute extraction/re-injection (`src/format/xml_db/unknown.rs`) for `<KeePassFile>`, `<Meta>`, `<Root>`, `<Group>`, and `<Entry>` while skipping `Protected="True"` unknown nodes to prevent plaintext exposure.
  3. Enabled lossless KDBX 4.0 and KDBX 4.1 saving in `kdbx4/dump.rs` while keeping KDBX 3.1 strictly rejected for direct save (requiring explicit upgrade).
  4. Added `DatabaseKey::with_raw_composite_key` and `DatabaseKey::compute_composite_key` in `src/key/mod.rs` to support StrongBox-backed pre-KDF raw composite key unlock.
  5. Hardened header and block-stream offset arithmetic with checked additions (`checked_add`) in `kdbx3.rs`, `kdbx4/parse.rs`, and `hmac_block_stream.rs` for fuzzing resilience.
