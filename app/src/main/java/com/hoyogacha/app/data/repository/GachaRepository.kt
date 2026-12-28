package com.hoyogacha.app.data.repository

import com.hoyogacha.app.data.local.GachaAccountEntity
import com.hoyogacha.app.data.local.GachaDao
import com.hoyogacha.app.data.local.GachaRecordEntity
import com.hoyogacha.app.data.remote.GachaApiClient
import com.hoyogacha.app.data.remote.GachaUrlParser
import com.hoyogacha.app.domain.UigfExportVersion
import com.hoyogacha.app.domain.UigfV4Codec
import com.hoyogacha.app.model.FetchProgress
import com.hoyogacha.app.model.GameType
import com.hoyogacha.app.model.ImportResultSummary
import com.hoyogacha.app.model.ParsedGachaUrl
import com.hoyogacha.app.model.SyncResultSummary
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

    /**
     * One-time housekeeping on startup:
     * 1) Merges any legacy separate hk4e_ugc rows into Genshin (hk4e).
     * 2) Removes demo accounts for any game that already has real user accounts.
     */
    suspend fun cleanupLegacyAndDemoData() = withContext(Dispatchers.IO) {
        try {
            dao.migrateLegacyUgcRecordsToGenshin()
            dao.deleteLegacyUgcAccounts()
        } catch (_: Exception) {
            // Safe ignore if conflicting duplicate rows already exist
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
            ?.takeUnless { it.startsWith(GachaAccountEntity.DEMO_NICKNAME_PREFIX) }
            ?.takeIf { it.isNotBlank() }
            ?: preferredNickname.trim()

        val updatedAccount = GachaAccountEntity(
            gameCode = fetchResult.game.code,
            uid = fetchResult.uid,
            region = fetchResult.region.ifBlank { existingAccount?.region.orEmpty() },
            lang = fetchResult.lang.ifBlank { existingAccount?.lang ?: "zh-cn" },
            nickname = preservedNickname,
            lastUrl = parsedUrl.originalUrl.ifBlank { existingAccount?.lastUrl.orEmpty() },
            lastSyncTime = System.currentTimeMillis(),
            timezoneOffset = GachaUrlParser.inferTimezoneOffset(fetchResult.region, parsedUrl.isOverseas)
        )

        dao.upsertAccount(updatedAccount)
        if (fetchResult.records.isNotEmpty()) {
            dao.upsertRecords(fetchResult.records)
        }

        // Automatically remove demo account for this game once real data exists
        dao.purgeDemoAccountsForGame(
            fetchResult.game.code,
            "${GachaAccountEntity.DEMO_NICKNAME_PREFIX}%"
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
    }

    suspend fun exportAccountToUigfJson(
        game: GameType,
        uid: String,
        version: UigfExportVersion = UigfExportVersion.V4_2
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val account = dao.getAccount(game.code, uid)
                ?: throw IllegalStateException("找不到指定的账号记录")
            val records = dao.getRecordsAscending(game.code, uid)
            UigfV4Codec.exportToJson(
                bundles = listOf(account to records),
                version = version
            )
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
            val bundles = accounts.map { acc ->
                acc to dao.getRecordsAscending(acc.gameCode, acc.uid)
            }
            UigfV4Codec.exportToJson(
                bundles = bundles,
                version = version
            )
        }
    }

    suspend fun importFromUigfJson(rawJson: String): Result<ImportResultSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val bundles = UigfV4Codec.importFromJson(rawJson).getOrThrow()
                var totalRecords = 0
                val affectedGames = LinkedHashSet<GameType>()
                var firstGame: GameType? = null
                var firstUid: String? = null

                for (bundle in bundles) {
                    val game = GameType.fromCode(bundle.account.gameCode)
                    affectedGames.add(game)
                    if (firstGame == null) {
                        firstGame = game
                        firstUid = bundle.account.uid
                    }
                    val existing = dao.getAccount(game.code, bundle.account.uid)
                    val preservedNickname = existing?.nickname
                        ?.takeUnless { it.startsWith(GachaAccountEntity.DEMO_NICKNAME_PREFIX) }
                        .orEmpty()
                    val mergedAccount = bundle.account.copy(
                        gameCode = game.code,
                        nickname = preservedNickname,
                        region = existing?.region.orEmpty(),
                        lastUrl = existing?.lastUrl.orEmpty()
                    )
                    dao.upsertAccount(mergedAccount)
                    if (bundle.records.isNotEmpty()) {
                        dao.upsertRecords(bundle.records.map { it.copy(gameCode = game.code) })
                        totalRecords += bundle.records.size
                    }
                }

                // Purge demo accounts for every game that received imported real data
                val demoPattern = "${GachaAccountEntity.DEMO_NICKNAME_PREFIX}%"
                for (game in affectedGames) {
                    dao.purgeDemoAccountsForGame(game.code, demoPattern)
                }

                ImportResultSummary(
                    totalAccounts = bundles.map { it.account.gameCode to it.account.uid }.distinct().size,
                    totalRecords = totalRecords,
                    affectedGames = affectedGames,
                    firstImportedGame = firstGame,
                    firstImportedUid = firstUid
                )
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
            val genshinUid = "100088888"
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
            dao.upsertRecords(
                buildDemoBannerRecords(
                    game = GameType.GENSHIN,
                    uid = genshinUid,
                    bannerCode = "301",
                    baseId = 1710000000000000000L,
                    highRankPities = listOf(76 to "芙宁娜", 78 to "刻晴", 42 to "那维莱特", 65 to "玛薇卡"),
                    tailPulls = 34,
                    midNames = listOf("班尼特", "行秋", "香菱", "菲谢尔", "西风剑", "祭礼残章"),
                    lowNames = listOf("黎明神剑", "讨龙英杰谭", "冷刃", "弹弓"),
                    highItemType = "角色",
                    midItemType = "角色",
                    lowItemType = "武器"
                ) + buildDemoBannerRecords(
                    game = GameType.GENSHIN,
                    uid = genshinUid,
                    bannerCode = "302",
                    baseId = 1710000000000100000L,
                    highRankPities = listOf(64 to "静水流涌之辉", 31 to "万世流涌大典"),
                    tailPulls = 18,
                    midNames = listOf("西风长枪", "祭礼弓", "流浪乐章"),
                    lowNames = listOf("黑缨枪", "鸦羽弓", "以理服人"),
                    highItemType = "武器",
                    midItemType = "武器",
                    lowItemType = "武器"
                ) + buildDemoBannerRecords(
                    game = GameType.GENSHIN,
                    uid = genshinUid,
                    bannerCode = "200",
                    baseId = 1710000000000200000L,
                    highRankPities = listOf(74 to "阿莫斯之弓"),
                    tailPulls = 41,
                    midNames = listOf("凯亚", "丽莎", "砂糖"),
                    lowNames = listOf("神射手之誓", "魔导绪论"),
                    highItemType = "武器",
                    midItemType = "角色",
                    lowItemType = "武器"
                ) + buildDemoBannerRecords(
                    game = GameType.GENSHIN,
                    uid = genshinUid,
                    bannerCode = "2000",
                    baseId = 1715000000000000000L,
                    highRankPities = listOf(61 to "星辉织梦套装", 44 to "幻月晨星套装"),
                    tailPulls = 22,
                    midNames = listOf("星辰披风", "夜曲礼帽", "微光发饰"),
                    lowNames = listOf("普通饰件", "基础布料"),
                    highItemType = "套装",
                    midItemType = "饰品",
                    lowItemType = "装饰"
                )
            )
        }

        // 2. Honkai: Star Rail
        if (dao.getAccountsByGameSync(GameType.STAR_RAIL.code).none { !it.isDemoAccount }) {
            val hsrUid = "100066666"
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
            dao.upsertRecords(
                buildDemoBannerRecords(
                    game = GameType.STAR_RAIL,
                    uid = hsrUid,
                    bannerCode = "11",
                    baseId = 1720000000000000000L,
                    highRankPities = listOf(75 to "黄泉", 28 to "流萤", 79 to "彦卿", 51 to "星期日"),
                    tailPulls = 26,
                    midNames = listOf("停云", "佩拉", "加拉赫", "舞！舞！舞！"),
                    lowNames = listOf("蕃息", "锋镝", "轮契"),
                    highItemType = "角色",
                    midItemType = "角色",
                    lowItemType = "光锥"
                ) + buildDemoBannerRecords(
                    game = GameType.STAR_RAIL,
                    uid = hsrUid,
                    bannerCode = "12",
                    baseId = 1720000000000100000L,
                    highRankPities = listOf(67 to "行于流逝的岸"),
                    tailPulls = 12,
                    midNames = listOf("晚安与睡颜", "记忆中的模样"),
                    lowNames = listOf("物穰", "灵钥"),
                    highItemType = "光锥",
                    midItemType = "光锥",
                    lowItemType = "光锥"
                )
            )
        }

        // 3. Zenless Zone Zero
        if (dao.getAccountsByGameSync(GameType.ZZZ.code).none { !it.isDemoAccount }) {
            val zzzUid = "100099999"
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
            dao.upsertRecords(
                buildDemoBannerRecords(
                    game = GameType.ZZZ,
                    uid = zzzUid,
                    bannerCode = "2",
                    baseId = 1730000000000000000L,
                    highRankPities = listOf(77 to "艾莲", 80 to "猫又", 36 to "星见雅"),
                    tailPulls = 45,
                    midNames = listOf("苍角", "妮可", "露西", "安比"),
                    lowNames = listOf("「月相」-望", "「湍流」-矢型", "「残响」-Ⅰ型"),
                    highItemType = "代理人",
                    midItemType = "代理人",
                    lowItemType = "音擎"
                ) + buildDemoBannerRecords(
                    game = GameType.ZZZ,
                    uid = zzzUid,
                    bannerCode = "3",
                    baseId = 1730000000000100000L,
                    highRankPities = listOf(66 to "霰落星殿"),
                    tailPulls = 14,
                    midNames = listOf("含羞恶面", "聚宝箱"),
                    lowNames = listOf("「灰烬」-钴蓝", "「电磁暴」-壹式"),
                    highItemType = "音擎",
                    midItemType = "音擎",
                    lowItemType = "音擎"
                )
            )
        }
    }

    private fun buildDemoBannerRecords(
        game: GameType,
        uid: String,
        bannerCode: String,
        baseId: Long,
        highRankPities: List<Pair<Int, String>>,
        tailPulls: Int,
        midNames: List<String>,
        lowNames: List<String>,
        highItemType: String,
        midItemType: String,
        lowItemType: String
    ): List<GachaRecordEntity> {
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val startMillis = System.currentTimeMillis() - 90L * 24 * 3600 * 1000
        val result = ArrayList<GachaRecordEntity>()
        var seq = 0

        fun addPull(name: String, itemType: String, rankType: String) {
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
                    time = timeStr,
                    name = name,
                    itemType = itemType,
                    rankType = rankType
                )
            )
        }

        for ((pity, highName) in highRankPities) {
            for (step in 1 until pity) {
                if (step % 9 == 0) {
                    addPull(midNames[(seq) % midNames.size], midItemType, game.midRankCode)
                } else {
                    addPull(lowNames[(seq) % lowNames.size], lowItemType, game.lowRankCode)
                }
            }
            addPull(highName, highItemType, game.highRankCode)
        }

        for (step in 1..tailPulls) {
            if (step % 9 == 0) {
                addPull(midNames[(seq) % midNames.size], midItemType, game.midRankCode)
            } else {
                addPull(lowNames[(seq) % lowNames.size], lowItemType, game.lowRankCode)
            }
        }

        return result
    }
}
