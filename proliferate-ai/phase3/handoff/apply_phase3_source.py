#!/usr/bin/env python3
"""Apply a tested source audit to a pristine pinned Forge checkout, with backups."""
import argparse
import csv
import json
import os
from pathlib import Path
import shutil
import tempfile
from export_phase3_source import git, safe_path, sha, verify


def outside(a, b):
    return a != b and a not in b.parents and b not in a.parents


def inventory(package, root):
    verify(package)
    if not outside(package, root):
        raise ValueError("Package and source checkout must be separate")
    info = json.loads((package / "SOURCE-INFO.json").read_text(encoding="utf-8"))
    if Path(git(root, "rev-parse", "--show-toplevel").decode().strip()).resolve() != root:
        raise ValueError("Target must be an isolated Git source root")
    if git(root, "rev-parse", "HEAD").decode().strip() != info["forge_pin"]:
        raise ValueError("Target Forge revision differs from the tested pin")
    with (package / "SHA256.csv").open(encoding="utf-8", newline="") as handle:
        rows = list(csv.DictReader(handle))
    # Validate every mapped path before any write, including directory junctions.
    for row in rows:
        path = safe_path(root, row["path"])
        for parent in (path, *path.parents):
            if parent == root:
                break
            if getattr(parent, "is_junction", lambda: False)():
                raise ValueError("Junction not supported: " + str(parent))
    return rows


def match(path, expected):
    if not expected:
        return not path.exists() and not path.is_symlink()
    return path.is_file() and not path.is_symlink() and sha(path.read_bytes()) == expected


def preflight(package, root):
    rows = inventory(package, root)
    if git(root, "status", "--porcelain", "--untracked-files=all").strip():
        raise ValueError("Target checkout has existing tracked changes or untracked files")
    for row in rows:
        if not match(safe_path(root, row["path"]), row["baseline_sha256"]):
            raise ValueError("Baseline bytes differ: " + row["path"])
    return rows


def replace_file(src, dest):
    dest.parent.mkdir(parents=True, exist_ok=True)
    fd, tmp = tempfile.mkstemp(prefix=".phase3-", dir=dest.parent)
    os.close(fd)
    try:
        shutil.copyfile(src, tmp)
        shutil.copymode(dest if dest.exists() else src, tmp)
        os.replace(tmp, dest)
    finally:
        if os.path.exists(tmp):
            os.unlink(tmp)


def restore(root, backup, rows):
    for row in reversed(rows):
        target = safe_path(root, row["path"])
        if row["change"] == "A":
            if target.exists():
                target.unlink()
        else:
            replace_file(safe_path(backup / "original", row["path"]), target)


def transaction(package, root, backup, mode):
    package, root, backup = (Path(x).resolve() for x in (package, root, backup))
    if not outside(backup, root) or not outside(backup, package):
        raise ValueError("Backup must be outside both package and target checkout")
    stamp = {"root": str(root), "manifest_sha256": sha((package / "SHA256.csv").read_bytes())}
    marker = backup / "transaction.json"
    if mode in ("dry-run", "apply"):
        rows = preflight(package, root)
        if backup.exists():
            raise ValueError("Use a new, nonexistent backup directory")
        if mode == "dry-run":
            print(f"DRY-RUN passed: {len(rows)} paths; no files modified")
            return
        backup.mkdir(parents=True)
        for row in rows:
            if row["baseline_sha256"]:
                dest = safe_path(backup / "original", row["path"])
                dest.parent.mkdir(parents=True, exist_ok=True)
                shutil.copy2(safe_path(root, row["path"]), dest)
                if not match(dest, row["baseline_sha256"]):
                    raise ValueError("Backup verification failed: " + row["path"])
        marker.write_text(json.dumps(dict(stamp, state="prepared")), encoding="utf-8")
        touched = []
        try:
            for row in rows:
                target = safe_path(root, row["path"])
                if not match(target, row["baseline_sha256"]):
                    raise ValueError("Concurrent modification: " + row["path"])
                if row["change"] == "D":
                    target.unlink()
                else:
                    replace_file(safe_path(package / "files", row["path"]), target)
                touched.append(row)
                if not match(target, row["sha256"]):
                    raise ValueError("Post-apply verification failed: " + row["path"])
            marker.write_text(json.dumps(dict(stamp, state="applied")), encoding="utf-8")
        except BaseException:
            restore(root, backup, touched)
            marker.write_text(json.dumps(dict(stamp, state="rolled-back")), encoding="utf-8")
            raise
        print(f"APPLY verified: {len(rows)} paths; backups retained at {backup}")
    elif mode == "rollback":
        rows = inventory(package, root)
        if json.loads(marker.read_text(encoding="utf-8")) != dict(stamp, state="applied"):
            raise ValueError("Backup identity or transaction state mismatch")
        for row in rows:
            if not match(safe_path(root, row["path"]), row["sha256"]):
                raise ValueError("Applied file changed; refusing rollback: " + row["path"])
            if row["baseline_sha256"] and not match(
                    safe_path(backup / "original", row["path"]), row["baseline_sha256"]):
                raise ValueError("Backup checksum mismatch: " + row["path"])
        restore(root, backup, rows)
        for row in rows:
            if not match(safe_path(root, row["path"]), row["baseline_sha256"]):
                raise ValueError("Rollback verification failed: " + row["path"])
        marker.write_text(json.dumps(dict(stamp, state="rolled-back")), encoding="utf-8")
        print(f"ROLLBACK verified: {len(rows)} paths; backups retained at {backup}")
    else:
        raise ValueError("Unknown transaction mode")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("dry-run", "apply", "rollback"))
    parser.add_argument("target", type=Path)
    parser.add_argument("backup", type=Path)
    args = parser.parse_args()
    transaction(Path(__file__).resolve().parent, args.target, args.backup, args.mode)


if __name__ == "__main__":
    main()
