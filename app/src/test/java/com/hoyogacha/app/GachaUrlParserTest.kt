package com.hoyogacha.app

import com.hoyogacha.app.data.remote.GachaUrlParser
import com.hoyogacha.app.model.GameType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GachaUrlParserTest {

    @Test
    fun parseGenshinCnUrl_extractsAuthKeyAndServer() {
        val raw = "日志前缀 https://webstatic.mihoyo.com/hk4e/event/e20190909gacha-v3/index.html" +
            "?authkey_ver=1&sign_type=2&auth_appid=webview_gacha&lang=zh-cn&region=cn_gf01" +
            "&authkey=Abc%2B123%2Fxyz%3D%3D&game_biz=hk4e_cn#/log 后缀"

        val parsed = GachaUrlParser.parse(raw).getOrThrow()
        assertEquals(GameType.GENSHIN, parsed.game)
        assertFalse(parsed.isOverseas)
        assertEquals("public-operation-hk4e.mihoyo.com", parsed.apiHost)
        assertEquals("Abc%2B123%2Fxyz%3D%3D", parsed.rawAuthKey)
        assertEquals("hk4e_cn", parsed.gameBiz)
        assertEquals("cn_gf01", parsed.region)
    }

    @Test
    fun parseGenshinOverseasUrl_detectsOverseasHost() {
        val raw = "https://gs.hoyoverse.com/genshin/event/e20190909gacha-v3/index.html" +
            "?authkey_ver=1&sign_type=2&lang=en-us&region=os_usa&game_biz=hk4e_global" +
            "&authkey=TestKey%3D%3D#/log"

        val parsed = GachaUrlParser.parse(raw).getOrThrow()
        assertEquals(GameType.GENSHIN, parsed.game)
        assertTrue(parsed.isOverseas)
        assertEquals("public-operation-hk4e-sg.hoyoverse.com", parsed.apiHost)
        assertEquals(-5, GachaUrlParser.inferTimezoneOffset(parsed.region, parsed.isOverseas))
    }

    @Test
    fun parseStarRailCnUrl_detectsHkrpg() {
        val raw = "https://public-operation-hkrpg.mihoyo.com/common/gacha_record/api/getGachaLog" +
            "?authkey_ver=1&sign_type=2&game_biz=hkrpg_cn&lang=zh-cn&authkey=SRKey%2B99%3D"

        val parsed = GachaUrlParser.parse(raw).getOrThrow()
        assertEquals(GameType.STAR_RAIL, parsed.game)
        assertFalse(parsed.isOverseas)
        assertEquals("public-operation-hkrpg.mihoyo.com", parsed.apiHost)
    }

    @Test
    fun parseZzzOverseasUrl_detectsNapAndOverseas() {
        val raw = "https://public-operation-nap-sg.hoyoverse.com/common/gacha_record/api/getGachaLog" +
            "?authkey_ver=1&sign_type=2&game_biz=nap_global&real_gacha_type=2&lang=en-us&authkey=ZZZKey%2F1%3D"

        val parsed = GachaUrlParser.parse(raw).getOrThrow()
        assertEquals(GameType.ZZZ, parsed.game)
        assertTrue(parsed.isOverseas)
        assertEquals("public-operation-nap-sg.hoyoverse.com", parsed.apiHost)
    }

    @Test
    fun parseGenshinBeyondUrl_detectsGenshin() {
        val raw = "https://public-operation-hk4e.mihoyo.com/gacha_info/api/getBeyondGachaLog" +
            "?authkey_ver=1&sign_type=2&game_biz=hk4e_cn&lang=zh-cn&op_gacha_type=2000&authkey=UgcKey%3D%3D"

        val parsed = GachaUrlParser.parse(raw).getOrThrow()
        assertEquals(GameType.GENSHIN, parsed.game)
        assertFalse(parsed.isOverseas)
        assertEquals("public-operation-hk4e.mihoyo.com", parsed.apiHost)
    }

    @Test
    fun parseUrlMissingAuthKey_returnsFailure() {
        val raw = "https://public-operation-hk4e.mihoyo.com/gacha_info/api/getGachaLog?game_biz=hk4e_cn"
        assertTrue(GachaUrlParser.parse(raw).isFailure)
    }
}
