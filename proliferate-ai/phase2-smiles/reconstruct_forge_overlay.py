#!/usr/bin/env python3
"""Reconstruct and verify Phase 2 Forge overlay from the GitHub desktop-backup.

Read-only network source. Writes only to --output, never to a game install.
Every file is checked against the 185-row manifest before being accepted.
"""
import argparse
import csv
import hashlib
import io
import zipfile
import json
from pathlib import Path
import sys
from urllib.error import HTTPError
from urllib.parse import quote
from urllib.request import Request, urlopen

REPO = "rageoftheday/TestingPoliferate"
BACKUP = "desktop-backup"
ROOT = ("Poliferate-Patches/0.3.4/"
        "ai-survival-20261223-132011-f66e4bd5/"
        "Proliferate-main/engine/forge/")
ARCHIVE = ("https://raw.githubusercontent.com/" + REPO + "/desktop-backup/"
           "Poliferate-Patches/0.3.4/Phase2-Compact-Source-Exporter-r2/"
           "Phase2-Compact-Source-Exporter-r2/output/Phase2-Changed-Source.zip")
MANIFEST = ("https://raw.githubusercontent.com/" + REPO +
            "/development/proliferate-ai-0.3.4/"
            "proliferate-ai/phase2-smiles/FORGE-INCLUDED-FILES-SHA256.csv")

def get(url):
    with urlopen(Request(url, headers={"User-Agent": "Proliferate-Phase2-Reconstruction/1.0"}),
                 timeout=90) as response:
        return response.read()

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", default="phase2-verified-forge-overlay")
    parser.add_argument("--manifest", default=MANIFEST)
    parser.add_argument("--dry-run", action="store_true")
    args = parser.parse_args()
    output = Path(args.output).resolve()
    rows = list(csv.DictReader(io.StringIO(get(args.manifest).decode("utf-8-sig"))))
    if len(rows) != 185:
        print(f"ERROR: Expected 185 manifest rows; found {len(rows)}", file=sys.stderr)
        return 2
    if not args.dry_run:
        output.mkdir(parents=True, exist_ok=True)
    archive = zipfile.ZipFile(io.BytesIO(get(ARCHIVE)))
    results = []
    for index, row in enumerate(rows, 1):
        relative = row["Path"].replace("\\", "/")
        rel = Path(relative)
        if rel.is_absolute() or ".." in rel.parts or not relative or "\x00" in relative:
            raise ValueError(f"Unsafe manifest path: {relative!r}")
        url = ("https://raw.githubusercontent.com/" + REPO + "/" + BACKUP + "/" +
               quote(ROOT + relative, safe="/"))
        try:
            archived_path = "Proliferate-main/engine/forge/" + relative
            # Individual raw GitHub downloads can fail intermittently. The
            # compact source archive is already loaded and every candidate
            # must pass the same manifest checksum before being written.
            try:
                content = get(url)
                origin = "backup-tree"
            except (HTTPError, OSError) as network_error:
                content = archive.read(archived_path)
                origin = "archived-zip-network-fallback"
            digest = hashlib.sha256(content).hexdigest().upper()
            valid = digest == row["SHA256"].upper() and len(content) == int(row["Bytes"])
            if not valid and origin == "backup-tree":
                content = archive.read(archived_path)
                digest = hashlib.sha256(content).hexdigest().upper()
                valid = digest == row["SHA256"].upper() and len(content) == int(row["Bytes"])
                origin = "archived-zip"
            if valid and not args.dry_run:
                target = output / rel
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(content)
            result = {"path": relative, "type": row["Type"], "origin": origin, "verified": valid,
                      "sha256": digest, "bytes": len(content)}
            if not valid:
                result["error"] = "Manifest digest or byte count mismatch"
        except (HTTPError, OSError, ValueError, KeyError, zipfile.BadZipFile) as error:
            result = {"path": relative, "type": row["Type"],
                      "verified": False, "error": str(error)}
        results.append(result)
        print(f"[{index}/{len(rows)}] {'OK' if result['verified'] else 'FAIL'} {relative}")
    report = {"manifest_rows": len(rows), "verified": sum(r["verified"] for r in results),
              "failed": sum(not r["verified"] for r in results),
              "scope": "source checksum verification; not compilation or gameplay tests",
              "files": results}
    if not args.dry_run:
        (output / "PHASE2-VERIFICATION.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    print(f"Verified {report['verified']}/{len(rows)} source files.")
    return 0 if report["failed"] == 0 else 1

if __name__ == "__main__":
    sys.exit(main())
