#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
RUST_DIR="$REPO_ROOT/rust"
JNI_OUT="$REPO_ROOT/core/vault-native/src/main/jniLibs"
UNIFFI_OUT="$REPO_ROOT/core/vault-native/src/main/kotlin"
CARGO_HOME_DIR="${CARGO_HOME:-$HOME/.cargo}"

export PATH="$CARGO_HOME_DIR/bin:$HOME/.cargo/bin:$PATH"

cd "$RUST_DIR"

echo "==> [1/6] Running Rust unit tests (--locked)..."
cargo test --locked -p vetra-crypto -p vetra-kdbx -p vetra-core -p vetra-ffi

echo "==> [2/6] Running cargo clippy (--locked --no-deps -D warnings)..."
cargo clippy --locked --no-deps -p vetra-crypto -p vetra-kdbx -p vetra-core -p vetra-ffi --all-targets -- -D warnings

echo "==> [3/6] Running cargo-deny..."
cargo deny check

echo "==> [4/6] Running cargo-audit..."
cargo audit

echo "==> [5/6] Cross-compiling libvetra_ffi.so (arm64-v8a, x86_64, API 35, 16KB aligned, remap-path-prefix)..."
RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384 --remap-path-prefix=$HOME=/build --remap-path-prefix=$CARGO_HOME_DIR=/cargo --remap-path-prefix=$RUST_DIR=/workspace" \
  cargo ndk -t arm64-v8a -t x86_64 --platform 35 -o "$JNI_OUT" build --locked --release -p vetra-ffi

echo "==> [6/6] Regenerating UniFFI Kotlin bindings..."
cargo run --locked -p vetra-ffi --features bindgen-cli --bin uniffi-bindgen -- \
  generate --library "$JNI_OUT/arm64-v8a/libvetra_ffi.so" \
  --language kotlin \
  --out-dir "$UNIFFI_OUT"

echo "==> Rust Android build & UniFFI binding generation complete."
