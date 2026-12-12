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
- **Planned M1 patches**:
  1. Wrap whole-DB XML plaintext buffers and inner stream decryption buffers in `Zeroizing<Vec<u8>>`.
  2. DOM-preserving XML round-trip for unknown nodes/attributes (`<CustomData>`, `<AutoType>`, `<CustomIcons>`).
  3. Fresh outer IV, KDF salt, and `InnerRandomStreamKey` generation on every save.
