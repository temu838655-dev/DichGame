import unittest

from release_compat import can_publish_public_release, expected_versions, is_official_build_no, validate_release


class ReleaseCompatibilityTests(unittest.TestCase):
    def test_accepts_matching_phone_and_tv_build_deltas(self):
        self.assertEqual(
            (1759, 1742),
            validate_release(1467, 1739, 1487, 1470, 1759, 1742),
        )

    def test_rejects_non_increasing_build_number(self):
        with self.assertRaisesRegex(ValueError, "phải lớn hơn"):
            expected_versions(1467, 1467, 1487, 1470)

    def test_rejects_phone_version_code_mismatch(self):
        with self.assertRaisesRegex(ValueError, "điện thoại"):
            validate_release(1467, 1739, 1487, 1470, 1758, 1742)

    def test_rejects_tv_version_code_mismatch(self):
        with self.assertRaisesRegex(ValueError, "Android TV"):
            validate_release(1467, 1739, 1487, 1470, 1759, 1741)

    def test_rejects_non_positive_values(self):
        with self.assertRaisesRegex(ValueError, "số nguyên dương"):
            expected_versions(0, 1739, 1487, 1470)


class ReleaseSigningGateTests(unittest.TestCase):
    def test_public_release_requires_all_four_signing_secrets(self):
        secrets = {
            "KEYSTORE_BASE64": "encoded-keystore",
            "KEYSTORE_PASSWORD": "store-password",
            "KEY_ALIAS": "release",
            "KEY_PASSWORD": "key-password",
        }
        self.assertTrue(can_publish_public_release(True, secrets))

    def test_missing_or_blank_secret_blocks_public_release(self):
        secrets = {
            "KEYSTORE_BASE64": "encoded-keystore",
            "KEYSTORE_PASSWORD": "store-password",
            "KEY_ALIAS": "release",
            "KEY_PASSWORD": "   ",
        }
        self.assertFalse(can_publish_public_release(True, secrets))
        self.assertFalse(can_publish_public_release(True, {}))

    def test_non_public_build_never_publishes_release(self):
        secrets = {
            "KEYSTORE_BASE64": "encoded-keystore",
            "KEYSTORE_PASSWORD": "store-password",
            "KEY_ALIAS": "release",
            "KEY_PASSWORD": "key-password",
        }
        self.assertFalse(can_publish_public_release(False, secrets))


if __name__ == "__main__":
    unittest.main()


class OfficialSeriesTests(unittest.TestCase):
    def test_official_numbers_start_at_one_hundred_thousand(self):
        self.assertTrue(is_official_build_no(100_001))
        self.assertTrue(is_official_build_no(100_000))
        self.assertFalse(is_official_build_no(99_999))
        self.assertFalse(is_official_build_no(2_653))
        self.assertFalse(is_official_build_no(0))
