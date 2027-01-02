package com.hoyogacha.app.domain

import com.hoyogacha.app.data.local.GachaRecordEntity
import com.hoyogacha.app.data.local.ZzzOfficialBannerSummaryEntity
import com.hoyogacha.app.data.local.ZzzOfficialSRankRecordEntity
import com.hoyogacha.app.model.AccountOverviewStats
import com.hoyogacha.app.model.BannerConfig
import com.hoyogacha.app.model.BannerStats
import com.hoyogacha.app.model.GameType
import com.hoyogacha.app.model.HighRankPull
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.abs

data class ZzzMergedAnalyticsResult(
    val overviewStats: AccountOverviewStats,
    val supplementarySRankRecords: List<ZzzOfficialSRankRecordEntity>
)

object GachaStatisticsCalculator {

    private val UTC_PLUS_8 = ZoneOffset.ofHours(8)
    private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    private val CHRONOLOGICAL_COMPARATOR = compareBy<GachaRecordEntity>(
        { it.id.length },
        { it.id },
        { it.time }
    )

    private data class DetailedSRankEntry(
        val detailIndex: Int,
        val detailPityUsed: Int,
        val epochSec: Long?,
        val record: GachaRecordEntity
    )

    private data class MergedSRankCandidate(
        val recordId: String,
        val itemId: String,
        val name: String,
        val itemType: String,
        val time: String,
        val epochSec: Long,
        val pityUsed: Int,
        val officialIsUp: Boolean?,
        val isOfficialHistoryOnly: Boolean,
        val officialIconUrl: String?,
        val officialSort: Int?,
        val detailIndex: Int?
    )

    fun calculate(
        game: GameType,
        records: List<GachaRecordEntity>
    ): AccountOverviewStats {
        if (records.isEmpty()) {
            return AccountOverviewStats.EMPTY
        }

        val grouped = records.groupBy { record ->
            val rawType = record.uigfGachaType.ifBlank { record.gachaType }
            game.normalizeBannerType(rawType)
        }

        val knownCodes = game.banners.map { it.code }.toSet()
        val extraBannerConfigs = grouped.keys
            .filterNot { it in knownCodes }
            .sorted()
            .map { unknownCode ->
                BannerConfig(
                    code = unknownCode,
                    name = "其他卡池 ($unknownCode)",
                    maxPity = 90,
                    softPity = 74,
                    tracksFiftyFifty = false,
                    isEventBanner = false
                )
            }

        val allBanners = game.banners + extraBannerConfigs
        val bannerStatsList = allBanners.mapNotNull { banner ->
            val bannerRecords = grouped[banner.code].orEmpty()
            if (bannerRecords.isEmpty() && banner.code !in knownCodes) {
                null
            } else {
                calculateBanner(game, banner, bannerRecords)
            }
        }

        return assembleAccountOverview(
            bannerStatsList = bannerStatsList,
            detailedRecordsCount = records.size
        )
    }

    /**
     * Merges local detailed `gacha_records` (UIGF-compliant) with isolated Miyoushe ZZZ
     * all-time S-rank statistics for display in ZZZ Overview (Analytics & Details).
     * Never mutates or writes back to `gacha_records`.
     */
    fun calculateZzzMerged(
        detailedRecords: List<GachaRecordEntity>,
        officialSummaries: List<ZzzOfficialBannerSummaryEntity>,
        officialSRecords: List<ZzzOfficialSRankRecordEntity>
    ): ZzzMergedAnalyticsResult {
        if (officialSummaries.isEmpty() && officialSRecords.isEmpty()) {
            return ZzzMergedAnalyticsResult(
                overviewStats = calculate(GameType.ZZZ, detailedRecords),
                supplementarySRankRecords = emptyList()
            )
        }
        if (detailedRecords.isEmpty() && officialSummaries.all { it.totalCount <= 0 } && officialSRecords.isEmpty()) {
            return ZzzMergedAnalyticsResult(
                overviewStats = AccountOverviewStats.EMPTY,
                supplementarySRankRecords = emptyList()
            )
        }

        val game = GameType.ZZZ
        val detailedByBanner = detailedRecords.groupBy { record ->
            val rawType = record.uigfGachaType.ifBlank { record.gachaType }
            game.normalizeBannerType(rawType)
        }
        val summaryByBanner = officialSummaries.associateBy { game.normalizeBannerType(it.bannerCode) }
        val officialSByBanner = officialSRecords.groupBy { game.normalizeBannerType(it.bannerCode) }

        val knownCodes = game.banners.map { it.code }.toSet()
        val allPresentCodes = (detailedByBanner.keys + summaryByBanner.keys + officialSByBanner.keys)
        val extraBannerConfigs = allPresentCodes
            .filterNot { it in knownCodes }
            .sorted()
            .map { unknownCode ->
                BannerConfig(
                    code = unknownCode,
                    name = "其他卡池 ($unknownCode)",
                    maxPity = 90,
                    softPity = 74,
                    tracksFiftyFifty = false,
                    isEventBanner = false
                )
            }

        val allBanners = game.banners + extraBannerConfigs
        val bannerStatsList = ArrayList<BannerStats>(allBanners.size)
        val supplementarySRanks = ArrayList<ZzzOfficialSRankRecordEntity>()

        for (banner in allBanners) {
            val detailList = detailedByBanner[banner.code].orEmpty()
            val summary = summaryByBanner[banner.code]
            val officialSList = officialSByBanner[banner.code].orEmpty()

            if (detailList.isEmpty() && summary == null && officialSList.isEmpty() && banner.code !in knownCodes) {
                continue
            }

            val (bannerStats, bannerSupplements) = mergeZzzBanner(
                banner = banner,
                detailedRecords = detailList,
                officialSummary = summary,
                officialSRecords = officialSList
            )
            bannerStatsList.add(bannerStats)
            supplementarySRanks.addAll(bannerSupplements)
        }

        val overview = assembleAccountOverview(
            bannerStatsList = bannerStatsList,
            detailedRecordsCount = detailedRecords.size
        )
        return ZzzMergedAnalyticsResult(
            overviewStats = overview,
            supplementarySRankRecords = supplementarySRanks
        )
    }

    private fun assembleAccountOverview(
        bannerStatsList: List<BannerStats>,
        detailedRecordsCount: Int
    ): AccountOverviewStats {
        val totalPulls = bannerStatsList.sumOf { it.totalPulls }
        val totalHighRank = bannerStatsList.sumOf { it.highRankCount }
        val totalMidRank = bannerStatsList.sumOf { it.midRankCount }
        val totalLowRank = bannerStatsList.sumOf { it.lowRankCount }
        val totalUnknownNonHigh = bannerStatsList.sumOf { it.unknownNonHighCount }
        val hasOfficialSupplement = bannerStatsList.any { it.hasOfficialHistorySupplement }

        val totalSpentOnHighRank = bannerStatsList.sumOf { stats ->
            stats.highRankHistory.sumOf { it.pityUsed }
        }
        val overallAvg = if (totalHighRank > 0) {
            totalSpentOnHighRank.toFloat() / totalHighRank.toFloat()
        } else {
            0f
        }

        val totalWins = bannerStatsList.sumOf { it.fiftyFiftyWins }
        val totalLosses = bannerStatsList.sumOf { it.fiftyFiftyLosses }
        val totalFiftyFifty = totalWins + totalLosses
        val overallWinRate = if (totalFiftyFifty > 0) {
            totalWins.toFloat() / totalFiftyFifty.toFloat()
        } else {
            null
        }

        return AccountOverviewStats(
            totalPulls = totalPulls,
            totalHighRank = totalHighRank,
            totalMidRank = totalMidRank,
            totalLowRank = totalLowRank,
            overallAveragePulls = overallAvg,
            overallFiftyFiftyWinRate = overallWinRate,
            fiftyFiftyWins = totalWins,
            fiftyFiftyLosses = totalLosses,
            bannerStats = bannerStatsList,
            totalUnknownNonHigh = totalUnknownNonHigh,
            hasOfficialHistorySupplement = hasOfficialSupplement,
            detailedRecordsCount = detailedRecordsCount
        )
    }

    private fun mergeZzzBanner(
        banner: BannerConfig,
        detailedRecords: List<GachaRecordEntity>,
        officialSummary: ZzzOfficialBannerSummaryEntity?,
        officialSRecords: List<ZzzOfficialSRankRecordEntity>
    ): Pair<BannerStats, List<ZzzOfficialSRankRecordEntity>> {
        if (officialSummary == null && officialSRecords.isEmpty()) {
            return calculateBanner(GameType.ZZZ, banner, detailedRecords) to emptyList()
        }

        val game = GameType.ZZZ
        val sortedDetailed = detailedRecords.sortedWith(CHRONOLOGICAL_COMPARATOR)
        val officialSorted = officialSRecords.sortedWith(
            compareBy<ZzzOfficialSRankRecordEntity>({ it.sort }, { it.recordTimeSec }, { it.itemId })
        )

        var detailCurrentHighPity = 0
        var detailCurrentMidPity = 0
        var detailMidCount = 0
        var detailLowCount = 0
        val detailedSRanks = ArrayList<DetailedSRankEntry>()

        sortedDetailed.forEachIndexed { idx, rec ->
            detailCurrentHighPity += 1
            detailCurrentMidPity += 1
            when {
                game.isHighRank(rec.rankType) -> {
                    detailedSRanks.add(
                        DetailedSRankEntry(
                            detailIndex = idx,
                            detailPityUsed = detailCurrentHighPity,
                            epochSec = parseTimeToEpochSecUtc8(rec.time),
                            record = rec
                        )
                    )
                    detailCurrentHighPity = 0
                    detailCurrentMidPity = 0
                }
                game.isMidRank(rec.rankType) -> {
                    detailMidCount += 1
                    detailCurrentMidPity = 0
                }
                else -> {
                    detailLowCount += 1
                }
            }
        }

        // Two-pass greedy 1-to-1 matching between detailed S-rank pulls and official S-rank pulls
        val usedOfficial = BooleanArray(officialSorted.size)
        val matchedOfficialByDetailIdx = HashMap<Int, ZzzOfficialSRankRecordEntity>()

        // Pass 1: exact second + item match
        for (detail in detailedSRanks) {
            val detailSec = detail.epochSec ?: continue
            val matchIdx = officialSorted.indices.firstOrNull { offIdx ->
                !usedOfficial[offIdx] &&
                    officialSorted[offIdx].recordTimeSec > 0L &&
                    officialSorted[offIdx].recordTimeSec == detailSec &&
                    isSameZzzItem(detail.record, officialSorted[offIdx])
            }
            if (matchIdx != null) {
                usedOfficial[matchIdx] = true
                matchedOfficialByDetailIdx[detail.detailIndex] = officialSorted[matchIdx]
            }
        }

        // Pass 2: +/- 2 seconds tolerance + item match
        for (detail in detailedSRanks) {
            if (detail.detailIndex in matchedOfficialByDetailIdx) continue
            val detailSec = detail.epochSec ?: continue
            val matchIdx = officialSorted.indices.firstOrNull { offIdx ->
                !usedOfficial[offIdx] &&
                    officialSorted[offIdx].recordTimeSec > 0L &&
                    abs(officialSorted[offIdx].recordTimeSec - detailSec) <= 2L &&
                    isSameZzzItem(detail.record, officialSorted[offIdx])
            }
            if (matchIdx != null) {
                usedOfficial[matchIdx] = true
                matchedOfficialByDetailIdx[detail.detailIndex] = officialSorted[matchIdx]
            }
        }

        val candidates = ArrayList<MergedSRankCandidate>(detailedSRanks.size + officialSorted.size)
        val supplementaryForBanner = ArrayList<ZzzOfficialSRankRecordEntity>()

        // 1) Matched pairs + unmatched detailed S-ranks
        for (detail in detailedSRanks) {
            val matchedOfficial = matchedOfficialByDetailIdx[detail.detailIndex]
            if (matchedOfficial != null) {
                candidates.add(
                    MergedSRankCandidate(
                        recordId = detail.record.id,
                        itemId = detail.record.itemId.ifBlank { matchedOfficial.itemId },
                        name = detail.record.name.ifBlank { matchedOfficial.name },
                        itemType = detail.record.itemType.ifBlank { matchedOfficial.itemType },
                        time = detail.record.time.ifBlank { matchedOfficial.time },
                        epochSec = matchedOfficial.recordTimeSec.takeIf { it > 0L } ?: detail.epochSec ?: 0L,
                        pityUsed = if (matchedOfficial.pityUsed > 0) matchedOfficial.pityUsed else detail.detailPityUsed,
                        officialIsUp = matchedOfficial.isUp,
                        isOfficialHistoryOnly = false,
                        officialIconUrl = matchedOfficial.iconUrl.ifBlank { null },
                        officialSort = matchedOfficial.sort,
                        detailIndex = detail.detailIndex
                    )
                )
            } else {
                candidates.add(
                    MergedSRankCandidate(
                        recordId = detail.record.id,
                        itemId = detail.record.itemId,
                        name = detail.record.name,
                        itemType = detail.record.itemType,
                        time = detail.record.time,
                        epochSec = detail.epochSec ?: 0L,
                        pityUsed = detail.detailPityUsed,
                        officialIsUp = null,
                        isOfficialHistoryOnly = false,
                        officialIconUrl = null,
                        officialSort = null,
                        detailIndex = detail.detailIndex
                    )
                )
            }
        }

        // 2) Unmatched official historical S-ranks (older than 6 months / missing locally)
        officialSorted.forEachIndexed { offIdx, official ->
            if (!usedOfficial[offIdx]) {
                supplementaryForBanner.add(official)
                candidates.add(
                    MergedSRankCandidate(
                        recordId = officialRecordDisplayId(banner.code, official.sort),
                        itemId = official.itemId,
                        name = official.name,
                        itemType = official.itemType,
                        time = official.time,
                        epochSec = official.recordTimeSec,
                        pityUsed = official.pityUsed.coerceAtLeast(1),
                        officialIsUp = official.isUp,
                        isOfficialHistoryOnly = true,
                        officialIconUrl = official.iconUrl.ifBlank { null },
                        officialSort = official.sort,
                        detailIndex = null
                    )
                )
            }
        }

        // Chronological sort (strict weak ordering; same-second multigold preserves sort/detail order)
        candidates.sortWith(
            compareBy<MergedSRankCandidate>(
                { it.epochSec },
                { it.officialSort ?: Int.MAX_VALUE },
                { it.detailIndex ?: Int.MAX_VALUE },
                { it.recordId }
            )
        )

        var fiftyFiftyWins = 0
        var fiftyFiftyLosses = 0
        var isNextGuaranteed = false
        val highPulls = ArrayList<HighRankPull>(candidates.size)

        for (cand in candidates) {
            val guaranteed = banner.tracksFiftyFifty && isNextGuaranteed
            val offBanner = if (!banner.tracksFiftyFifty || guaranteed) {
                false
            } else if (cand.officialIsUp != null) {
                !cand.officialIsUp
            } else {
                OffBannerRules.isOffBanner(
                    game = game,
                    bannerCode = banner.code,
                    itemId = cand.itemId,
                    itemName = cand.name,
                    pullTime = cand.time
                )
            }

            if (banner.tracksFiftyFifty) {
                if (guaranteed) {
                    isNextGuaranteed = false
                } else if (offBanner) {
                    fiftyFiftyLosses += 1
                    isNextGuaranteed = true
                } else {
                    fiftyFiftyWins += 1
                    isNextGuaranteed = false
                }
            }

            highPulls.add(
                HighRankPull(
                    recordId = cand.recordId,
                    itemId = cand.itemId,
                    name = cand.name,
                    time = cand.time,
                    pityUsed = cand.pityUsed,
                    itemType = cand.itemType,
                    isOffBanner = offBanner,
                    isGuaranteed = guaranteed,
                    isOfficialHistoryOnly = cand.isOfficialHistoryOnly,
                    officialIconUrl = cand.officialIconUrl
                )
            )
        }

        // Compute merged totalPulls and currentPity, handling ~1h delay of official API via anchor
        val officialTotal = officialSummary?.totalCount ?: officialSorted.maxOfOrNull { it.sort } ?: 0
        val officialCurrentPity = officialSummary?.currentPity ?: 0

        val lastAnchorDetail = detailedSRanks.lastOrNull { it.detailIndex in matchedOfficialByDetailIdx }
        var mergedTotalPulls: Int
        val mergedCurrentPity: Int

        if (lastAnchorDetail != null) {
            val anchorOfficial = matchedOfficialByDetailIdx.getValue(lastAnchorDetail.detailIndex)
            val detailPullsAfterAnchor = sortedDetailed.size - 1 - lastAnchorDetail.detailIndex
            val officialPullsAfterAnchor = (officialTotal - anchorOfficial.sort).coerceAtLeast(0)
            if (detailPullsAfterAnchor > officialPullsAfterAnchor) {
                mergedTotalPulls = maxOf(anchorOfficial.sort + detailPullsAfterAnchor, sortedDetailed.size)
                mergedCurrentPity = detailCurrentHighPity
            } else {
                mergedTotalPulls = maxOf(officialTotal, sortedDetailed.size)
                mergedCurrentPity = if (officialSummary != null) officialCurrentPity else detailCurrentHighPity
            }
        } else if (sortedDetailed.isEmpty()) {
            mergedTotalPulls = officialTotal
            mergedCurrentPity = officialCurrentPity
        } else if (detailedSRanks.isEmpty()) {
            mergedTotalPulls = maxOf(officialTotal, sortedDetailed.size)
            mergedCurrentPity = if (officialSummary != null) {
                maxOf(officialCurrentPity, detailCurrentHighPity)
            } else {
                detailCurrentHighPity
            }
        } else {
            val latestOfficialSec = officialSorted.maxOfOrNull { it.recordTimeSec } ?: 0L
            val latestDetailSRankSec = detailedSRanks.maxOfOrNull { it.epochSec ?: 0L } ?: 0L
            val newerSRankPulls = detailedSRanks
                .filter { (it.epochSec ?: 0L) > latestOfficialSec }
                .sumOf { it.detailPityUsed }
            val lastOfficialSort = officialSorted.maxOfOrNull { it.sort } ?: 0
            mergedTotalPulls = maxOf(
                officialTotal,
                sortedDetailed.size,
                lastOfficialSort + newerSRankPulls + detailCurrentHighPity
            )
            mergedCurrentPity = if (latestDetailSRankSec > latestOfficialSec) {
                detailCurrentHighPity
            } else if (officialSummary != null) {
                officialCurrentPity
            } else {
                detailCurrentHighPity
            }
        }

        val highCount = highPulls.size
        // Guarantee totalPulls >= high + mid + low so Donut Chart and KPI stay mathematically consistent
        mergedTotalPulls = maxOf(mergedTotalPulls, highCount + detailMidCount + detailLowCount)
        val unknownNonHighCount = (mergedTotalPulls - highCount - detailMidCount - detailLowCount).coerceAtLeast(0)

        val avgPulls = if (highPulls.isNotEmpty()) {
            highPulls.sumOf { it.pityUsed }.toFloat() / highPulls.size.toFloat()
        } else {
            0f
        }

        val hasOfficialSupplement = supplementaryForBanner.isNotEmpty() ||
            unknownNonHighCount > 0 ||
            (officialSummary != null && officialSummary.totalCount > sortedDetailed.size)

        val stats = BannerStats(
            bannerCode = banner.code,
            bannerName = banner.name,
            maxPity = banner.maxPity,
            softPity = banner.softPity,
            tracksFiftyFifty = banner.tracksFiftyFifty,
            totalPulls = mergedTotalPulls,
            currentPity = mergedCurrentPity.coerceIn(0, banner.maxPity),
            currentMidRankPity = if (sortedDetailed.isNotEmpty()) detailCurrentMidPity else 0,
            highRankCount = highCount,
            midRankCount = detailMidCount,
            lowRankCount = detailLowCount,
            averageHighRankPulls = avgPulls,
            fiftyFiftyWins = fiftyFiftyWins,
            fiftyFiftyLosses = fiftyFiftyLosses,
            nextIsGuaranteed = isNextGuaranteed,
            highRankHistory = highPulls.reversed(),
            unknownNonHighCount = unknownNonHighCount,
            hasOfficialHistorySupplement = hasOfficialSupplement,
            hasDetailedRecords = sortedDetailed.isNotEmpty()
        )
        return stats to supplementaryForBanner
    }

    internal fun officialRecordDisplayId(bannerCode: String, sort: Int): String =
        "zzz_official_${bannerCode}_$sort"

    private fun isSameZzzItem(
        detail: GachaRecordEntity,
        official: ZzzOfficialSRankRecordEntity
    ): Boolean {
        val detailId = detail.itemId.trim()
        val officialId = official.itemId.trim()
        if (detailId.isNotBlank() && officialId.isNotBlank()) {
            return detailId == officialId
        }
        return normalizeNameForMatch(detail.name) == normalizeNameForMatch(official.name)
    }

    private fun normalizeNameForMatch(raw: String): String = raw
        .replace("「", "")
        .replace("」", "")
        .replace("『", "")
        .replace("』", "")
        .trim()
        .lowercase()

    internal fun parseTimeToEpochSecUtc8(rawTime: String): Long? {
        val cleaned = rawTime.trim()
            .replace('T', ' ')
            .replace('/', '-')
        if (cleaned.length >= 19) {
            try {
                return LocalDateTime.parse(cleaned.substring(0, 19), TIME_FORMATTER)
                    .toEpochSecond(UTC_PLUS_8)
            } catch (_: Exception) {
            }
        }
        if (cleaned.length >= 10) {
            try {
                return java.time.LocalDate.parse(cleaned.substring(0, 10))
                    .atStartOfDay()
                    .toEpochSecond(UTC_PLUS_8)
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun calculateBanner(
        game: GameType,
        banner: BannerConfig,
        records: List<GachaRecordEntity>
    ): BannerStats {
        if (records.isEmpty()) {
            return BannerStats(
                bannerCode = banner.code,
                bannerName = banner.name,
                maxPity = banner.maxPity,
                softPity = banner.softPity,
                tracksFiftyFifty = banner.tracksFiftyFifty,
                totalPulls = 0,
                currentPity = 0,
                currentMidRankPity = 0,
                highRankCount = 0,
                midRankCount = 0,
                lowRankCount = 0,
                averageHighRankPulls = 0f,
                fiftyFiftyWins = 0,
                fiftyFiftyLosses = 0,
                nextIsGuaranteed = false,
                highRankHistory = emptyList(),
                unknownNonHighCount = 0,
                hasOfficialHistorySupplement = false,
                hasDetailedRecords = false
            )
        }

        val sorted = records.sortedWith(CHRONOLOGICAL_COMPARATOR)
        var currentHighPity = 0
        var currentMidPity = 0
        var highCount = 0
        var midCount = 0
        var lowCount = 0
        var fiftyFiftyWins = 0
        var fiftyFiftyLosses = 0
        var isNextGuaranteed = false
        val tracksCapturingRadiance = game == GameType.GENSHIN && banner.code == "301"
        var radianceCounter = CAPTURING_RADIANCE_INITIAL_COUNTER
        var capturingRadianceCount = 0
        val highPulls = ArrayList<HighRankPull>()

        for (record in sorted) {
            currentHighPity += 1
            currentMidPity += 1

            when {
                game.isHighRank(record.rankType) -> {
                    highCount += 1
                    val guaranteed = banner.tracksFiftyFifty && isNextGuaranteed
                    val offBanner = banner.tracksFiftyFifty && !guaranteed && OffBannerRules.isOffBanner(
                        game = game,
                        bannerCode = banner.code,
                        itemId = record.itemId,
                        itemName = record.name,
                        pullTime = record.time
                    )

                    var isCapturingRadiance = false
                    if (tracksCapturingRadiance) {
                        val pullEpochSec = parseTimeToEpochSecUtc8(record.time)
                        if (pullEpochSec != null && pullEpochSec >= GENSHIN_CAPTURING_RADIANCE_START_EPOCH_SEC) {
                            when {
                                guaranteed -> {
                                    // Guaranteed UP preserves the Capturing Radiance counter
                                }
                                offBanner -> {
                                    radianceCounter = (radianceCounter + 1).coerceAtMost(CAPTURING_RADIANCE_MAX_COUNTER)
                                }
                                else -> {
                                    if (radianceCounter >= CAPTURING_RADIANCE_MAX_COUNTER) {
                                        isCapturingRadiance = true
                                        capturingRadianceCount += 1
                                        radianceCounter = CAPTURING_RADIANCE_INITIAL_COUNTER
                                    } else {
                                        radianceCounter = (radianceCounter - 1).coerceAtLeast(0)
                                    }
                                }
                            }
                        }
                    }

                    if (banner.tracksFiftyFifty) {
                        if (guaranteed) {
                            // Used guaranteed pity; next 50/50 resets
                            isNextGuaranteed = false
                        } else if (offBanner) {
                            fiftyFiftyLosses += 1
                            isNextGuaranteed = true
                        } else {
                            fiftyFiftyWins += 1
                            isNextGuaranteed = false
                        }
                    }

                    highPulls.add(
                        HighRankPull(
                            recordId = record.id,
                            itemId = record.itemId,
                            name = record.name,
                            time = record.time,
                            pityUsed = currentHighPity,
                            itemType = record.itemType,
                            isOffBanner = offBanner,
                            isGuaranteed = guaranteed,
                            isCapturingRadiance = isCapturingRadiance
                        )
                    )
                    currentHighPity = 0
                    currentMidPity = 0
                }
                game.isMidRank(record.rankType) -> {
                    midCount += 1
                    currentMidPity = 0
                }
                else -> {
                    lowCount += 1
                }
            }
        }

        val avgPulls = if (highPulls.isNotEmpty()) {
            highPulls.sumOf { it.pityUsed }.toFloat() / highPulls.size.toFloat()
        } else {
            0f
        }

        return BannerStats(
            bannerCode = banner.code,
            bannerName = banner.name,
            maxPity = banner.maxPity,
            softPity = banner.softPity,
            tracksFiftyFifty = banner.tracksFiftyFifty,
            totalPulls = sorted.size,
            currentPity = currentHighPity,
            currentMidRankPity = currentMidPity,
            highRankCount = highCount,
            midRankCount = midCount,
            lowRankCount = lowCount,
            averageHighRankPulls = avgPulls,
            fiftyFiftyWins = fiftyFiftyWins,
            fiftyFiftyLosses = fiftyFiftyLosses,
            nextIsGuaranteed = isNextGuaranteed,
            highRankHistory = highPulls.reversed(),
            unknownNonHighCount = 0,
            hasOfficialHistorySupplement = false,
            hasDetailedRecords = true,
            capturingRadianceCount = capturingRadianceCount
        )
    }

    private const val CAPTURING_RADIANCE_INITIAL_COUNTER = 1
    private const val CAPTURING_RADIANCE_MAX_COUNTER = 3
    private val GENSHIN_CAPTURING_RADIANCE_START_EPOCH_SEC: Long =
        LocalDateTime.of(2024, 8, 28, 6, 0, 0).toEpochSecond(UTC_PLUS_8)
}
