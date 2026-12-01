package com.dichgame.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class CommunityDataTest {
    private val gta = CommunityData.GTA6_GAME

    private fun plan(
        configured: String = "",
        game: String = "Elden Ring",
        saved: String? = null,
        catalog: (String) -> String? = { null }
    ) = CommunityData.plan(configured, game, saved, catalog)

    @Test fun configuredCatalogIsTheOnlySource() {
        val asked = ArrayList<String>()
        val result = plan(configured = "https://mine.example.org/catalog.json", game = gta,
            saved = "https://old.example.org/a.dichgame.json") { asked.add(it); null }
        assertEquals(CommunityData.Plan.None, result)
        assertEquals(listOf("https://mine.example.org/catalog.json"), asked)
    }

    @Test fun builtInCatalogWinsOverSavedSource() {
        val result = plan(saved = "https://old.example.org/a.dichgame.json") { link ->
            assertEquals(CommunityData.DEFAULT_CATALOG, link)
            "https://packs.example.org/b.dichgame.json"
        }
        assertEquals(CommunityData.Plan.Pack("https://packs.example.org/b.dichgame.json"), result)
    }

    @Test fun savedSourceIsUsedWhenCatalogHasNothing() {
        assertEquals(CommunityData.Plan.Pack("https://old.example.org/a.dichgame.json"),
            plan(saved = "https://old.example.org/a.dichgame.json"))
        assertEquals(CommunityData.Plan.Gta6, plan(game = gta, saved = CommunityData.GTA6_SOURCE))
    }

    @Test fun onlyGtaSixFallsBackToItsDataService() {
        assertEquals(CommunityData.Plan.Gta6, plan(game = "grand theft auto vi"))
        assertEquals(CommunityData.Plan.None, plan(game = "Grand Theft Auto V"))
    }

    @Test fun catalogFailureIsReportedOnlyWhenNothingElseCanServeTheGame() {
        val broken: (String) -> String? = { throw IOException("offline") }
        assertEquals(CommunityData.Plan.Gta6, plan(game = gta, catalog = broken))
        assertEquals("offline", runCatching { plan(catalog = broken) }.exceptionOrNull()?.message)
    }

    @Test fun catalogGamesSkipsEntriesThatCannotBeDownloaded() {
        val raw = """{"schema":2,"games":[
            {"game":"Elden Ring","manifest":"https://a.example.org/er.dichgame.json"},
            {"game":"elden ring","manifest":"https://a.example.org/er2.dichgame.json"},
            {"game":"No Link"},
            {"game":"Plain Http","manifest":"http://a.example.org/x.dichgame.json"},
            {"game":"","manifest":"https://a.example.org/y.dichgame.json"}
        ]}"""
        assertEquals(listOf("Elden Ring"), CommunityData.catalogGames(raw))
        assertEquals(emptyList<String>(), CommunityData.catalogGames("""{"schema":2,"games":[]}"""))
        assertTrue(runCatching { CommunityData.catalogGames("""{"schema":9,"games":[]}""") }.isFailure)
    }

    @Test fun gtaInfoTreatsMissingCountAsNoData() {
        val empty = CommunityData.gta6Info("""{"game":"Grand Theft Auto VI","verified":null,"updated_at":null}""")
        assertEquals(0, empty.verified)
        assertNull(CommunityData.gta6Signature(empty))
        assertTrue(runCatching { CommunityData.gta6Info("""{"game":"Other","verified":3}""") }.isFailure)
    }

    @Test fun signatureChangesWithCountOrDate() {
        val a = CommunityData.gta6Signature(CommunityData.Gta6Info(10, "2026-11-01"))
        assertEquals(a, CommunityData.gta6Signature(CommunityData.Gta6Info(10, "2026-11-01")))
        assertNotEquals(a, CommunityData.gta6Signature(CommunityData.Gta6Info(11, "2026-11-01")))
        assertNotEquals(a, CommunityData.gta6Signature(CommunityData.Gta6Info(10, "2026-11-02")))
        assertTrue(a!!.matches(Regex("[0-9a-f]{64}")))
    }

    private fun page(rows: List<Pair<String?, String?>>, next: Long?): String {
        fun q(s: String?) = if (s == null) "null" else "\"$s\""
        val lines = rows.joinToString(",") { """{"id":1,"source_text":${q(it.first)},"translated_text":${q(it.second)}}""" }
        return """{"game":"Grand Theft Auto VI","lines":[$lines],"next":${next ?: "null"}}"""
    }

    @Test fun allPagesAreCollectedInOrder() {
        val asked = ArrayList<Long>()
        val rows = CommunityData.gta6All(100) { after ->
            asked.add(after)
            if (after == 0L) page(listOf("Hello there" to "Chào bạn", null to "bỏ", "No text" to null), 7L)
            else page(listOf("Get in the car" to "Lên xe đi"), null)
        }
        assertEquals(listOf(0L, 7L), asked)
        assertEquals(listOf("Hello there" to "Chào bạn", "Get in the car" to "Lên xe đi"), rows)
    }

    @Test fun repeatingCursorStopsTheDownload() {
        var calls = 0
        val result = runCatching { CommunityData.gta6All(100) { calls++; page(listOf("Hello there" to "Chào"), 5L) } }
        assertTrue(result.isFailure)
        assertEquals(2, calls)
    }

    @Test fun endlessEmptyPagesStopTheDownload() {
        var calls = 0
        val result = runCatching { CommunityData.gta6All(1_000) { after -> calls++; page(emptyList(), after + 1) } }
        assertTrue(result.isFailure)
        assertTrue(calls < 100)
    }

    @Test fun oversizedDataIsRejected() {
        val result = runCatching {
            CommunityData.gta6All(1) { page(listOf("One line" to "Một", "Two line" to "Hai"), null) }
        }
        assertTrue(result.isFailure)
    }

    @Test fun versionAlwaysMovesForward() {
        assertEquals(100, CommunityData.nextVersion(null, 100 * 60_000L))
        assertEquals(501, CommunityData.nextVersion(500, 100 * 60_000L))
    }

    @Test fun fingerprintFollowsContent() {
        val a = CommunityData.fingerprint(listOf("a b" to "c"))
        assertEquals(a, CommunityData.fingerprint(listOf("a b" to "c")))
        assertNotEquals(a, CommunityData.fingerprint(listOf("a b" to "d")))
    }

    @Test fun builtInSourceAnswering404MeansNothingPublished() {
        assertNull(CommunityData.published { throw CloudHttpError(404) })
        assertEquals("ok", CommunityData.published { "ok" })
    }

    @Test fun otherFailuresOfBuiltInSourceAreStillReported() {
        listOf(CloudHttpError(500), CloudHttpError(403), IOException("offline")).forEach { error ->
            val result = runCatching { CommunityData.published { throw error } }
            assertEquals(error, result.exceptionOrNull())
        }
    }
}
