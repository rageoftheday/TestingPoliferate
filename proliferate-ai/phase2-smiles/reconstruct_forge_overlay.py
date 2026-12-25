#!/usr/bin/env python3
"""Reconstruct and verify Phase 2 Forge overlay from the GitHub desktop-backup.

Read-only source (local pinned archive or legacy network mode). Writes only
to --output, never to a game install. Every file is checked against the
185-row manifest before being accepted.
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

def is_remote(location):
    return location.startswith(("https://", "http://"))


def read_source(location):
    return get(location) if is_remote(location) else Path(location).read_bytes()


def verified(content, row):
    return (hashlib.sha256(content).hexdigest().upper() == row["SHA256"].upper()
            and len(content) == int(row["Bytes"]))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", default="phase2-verified-forge-overlay")
    parser.add_argument("--manifest", default=MANIFEST,
                        help="Local pinned manifest CSV or legacy URL")
    parser.add_argument("--archive", default=ARCHIVE,
                        help="Local pinned compact source ZIP or legacy URL")
    parser.add_argument("--dry-run", action="store_true")
    args = parser.parse_args()
    output = Path(args.output).resolve()
    rows = list(csv.DictReader(io.StringIO(read_source(args.manifest).decode("utf-8-sig"))))
    if len(rows) != 185:
        print(f"ERROR: Expected 185 manifest rows; found {len(rows)}", file=sys.stderr)
        return 2
    if not args.dry_run:
        output.mkdir(parents=True, exist_ok=True)
    normalized_paths = [row["Path"].replace("\\", "/") for row in rows]
    if len(set(normalized_paths)) != len(normalized_paths):
        print("ERROR: Duplicate manifest path", file=sys.stderr)
        return 2
    archive = zipfile.ZipFile(io.BytesIO(read_source(args.archive)))
    local_archive = not is_remote(args.archive)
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
            # The compact ZIP is the verified source. Avoid a separate
            # remote request for each of the 185 files when the archive
            # already has the exact bytes. Local mode never falls back to
            # the network, so a corrupt or stale pinned archive fails closed.
            try:
                content = archive.read(archived_path)
                origin = "local-archived-zip" if local_archive else "archived-zip"
            except KeyError:
                if local_archive:
                    raise
                content = get(url)
                origin = "backup-tree-missing-archive-entry"
            valid = verified(content, row)
            if not valid and not local_archive and origin == "archived-zip":
                content = get(url)
                origin = "backup-tree-archive-mismatch"
                valid = verified(content, row)
            digest = hashlib.sha256(content).hexdigest().upper()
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
