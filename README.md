# Vetra

**Vetra** is a local-first, Single-KDBX password manager, Passkey provider, and unified authenticator built natively for **Android 15–17** (`minSdk = 35`, `compileSdk = 37`, `targetSdk = 37`).

- **Single Source of Truth**: Pure **KDBX 4.1** (with read-only KDBX 3.1 inspection and one-tap upgrade), 100% interoperable with **KeePassXC 2.7+** and **KeePassDX 4.x** using standard XML `<String>`, `<Times>`, `<CustomIcons>`, and `KPEX_PASSKEY_*` attributes.
- **Rust Cryptographic Core**: `vetra-core` + `vetra-ffi` (UniFFI) handle Argon2id/AES-KDF, ChaCha20/AES-256-GCM, `Zeroizing` memory hygiene, lock-free attachment streaming, in-heap security health auditing, CSV/Google Authenticator migration parsing, and lossless duplicate merging — zero plaintext secrets escape into Android SavedState or disk.
- **Android 15–17 Native Integration**:
  - **Autofill v2**: Keyboard `InlinePresentation` suggestions, `SaveInfo` / `onSaveRequest`, Class 3 Biometric Picker unlock, excluded package rules, unidirectional subdomain matching, and automatic sensitive TOTP clipboard copy.
  - **Passkeys & Hardware FIDO2**: Android Credential Manager software Passkeys (`KPEX_PASSKEY_*`) + real **NFC ISO-DEP & USB-C HID CTAP2** (`makeCredential`, `getAssertion`, PIN Protocol 1 ECDH).
  - **SAF Dual-Lock CAS + WAL**: Atomic cloud-sync persistence with ETag conflict detection and bidirectional KDBX merge recovery.
- **Material 3 Expressive & LiquidGlass**: 4-Tab adaptive layout (Compact / Medium / Expanded two-pane), Dynamic Monet + 4 curated palettes + AMOLED Pure Black, live 5-condition accessibility fallback for LiquidGlass (Haze 2.2), WCAG AA password syntax highlighting, and full English / Simplified Chinese localization.
- **Anti-Surveillance**: `FLAG_SECURE`, Android 15+ `ScreenRecordingCallback` auto-masking & secret hiding, `EXTRA_IS_SENSITIVE` clipboard auto-clear, screen-off drain-and-lock, and strict two-layer compile/runtime network allowlisting.

## Module Architecture

| Layer | Modules | Constraints |
| :--- | :--- | :--- |
| **Rust Core** | `rust/vetra-core`, `rust/vetra-ffi` | `Zeroizing`, 16KB ELF `PT_LOAD` aligned (`arm64-v8a`, `x86_64`), `cargo-deny` & `cargo-audit` gated |
| **Core (Android)** | `:core:model`, `:core:vault-api`, `:core:vault-native`, `:core:storage-saf`, `:core:session`, `:core:dal-verifier`, `:core:icon-loader`, `:core:navigation`, `:core:designsystem` | Pure domain modules have zero Compose dependencies |
| **Features** | `:feature:vault`, `:feature:autofill`, `:feature:passkey`, `:feature:passkey-hardware`, `:feature:steam`, `:feature:dedup`, `:feature:settings` | Non-UI `.kt` files `<= 450` lines (declarative Compose UI files exempt per `docs/UI_DESIGN_SPEC.md`); only `:feature:steam`, `:core:icon-loader`, `:core:dal-verifier` may depend on network libs |
| **Application** | `:app` | Nav3 + Metro DI + Baseline Profile + R8 Full Mode |

## Building from Source

### Prerequisites
- JDK 21 (Temurin 21 recommended)
- Android SDK 37 + NDK `27.3.13750724`
- Rust stable toolchain with `aarch64-linux-android` & `x86_64-linux-android` targets

### Build & Verify
```bash
# 1. Build Rust native libraries (16KB page aligned) & UniFFI bindings
./scripts/build_rust_android.sh

# 2. Run architecture guardrails, unit tests, and Release APK build
./gradlew verifyModuleDependencies testDebugUnitTest assembleRelease --configuration-cache

# 3. Verify 16KB ELF/ZIP alignment, ABI completeness, DWARF archive, and zero host path leaks
python3 scripts/verify_release_apk.py
```

## License

Licensed under the **GNU General Public License v3.0 or later (`GPL-3.0-or-later`)**.
