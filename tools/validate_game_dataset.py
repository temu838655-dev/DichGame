#!/usr/bin/env python3
"""Validate a DichGame game dataset using only the Python standard library."""
import argparse
import hashlib
import json
import re
import sys
from pathlib import Path

GAME_ID = re.compile(r"^[a-z0-9]+(?:_[a-z0-9]+)*$")
LANG = re.compile(r"^[a-z]{2,3}(?:-[A-Z]{2})?$")
MAX_BYTES = 64 * 1024 * 1024
MAX_ENTRIES = 500_000


def fail(message: str) -> None:
    raise ValueError(message)


def validate(path: Path) -> tuple[int, str]:
    raw = path.read_bytes()
    if not raw or len(raw) > MAX_BYTES:
        fail(f"File size must be between 1 byte and {MAX_BYTES} bytes.")
    data = json.loads(raw.decode("utf-8-sig"))
    if not isinstance(data, dict):
        fail("Root must be a JSON object.")
    required = {
        "schema_version", "game_id", "game_name", "source_language",
        "target_language", "dataset_type", "version", "entry_count", "entries"
    }
    missing = required - data.keys()
    extra = data.keys() - required
    if missing:
        fail("Missing fields: " + ", ".join(sorted(missing)))
    if extra:
        fail("Unknown root fields: " + ", ".join(sorted(extra)))
    if data["schema_version"] != 1:
        fail("Unsupported schema_version; expected 1.")
    if not isinstance(data["game_id"], str) or not GAME_ID.fullmatch(data["game_id"]):
        fail("game_id must be a lowercase underscore-separated identifier.")
    if not isinstance(data["game_name"], str) or not data["game_name"].strip() or len(data["game_name"]) > 180:
        fail("game_name is empty or too long.")
    for field in ("source_language", "target_language"):
        if not isinstance(data[field], str) or not LANG.fullmatch(data[field]):
            fail(f"Invalid {field}.")
    if data["dataset_type"] not in ("paired", "target_only"):
        fail("dataset_type must be paired or target_only.")
    if not isinstance(data["version"], int) or data["version"] < 1:
        fail("version must be a positive integer.")
    entries = data["entries"]
    if not isinstance(entries, list) or not 1 <= len(entries) <= MAX_ENTRIES:
        fail(f"entries must contain 1..{MAX_ENTRIES} objects.")
    if data["entry_count"] != len(entries):
        fail(f"entry_count says {data['entry_count']}, actual count is {len(entries)}.")
    seen = set()
    for i, item in enumerate(entries, 1):
        if not isinstance(item, dict):
            fail(f"Entry {i} is not an object.")
        fields = {"namespace", "key", "source", "target", "source_hash", "verified"}
        if item.keys() != fields:
            fail(f"Entry {i} must contain exactly: {', '.join(sorted(fields))}.")
        if not isinstance(item["namespace"], str) or len(item["namespace"]) > 512:
            fail(f"Entry {i}: invalid namespace.")
        if not isinstance(item["key"], str) or not item["key"] or len(item["key"]) > 512:
            fail(f"Entry {i}: invalid key.")
        identity = (item["namespace"], item["key"])
        if identity in seen:
            fail(f"Entry {i}: duplicate namespace/key {identity!r}.")
        seen.add(identity)
        source = item["source"]
        if source is not None and (not isinstance(source, str) or len(source) > 4000):
            fail(f"Entry {i}: invalid source.")
        if not isinstance(item["target"], str) or not item["target"].strip() or len(item["target"]) > 4000:
            fail(f"Entry {i}: invalid target.")
        h = item["source_hash"]
        if not isinstance(h, int) or isinstance(h, bool) or not 0 <= h <= 0xFFFFFFFF:
            fail(f"Entry {i}: source_hash must be an unsigned 32-bit integer.")
        if not isinstance(item["verified"], bool):
            fail(f"Entry {i}: verified must be boolean.")
        if data["dataset_type"] == "target_only" and source is not None:
            fail(f"Entry {i}: target_only datasets must use source=null.")
        if source is None and item["verified"]:
            fail(f"Entry {i}: cannot verify a missing source string.")
    return len(entries), hashlib.sha256(raw).hexdigest()


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("dataset", type=Path)
    args = parser.parse_args()
    try:
        count, digest = validate(args.dataset)
    except Exception as exc:
        print(f"INVALID: {exc}", file=sys.stderr)
        return 1
    print(f"VALID: {args.dataset}")
    print(f"Entries: {count}")
    print(f"SHA-256: {digest}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
