#!/usr/bin/env python3
"""Export a verified source-only snapshot of reconstructed Forge, before building."""
import argparse
import csv
import hashlib
import json
from pathlib import Path, PurePosixPath
import shutil
import subprocess

FORGE_PIN = "50b6a8fa93451e515a292cabe90690a4a1dbe299"
FIELDS = ("change", "path", "baseline_sha256", "sha256", "size_bytes")


def git(root, *args):
    return subprocess.check_output(["git", "-C", str(root), *args])


def sha(data):
    return hashlib.sha256(data).hexdigest()


def safe_path(root, name):
    p = PurePosixPath(name)
    if (not name or p.is_absolute() or "\\" in name or ":" in name
            or any(part in ("", ".", "..", ".git") for part in p.parts)
            or p.as_posix() != name):
        raise ValueError(f"Unsafe source path: {name!r}")
    path = root.joinpath(*p.parts)
    for parent in (path, *path.parents):
        if parent == root:
            break
        if parent.is_symlink():
            raise ValueError(f"Symlink not supported: {name}")
    return path


def changed_paths(root):
    values = git(root, "diff", "--no-ext-diff", "--name-status", "--no-renames",
                 "-z", "HEAD", "--").split(b"\0")
    assert values.pop() == b""
    if len(values) % 2:
        raise ValueError("Unexpected git diff status format")
    changes = {}
    for i in range(0, len(values), 2):
        status, name = (v.decode("utf-8") for v in values[i:i+2])
        if status not in ("A", "M", "D"):
            raise ValueError(f"Unsupported git status: {status} {name}")
        changes[name] = status
    for raw in git(root, "ls-files", "--others", "--exclude-standard", "-z").split(b"\0"):
        if raw:
            name = raw.decode("utf-8")
            if name in changes:
                raise ValueError(f"Conflicting git status: {name}")
            changes[name] = "A"
    return changes


def verify(out):
    out = out.resolve()
    payload = out / "files"
    if payload.is_symlink() or not payload.is_dir():
        raise ValueError("Missing or symlinked payload")
    expected = set()
    deleted = set()
    with (out / "SHA256.csv").open(encoding="utf-8", newline="") as f:
        reader = csv.DictReader(f)
        if tuple(reader.fieldnames or ()) != FIELDS:
            raise ValueError("Unexpected manifest columns")
        for row in reader:
            name = row["path"]
            path = safe_path(payload, name)
            if name in expected or name in deleted:
                raise ValueError(f"Duplicate manifest path: {name}")
            status = row["change"]
            before = row["baseline_sha256"]
            if status not in ("A", "M", "D") or (status == "A" and before) or (
                    status != "A" and (len(before) != 64 or any(c not in "0123456789abcdef" for c in before))):
                raise ValueError(f"Invalid change or baseline hash: {name}")
            if status == "D":
                if path.exists() or row["sha256"] or row["size_bytes"]:
                    raise ValueError(f"Deleted entry has payload: {name}")
                deleted.add(name)
                continue
            data = path.read_bytes()
            if sha(data) != row["sha256"] or len(data) != int(row["size_bytes"]):
                raise ValueError(f"Checksum/size mismatch: {name}")
            expected.add(name)
    actual = set()
    for path in payload.rglob("*"):
        if path.is_symlink():
            raise ValueError(f"Unexpected symlink: {path}")
        if path.is_file():
            actual.add(path.relative_to(payload).as_posix())
    if actual != expected:
        raise ValueError(f"Payload inventory mismatch: extra={actual-expected}, missing={expected-actual}")
    meta = json.loads((out / "SOURCE-INFO.json").read_text(encoding="utf-8"))
    if meta["file_count"] != len(expected) + len(deleted):
        raise ValueError("Manifest count mismatch")
    if not expected:
        raise ValueError("Empty source payload")
    print(f"Verified {len(expected)} source files, {len(deleted)} deletion entries")
    return len(expected), len(deleted)


def export(root, out, pin, revision, run_id, phase2_manifest=None):
    root, out = root.resolve(), out.resolve()
    if out == root or root in out.parents or out.exists():
        raise ValueError("Use a new output directory outside the source checkout")
    if git(root, "rev-parse", "--show-toplevel").decode().strip() != str(root):
        raise ValueError("Forge source must be a Git root")
    if git(root, "rev-parse", "HEAD").decode().strip() != pin:
        raise ValueError("Forge pin mismatch")
    changes = changed_paths(root)
    if not changes:
        raise ValueError("No source changes found")
    archived_paths = []
    if phase2_manifest is not None:
        with phase2_manifest.open(encoding="utf-8-sig", newline="") as f:
            archived_paths = [row["Path"] for row in csv.DictReader(f)]
        if not archived_paths or len(archived_paths) != len(set(archived_paths)):
            raise ValueError("Empty or duplicate Phase 2 manifest paths")
        for name in archived_paths:
            source = safe_path(root, name)
            if not source.is_file():
                raise ValueError(f"Reconstructed Phase 2 file missing: {name}")
            if name not in changes and source.read_bytes() != git(root, "show", f"HEAD:{name}"):
                raise ValueError(f"Phase 2 file changed but absent from export: {name}")
    out.mkdir(parents=True)
    payload = out / "files"
    payload.mkdir()
    try:
        with (out / "SHA256.csv").open("w", encoding="utf-8", newline="") as f:
            writer = csv.writer(f)
            writer.writerow(FIELDS)
            for name, status in sorted(changes.items()):
                original = safe_path(root, name)
                dest = safe_path(payload, name)
                before = "" if status == "A" else sha(git(root, "show", f"HEAD:{name}"))
                if status == "D":
                    if original.exists():
                        raise ValueError(f"Deleted path exists in working tree: {name}")
                    writer.writerow((status, name, before, "", ""))
                    continue
                data = original.read_bytes()
                dest.parent.mkdir(parents=True, exist_ok=True)
                dest.write_bytes(data)
                writer.writerow((status, name, before, sha(data), len(data)))
        (out / "SOURCE-INFO.json").write_text(json.dumps({
            "forge_pin": pin, "project_revision": revision, "actions_run_id": run_id,
            "file_count": len(changes),
            "phase2_manifest_entries_checked": len(archived_paths),
            "scope": "Actual working tree changes versus pinned Forge before build, including tests",
            "phase2_archive_pin": "f0a17b17e636f29c034947b3b3be4730ab8ce2e8",
            "phase2_archive_sha256": "31b4515c4d05f89278ddeb40d384d95d1e627aad174d92e82269b482c2adec2f",
        }, indent=2) + "\n", encoding="utf-8")
        shutil.copyfile(Path(__file__), out / "export_phase3_source.py")
        (out / "VERIFY-SOURCE.bat").write_bytes(
            b'@echo off\r\ncd /d "%~dp0"\r\npy -3 export_phase3_source.py verify .\r\nif errorlevel 1 exit /b 1\r\nexit /b 0\r\n')
        shutil.copyfile(Path(__file__).with_name("apply_phase3_source.py"), out / "apply_phase3_source.py")
        for command in ("dry-run", "apply", "rollback"):
            launcher = command.upper() + "-SOURCE.bat"
            (out / launcher).write_bytes(
                ('@echo off\r\nif "%~2"=="" (\r\n'
                 '  echo Usage: %~nx0 "PINNED_FORGE_SOURCE" "NEW_BACKUP_PATH"\r\n'
                 '  exit /b 2\r\n)\r\n'
                 'py -3 "%~dp0apply_phase3_source.py" ' + command + ' "%~1" "%~2"\r\n'
                 'exit /b %errorlevel%\r\n').encode("ascii"))
        (out / "README.md").write_text(
            "# Proliferate AI 0.3.4 — Phase 3 source audit snapshot\n\n"
            "Source only. No installer for an installed game. "
            "Run VERIFY-SOURCE.bat on Windows (Python 3 required) or "
            "`python3 export_phase3_source.py verify .` to check every payload file.\n\n"
            "SHA256.csv lists all Git-visible changed files against the Forge pin, including "
            "the reconstructed Phase 2 source, Phase 3 changes, runtime patch output and "
            "regression fixtures. A/M files are stored at identical relative paths under files/; "
            "D rows are deletion notices. Verify the baseline SHA-256 before integrating any "
            "modified or deleted file. Do not overwrite a different baseline.\n\n"
            "For a pristine isolated checkout of the exact Forge pin, run DRY-RUN-SOURCE.bat "
            "with the source root and a new external backup directory as arguments. "
            "If the dry run passes, APPLY-SOURCE.bat uses the same arguments and preserves backups. "
            "ROLLBACK-SOURCE.bat restores the verified original bytes using those same arguments; "
            "it refuses to overwrite changes made after the apply. Python 3 and Git are required. "
            "Use a byte-identical checkout (set core.autocrlf=false and core.eol=lf before checkout); close editors/builds first. "
            "Do not use on a Phase 2-overlay checkout or installed application.\n\n"
            "Use Java 17 and Maven. See the matching repository revision's combined workflow "
            "and its separately uploaded Surefire reports; the source snapshot is published only "
            "after that workflow's acceptance checks succeed. Smiles must build and test in his "
            "own isolated target application. This is not a gameplay superiority certificate.\n",
            encoding="utf-8")
        verify(out)
    except BaseException:
        shutil.rmtree(out)
        raise


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="action", required=True)
    e = sub.add_parser("export")
    e.add_argument("source", type=Path)
    e.add_argument("output", type=Path)
    e.add_argument("--forge-pin", default=FORGE_PIN)
    e.add_argument("--project-revision", required=True)
    e.add_argument("--run-id", default="")
    e.add_argument("--phase2-manifest", type=Path)
    v = sub.add_parser("verify")
    v.add_argument("output", type=Path)
    args = parser.parse_args()
    if args.action == "export":
        export(args.source, args.output, args.forge_pin, args.project_revision, args.run_id, args.phase2_manifest)
    else:
        verify(args.output)


if __name__ == "__main__":
    main()
