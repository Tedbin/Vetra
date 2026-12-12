#!/usr/bin/env python3
"""Verify Vetra Release APK native library ABI, 16KB ELF & ZIP alignment, symbol stripping,
DWARF debug symbol archive integrity, and zero host path leaks."""

import os
import re
import struct
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path


EXPECTED_ABIS = {"arm64-v8a", "x86_64"}
REQUIRED_LIBS = {"libvetra_ffi.so", "libjnidispatch.so"}
MIN_PAGE_ALIGN = 0x4000  # 16KB
FORBIDDEN_PATH_TOKENS = [
    "/working_dir/",
    "/home/",
    str(Path.home()),
    str(Path(__file__).resolve().parent.parent),
]


def run_cmd(args: list[str]) -> str:
    proc = subprocess.run(args, capture_output=True, text=True, check=True)
    return proc.stdout


def zip_entry_data_offset(apk_path: Path, info: zipfile.ZipInfo) -> int:
    with apk_path.open("rb") as f:
        f.seek(info.header_offset)
        header = f.read(30)
        sig, _, _, _, _, _, _, _, _, name_len, extra_len = struct.unpack("<IHHHHHIIIHH", header)
        if sig != 0x04034B50:
            raise RuntimeError(f"Invalid ZIP local file header for {info.filename}")
        return info.header_offset + 30 + name_len + extra_len


def resolve_apk_path(repo_root: Path) -> Path:
    if len(sys.argv) > 1 and sys.argv[1].strip():
        return Path(sys.argv[1]).resolve()
    release_dir = repo_root / "app/build/outputs/apk/release"
    candidates = [
        release_dir / "app-release.apk",
        release_dir / "app-release-unsigned.apk",
    ]
    existing = [c for c in candidates if c.is_file()]
    if existing:
        return max(existing, key=lambda c: c.stat().st_mtime)
    return candidates[1]


def main() -> int:
    repo_root = Path(__file__).resolve().parent.parent
    apk_path = resolve_apk_path(repo_root)
    symbols_zip = repo_root / "app/build/outputs/native-debug-symbols/release/native-debug-symbols.zip"

    if not apk_path.is_file():
        print(f"ERROR: Release APK not found at {apk_path}", file=sys.stderr)
        return 1

    errors: list[str] = []
    found_abis: set[str] = set()
    found_by_abi: dict[str, set[str]] = {}
    so_infos: list[zipfile.ZipInfo] = []

    with zipfile.ZipFile(apk_path, "r") as zf:
        for info in zf.infolist():
            name = info.filename
            if name.startswith("lib/") and name.endswith(".so"):
                parts = name.split("/")
                if len(parts) == 3:
                    abi, lib_name = parts[1], parts[2]
                    found_abis.add(abi)
                    found_by_abi.setdefault(abi, set()).add(lib_name)
                    so_infos.append(info)

        if found_abis != EXPECTED_ABIS:
            errors.append(f"ABI mismatch: found {sorted(found_abis)}, expected {sorted(EXPECTED_ABIS)}")

        for abi in sorted(EXPECTED_ABIS):
            missing = REQUIRED_LIBS - found_by_abi.get(abi, set())
            if missing:
                errors.append(f"ABI {abi} missing required native libraries: {sorted(missing)}")

        with tempfile.TemporaryDirectory() as tmpdir:
            for info in sorted(so_infos, key=lambda i: i.filename):
                entry = info.filename
                # 1. Verify uncompressed STORED + 16KB ZIP data_offset alignment
                if info.compress_type != zipfile.ZIP_STORED:
                    errors.append(f"{entry}: expected ZIP_STORED (0), got compress_type={info.compress_type}")
                data_offset = zip_entry_data_offset(apk_path, info)
                if data_offset % MIN_PAGE_ALIGN != 0:
                    errors.append(
                        f"{entry}: ZIP data_offset 0x{data_offset:x} is not 16KB-aligned"
                    )

                out_path = Path(tmpdir) / entry.replace("/", "_")
                out_path.write_bytes(zf.read(info))

                # 2. Verify ELF 16KB PT_LOAD alignment
                phdrs = run_cmd(["readelf", "-lW", str(out_path)])
                load_aligns: list[int] = []
                for line in phdrs.splitlines():
                    stripped = line.strip()
                    if stripped.startswith("LOAD"):
                        tokens = stripped.split()
                        align_val = int(tokens[-1], 16)
                        load_aligns.append(align_val)
                        if align_val < MIN_PAGE_ALIGN:
                            errors.append(
                                f"{entry}: PT_LOAD alignment 0x{align_val:x} < 0x{MIN_PAGE_ALIGN:x}"
                            )
                if not load_aligns:
                    errors.append(f"{entry}: no PT_LOAD segments found")

                # 3. Verify zero .debug_* sections in packaged APK
                shdrs = run_cmd(["readelf", "-SW", str(out_path)])
                debug_sections = re.findall(r"\s(\.debug_[A-Za-z0-9_]+)\s", shdrs)
                if debug_sections:
                    errors.append(f"{entry}: unstripped debug sections present: {debug_sections}")

                # 4. Verify zero host path leaks in libvetra_ffi.so
                if entry.endswith("/libvetra_ffi.so"):
                    extracted_strings = run_cmd(["strings", "-n", "6", str(out_path)])
                    for token in FORBIDDEN_PATH_TOKENS:
                        if token and token in extracted_strings:
                            errors.append(f"{entry}: leaked host path token '{token}' in binary strings")

                print(
                    f"OK {entry}: STORED, zip_offset=0x{data_offset:x} (16KB), "
                    f"PT_LOAD={[hex(a) for a in load_aligns]}, debug_sections=0"
                )

    # 5. Verify native-debug-symbols.zip exists and libvetra_ffi.so.dbg retains DWARF sections
    if not symbols_zip.is_file():
        errors.append(f"Missing native debug symbols archive: {symbols_zip}")
    else:
        with zipfile.ZipFile(symbols_zip, "r") as szf, tempfile.TemporaryDirectory() as tmpdir:
            sym_names = szf.namelist()
            for abi in sorted(EXPECTED_ABIS):
                expected_sym = f"{abi}/libvetra_ffi.so.dbg"
                if expected_sym not in sym_names:
                    errors.append(f"native-debug-symbols.zip missing {expected_sym}")
                    continue
                dbg_path = Path(tmpdir) / f"{abi}_libvetra_ffi.so.dbg"
                dbg_path.write_bytes(szf.read(expected_sym))
                dbg_shdrs = run_cmd(["readelf", "-SW", str(dbg_path)])
                dbg_sections = set(re.findall(r"\s(\.debug_[A-Za-z0-9_]+)\s", dbg_shdrs))
                if ".debug_info" not in dbg_sections or ".debug_line" not in dbg_sections:
                    errors.append(
                        f"{expected_sym}: missing DWARF .debug_info/.debug_line (found: {sorted(dbg_sections)})"
                    )
                else:
                    print(
                        f"OK {expected_sym}: DWARF retained ({len(dbg_sections)} .debug_* sections)"
                    )

    if errors:
        print("\nVERIFICATION FAILED:", file=sys.stderr)
        for err in errors:
            print(f"  - {err}", file=sys.stderr)
        return 1

    print("\nALL RELEASE APK NATIVE, 16KB ELF/ZIP, DWARF & PATH-HYGIENE CHECKS PASSED.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
