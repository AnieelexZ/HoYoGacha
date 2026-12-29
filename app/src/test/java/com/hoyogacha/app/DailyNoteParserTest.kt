package com.hoyogacha.app

import com.hoyogacha.app.data.remote.DailyNoteRemoteClient
import com.hoyogacha.app.data.remote.PassportRemoteClient
import com.hoyogacha.app.model.DailyNoteItemTone
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class DailyNoteParserTest {

    private val json = Json { ignoreUnknownKeys = true }
    private val shanghaiZone = ZoneId.of("Asia/Shanghai")
    // 2026-12-29 10:00:00 +08:00
    private val fixedNowMillis = Instant.parse("2026-12-29T02:00:00Z").toEpochMilli()

    @Test
    fun createGameRecordDs2_matchesExpectedFormatAndSortsQueryParams() {
        val client = PassportRemoteClient()
        val salt = PassportRemoteClient.CN_X4_SALT
        val urlA = "https://api-takumi-record.mihoyo.com/game_record/app/genshin/api/dailyNote?server=cn_gf01&role_id=100000001"
        val urlB = "https://api-takumi-record.mihoyo.com/game_record/app/genshin/api/dailyNote?role_id=100000001&server=cn_gf01"

        val dsA = client.createGameRecordDs2(salt = salt, url = urlA, timestampSeconds = 1_700_000_000L, randomInt = 123456)
        val dsB = client.createGameRecordDs2(salt = salt, url = urlB, timestampSeconds = 1_700_000_000L, randomInt = 123456)

        assertEquals(dsA, dsB)
        val parts = dsA.split(",")
        assertEquals(3, parts.size)
        assertEquals("1700000000", parts[0])
        val randomPart = parts[1].toInt()
        assertTrue(randomPart in 100000..200000)
        assertEquals(32, parts[2].length)
    }

    @Test
    fun parseGenshinDailyNote_parsesCoreMetricsAndWeekActiveProgress() {
        val payload = json.parseToJsonElement(
            """
            {
              "current_resin": 140,
              "max_resin": 200,
              "resin_recovery_time": "28800",
              "finished_task_num": 4,
              "total_task_num": 4,
              "is_extra_task_reward_received": true,
              "remain_resin_discount_num": 2,
              "resin_discount_num_limit": 3,
              "current_expedition_num": 5,
              "max_expedition_num": 5,
              "expeditions": [
                {"status": "Finished"},
                {"status": "Finished"},
                {"status": "Finished"},
                {"status": "Finished"},
                {"status": "Finished"}
              ],
              "current_home_coin": 2400,
              "max_home_coin": 2400,
              "transformer": {
                "obtained": true,
                "recovery_time": {"Day": 0, "Hour": 0, "Minute": 0, "Second": 0, "reached": true}
              },
              "week_active_progress": {
                "unlock": true,
                "is_active_period": true,
                "period_progress_current": 3,
                "period_progress_total": 8,
                "progress_current": 5,
                "progress_total": 5
              }
            }
            """.trimIndent()
        ).jsonObject

        val note = DailyNoteRemoteClient.parseGenshinDailyNote(
            data = payload,
            uid = "100000001",
            nowMillis = fixedNowMillis,
            zoneId = shanghaiZone
        )

        assertEquals("原粹树脂", note.staminaLabel)
        assertEquals(140, note.currentStamina)
        assertEquals(200, note.maxStamina)
        assertFalse(note.isStaminaFull)
        assertEquals("今天 18:00 回满", note.recoveryText)

        val exp = note.metrics.first { it.label == "探索派遣" }
        assertEquals("5/5", exp.value)
        assertEquals("可领取", exp.subValue)
        assertEquals(DailyNoteItemTone.POSITIVE, exp.tone)

        val coin = note.metrics.first { it.label == "洞天财瓮" }
        assertEquals("2400/2400", coin.value)
        assertEquals(DailyNoteItemTone.WARNING, coin.tone)

        val task = note.metrics.first { it.label == "每日委托" }
        assertEquals("4/4", task.value)
        assertEquals("已领奖", task.subValue)
        assertEquals(DailyNoteItemTone.POSITIVE, task.tone)

        val weekly = note.metrics.first { it.label == "砺行修远" }
        assertEquals("本期 3/8", weekly.value)
        assertEquals("本周 5/5", weekly.subValue)
        assertEquals(DailyNoteItemTone.POSITIVE, weekly.tone)

        assertTrue(note.metrics.none { it.label == "参量质变仪" })
    }

    @Test
    fun parseStarRailDailyNote_handlesAcceptedEpeditionTypoAndPeriodScoreFallback() {
        val payload = json.parseToJsonElement(
            """
            {
              "current_stamina": 80,
              "max_stamina": 300,
              "stamina_recover_time": 75480,
              "current_reserve_stamina": 1301,
              "current_train_score": 500,
              "max_train_score": 500,
              "weekly_cocoon_cnt": 3,
              "weekly_cocoon_limit": 3,
              "period_score": 0,
              "period_max_score": 0,
              "rogue_tourn_weekly_cur": 6000,
              "rogue_tourn_weekly_max": 18000,
              "accepted_epedition_num": 4,
              "total_expedition_num": 4,
              "expeditions": [
                {"status": "Finished"},
                {"status": "Finished"},
                {"status": "Ongoing"},
                {"status": "Ongoing"}
              ]
            }
            """.trimIndent()
        ).jsonObject

        val note = DailyNoteRemoteClient.parseStarRailDailyNote(
            data = payload,
            uid = "100000002",
            nowMillis = fixedNowMillis,
            zoneId = shanghaiZone
        )

        assertEquals("开拓力", note.staminaLabel)
        assertEquals(80, note.currentStamina)
        assertEquals(300, note.maxStamina)
        assertEquals("后备开拓力", note.secondaryStaminaLabel)
        assertEquals("1301", note.secondaryStaminaValue)
        assertEquals("明天 06:58 回满", note.recoveryText)

        assertEquals("500/500", note.metrics.first { it.label == "每日实训" }.value)
        assertEquals(DailyNoteItemTone.POSITIVE, note.metrics.first { it.label == "每日实训" }.tone)
        assertEquals("3/3", note.metrics.first { it.label == "历战余响剩余" }.value)
        assertEquals("6000/18000", note.metrics.first { it.label == "周期积分" }.value)

        val exp = note.metrics.first { it.label == "委托派遣" }
        assertEquals("2/4", exp.value)
        assertEquals("进行中", exp.subValue)
        assertEquals(DailyNoteItemTone.NORMAL, exp.tone)
    }

    @Test
    fun parseZzzDailyNote_parsesTempleRunningAndAutoWork() {
        val payload = json.parseToJsonElement(
            """
            {
              "energy": {
                "progress": {"current": 120, "max": 240},
                "restore": 43200,
                "day_type": 2,
                "hour": 6,
                "minute": 30
              },
              "vitality": {"current": 400, "max": 400},
              "card_sign": "CardSignNo",
              "vhs_sale": {"sale_state": "SaleStateDone"},
              "bounty_commission": {"num": 2, "total": 4},
              "weekly_task": {"cur_point": 1300, "max_point": 1300},
              "temple_running": {
                "current_currency": 3200,
                "weekly_currency_max": 5000,
                "auto_work": {
                  "is_auto_work_running": true,
                  "auto_work_ended": false
                }
              }
            }
            """.trimIndent()
        ).jsonObject

        val note = DailyNoteRemoteClient.parseZzzDailyNote(
            data = payload,
            uid = "100000003",
            nowMillis = fixedNowMillis,
            zoneId = shanghaiZone
        )

        assertEquals("电量", note.staminaLabel)
        assertEquals(120, note.currentStamina)
        assertEquals(240, note.maxStamina)
        assertFalse(note.isStaminaFull)
        assertEquals("明天 06:30 回满", note.recoveryText)

        assertEquals("400/400", note.metrics.first { it.label == "今日活跃度" }.value)
        assertEquals("未完成", note.metrics.first { it.label == "刮刮卡 / 占卜" }.value)
        assertEquals("待结算", note.metrics.first { it.label == "录像店经营" }.value)
        assertEquals("2/4", note.metrics.first { it.label == "悬赏委托" }.value)
        assertEquals("1300/1300", note.metrics.first { it.label == "丽都周纪" }.value)
        assertEquals("3200/5000", note.metrics.first { it.label == "百通宝" }.value)
        assertEquals("托管中", note.metrics.first { it.label == "随便观托管" }.value)
        assertEquals(DailyNoteItemTone.POSITIVE, note.metrics.first { it.label == "随便观托管" }.tone)
    }

    @Test
    fun formatRecoverySummary_coversFullTodayTomorrowAndZzzDayType() {
        assertEquals(
            "已全部恢复",
            DailyNoteRemoteClient.formatRecoverySummary(
                remainSeconds = 0L,
                nowMillis = fixedNowMillis,
                zoneId = shanghaiZone
            )
        )
        assertEquals(
            "今天 15:30 回满",
            DailyNoteRemoteClient.formatRecoverySummary(
                remainSeconds = 5L * 3600L + 30L * 60L,
                nowMillis = fixedNowMillis,
                zoneId = shanghaiZone
            )
        )
        assertEquals(
            "明天 02:00 回满",
            DailyNoteRemoteClient.formatRecoverySummary(
                remainSeconds = 16L * 3600L,
                nowMillis = fixedNowMillis,
                zoneId = shanghaiZone
            )
        )
        assertEquals(
            "明天 08:05 回满",
            DailyNoteRemoteClient.formatRecoverySummary(
                remainSeconds = 0L,
                nowMillis = fixedNowMillis,
                dayType = 2,
                hour = 8,
                minute = 5,
                zoneId = shanghaiZone
            )
        )
    }

    @Test
    fun riskVerifyRetcodesAndErrorMapping_handles10035And1034() {
        assertTrue(DailyNoteRemoteClient.isRiskVerifyRetcode(10035))
        assertTrue(DailyNoteRemoteClient.isRiskVerifyRetcode(1034))
        assertTrue(DailyNoteRemoteClient.isRiskVerifyRetcode(10041))
        assertTrue(DailyNoteRemoteClient.isRiskVerifyRetcode(5003))
        assertFalse(DailyNoteRemoteClient.isRiskVerifyRetcode(0))

        val message = DailyNoteRemoteClient.mapErrorMessage(10035, "verify")
        assertTrue(message.contains("10035"))
        assertTrue(message.contains("安全验证"))
    }
}
