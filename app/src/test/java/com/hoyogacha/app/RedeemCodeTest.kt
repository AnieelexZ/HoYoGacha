package com.hoyogacha.app

import com.hoyogacha.app.data.local.KeyValuePrefs
import com.hoyogacha.app.data.local.RedeemCodeCacheStore
import com.hoyogacha.app.data.remote.RedeemCodeRemoteClient
import com.hoyogacha.app.model.GameType
import com.hoyogacha.app.model.RedeemCodeItem
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class RedeemCodeTest {

    private class InMemoryPrefs : KeyValuePrefs {
        private val map = LinkedHashMap<String, String>()
        override fun getString(key: String): String? = map[key]
        override fun putString(key: String, value: String?) {
            if (value == null) map.remove(key) else map[key] = value
        }
    }

    private val cnOffset: ZoneOffset = ZoneOffset.ofHours(8)

    private fun cnMillis(y: Int, m: Int, d: Int, h: Int = 0, min: Int = 0, s: Int = 0): Long =
        LocalDateTime.of(y, m, d, h, min, s).toInstant(cnOffset).toEpochMilli()

    @Test
    fun extractLiveActId_validatesOfficialHostsGameBizAndScheme() {
        val valid = RedeemCodeRemoteClient.extractLiveActId(
            "https://webstatic.mihoyo.com/bbs/event/live/index.html?act_id=ea20260501123456&game_biz=hk4e_cn",
            GameType.GENSHIN
        )
        assertEquals("ea20260501123456", valid)

        val validActHost = RedeemCodeRemoteClient.extractLiveActId(
            "https://act.mihoyo.com/sr/event/live/index.html?act_id=ea20260501999999&game_biz=hkrpg_cn",
            GameType.STAR_RAIL
        )
        assertEquals("ea20260501999999", validActHost)

        // Wrong scheme, mismatched game_biz, overseas server, or untrusted host must be rejected
        assertNull(
            RedeemCodeRemoteClient.extractLiveActId(
                "http://webstatic.mihoyo.com/bbs/event/live/index.html?act_id=ea20260501123456",
                GameType.GENSHIN
            )
        )
        assertNull(
            RedeemCodeRemoteClient.extractLiveActId(
                "https://webstatic.mihoyo.com/bbs/event/live/index.html?act_id=ea20260501123456&game_biz=nap_cn",
                GameType.GENSHIN
            )
        )
        assertNull(
            RedeemCodeRemoteClient.extractLiveActId(
                "https://evil.example.com/bbs/event/live/index.html?act_id=ea20260501123456",
                GameType.GENSHIN
            )
        )
    }

    @Test
    fun parseWrittenDeadline_handlesExactTimestampAndYearRollover() {
        val decAnchor = cnMillis(2026, 12, 30, 20, 0)
        val rollover = RedeemCodeRemoteClient.parseWrittenDeadline(
            "兑换码将于1月2日 12:00失效，请尽快兑换。",
            decAnchor
        )
        assertNotNull(rollover)
        assertEquals(cnMillis(2027, 1, 2, 12, 0), rollover!!.expiresAtMillis)
        assertFalse(rollover.isDateOnly)

        val dateOnly = RedeemCodeRemoteClient.parseWrittenDeadline(
            "有效期至2026年5月5日",
            cnMillis(2026, 5, 1, 20, 0)
        )
        assertNotNull(dateOnly)
        assertEquals(cnMillis(2026, 5, 5, 23, 59, 59), dateOnly!!.expiresAtMillis)
        assertTrue(dateOnly.isDateOnly)
    }

    @Test
    fun parseBetterGiJson_filtersPermanentOverseasAndExpiredCodes() {
        val now = cnMillis(2026, 5, 1, 21, 0)
        val json = """
            [
              {
                "title": "6.5版本前瞻特别节目",
                "codes": ["GENSHINLIVE1", "GENSHINLIVE2"],
                "time": "2026-05-01 20:00",
                "valid": "2026-05-04 12:00:00",
                "content": "原石*300"
              },
              {
                "title": "常驻永久码",
                "codes": ["yuanshen"],
                "valid": "",
                "content": "原石*50"
              },
              {
                "title": "国际服前瞻兑换码",
                "codes": ["GLOBALCODE12"],
                "valid": "2026-05-04 12:00:00",
                "content": "原石*300"
              },
              {
                "title": "已过期前瞻",
                "codes": ["EXPIREDCODE1"],
                "valid": "2026-04-30 12:00:00",
                "content": "原石*300"
              }
            ]
        """.trimIndent()

        val parsed = RedeemCodeRemoteClient.parseBetterGiJson(json, now)
        assertEquals(2, parsed.size)
        assertEquals(listOf("GENSHINLIVE1", "GENSHINLIVE2"), parsed.map { it.code })
        assertEquals("整组共 原石×300", parsed[0].reward)
        assertEquals(cnMillis(2026, 5, 4, 12, 0), parsed[0].expiresAtMillis)
    }

    @Test
    fun parseMarch7thJson_filtersPlaceholderAndExpiredCodes() {
        val now = cnMillis(2026, 5, 1, 21, 0)
        val json = """
            [
              {"code": "HSRLIVECODE1", "server": "cn", "expires_at": "2026-05-02T23:59:59+08:00"},
              {"code": "SR8888", "server": "cn", "expires_at": "2099-12-31T23:59:59+08:00"},
              {"code": "HSROVERSEAS1", "server": "os", "expires_at": "2026-05-02T23:59:59+08:00"},
              {"code": "HSREXPIRED01", "server": "cn", "expires_at": "2026-04-20T23:59:59+08:00"}
            ]
        """.trimIndent()

        val parsed = RedeemCodeRemoteClient.parseMarch7thJson(json, now)
        assertEquals(1, parsed.size)
        assertEquals("HSRLIVECODE1", parsed[0].code)
        assertEquals(GameType.STAR_RAIL.code, parsed[0].gameCode)
    }

    @Test
    fun cacheStore_preventsStaleMirrorsFromResurrectingExpiredCodes() {
        val store = RedeemCodeCacheStore(InMemoryPrefs())
        val t0 = cnMillis(2026, 5, 1, 21, 0)
        val expiresAt = cnMillis(2026, 5, 2, 12, 0)
        val item = RedeemCodeItem(
            gameCode = GameType.GENSHIN.code,
            code = "LIVECODE1234",
            reward = "原石×100",
            expiresAtMillis = expiresAt
        )

        store.saveFetched(listOf(item), nowMillis = t0)
        assertEquals(1, store.loadActive(nowMillis = t0).items.size)
        assertFalse(store.isStale(nowMillis = t0 + 5 * 60_000L))
        assertTrue(store.isStale(nowMillis = t0 + 20 * 60_000L))

        // After expiry, code is recorded in tombstone history; even if a stale mirror reports a later expiry, it stays hidden
        val afterExpiry = cnMillis(2026, 5, 2, 13, 0)
        assertTrue(store.loadActive(nowMillis = afterExpiry).items.isEmpty())
        val resurrected = item.copy(expiresAtMillis = cnMillis(2026, 5, 5, 12, 0), isOfficial = false)
        val savedAfter = store.saveFetched(listOf(resurrected), nowMillis = afterExpiry)
        assertTrue(savedAfter.items.isEmpty())
    }

    @Test
    fun fetchAllActiveCodes_parsesMiyousheLivestreamEndToEndViaMockInterceptor() = runBlocking {
        val now = cnMillis(2026, 5, 1, 20, 30)
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                val actHeader = chain.request().header("x-rpc-act_id")
                val body = when {
                    url.contains("apihub/api/home/new?gids=2") -> """
                        {
                          "retcode": 0,
                          "data": {
                            "navigator": [
                              {
                                "name": "6.5版本前瞻特别节目",
                                "app_path": "https://webstatic.mihoyo.com/bbs/event/live/index.html?act_id=ea20260501gs&game_biz=hk4e_cn"
                              }
                            ]
                          }
                        }
                    """.trimIndent()
                    url.contains("event/miyolive/index") && actHeader == "ea20260501gs" -> """
                        {
                          "retcode": 0,
                          "data": {
                            "streamer": {"aid": "75276539"},
                            "live": {
                              "title": "《原神》6.5版本前瞻特别节目",
                              "start": "2026-05-01 20:00:00",
                              "remain": 0,
                              "code_ver": "ver_65"
                            },
                            "template": {
                              "codeTipText": "<p>兑换码将于2026年5月4日 12:00失效</p>"
                            }
                          }
                        }
                    """.trimIndent()
                    url.contains("event/miyolive/refreshCode?version=ver_65") && actHeader == "ea20260501gs" -> """
                        {
                          "retcode": 0,
                          "data": {
                            "code_list": [
                              {"code": "GS65LIVEAAA1", "title": "<p>原石*100</p><p>大英雄的经验*5</p>", "to_get_time": "${now / 1000L - 600}"},
                              {"code": "GS65FUTURE99", "title": "原石*100", "to_get_time": "${now / 1000L + 600}"}
                            ]
                          }
                        }
                    """.trimIndent()
                    url.contains("apihub/api/home/new") -> """{"retcode": 0, "data": {"navigator": []}}"""
                    url.contains("post/wapi/userPost") -> """{"retcode": 0, "data": {"list": []}}"""
                    else -> "[]"
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val remote = RedeemCodeRemoteClient(httpClient = client, clockMillis = { now })
        val result = remote.fetchAllActiveCodes()
        assertTrue(result.isSuccess)
        val items = result.getOrThrow().items
        assertEquals(1, items.size)
        assertEquals("GS65LIVEAAA1", items[0].code)
        assertEquals("原石×100、大英雄的经验×5", items[0].reward)
        assertEquals("米游社前瞻", items[0].source)
        assertEquals(cnMillis(2026, 5, 4, 12, 0), items[0].expiresAtMillis)
    }
}
