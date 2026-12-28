package com.hoyogacha.app.domain

import com.hoyogacha.app.data.local.GachaRecordEntity
import com.hoyogacha.app.model.AccountOverviewStats
import com.hoyogacha.app.model.BannerConfig
import com.hoyogacha.app.model.BannerStats
import com.hoyogacha.app.model.GameType
import com.hoyogacha.app.model.HighRankPull

object GachaStatisticsCalculator {

    private val CHRONOLOGICAL_COMPARATOR = compareBy<GachaRecordEntity>(
        { it.id.length },
        { it.id },
        { it.time }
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

        val totalPulls = bannerStatsList.sumOf { it.totalPulls }
        val totalHighRank = bannerStatsList.sumOf { it.highRankCount }
        val totalMidRank = bannerStatsList.sumOf { it.midRankCount }
        val totalLowRank = bannerStatsList.sumOf { it.lowRankCount }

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
            bannerStats = bannerStatsList
        )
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
                highRankHistory = emptyList()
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
                            isGuaranteed = guaranteed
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
            highRankHistory = highPulls.reversed()
        )
    }
}
