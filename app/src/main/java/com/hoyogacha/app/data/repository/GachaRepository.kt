package com.hoyogacha.app.data.repository

import com.hoyogacha.app.data.local.GachaAccountEntity
import com.hoyogacha.app.data.local.GachaDao
import com.hoyogacha.app.data.local.GachaRecordEntity
import com.hoyogacha.app.data.local.ZzzOfficialBannerSummaryEntity
import com.hoyogacha.app.data.local.ZzzOfficialSRankRecordEntity
import com.hoyogacha.app.data.remote.GachaApiClient
import com.hoyogacha.app.data.remote.GachaUrlParser
import com.hoyogacha.app.domain.UigfExportVersion
import com.hoyogacha.app.domain.UigfV4Codec
import com.hoyogacha.app.model.FetchProgress
import com.hoyogacha.app.model.GameType
import com.hoyogacha.app.model.ImportResultSummary
import com.hoyogacha.app.model.ParsedGachaUrl
import com.hoyogacha.app.model.SyncResultSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class GachaRepository(
    private val dao: GachaDao,
    private val apiClient: GachaApiClient = GachaApiClient()
) {

    fun observeAccounts(game: GameType): Flow<List<GachaAccountEntity>> =
        dao.observeAccountsByGame(game.code)

    fun observeAllAccounts(): Flow<List<GachaAccountEntity>> =
        dao.observeAllAccounts()

    fun observeRecords(game: GameType, uid: String): Flow<List<GachaRecordEntity>> =
        dao.observeRecords(game.code, uid)

    fun observeZzzOfficialBannerSummaries(uid: String): Flow<List<ZzzOfficialBannerSummaryEntity>> =
        dao.observeZzzOfficialBannerSummaries(uid)

    fun observeZzzOfficialSRankRecords(uid: String): Flow<List<ZzzOfficialSRankRecordEntity>> =
        dao.observeZzzOfficialSRankRecords(uid)

    /**
     * Saves Miyoushe ZZZ official all-time S-rank statistics into isolated tables only.
     * Never writes anything to `gacha_records`, preserving strict UIGF compliance.
     */
    suspend fun saveZzzOfficialGachaData(
        uid: String,
        region: String,
        preferredNickname: String = "",
        summaries: List<ZzzOfficialBannerSummaryEntity>,
        sRankRecords: List<ZzzOfficialSRankRecordEntity>
    ) = withContext(Dispatchers.IO) {
        val cleanUid = uid.trim()
        if (cleanUid.isBlank()) return@withContext

        val existingAccount = dao.getAccount(GameType.ZZZ.code, cleanUid)
        val preservedNickname = existingAccount?.nickname
            ?.takeUnless { existingAccount.isDemoAccount }
            ?.takeIf { it.isNotBlank() }
            ?: preferredNickname.trim()

        val updatedAccount = GachaAccountEntity(
            gameCode = GameType.ZZZ.code,
            uid = cleanUid,
            region = region.ifBlank { existingAccount?.region.orEmpty() },
            lang = existingAccount?.lang?.ifBlank { "zh-cn" } ?: "zh-cn",
            nickname = preservedNickname,
            lastUrl = "",
            lastSyncTime = System.currentTimeMillis(),
            timezoneOffset = existingAccount?.timezoneOffset ?: 8
        )

        dao.saveZzzOfficialAccountAndData(
            account = updatedAccount,
            summaries = summaries,
            records = sRankRecords,
            demoPrefix = "${GachaAccountEntity.DEMO_NICKNAME_PREFIX}%"
        )
    }

    /**
     * One-time housekeeping on startup:
     * 1) Merges any legacy separate hk4e_ugc rows into Genshin (hk4e).
     * 2) Removes demo accounts for any game that already has real user accounts.
     */
    suspend fun cleanupLegacyAndDemoData() = withContext(Dispatchers.IO) {
        try {
            if (dao.hasLegacyUgcData()) {
                dao.migrateLegacyUgcDataAtomically()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Safe ignore if legacy migration encounters an unexpected SQLite edge case
        }
        try {
            if (dao.hasStoredAccountUrls()) {
                dao.clearStoredAccountUrls()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Safe ignore on transient DB error
        }
        val demoPattern = "${GachaAccountEntity.DEMO_NICKNAME_PREFIX}%"
        for (game in GameType.entries) {
            val accounts = dao.getAccountsByGameSync(game.code)
            val hasRealAccount = accounts.any { !it.isDemoAccount }
            val hasDemoAccount = accounts.any { it.isDemoAccount }
            if (hasRealAccount && hasDemoAccount) {
                dao.purgeDemoAccountsForGame(game.code, demoPattern)
            }
        }
    }

    suspend fun syncFromUrl(
        rawUrlInput: String,
        fullSync: Boolean,
        onProgress: (FetchProgress) -> Unit
    ): Result<SyncResultSummary> = runCatching {
        val parsedUrl = GachaUrlParser.parse(rawUrlInput).getOrThrow()
        syncFromParsedUrl(
            parsedUrl = parsedUrl,
            fullSync = fullSync,
            onProgress = onProgress
        ).getOrThrow()
    }.onFailure { err ->
        if (err is CancellationException) throw err
    }

    suspend fun syncFromParsedUrl(
        parsedUrl: ParsedGachaUrl,
        fullSync: Boolean,
        preferredNickname: String = "",
        onProgress: (FetchProgress) -> Unit
    ): Result<SyncResultSummary> = runCatching {
        val fetchResult = apiClient.fetchAllBanners(
            parsedUrl = parsedUrl,
            fullSync = fullSync,
            existingIdsProvider = { gameCode, uid, bannerCode ->
                dao.getExistingIdsForBanner(gameCode, uid, bannerCode).toHashSet()
            },
            onProgress = onProgress
        )

        val beforeCount = dao.getRecordCount(fetchResult.game.code, fetchResult.uid)
        val existingAccount = dao.getAccount(fetchResult.game.code, fetchResult.uid)
        val preservedNickname = existingAccount?.nickname
            ?.takeUnless { existingAccount.isDemoAccount }
            ?.takeIf { it.isNotBlank() }
            ?: preferredNickname.trim()

        val updatedAccount = GachaAccountEntity(
            gameCode = fetchResult.game.code,
            uid = fetchResult.uid,
            region = fetchResult.region.ifBlank { existingAccount?.region.orEmpty() },
            lang = fetchResult.lang.ifBlank { existingAccount?.lang ?: "zh-cn" },
            nickname = preservedNickname,
            lastUrl = "",
            lastSyncTime = System.currentTimeMillis(),
            timezoneOffset = GachaUrlParser.inferTimezoneOffset(fetchResult.region, parsedUrl.isOverseas)
        )

        dao.saveSyncBatch(
            account = updatedAccount,
            records = fetchResult.records,
            demoPrefix = "${GachaAccountEntity.DEMO_NICKNAME_PREFIX}%"
        )

        val afterCount = dao.getRecordCount(fetchResult.game.code, fetchResult.uid)
        SyncResultSummary(
            game = fetchResult.game,
            uid = fetchResult.uid,
            region = updatedAccount.region,
            fetchedCount = fetchResult.records.size,
            newlyAddedCount = (afterCount - beforeCount).coerceAtLeast(0),
            totalStoredCount = afterCount
        )
    }.onFailure { err ->
        if (err is CancellationException) throw err
    }

    suspend fun exportAccountToUigfJson(
        game: GameType,
        uid: String,
        version: UigfExportVersion = UigfExportVersion.V4_2
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val account = dao.getAccount(game.code, uid)
                ?: throw IllegalStateException("找不到指定的账号记录")
            // Strictly read only standard detailed records from `gacha_records` (never ZZZ official S-only tables)
            val records = dao.getRecordsAscending(game.code, uid)
            if (records.isEmpty()) {
                throw IllegalStateException("当前账号暂无符合 UIGF 规范的详细抽卡记录（米游社开服 S 级历史不含 A/B 级明细，不参与 UIGF 导出）")
            }
            UigfV4Codec.exportToJson(
                bundles = listOf(account to records),
                version = version
            )
        }.onFailure { err ->
            if (err is CancellationException) throw err
        }
    }

    suspend fun exportAllAccountsToUigfJson(
        version: UigfExportVersion = UigfExportVersion.V4_2
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val accounts = dao.getAllAccountsSync().filterNot { it.isDemoAccount }
                .ifEmpty { dao.getAllAccountsSync() }
            if (accounts.isEmpty()) {
                throw IllegalStateException("本地暂无可导出的抽卡记录")
            }
            // Strictly read only standard detailed records from `gacha_records`
            val bundles = accounts.mapNotNull { acc ->
                val records = dao.getRecordsAscending(acc.gameCode, acc.uid)
                if (records.isEmpty()) null else acc to records
            }
            if (bundles.isEmpty()) {
                throw IllegalStateException("本地暂无符合 UIGF 规范的详细抽卡记录可导出")
            }
            UigfV4Codec.exportToJson(
                bundles = bundles,
                version = version
            )
        }.onFailure { err ->
            if (err is CancellationException) throw err
        }
    }

    suspend fun importFromUigfJson(rawJson: String): Result<ImportResultSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val bundles = UigfV4Codec.importFromJson(rawJson).getOrThrow()
                val affectedGames = LinkedHashSet<GameType>()
                var firstGame: GameType? = null
                var firstUid: String? = null
                val mergedAccounts = ArrayList<GachaAccountEntity>(bundles.size)
                val normalizedRecords = ArrayList<GachaRecordEntity>()

                for (bundle in bundles) {
                    val game = GameType.fromCode(bundle.account.gameCode)
                    affectedGames.add(game)
                    if (firstGame == null) {
                        firstGame = game
                        firstUid = bundle.account.uid
                    }
                    val existing = dao.getAccount(game.code, bundle.account.uid)
                    val preservedNickname = existing?.nickname
                        ?.takeUnless { existing.isDemoAccount }
                        .orEmpty()
                    val mergedAccount = bundle.account.copy(
                        gameCode = game.code,
                        nickname = preservedNickname,
                        region = existing?.region.orEmpty(),
                        lastUrl = ""
                    )
                    mergedAccounts.add(mergedAccount)
                    if (bundle.records.isNotEmpty()) {
                        bundle.records.mapTo(normalizedRecords) { it.copy(gameCode = game.code) }
                    }
                }

                dao.saveImportedBatch(
                    accounts = mergedAccounts,
                    records = normalizedRecords,
                    affectedGameCodes = affectedGames.mapTo(LinkedHashSet()) { it.code },
                    demoPrefix = "${GachaAccountEntity.DEMO_NICKNAME_PREFIX}%"
                )

                ImportResultSummary(
                    totalAccounts = bundles.map { it.account.gameCode to it.account.uid }.distinct().size,
                    totalRecords = normalizedRecords.size,
                    affectedGames = affectedGames,
                    firstImportedGame = firstGame,
                    firstImportedUid = firstUid
                )
            }.onFailure { err ->
                if (err is CancellationException) throw err
            }
        }

    suspend fun updateAccountNickname(game: GameType, uid: String, nickname: String) {
        dao.updateAccountNickname(game.code, uid, nickname.trim())
    }

    suspend fun deleteAccount(game: GameType, uid: String) {
        dao.deleteAccountAndRecords(game.code, uid)
    }

    /**
     * Inserts sample data only for games that do NOT yet have any real user account.
     */
    suspend fun loadDemoData(): Unit = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()

        // 1. Genshin Impact (including 千星奇域 inside Genshin)
        if (dao.getAccountsByGameSync(GameType.GENSHIN.code).none { !it.isDemoAccount }) {
            val genshinUid = GachaAccountEntity.DEMO_GENSHIN_UID
            dao.upsertAccount(
                GachaAccountEntity(
                    gameCode = GameType.GENSHIN.code,
                    uid = genshinUid,
                    region = "cn_gf01",
                    lang = "zh-cn",
                    nickname = "演示账号·旅行者",
                    lastSyncTime = now
                )
            )
            dao.upsertRecords(buildDemoRecordsForGame(GameType.GENSHIN, genshinUid, now))
        }

        // 2. Honkai: Star Rail
        if (dao.getAccountsByGameSync(GameType.STAR_RAIL.code).none { !it.isDemoAccount }) {
            val hsrUid = GachaAccountEntity.DEMO_HSR_UID
            dao.upsertAccount(
                GachaAccountEntity(
                    gameCode = GameType.STAR_RAIL.code,
                    uid = hsrUid,
                    region = "prod_gf_cn",
                    lang = "zh-cn",
                    nickname = "演示账号·开拓者",
                    lastSyncTime = now
                )
            )
            dao.upsertRecords(buildDemoRecordsForGame(GameType.STAR_RAIL, hsrUid, now))
        }

        // 3. Zenless Zone Zero
        if (dao.getAccountsByGameSync(GameType.ZZZ.code).none { !it.isDemoAccount }) {
            val zzzUid = GachaAccountEntity.DEMO_ZZZ_UID
            dao.upsertAccount(
                GachaAccountEntity(
                    gameCode = GameType.ZZZ.code,
                    uid = zzzUid,
                    region = "prod_gf_cn",
                    lang = "zh-cn",
                    nickname = "演示账号·绳匠",
                    lastSyncTime = now
                )
            )
            dao.upsertRecords(buildDemoRecordsForGame(GameType.ZZZ, zzzUid, now))
        }
    }

    private data class DemoPoolItem(
        val name: String,
        val itemId: String,
        val itemType: String
    )

    companion object {
        internal fun buildDemoRecordsForGame(
            game: GameType,
            uid: String,
            nowMillis: Long = System.currentTimeMillis()
        ): List<GachaRecordEntity> = when (game) {
            GameType.GENSHIN -> buildDemoBannerRecords(
                game = GameType.GENSHIN,
                uid = uid,
                bannerCode = "301",
                baseId = 1710000000000000000L,
                nowMillis = nowMillis,
                highRankPities = listOf(
                    76 to DemoPoolItem("芙宁娜", "10000089", "角色"),
                    78 to DemoPoolItem("刻晴", "10000042", "角色"),
                    42 to DemoPoolItem("那维莱特", "10000087", "角色"),
                    65 to DemoPoolItem("玛薇卡", "10000106", "角色")
                ),
                tailPulls = 34,
                midItems = listOf(
                    DemoPoolItem("班尼特", "10000032", "角色"),
                    DemoPoolItem("行秋", "10000025", "角色"),
                    DemoPoolItem("香菱", "10000023", "角色"),
                    DemoPoolItem("菲谢尔", "10000031", "角色"),
                    DemoPoolItem("西风剑", "11401", "武器"),
                    DemoPoolItem("祭礼残章", "14403", "武器")
                ),
                lowItems = listOf(
                    DemoPoolItem("黎明神剑", "11302", "武器"),
                    DemoPoolItem("讨龙英杰谭", "14302", "武器"),
                    DemoPoolItem("冷刃", "11301", "武器"),
                    DemoPoolItem("弹弓", "15304", "武器")
                )
            ) + buildDemoBannerRecords(
                game = GameType.GENSHIN,
                uid = uid,
                bannerCode = "302",
                baseId = 1710000000000100000L,
                nowMillis = nowMillis,
                highRankPities = listOf(
                    64 to DemoPoolItem("静水流涌之辉", "11513", "武器"),
                    31 to DemoPoolItem("万世流涌大典", "14514", "武器")
                ),
                tailPulls = 18,
                midItems = listOf(
                    DemoPoolItem("西风长枪", "13407", "武器"),
                    DemoPoolItem("祭礼弓", "15403", "武器"),
                    DemoPoolItem("流浪乐章", "14402", "武器")
                ),
                lowItems = listOf(
                    DemoPoolItem("黑缨枪", "13303", "武器"),
                    DemoPoolItem("鸦羽弓", "15301", "武器"),
                    DemoPoolItem("以理服人", "12305", "武器")
                )
            ) + buildDemoBannerRecords(
                game = GameType.GENSHIN,
                uid = uid,
                bannerCode = "200",
                baseId = 1710000000000200000L,
                nowMillis = nowMillis,
                highRankPities = listOf(
                    74 to DemoPoolItem("阿莫斯之弓", "15502", "武器")
                ),
                tailPulls = 41,
                midItems = listOf(
                    DemoPoolItem("凯亚", "10000015", "角色"),
                    DemoPoolItem("丽莎", "10000006", "角色"),
                    DemoPoolItem("砂糖", "10000043", "角色")
                ),
                lowItems = listOf(
                    DemoPoolItem("神射手之誓", "15302", "武器"),
                    DemoPoolItem("魔导绪论", "14301", "武器")
                )
            ) + buildDemoBannerRecords(
                game = GameType.GENSHIN,
                uid = uid,
                bannerCode = "2000",
                baseId = 1715000000000000000L,
                nowMillis = nowMillis,
                highRankPities = listOf(
                    61 to DemoPoolItem("星辉织梦套装", "", "套装"),
                    44 to DemoPoolItem("幻月晨星套装", "", "套装")
                ),
                tailPulls = 22,
                midItems = listOf(
                    DemoPoolItem("星辰披风", "", "饰品"),
                    DemoPoolItem("夜曲礼帽", "", "饰品"),
                    DemoPoolItem("微光发饰", "", "饰品")
                ),
                lowItems = listOf(
                    DemoPoolItem("普通饰件", "", "装饰"),
                    DemoPoolItem("基础布料", "", "装饰")
                )
            )

            GameType.STAR_RAIL -> buildDemoBannerRecords(
                game = GameType.STAR_RAIL,
                uid = uid,
                bannerCode = "11",
                baseId = 1720000000000000000L,
                nowMillis = nowMillis,
                highRankPities = listOf(
                    75 to DemoPoolItem("黄泉", "1308", "角色"),
                    28 to DemoPoolItem("流萤", "1310", "角色"),
                    79 to DemoPoolItem("彦卿", "1209", "角色"),
                    51 to DemoPoolItem("星期日", "1313", "角色")
                ),
                tailPulls = 26,
                midItems = listOf(
                    DemoPoolItem("停云", "1202", "角色"),
                    DemoPoolItem("佩拉", "1106", "角色"),
                    DemoPoolItem("加拉赫", "1301", "角色"),
                    DemoPoolItem("舞！舞！舞！", "21018", "光锥")
                ),
                lowItems = listOf(
                    DemoPoolItem("蕃息", "20015", "光锥"),
                    DemoPoolItem("锋镝", "20000", "光锥"),
                    DemoPoolItem("轮契", "20012", "光锥")
                )
            ) + buildDemoBannerRecords(
                game = GameType.STAR_RAIL,
                uid = uid,
                bannerCode = "12",
                baseId = 1720000000000100000L,
                nowMillis = nowMillis,
                highRankPities = listOf(
                    67 to DemoPoolItem("行于流逝的岸", "23024", "光锥")
                ),
                tailPulls = 12,
                midItems = listOf(
                    DemoPoolItem("晚安与睡颜", "21001", "光锥"),
                    DemoPoolItem("记忆中的模样", "21004", "光锥")
                ),
                lowItems = listOf(
                    DemoPoolItem("物穰", "20001", "光锥"),
                    DemoPoolItem("灵钥", "20013", "光锥")
                )
            )

            GameType.ZZZ -> buildDemoBannerRecords(
                game = GameType.ZZZ,
                uid = uid,
                bannerCode = "2",
                baseId = 1730000000000000000L,
                nowMillis = nowMillis,
                highRankPities = listOf(
                    77 to DemoPoolItem("艾莲", "1191", "代理人"),
                    80 to DemoPoolItem("猫又", "1021", "代理人"),
                    36 to DemoPoolItem("星见雅", "1091", "代理人")
                ),
                tailPulls = 45,
                midItems = listOf(
                    DemoPoolItem("苍角", "1131", "代理人"),
                    DemoPoolItem("妮可", "1031", "代理人"),
                    DemoPoolItem("露西", "1151", "代理人"),
                    DemoPoolItem("安比", "1011", "代理人")
                ),
                lowItems = listOf(
                    DemoPoolItem("「月相」-望", "12001", "音擎"),
                    DemoPoolItem("「湍流」-矢型", "12008", "音擎"),
                    DemoPoolItem("「残响」-Ⅰ型", "12004", "音擎")
                )
            ) + buildDemoBannerRecords(
                game = GameType.ZZZ,
                uid = uid,
                bannerCode = "3",
                baseId = 1730000000000100000L,
                nowMillis = nowMillis,
                highRankPities = listOf(
                    66 to DemoPoolItem("霰落星殿", "14109", "音擎")
                ),
                tailPulls = 14,
                midItems = listOf(
                    DemoPoolItem("含羞恶面", "13113", "音擎"),
                    DemoPoolItem("聚宝箱", "13103", "音擎")
                ),
                lowItems = listOf(
                    DemoPoolItem("「灰烬」-钴蓝", "12015", "音擎"),
                    DemoPoolItem("「电磁暴」-壹式", "12010", "音擎")
                )
            )
        }

        private fun buildDemoBannerRecords(
            game: GameType,
            uid: String,
            bannerCode: String,
            baseId: Long,
            nowMillis: Long,
            highRankPities: List<Pair<Int, DemoPoolItem>>,
            tailPulls: Int,
            midItems: List<DemoPoolItem>,
            lowItems: List<DemoPoolItem>
        ): List<GachaRecordEntity> {
            val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
            val startMillis = nowMillis - 90L * 24 * 3600 * 1000
            val result = ArrayList<GachaRecordEntity>()
            var seq = 0

            fun addPull(item: DemoPoolItem, rankType: String) {
                seq += 1
                val id = (baseId + seq).toString()
                val timeStr = formatter.format(Date(startMillis + seq * 7200_000L))
                result.add(
                    GachaRecordEntity(
                        id = id,
                        gameCode = game.code,
                        uid = uid,
                        gachaType = bannerCode,
                        uigfGachaType = game.normalizeBannerType(bannerCode),
                        itemId = item.itemId,
                        time = timeStr,
                        name = item.name,
                        itemType = item.itemType,
                        rankType = rankType
                    )
                )
            }

            for ((pity, highItem) in highRankPities) {
                for (step in 1 until pity) {
                    if (step % 9 == 0) {
                        addPull(midItems[seq % midItems.size], game.midRankCode)
                    } else {
                        addPull(lowItems[seq % lowItems.size], game.lowRankCode)
                    }
                }
                addPull(highItem, game.highRankCode)
            }

            for (step in 1..tailPulls) {
                if (step % 9 == 0) {
                    addPull(midItems[seq % midItems.size], game.midRankCode)
                } else {
                    addPull(lowItems[seq % lowItems.size], game.lowRankCode)
                }
            }

            return result
        }
    }
}
