#!/usr/bin/env python3
"""Generate a self-contained HTML Visual Review Report & GitHub Step Summary
from Roborazzi snapshots, diffs (*_compare.png), or emulator screenshots.

Zero third-party dependencies (stdlib only).
"""

from __future__ import annotations

import argparse
import html
import os
import shutil
from pathlib import Path


def collect_images(root: Path) -> tuple[list[Path], list[Path]]:
    diffs: list[Path] = []
    snapshots: list[Path] = []
    search_patterns = [
        "**/src/test/snapshots/images/**/*.png",
        "**/build/outputs/roborazzi/**/*.png",
        "build/emulator-screenshots/**/*.png",
    ]
    seen: set[Path] = set()
    for pattern in search_patterns:
        for p in sorted(root.glob(pattern)):
            if not p.is_file() or p in seen:
                continue
            seen.add(p)
            if p.name.endswith("_compare.png") or p.name.endswith("_actual.png"):
                diffs.append(p)
            else:
                snapshots.append(p)
    return snapshots, diffs


def copy_into_report(images: list[Path], repo_root: Path, assets_dir: Path) -> list[tuple[str, str]]:
    entries: list[tuple[str, str]] = []
    for img in images:
        rel = img.relative_to(repo_root)
        safe_name = str(rel).replace("/", "__")
        target = assets_dir / safe_name
        shutil.copy2(img, target)
        entries.append((str(rel), f"assets/{safe_name}"))
    return entries


def build_html(
    snapshot_entries: list[tuple[str, str]],
    diff_entries: list[tuple[str, str]],
    mode: str,
) -> str:
    def render_cards(entries: list[tuple[str, str]], badge: str, badge_cls: str) -> str:
        if not entries:
            return '<p class="empty">None generated in this run.</p>'
        cards = []
        for label, href in entries:
            esc_label = html.escape(label)
            esc_href = html.escape(href)
            cards.append(
                f'<figure class="card">'
                f'<figcaption><span class="badge {badge_cls}">{badge}</span> {esc_label}</figcaption>'
                f'<a href="{esc_href}" target="_blank"><img src="{esc_href}" loading="lazy" alt="{esc_label}"/></a>'
                f'</figure>'
            )
        return '<div class="grid">' + "".join(cards) + "</div>"

    return f"""<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8"/>
<meta name="viewport" content="width=device-width, initial-scale=1"/>
<title>Vetra CI Visual Verification Report</title>
<style>
  :root {{ --bg: #0f1414; --card: #182020; --text: #e6efef; --muted: #93a6a6; --border: #2a3636; }}
  body.light {{ --bg: #f1f5f4; --card: #ffffff; --text: #141c1c; --muted: #526363; --border: #d5dfdf; }}
  body {{ margin: 0; padding: 24px; font-family: system-ui, -apple-system, sans-serif; background: var(--bg); color: var(--text); }}
  header {{ display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 12px; margin-bottom: 24px; border-bottom: 1px solid var(--border); padding-bottom: 16px; }}
  h1 {{ margin: 0; font-size: 22px; }}
  .meta {{ color: var(--muted); font-size: 14px; }}
  button {{ background: var(--card); color: var(--text); border: 1px solid var(--border); border-radius: 999px; padding: 8px 14px; cursor: pointer; font-weight: 600; }}
  h2 {{ margin: 24px 0 12px; font-size: 18px; }}
  .grid {{ display: grid; grid-template-columns: repeat(auto-fill, minmax(300px, 1fr)); gap: 16px; }}
  .card {{ margin: 0; background: var(--card); border: 1px solid var(--border); border-radius: 14px; padding: 12px; display: flex; flex-direction: column; gap: 10px; }}
  .card figcaption {{ font-size: 12px; color: var(--muted); word-break: break-all; display: flex; align-items: center; gap: 6px; }}
  .card img {{ width: 100%; height: auto; border-radius: 8px; border: 1px solid var(--border); background: #000; }}
  .badge {{ padding: 2px 8px; border-radius: 999px; font-size: 11px; font-weight: 700; flex-shrink: 0; }}
  .badge.diff {{ background: #b91c1c; color: #fff; }}
  .badge.snap {{ background: #0f766e; color: #fff; }}
  .empty {{ color: var(--muted); font-style: italic; }}
</style>
</head>
<body>
<header>
  <div>
    <h1>Vetra CI Visual Verification Report</h1>
    <div class="meta">Mode: <strong>{html.escape(mode)}</strong> · Snapshots: <strong>{len(snapshot_entries)}</strong> · Diffs: <strong>{len(diff_entries)}</strong></div>
  </div>
  <button onclick="document.body.classList.toggle('light')">Toggle Backdrop Light/Dark</button>
</header>
<h2>Visual Diffs &amp; Regressions ({len(diff_entries)})</h2>
{render_cards(diff_entries, "DIFF", "diff")}
<h2>Rendered Snapshots ({len(snapshot_entries)})</h2>
{render_cards(snapshot_entries, "SNAP", "snap")}
</body>
</html>
"""


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--repo-root", default=".")
    parser.add_argument("--out-dir", default="build/visual-report")
    parser.add_argument("--mode", default="verify")
    args = parser.parse_args()

    repo_root = Path(args.repo_root).resolve()
    out_dir = Path(args.out_dir).resolve()
    assets_dir = out_dir / "assets"
    if out_dir.exists():
        shutil.rmtree(out_dir)
    assets_dir.mkdir(parents=True, exist_ok=True)

    snapshots, diffs = collect_images(repo_root)
    snap_entries = copy_into_report(snapshots, repo_root, assets_dir)
    diff_entries = copy_into_report(diffs, repo_root, assets_dir)

    report_html = build_html(snap_entries, diff_entries, args.mode)
    (out_dir / "index.html").write_text(report_html, encoding="utf-8")

    summary_lines = [
        "### Vetra CI Visual Verification Report",
        f"- **Mode**: `{args.mode}`",
        f"- **Rendered snapshots**: `{len(snap_entries)}`",
        f"- **Visual diffs detected**: `{len(diff_entries)}`",
        "- Download the `vetra-ui-visual-report` artifact and open `index.html` to inspect all Light / Dark / OLED / 360dp 1.1x / RTL renders side-by-side.",
    ]
    summary_text = "\n".join(summary_lines) + "\n"
    print(summary_text)

    step_summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if step_summary:
        with open(step_summary, "a", encoding="utf-8") as fh:
            fh.write(summary_text)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
