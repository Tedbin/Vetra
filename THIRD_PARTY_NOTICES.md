# Third-Party Notices

Vetra is licensed under the GNU General Public License v3.0 or later (`GPL-3.0-or-later`).
This project incorporates and links against the following open-source software:

## Rust Crates & Vendored Libraries
- **keepass-rs** (vendored & hardened in `rust/vendor/keepass-rs`) — MIT License
- **rust-argon2** — MIT OR Apache-2.0
- **sha1 / sha2 / hmac / aes / cbc / cipher / aes-gcm / p256 / zeroize** (RustCrypto) — MIT OR Apache-2.0
- **ed25519-dalek** (dalek-cryptography) — BSD-3-Clause
- **uniffi** (Mozilla) — MPL-2.0
- **ciborium / base64 / hex / getrandom / serde / serde_json / chrono / uuid / unicode-normalization / thiserror** — MIT OR Apache-2.0
- **flate2 / miniz_oxide / xmltree / blake2 / chacha20 / twofish / rand_core** (transitive via `keepass-rs`) — MIT OR Apache-2.0

## Android / Kotlin Libraries
- **AndroidX (Core, Activity, Lifecycle, Compose, Material 3, Navigation 3, WorkManager, DataStore, Credentials, Biometric)** — Apache-2.0
- **Kotlin Standard Library, Coroutines, Serialization** (JetBrains) — Apache-2.0
- **Metro** (Zac Sweers) — Apache-2.0
- **Molecule & Turbine** (Cash App) — Apache-2.0
- **Circuit Overlay** (Slack) — Apache-2.0
- **Haze** (Chris Banes) — Apache-2.0
- **JNA (Java Native Access)** — Apache-2.0 OR LGPL-2.1-or-later
- **JUnit 4** (test-only) — EPL-1.0

## Offline Brand & Payment Card Vector Icon Catalog
- **Material Symbols / Material Icons** (Google) — Apache-2.0 (geometric category & UI icon primitives)
- **Simple Icons** (Simple Icons Collaborators) — CC0-1.0 (reference brand color metadata & minimalist 24×24 monochrome brand glyph geometry inspiration)
- **Stratum Auth** (Jamie McClymont / Stratum Auth contributors) — GPL-3.0-or-later (offline-first embedded brand icon catalog architecture inspiration)
- **Payment Card Network Emblems** (Visa, Mastercard, American Express, UnionPay, JCB, Discover) — Original simplified offline geometric vector emblems authored for local offline identification in `CardNetworkCatalog.kt`.
- *Trademark Notice*: All product names, logos, service brands, and payment network names referenced in `OfflineVectorIconCatalog.kt` and `CardNetworkCatalog.kt` are trademarks or registered trademarks of their respective owners. Their inclusion is solely for local, offline visual identification of the user's own stored vault entries and does not imply any affiliation, endorsement, or sponsorship.
