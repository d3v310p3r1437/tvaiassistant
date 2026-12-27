import io
import json
import os
import sys
import tempfile
import unittest
import zipfile

sys.path.insert(0, os.path.dirname(__file__))

import apk_key_check  # noqa: E402
import check_google_services  # noqa: E402

FIREBASE_KEY = "AIza" + "F" * 35
GEMINI_KEY = "AIza" + "G" * 35
PACKAGE = "com.aistudio.tvassistant.zkwp"


def services_json(package=PACKAGE, key=FIREBASE_KEY):
    return json.dumps({
        "project_info": {"project_id": "demo"},
        "client": [{
            "client_info": {"android_client_info": {"package_name": package}},
            "api_key": [{"current_key": key}],
        }],
    })


def make_apk(path, entries):
    with zipfile.ZipFile(path, "w") as apk:
        for name, data in entries.items():
            apk.writestr(name, data)


class ApkKeyCheckTest(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.TemporaryDirectory()
        self.addCleanup(self.dir.cleanup)
        self.gs = os.path.join(self.dir.name, "google-services.json")
        with open(self.gs, "w") as f:
            f.write(services_json())
        self.apk = os.path.join(self.dir.name, "app.apk")

    def test_clean_apk_passes(self):
        make_apk(self.apk, {"classes.dex": b"nothing here"})
        self.assertEqual(apk_key_check.scan_apk(self.apk, set()), [])

    def test_firebase_key_is_allowed_with_config(self):
        make_apk(self.apk, {"resources.arsc": FIREBASE_KEY.encode()})
        allowed = apk_key_check.allowed_keys(self.gs)
        self.assertEqual(apk_key_check.scan_apk(self.apk, allowed), [])

    def test_firebase_key_fails_without_config(self):
        make_apk(self.apk, {"resources.arsc": FIREBASE_KEY.encode()})
        self.assertEqual(len(apk_key_check.scan_apk(self.apk, set())), 1)

    def test_other_key_fails_even_with_config(self):
        make_apk(self.apk, {"classes.dex": GEMINI_KEY.encode()})
        allowed = apk_key_check.allowed_keys(self.gs)
        self.assertEqual(len(apk_key_check.scan_apk(self.apk, allowed)), 1)

    def test_utf16_key_is_found(self):
        make_apk(self.apk, {"resources.arsc": GEMINI_KEY.encode("utf-16-le")})
        self.assertEqual(len(apk_key_check.scan_apk(self.apk, set())), 1)

    def test_keyed_gemini_url_fails(self):
        url = b"https://generativelanguage.googleapis.com/v1beta/models/x:generateContent?key=abc"
        make_apk(self.apk, {"classes.dex": url})
        self.assertEqual(len(apk_key_check.scan_apk(self.apk, set())), 1)

    def test_missing_config_allows_nothing(self):
        self.assertEqual(apk_key_check.allowed_keys(os.path.join(self.dir.name, "none.json")), set())

    def test_key_value_is_not_printed(self):
        make_apk(self.apk, {"classes.dex": GEMINI_KEY.encode()})
        err = io.StringIO()
        old = sys.stderr
        sys.stderr = err
        try:
            code = apk_key_check.main(["x", self.apk, self.gs])
        finally:
            sys.stderr = old
        self.assertEqual(code, 1)
        self.assertNotIn(GEMINI_KEY, err.getvalue())


class GoogleServicesCheckTest(unittest.TestCase):
    def test_valid_file(self):
        self.assertIsNone(check_google_services.check(services_json(), PACKAGE))

    def test_not_json(self):
        self.assertIn("not valid JSON", check_google_services.check("{oops", PACKAGE))

    def test_wrong_shape(self):
        self.assertIn("project_info", check_google_services.check("{}", PACKAGE))

    def test_wrong_package(self):
        error = check_google_services.check(services_json(package="com.other.app"), PACKAGE)
        self.assertIn("com.other.app", error)
        self.assertNotIn(FIREBASE_KEY, error)


if __name__ == "__main__":
    unittest.main()
