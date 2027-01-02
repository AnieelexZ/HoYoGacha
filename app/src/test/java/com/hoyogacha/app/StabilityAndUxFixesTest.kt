package com.hoyogacha.app

import com.hoyogacha.app.data.local.GachaAccountEntity
import com.hoyogacha.app.data.local.PassportSessionStore
import com.hoyogacha.app.data.remote.AppUpdateChecker
import com.hoyogacha.app.data.remote.AppUpdateState
import com.hoyogacha.app.data.remote.GachaApiClient
import com.hoyogacha.app.data.remote.GachaUrlParser
import com.hoyogacha.app.data.remote.IconCatalogSnapshot
import com.hoyogacha.app.data.remote.ItemIconRepository
import com.hoyogacha.app.domain.OffBannerRules
import com.hoyogacha.app.domain.UigfV4Codec
import com.hoyogacha.app.model.GameType
import com.hoyogacha.app.ui.components.ScrollBoundaryFeedback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class StabilityAndUxFixesTest {

    @Test
    fun readBoundedUtf8Text_readsValidJsonAndRejectsOversizedStream() {
        val small = """{"info":{"version":"v4.2"}}"""
        val ok = readBoundedUtf8Text(
            stream = ByteArrayInputStream(small.toByteArray(StandardCharsets.UTF_8)),
            maxBytes = 128
        )
        assertTrue(ok is BoundedReadResult.Success)
        assertEquals(small, (ok as BoundedReadResult.Success).text)

        val oversized = ByteArray(256) { 'a'.code.toByte() }
        val rejected = readBoundedUtf8Text(
            stream = ByteArrayInputStream(oversized),
            maxBytes = 128
        )
        assertEquals(BoundedReadResult.TooLarge, rejected)
    }

    @Test
    fun demoAccountDetection_onlyMatchesFixedDemoUidsWithPrefix() {
        val officialDemo = GachaAccountEntity(
            gameCode = "hk4e",
            uid = GachaAccountEntity.DEMO_GENSHIN_UID,
            nickname = "演示账号·旅行者"
        )
        assertTrue(officialDemo.isDemoAccount)

        val renamedRealAccount = GachaAccountEntity(
            gameCode = "hk4e",
            uid = "123456789",
            nickname = "演示账号·我的大号"
        )
        assertFalse(renamedRealAccount.isDemoAccount)

        val renamedDemoUidWithoutPrefix = GachaAccountEntity(
            gameCode = "hk4e",
            uid = GachaAccountEntity.DEMO_GENSHIN_UID,
            nickname = "普通备注"
        )
        assertFalse(renamedDemoUidWithoutPrefix.isDemoAccount)
    }

    @Test
    fun gachaApiClient_cancelsInFlightCallAndPropagatesCancellationException() = runBlocking {
        val requestStarted = CountDownLatch(1)
        val callCancelled = CountDownLatch(1)

        val blockingClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                requestStarted.countDown()
                val call = chain.call()
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
                while (!call.isCanceled() && System.nanoTime() < deadline) {
                    Thread.sleep(10)
                }
                if (call.isCanceled()) {
                    callCancelled.countDown()
                    throw IOException("Canceled")
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("""{"retcode":0,"message":"OK","data":{"list":[]}}""".toResponseBody())
                    .build()
            })
            .build()

        val apiClient = GachaApiClient(httpClient = blockingClient)
        val parsed = GachaUrlParser.parse(
            "https://public-operation-hk4e.mihoyo.com/gacha_info/api/getGachaLog?authkey=abc123&game_biz=hk4e_cn"
        ).getOrThrow()

        val caughtCancellation = AtomicBoolean(false)
        val job = launch(kotlinx.coroutines.Dispatchers.Default) {
            try {
                apiClient.fetchAllBanners(
                    parsedUrl = parsed,
                    fullSync = true,
                    existingIdsProvider = { _, _, _ -> emptySet() },
                    onProgress = {}
                )
            } catch (e: CancellationException) {
                caughtCancellation.set(true)
                throw e
            }
        }

        assertTrue("HTTP call should start", requestStarted.await(3, TimeUnit.SECONDS))
        job.cancel()
        job.join()

        assertTrue("Coroutine cancellation must propagate", caughtCancellation.get())
        assertTrue("In-flight OkHttp call must be cancelled", callCancelled.await(2, TimeUnit.SECONDS))
    }

    @Test
    fun appUpdateChecker_sanitizeRepoUrlRejectsPathTraversalAndEncodedSlashes() {
        val fallback = AppUpdateChecker.RELEASES_PAGE_URL
        val valid = "https://github.com/AnieelexZ/HoYoGacha/releases/download/v2.3.0/app-release-v2.3.0.apk"
        assertEquals(valid, AppUpdateChecker.sanitizeRepoUrl(valid, fallback))

        val traversal = "https://github.com/AnieelexZ/HoYoGacha/../../attacker/evil/releases/download/v1.0/evil.apk"
        assertEquals(fallback, AppUpdateChecker.sanitizeRepoUrl(traversal, fallback))

        val encodedSlash = "https://github.com/AnieelexZ/HoYoGacha/releases/tag/..%2f..%2fattacker"
        assertEquals(fallback, AppUpdateChecker.sanitizeRepoUrl(encodedSlash, fallback))

        val nonReleases = "https://github.com/AnieelexZ/HoYoGacha/issues/1"
        assertEquals(fallback, AppUpdateChecker.sanitizeRepoUrl(nonReleases, fallback))

        val redirectTraversal = AppUpdateChecker.parseRedirectLocation(
            location = "https://github.com/AnieelexZ/HoYoGacha/releases/tag/..%2F..%2Fattacker",
            currentVersion = "2.2.1"
        )
        assertTrue(redirectTraversal is AppUpdateState.Error)
    }

    @Test
    fun uigfV4Codec_handlesNullUidMissingOptionalFieldsNumericLegacyUidAndNonObjectRoot() {
        val nullUidJson = """
            {
              "info": { "version": "v4.2" },
              "hk4e": [
                {
                  "uid": null,
                  "list": [{ "id": "1001", "gacha_type": "301", "time": "2026-01-01 00:00:00", "name": "刻晴" }]
                },
                {
                  "uid": "100012345",
                  "list": [{ "id": "1002", "gacha_type": "301", "name": "钟离", "rank_type": "5" }]
                }
              ]
            }
        """.trimIndent()
        val parsed = UigfV4Codec.importFromJson(nullUidJson).getOrThrow()
        assertEquals(1, parsed.size)
        assertEquals("100012345", parsed.first().account.uid)
        assertEquals(1, parsed.first().records.size)

        val numericLegacyUidJson = """
            {
              "info": { "uid": 200012345, "srgf_version": "v1.0" },
              "list": [{ "id": "2001", "gacha_type": "11", "time": "2026-01-01 00:00:00", "name": "布洛妮娅", "rank_type": "5" }]
            }
        """.trimIndent()
        val legacyParsed = UigfV4Codec.importFromJson(numericLegacyUidJson).getOrThrow()
        assertEquals(1, legacyParsed.size)
        assertEquals("200012345", legacyParsed.first().account.uid)
        assertEquals(GameType.STAR_RAIL.code, legacyParsed.first().account.gameCode)

        val arrayRoot = UigfV4Codec.importFromJson("""[{"not":"uigf"}]""")
        assertTrue(arrayRoot.isFailure)
        assertTrue(arrayRoot.exceptionOrNull()?.message?.contains("不支持的 JSON 格式") == true)
    }

    @Test
    fun offBannerRules_fallsBackToNameWhenItemIdIsZeroAndRejectsMalformedTimestamps() {
        assertTrue(
            OffBannerRules.isOffBanner(
                game = GameType.GENSHIN,
                bannerCode = "301",
                itemId = "0",
                itemName = "七七",
                pullTime = "2026-05-01 12:00:00"
            )
        )
        assertTrue(
            OffBannerRules.isOffBanner(
                game = GameType.GENSHIN,
                bannerCode = "301",
                itemId = "0",
                itemName = "七七",
                pullTime = "invalid-timestamp-string-longer-than-19"
            )
        )
    }

    @Test
    fun itemIconRepository_partialCacheRetriesAfterShortWindowInsteadOfSevenDays() {
        val now = 1_700_000_000_000L
        val partial = IconCatalogSnapshot(
            catalogVersion = ItemIconRepository.CURRENT_CATALOG_VERSION,
            updatedAtMillis = now - 20L * 60 * 1000, // 20 minutes ago
            genshinByName = mapOf("七七" to "https://example.com/qiqi.png"),
            hsrByName = emptyMap(),
            zzzById = emptyMap()
        )
        assertFalse(ItemIconRepository.isFreshEnoughCache(partial, now))

        val complete = partial.copy(
            updatedAtMillis = now - 2L * 24 * 3600 * 1000, // 2 days ago
            hsrByName = mapOf("布洛妮娅" to "https://example.com/bronya.png"),
            zzzById = mapOf("1011" to "https://example.com/anby.png")
        )
        assertTrue(ItemIconRepository.isFreshEnoughCache(complete, now))
    }

    @Test
    fun scrollBoundaryFeedback_accumulatesSlowScrollsAndResetsOnFinish() {
        val feedback = ScrollBoundaryFeedback(thresholdPx = 12f, rearmDistancePx = 72f)
        // Simulate 120Hz slow scroll: 4 frames of 4px each (total 16px >= 12px threshold)
        repeat(4) {
            assertFalse(feedback.scroll(consumedY = 4f, availableY = 0f, userInput = true))
        }
        // Hit edge with 14px overscroll remainder
        assertTrue(feedback.scroll(consumedY = 0f, availableY = 14f, userInput = true))

        feedback.finish()
        // After finish, pulling directly at edge without scrolling past threshold should NOT fire
        assertFalse(feedback.scroll(consumedY = 0f, availableY = 20f, userInput = true))
    }

    @Test
    fun passportSessionStore_decodeSupportedSessionsSkipsCorruptedElement() {
        val mixedJson = """
            [
              { "region": "CN_MIYOUSHE", "aid": 12345, "broken": { "nested": true } },
              { "region": "CN_MIYOUSHE", "aid": "67890", "mid": "m1", "stoken": "s1" },
              { "region": "OS_HOYOLAB", "aid": "99999" }
            ]
        """.trimIndent()
        val (sessions, dropped) = PassportSessionStore.decodeSupportedSessions(mixedJson)
        assertTrue(dropped)
        assertEquals(1, sessions.size)
        assertEquals("67890", sessions.first().aid)
    }

    @Test
    fun uigfV4Codec_downgradeExportOmitsEmptyAccountsAndNormalizes400To301OnImport() {
        val hsrAcc = GachaAccountEntity("hkrpg", "20002", timezoneOffset = 8, lang = "zh-cn")
        val collabOnly = listOf(
            com.hoyogacha.app.data.local.GachaRecordEntity(
                id = "202",
                gameCode = "hkrpg",
                uid = "20002",
                gachaType = "21",
                uigfGachaType = "21",
                gachaId = "3401",
                itemId = "1409",
                time = "2026-07-15 12:00:00",
                name = "联动角色",
                itemType = "角色",
                rankType = "5"
            )
        )
        val downgradeResult = runCatching {
            UigfV4Codec.exportToJson(
                bundles = listOf(hsrAcc to collabOnly),
                version = com.hoyogacha.app.domain.UigfExportVersion.V4_0,
                exportTimestampSeconds = 1770000000L
            )
        }
        assertTrue("Exporting collab-only HSR account as strict v4.0 should fail instead of emitting empty doc", downgradeResult.isFailure)

        val genshin400Json = """
            {
              "info": { "version": "v4.2" },
              "hk4e": [
                {
                  "uid": "100012345",
                  "list": [
                    { "id": "9001", "gacha_type": "400", "uigf_gacha_type": "400", "time": "2026-04-01 12:00:00", "name": "芙宁娜", "rank_type": "5" }
                  ]
                }
              ]
            }
        """.trimIndent()
        val imported = UigfV4Codec.importFromJson(genshin400Json).getOrThrow()
        assertEquals("301", imported.first().records.first().uigfGachaType)
    }

    @Test
    fun cloudGameUrlExtractor_rejectsLookalikeDomainAfterDotCom() {
        val evil = "https://webstatic.mihoyo.com.evil.com/hk4e/event/e20190909gacha/index.html?authkey=abc123&game_biz=hk4e_cn"
        assertEquals(null, com.hoyogacha.app.data.remote.CloudGameUrlExtractor.extractValidGachaUrl(evil))
    }

    @Test
    fun gachaStatisticsCalculator_parseTimeSupportsTenCharDateFallback() {
        val fullSec = com.hoyogacha.app.domain.GachaStatisticsCalculator.parseTimeToEpochSecUtc8("2026-05-01 00:00:00")
        val dateOnlySec = com.hoyogacha.app.domain.GachaStatisticsCalculator.parseTimeToEpochSecUtc8("2026-05-01")
        assertTrue(fullSec != null && fullSec > 0L)
        assertEquals(fullSec, dateOnlySec)
    }

    @Test
    fun systemNavigationMode_miuiThreeButtonLandscapeStaysDocked() {
        // Simulates MIUI classic 3-button mode in landscape where bottom inset is 0 but side nav bar inset is 48dp
        val useFloating = com.hoyogacha.app.ui.resolveUseFloatingNavigationBar(
            aospNavMode = com.hoyogacha.app.ui.NAV_BAR_MODE_GESTURAL,
            miuiForceFsg = 0,
            resourceNavBarMode = null,
            hasSideGestureInsets = false,
            navBarBottomDp = 48f
        )
        assertFalse(useFloating)
    }
}
