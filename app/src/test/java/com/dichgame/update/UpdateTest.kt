package com.dichgame.update

import org.junit.Assert.*
import org.junit.Test

class UpdateTest {
    @Test fun buildNumberPrefersBuildTag() {
        assertEquals(1467, Update.buildNo("build-1467", "Bản dựng 9999"))
    }

    @Test fun buildNumberSupportsLegacyVersionTagsByReleaseName() {
        assertEquals(1739, Update.buildNo("v2.0.1739", "Bản dựng 1739 · v2.0.1739"))
    }

    @Test fun semanticVersionReadsInternalBuildMetadata() {
        assertEquals(1820, Update.buildNo("v2.1.0", "DichGame v2.1.0", "<!-- DICHGAME_BUILD_NO: 1820 -->"))
        assertEquals(1820, Update.buildNo("v2.1.0", "Bản dựng 1820 · DichGame v2.1.0"))
        assertEquals("2.1.0", Update.releaseVersion("v2.1.0"))
        assertNull(Update.buildNo("v2.1.0", "DichGame v2.1.0"))
    }

    @Test fun parseOfficialSemanticVersionReleaseAndAssetMetadata() {
        val digest = "a".repeat(64)
        val json = """[
            {
              "tag_name":"v2.1.0",
              "name":"DichGame v2.1.0",
              "draft":false,
              "prerelease":false,
              "html_url":"https://github.com/temu838655-dev/DichGame/releases/tag/v2.1.0",
              "body":"Sửa lỗi và cải thiện độ ổn định\n<!-- DICHGAME_BUILD_NO: 2680 -->",
              "assets":[{
                "name":"DichGame.apk",
                "state":"uploaded",
                "browser_download_url":"https://github.com/temu838655-dev/DichGame/releases/download/v2.1.0/DichGame.apk",
                "size":123456,
                "digest":"sha256:$digest"
              }]
            }
        ]"""
        val info = Update.parse(json, "DichGame.apk")!!
        assertEquals(2680, info.no)
        assertEquals("2.1.0", info.version)
        assertEquals(123456L, info.size)
        assertEquals(digest, info.sha256)
        assertEquals("Sửa lỗi và cải thiện độ ổn định", info.notes)
        assertTrue(Update.validAssetUrl(info.apk, "DichGame.apk"))
    }

    @Test fun releaseNotesHideInternalBuildMetadata() {
        assertEquals(
            "Cải thiện nhận dạng giọng nói",
            Update.cleanNotes("Cải thiện nhận dạng giọng nói\n<!-- DICHGAME_BUILD_NO: 2680 -->")
        )
    }

    @Test fun buildNumberRejectsUnrecognizedNamesAndInvalidSemanticTags() {
        assertNull(Update.buildNo("release-1739", "DichGame 2.0"))
        assertNull(Update.buildNo("v02.1.0", "DichGame v02.1.0", "<!-- DICHGAME_BUILD_NO: 1820 -->"))
        assertNull(Update.buildNo("v2.1", "DichGame v2.1", "<!-- DICHGAME_BUILD_NO: 1820 -->"))
        assertNull(Update.buildNo("v2.1.0-rc.1", "DichGame v2.1.0-rc.1", "<!-- DICHGAME_BUILD_NO: 1820 -->"))
        assertNull(Update.buildNo("v2.1.0", "DichGame v2.1.0", "<!-- DICHGAME_BUILD_NO: 0 -->"))
        assertNull(Update.buildNo("v2.1.0", "DichGame v2.1.0",
            "<!-- DICHGAME_BUILD_NO: 1820 -->\\n<!-- DICHGAME_BUILD_NO: 1821 -->"))
        assertEquals("Phiên bản mới", Update.releaseVersion("v02.1.0"))
    }

    @Test fun legacyBuildTagsRemainSupportedButMustBePositive() {
        assertEquals(1467, Update.buildNo("build-1467", "DichGame"))
        assertNull(Update.buildNo("build-0", "DichGame"))
    }

    @Test fun assetUrlRequiresExactRepositoryReleasePath() {
        assertTrue(Update.validAssetUrl(
            "https://github.com/temu838655-dev/DichGame/releases/download/build-1467/DichGame.apk",
            "DichGame.apk"
        ))
        assertFalse(Update.validAssetUrl(
            "https://evil.example/temu838655-dev/DichGame/releases/download/build-1467/DichGame.apk",
            "DichGame.apk"
        ))
        assertFalse(Update.validAssetUrl(
            "https://github.com/temu838655-dev/DichGame/releases/download/build-1467/Other.apk",
            "DichGame.apk"
        ))
        assertFalse(Update.validAssetUrl(
            "https://github.com/temu838655-dev/DichGame/releases/download/build-1467/DichGame.apk?download=1",
            "DichGame.apk"
        ))
    }

    @Test fun digestAcceptsOnlySha256Hex() {
        val digest = "sha256:" + "A".repeat(64)
        assertEquals("a".repeat(64), Update.digest(digest))
        assertNull(Update.digest("sha1:" + "a".repeat(40)))
        assertNull(Update.digest("sha256:bad"))
        assertNull(Update.digest(""))
    }

    @Test fun releaseNotesRemoveAutomationNoiseAndLimitLength() {
        val clean = Update.cleanNotes(
            "Tính năng mới\nCo-Authored-By: Bot\n**Full Changelog**\n\nSửa lỗi"
        )
        assertEquals("Tính năng mới\n\nSửa lỗi", clean)
        assertTrue(Update.cleanNotes("x".repeat(900)).length <= 701)
    }
    @Test fun resumedDownloadRangeMustMatchRequestedOffsetAndBounds() {
        val valid = DownloadRangeParser.parse("bytes 100-199/500", 100, 100, 1000, 500)
        assertNotNull(valid)
        assertEquals(200L, valid!!.endExclusive)
        assertEquals(500L, valid.total)
        assertNull(DownloadRangeParser.parse("bytes 99-199/500", 100, 101, 1000, 500))
        assertNull(DownloadRangeParser.parse("bytes 100-199/500", 100, 99, 1000, 500))
        assertNull(DownloadRangeParser.parse("bytes 100-199/150", 100, 100, 1000, 500))
        assertNull(DownloadRangeParser.parse("bytes 100-1200/1500", 100, 1101, 1000, -1))
    }

    @Test fun resumedDownloadAllowsUnknownTotalButRejectsMalformedHeaders() {
        val valid = DownloadRangeParser.parse("bytes 64-127/*", 64, 64, 1024, -1)
        assertNotNull(valid)
        assertEquals(128L, valid!!.endExclusive)
        assertEquals(-1L, valid.total)
        assertNull(DownloadRangeParser.parse("bytes 64-127/128", 64, -1, 1024, 256))
        assertNull(DownloadRangeParser.parse("not-a-range", 64, 64, 1024, -1))
        assertNull(DownloadRangeParser.parse("bytes 64-63/128", 64, 0, 1024, -1))
    }

}
