package com.hoyogacha.app

import com.hoyogacha.app.data.local.BoundGameRole
import com.hoyogacha.app.data.local.PassportRegion
import com.hoyogacha.app.data.remote.PassportRemoteClient
import com.hoyogacha.app.model.GameType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PassportSessionRulesTest {

    @Test
    fun cnMiyousheDirectSyncSupportsGenshinAndZzz() {
        val genshinRole = BoundGameRole(
            gameCode = GameType.GENSHIN.code,
            gameBiz = "hk4e_cn",
            gameUid = "100010001",
            nickname = "旅行者",
            region = "cn_gf01"
        )
        val hsrRole = BoundGameRole(
            gameCode = GameType.STAR_RAIL.code,
            gameBiz = "hkrpg_cn",
            gameUid = "100020002",
            nickname = "开拓者",
            region = "prod_gf_cn"
        )
        val zzzRole = BoundGameRole(
            gameCode = GameType.ZZZ.code,
            gameBiz = "nap_cn",
            gameUid = "100030003",
            nickname = "绳匠",
            region = "prod_gf_cn"
        )

        assertTrue(genshinRole.supportsDirectPassportSync(PassportRegion.CN_MIYOUSHE))
        assertFalse(hsrRole.supportsDirectPassportSync(PassportRegion.CN_MIYOUSHE))
        assertTrue(zzzRole.supportsDirectPassportSync(PassportRegion.CN_MIYOUSHE))

        // Global HoYoLAB supports all three via genAuthKeyByCookieToken
        assertTrue(genshinRole.supportsDirectPassportSync(PassportRegion.OS_HOYOLAB))
        assertTrue(hsrRole.supportsDirectPassportSync(PassportRegion.OS_HOYOLAB))
        assertTrue(zzzRole.supportsDirectPassportSync(PassportRegion.OS_HOYOLAB))

        assertEquals("hkrpg_cn_100020002", hsrRole.roleKey)
    }

    @Test
    fun ds1AndDs2FormatMatchesExpectedThreePartStructure() {
        val client = PassportRemoteClient()
        val ds1 = client.createDs1("ce8dd6509bf20296fceb94793c8c10bd").split(',')
        assertEquals(3, ds1.size)
        assertEquals(6, ds1[1].length)
        assertEquals(32, ds1[2].length)

        val ds2 = client.createDs2("JwYDpKvLj6MrMqqYU6jTKF17KNO2PXoS", "{\"a\":1}").split(',')
        assertEquals(3, ds2.size)
        assertEquals(6, ds2[1].length)
        assertEquals(32, ds2[2].length)
    }
}
