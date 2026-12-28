package com.hoyogacha.app

import com.hoyogacha.app.data.remote.CloudGameUrlExtractor
import com.hoyogacha.app.data.remote.GachaApiClient
import com.hoyogacha.app.model.GameType
import com.hoyogacha.app.model.ParsedGachaUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CloudAndApiSyncTest {

    @Test
    fun cloudExtractor_matchesHsrWebstaticAndApiRequests() {
        val webstaticUrl = "https://webstatic.mihoyo.com/hkrpg/event/e20211215gacha-v2/index.html" +
            "?authkey_ver=1&sign_type=2&game_biz=hkrpg_cn&lang=zh-cn&authkey=SRKey%2B123%3D#/log"
        val apiUrl = "https://public-operation-hkrpg.mihoyo.com/common/hkrpg_gacha_record/api/getGachaLog" +
            "?authkey_ver=1&sign_type=2&game_biz=hkrpg_cn&lang=zh-cn&authkey=SRKey%2B456%3D"
        val genshinUrl = "https://webstatic.mihoyo.com/hk4e/event/e20190909gacha-v3/index.html" +
            "?authkey_ver=1&sign_type=2&game_biz=hk4e_cn&lang=zh-cn&authkey=YSKey%3D%3D#/log"

        assertEquals(
            webstaticUrl,
            CloudGameUrlExtractor.extractFromWebRequestUrl(webstaticUrl, GameType.STAR_RAIL)
        )
        assertEquals(
            apiUrl,
            CloudGameUrlExtractor.extractFromWebRequestUrl(apiUrl, GameType.STAR_RAIL)
        )
        assertEquals(
            genshinUrl,
            CloudGameUrlExtractor.extractFromWebRequestUrl(genshinUrl, GameType.GENSHIN)
        )
        assertNull(
            CloudGameUrlExtractor.extractFromWebRequestUrl(genshinUrl, GameType.STAR_RAIL)
        )
        assertNull(
            CloudGameUrlExtractor.extractFromWebRequestUrl("https://sr.mihoyo.com/cloud/#/", GameType.STAR_RAIL)
        )
        assertNull(
            CloudGameUrlExtractor.extractFromWebRequestUrl(
                "https://webstatic.mihoyo.com/hkrpg/event/e20211215gacha-v2/app.js",
                GameType.STAR_RAIL
            )
        )
    }

    @Test
    fun cloudExtractor_decodesHtmlAndJsonEscapesAndPicksLatest() {
        val html = """
            <html><body>
            <iframe src="https://webstatic.mihoyo.com/hkrpg/event/e20211215gacha-v2/index.html?authkey_ver=1&amp;sign_type=2&amp;game_biz=hkrpg_cn&amp;lang=zh-cn&amp;authkey=OldKey%3D#/log"></iframe>
            <iframe src="https://webstatic.mihoyo.com/hkrpg/event/e20211215gacha-v2/index.html?authkey_ver=1&amp;sign_type=2&amp;game_biz=hkrpg_cn&amp;lang=zh-cn&amp;authkey=NewKey%2B1%3D#/log"></iframe>
            </body></html>
        """.trimIndent()

        val extractedFromHtml = CloudGameUrlExtractor.extractValidGachaUrl(html, GameType.STAR_RAIL)
        assertEquals(
            "https://webstatic.mihoyo.com/hkrpg/event/e20211215gacha-v2/index.html?authkey_ver=1&sign_type=2&game_biz=hkrpg_cn&lang=zh-cn&authkey=NewKey%2B1%3D#/log",
            extractedFromHtml
        )

        val jsonEscaped = """["https:\/\/public-operation-hkrpg.mihoyo.com\/common\/hkrpg_gacha_record\/api\/getGachaLog?authkey_ver=1\u0026sign_type=2\u0026game_biz=hkrpg_cn\u0026lang=zh-cn\u0026authkey=JsonKey%3D%3D"]"""
        val extractedFromJson = CloudGameUrlExtractor.extractValidGachaUrl(jsonEscaped, GameType.STAR_RAIL)
        assertEquals(
            "https://public-operation-hkrpg.mihoyo.com/common/hkrpg_gacha_record/api/getGachaLog?authkey_ver=1&sign_type=2&game_biz=hkrpg_cn&lang=zh-cn&authkey=JsonKey%3D%3D",
            extractedFromJson
        )
    }

    @Test
    fun buildRequestUrl_usesUpdatedHsrPathsAndZzzInternalChannelParams() {
        val client = GachaApiClient()

        val hsrParsed = ParsedGachaUrl(
            game = GameType.STAR_RAIL,
            isOverseas = false,
            rawAuthKey = "SRKey%2B1%3D",
            authKeyVer = "1",
            signType = "2",
            gameBiz = "hkrpg_cn",
            lang = "zh-cn",
            region = "prod_gf_cn",
            extraQueryParams = emptyMap(),
            originalUrl = ""
        )
        val hsrStandard = client.buildRequestUrl(
            hsrParsed,
            GameType.STAR_RAIL.bannerByCode("11")!!,
            page = 1,
            endId = "0"
        )
        assertEquals("/common/hkrpg_gacha_record/api/getGachaLog", hsrStandard.encodedPath)
        assertEquals("11", hsrStandard.queryParameter("gacha_type"))

        val hsrCollab = client.buildRequestUrl(
            hsrParsed,
            GameType.STAR_RAIL.bannerByCode("21")!!,
            page = 1,
            endId = "0"
        )
        assertEquals("/common/hkrpg_gacha_record/api/getLdGachaLog", hsrCollab.encodedPath)
        assertEquals("21", hsrCollab.queryParameter("gacha_type"))

        val zzzParsed = ParsedGachaUrl(
            game = GameType.ZZZ,
            isOverseas = false,
            rawAuthKey = "ZZZKey%2B1%3D",
            authKeyVer = "1",
            signType = "2",
            gameBiz = "nap_cn",
            lang = "zh-cn",
            region = "prod_gf_cn",
            extraQueryParams = emptyMap(),
            originalUrl = ""
        )
        val zzzExclusive = client.buildRequestUrl(
            zzzParsed,
            GameType.ZZZ.bannerByCode("2")!!,
            page = 2,
            endId = "99"
        )
        assertEquals("/common/gacha_record/api/getGachaLog", zzzExclusive.encodedPath)
        assertEquals("2001", zzzExclusive.queryParameter("gacha_type"))
        assertEquals("2001", zzzExclusive.queryParameter("init_log_gacha_type"))
        assertEquals("2", zzzExclusive.queryParameter("init_log_gacha_base_type"))
        assertEquals("2", zzzExclusive.queryParameter("real_gacha_type"))

        val zzzRerun = client.buildRequestUrl(
            zzzParsed,
            GameType.ZZZ.bannerByCode("102")!!,
            page = 1,
            endId = "0"
        )
        assertNull(zzzRerun.queryParameter("gacha_type"))
        assertEquals("2", zzzRerun.queryParameter("init_log_gacha_base_type"))
        assertEquals("102", zzzRerun.queryParameter("real_gacha_type"))
    }

    @Test
    fun cloudSecurityHelpers_validateTrustedOriginsAndExternalSchemes() {
        org.junit.Assert.assertTrue(CloudGameUrlExtractor.isTrustedOfficialOriginHost("sr.mihoyo.com"))
        org.junit.Assert.assertTrue(CloudGameUrlExtractor.isTrustedOfficialOriginHost("ys.mihoyo.com"))
        org.junit.Assert.assertTrue(CloudGameUrlExtractor.isTrustedOfficialOriginHost("mihoyo.com"))
        org.junit.Assert.assertTrue(CloudGameUrlExtractor.isTrustedOfficialOriginHost("account.hoyoverse.com"))
        org.junit.Assert.assertFalse(CloudGameUrlExtractor.isTrustedOfficialOriginHost("evil-mihoyo.com"))
        org.junit.Assert.assertFalse(CloudGameUrlExtractor.isTrustedOfficialOriginHost("mihoyo.com.evil.com"))
        org.junit.Assert.assertFalse(CloudGameUrlExtractor.isTrustedOfficialOriginHost(null))
        org.junit.Assert.assertFalse(CloudGameUrlExtractor.isTrustedOfficialOriginHost(""))

        org.junit.Assert.assertTrue(CloudGameUrlExtractor.isAllowedCloudExternalScheme("weixin://wap/pay"))
        org.junit.Assert.assertTrue(CloudGameUrlExtractor.isAllowedCloudExternalScheme("alipays://platformapi/startApp"))
        org.junit.Assert.assertFalse(CloudGameUrlExtractor.isAllowedCloudExternalScheme("file:///etc/passwd"))
        org.junit.Assert.assertFalse(CloudGameUrlExtractor.isAllowedCloudExternalScheme("javascript:alert(1)"))
        org.junit.Assert.assertFalse(CloudGameUrlExtractor.isAllowedCloudExternalScheme("intent://scan/#Intent;end"))
        org.junit.Assert.assertFalse(CloudGameUrlExtractor.isAllowedCloudExternalScheme("tel:10086"))
    }
}
