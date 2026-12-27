#!/usr/bin/env python3
"""Fail the build if the APK carries a Google API key other than the Firebase config key.

The app reaches Gemini through Firebase AI Logic, so no Gemini API key may be in the APK.
When app/google-services.json is present, the google-services plugin compiles its
`api_key.current_key` into a string resource. That key only identifies the Firebase
project (App Check decides who may call Gemini), so it is allowed. Any other
`AIza...` key, or a Gemini REST URL with `key=` in it, fails the check.

Key values are never printed.
"""
import json
import re
import sys
import zipfile

KEY_RE = re.compile(rb"AIza[0-9A-Za-z_-]{35}")
KEYED_URL_RE = re.compile(rb"generativelanguage\.googleapis\.com/[^\s\"']*key=")


def allowed_keys(google_services_path):
    """The Firebase config keys listed in google-services.json, or an empty set."""
    if not google_services_path:
        return set()
    try:
        with open(google_services_path, encoding="utf-8") as f:
            config = json.load(f)
    except FileNotFoundError:
        return set()
    keys = set()
    for client in config.get("client", []):
        for entry in client.get("api_key", []):
            key = entry.get("current_key")
            if key:
                keys.add(key.encode("ascii"))
    return keys


def _views(data):
    # resources.arsc may hold UTF-16 strings; dropping NUL bytes makes those searchable too.
    yield data
    if b"\x00" in data:
        yield data.replace(b"\x00", b"")


def scan(data, allowed):
    """Return (unknown_key_count, keyed_url_found) for one blob."""
    unknown = set()
    keyed_url = False
    for view in _views(data):
        for match in KEY_RE.findall(view):
            if match not in allowed:
                unknown.add(match)
        if KEYED_URL_RE.search(view):
            keyed_url = True
    return len(unknown), keyed_url


def scan_apk(apk_path, allowed):
    problems = []
    with zipfile.ZipFile(apk_path) as apk:
        for name in apk.namelist():
            count, keyed_url = scan(apk.read(name), allowed)
            if count:
                problems.append(f"{name}: {count} Google API key(s) that are not the Firebase config key")
            if keyed_url:
                problems.append(f"{name}: a Gemini REST URL with key=")
    return problems


def main(argv):
    if len(argv) not in (2, 3):
        print("usage: apk_key_check.py APK [google-services.json]", file=sys.stderr)
        return 2
    allowed = allowed_keys(argv[2] if len(argv) == 3 else None)
    problems = scan_apk(argv[1], allowed)
    for problem in problems:
        print(problem, file=sys.stderr)
    if problems:
        return 1
    print(f"OK: no Gemini key in the APK ({len(allowed)} Firebase config key(s) allowed)")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
