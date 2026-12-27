#!/usr/bin/env python3
"""Check that google-services.json is valid JSON and has a client for the app's package.

Prints only the package names it found, never keys or ids.
"""
import json
import sys


def client_packages(config):
    return [
        c.get("client_info", {}).get("android_client_info", {}).get("package_name", "")
        for c in config.get("client", [])
    ]


def check(text, package):
    """Return an error message, or None when the file is usable."""
    try:
        config = json.loads(text)
    except ValueError:
        return "GOOGLE_SERVICES_JSON is not valid JSON. Paste the whole google-services.json file."
    if not isinstance(config, dict) or "project_info" not in config:
        return "GOOGLE_SERVICES_JSON does not look like a google-services.json file (no project_info)."
    packages = client_packages(config)
    if package not in packages:
        found = ", ".join(p for p in packages if p) or "none"
        return f"google-services.json has no Android app for {package} (found: {found})."
    return None


def main(argv):
    if len(argv) != 3:
        print("usage: check_google_services.py FILE PACKAGE", file=sys.stderr)
        return 2
    with open(argv[1], encoding="utf-8") as f:
        error = check(f.read(), argv[2])
    if error:
        print(error, file=sys.stderr)
        return 1
    print(f"OK: google-services.json has an Android app for {argv[2]}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
