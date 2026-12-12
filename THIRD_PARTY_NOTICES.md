# Third-Party Notices & License Attributions

Vetra is licensed under the **GNU General Public License v3.0 or later (`GPL-3.0-or-later`)**.

## Vendored Dependencies

### `keepass-rs` (`rust/vendor/keepass-rs`)
- **Upstream**: https://github.com/sseemayer/keepass-rs
- **License**: MIT License (original `LICENSE` preserved verbatim in `rust/vendor/keepass-rs/LICENSE`)
- **Baseline Commit**: `65e77b5513b79acba60b4fce3a2d3095e7b776b4` (2026-12-06)
- **Notes**: Maintained as a local fork for DOM-preserving KDBX 4.1 round-trip serialization and `Zeroizing<Vec<u8>>` buffer hardening. See `rust/vendor/keepass-rs/UPSTREAM.md` for patch tracking.

## Upstream Attribution (GPL-3.0 Section 5)

### `Tedbin/Monica` (`no-bitwarden` branch)
- **Upstream**: https://github.com/Tedbin/Monica (forked from https://github.com/Monica-Pass/Monica)
- **License**: GPL-3.0-or-later
- **Notes**: Selected clean modules migrated in M2–M4 (CTAP2 hardware protocol files, Passkey Origin/RP ID helpers, Steam network/market helpers, theme/power-save utilities) retain original copyright headers and prominent modification notices per GPL-3.0 Section 5.

## Core Runtime & Build Dependencies
- **Mozilla UniFFI** (`uniffi`): MPL-2.0
- **Java Native Access (`net.java.dev.jna:jna`)**: Apache-2.0 / LGPL-2.1
- **Metro DI (`dev.zacsweers.metro`)**: Apache-2.0
- **AndroidX / Jetpack Compose / Navigation 3**: Apache-2.0
- **Molecule & Turbine (`app.cash.*`)**: Apache-2.0
- **Circuit Overlay (`com.slack.circuit:circuit-overlay`)**: Apache-2.0
- **Haze (`dev.chrisbanes.haze`)**: Apache-2.0
