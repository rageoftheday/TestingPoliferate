#!/usr/bin/env python3
"""Read-only verification of Phase 2 archived source against SHA-256 manifests.

Requires Python 3.10+ and network access to public GitHub raw URLs.
Never extracts or executes ZIP members. Does not certify application tests.
"""
import argparse
import csv
import hashlib
import io
import json
import sys
import urllib.request
import urllib.error
import time
import zipfile

ROOT = ("https://raw.githubusercontent.com/rageoftheday/TestingPoliferate/"
        "desktop-backup/Poliferate-Patches/0.3.4/")
SOURCES = {
    "forge": ("Phase2-Compact-Source-Exporter-r2/Phase2-Compact-Source-Exporter-r2/output/",
              "INCLUDED-FILES.csv", "Phase2-Changed-Source.zip"),
    "outer": ("Phase2-Outer-Source-Auditor/Phase2-Outer-Source-Auditor/output/",
              "OUTER-INCLUDED.csv", "Phase2-Outer-Source-Review.zip"),
}

def download(url):
    req = urllib.request.Request(url, headers={"User-Agent": "Proliferate-Phase2-Integrity/1.0"})
    last_error = None
    for attempt in range(4):
        try:
            with urllib.request.urlopen(req, timeout=180) as response:
                return response.read()
        except (urllib.error.URLError, TimeoutError, ConnectionError) as exc:
            last_error = exc
            if isinstance(exc, urllib.error.HTTPError) and exc.code not in (429, 500, 502, 503, 504):
                raise
            if attempt < 3:
                time.sleep(2 ** attempt)
    raise last_error

def verify(label, prefix, manifest_name, archive_name):
    manifest_bytes = download(ROOT + prefix + manifest_name)
    records = list(csv.DictReader(io.StringIO(manifest_bytes.decode("utf-8-sig"))))
    archive_bytes = download(ROOT + prefix + archive_name)
    z = zipfile.ZipFile(io.BytesIO(archive_bytes))
    names = [name for name in z.namelist() if not name.endswith("/")]
    failures = []
    matched = 0
    for record in records:
        rel = record["Path"].replace("\\", "/").lstrip("/")
        # Both exporter scripts use deterministic archive roots. Require exact
        # paths so README.md, LICENSE and .gitignore in nested modules do not
        # create false ambiguities for the project-root entries.
        archive_root = ("Proliferate-main/engine/forge/" if label == "forge"
                        else "Proliferate-main/")
        expected = archive_root + rel
        candidates = [name for name in names if name == expected]
        if len(candidates) != 1:
            failures.append({"path": rel, "error": "missing or ambiguous archive entry",
                             "matches": len(candidates)})
            continue
        with z.open(candidates[0]) as member:
            digest = hashlib.sha256()
            count = 0
            while True:
                chunk = member.read(1024 * 1024)
                if not chunk:
                    break
                count += len(chunk)
                digest.update(chunk)
        if digest.hexdigest().upper() != record["SHA256"].upper() or count != int(record["Bytes"]):
            failures.append({"path": rel, "error": "SHA256 or size mismatch"})
        else:
            matched += 1
    return {"source": label, "manifest_rows": len(records), "verified": matched,
            "failed": len(failures), "archive_bytes": len(archive_bytes),
            "archive_sha256": hashlib.sha256(archive_bytes).hexdigest(),
            "failures": failures[:100]}

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--source", choices=["forge", "outer", "both"], default="both")
    parser.add_argument("--report", default="phase2-integrity-results.json")
    args = parser.parse_args()
    selected = SOURCES if args.source == "both" else {args.source: SOURCES[args.source]}
    results = []
    for label, spec in selected.items():
        try:
            result = verify(label, *spec)
        except Exception as exc:
            result = {"source": label, "failed": 1, "error": str(exc)}
        results.append(result)
        print(f"{label}: {result.get('verified', 0)}/{result.get('manifest_rows', '?')} verified; "
              f"{result['failed']} failures")
    for result in results:
        for failure in result.get("failures", []):
            print("FAIL", result["source"], failure, file=sys.stderr)
    with open(args.report, "w", encoding="utf-8") as output:
        json.dump({"results": results, "scope": "archive integrity only; not a build or regression certification"},
                  output, indent=2)
    return 1 if any(item["failed"] for item in results) else 0

if __name__ == "__main__":
    sys.exit(main())
