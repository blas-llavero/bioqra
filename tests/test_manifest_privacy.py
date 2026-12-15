"""Offline regression for Android's declared backup and settings privacy policy."""
import unittest
from pathlib import Path
import xml.etree.ElementTree as ET

ANDROID = "{http://schemas.android.com/apk/res/android}"
MANIFEST = Path(__file__).resolve().parents[1] / "app/src/main/AndroidManifest.xml"


def check_policy(app):
    for field in ("allowBackup", "usesCleartextTraffic"):
        if app.get(ANDROID + field) != "false":
            raise ValueError(field)
    settings = [a for a in app.findall("activity")
                if a.get(ANDROID + "name", "").split(".")[-1] == "AiSettingsActivity"]
    if len(settings) != 1 or settings[0].get(ANDROID + "exported") != "false":
        raise ValueError("settings")


class PrivacyTest(unittest.TestCase):
    def setUp(self):
        self.app = ET.parse(MANIFEST).getroot().find("application")

    def test_source_manifest(self):
        check_policy(self.app)

    def test_backup_cannot_default_or_be_enabled(self):
        for value in (None, "true"):
            with self.subTest(value=value):
                app = ET.fromstring(ET.tostring(self.app))
                key = ANDROID + "allowBackup"
                if value is None:
                    del app.attrib[key]
                else:
                    app.set(key, value)
                with self.assertRaisesRegex(ValueError, "allowBackup"):
                    check_policy(app)

    def test_settings_export_rejected(self):
        for activity in self.app.findall("activity"):
            if activity.get(ANDROID + "name", "").endswith(".AiSettingsActivity"):
                activity.set(ANDROID + "exported", "true")
        with self.assertRaisesRegex(ValueError, "settings"):
            check_policy(self.app)

    def test_cleartext_rejected(self):
        self.app.set(ANDROID + "usesCleartextTraffic", "true")
        with self.assertRaisesRegex(ValueError, "usesCleartextTraffic"):
            check_policy(self.app)


if __name__ == "__main__":
    unittest.main()
