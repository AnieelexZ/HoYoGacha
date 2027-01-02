package com.hoyogacha.app.model

import androidx.compose.runtime.Immutable

@Immutable
data class ParsedGachaUrl(
    val game: GameType,
    val isOverseas: Boolean,
    val rawAuthKey: String,
    val authKeyVer: String,
    val signType: String,
    val gameBiz: String,
    val lang: String,
    val region: String,
    val extraQueryParams: Map<String, String>,
    val originalUrl: String
) {
    val apiHost: String
        get() = if (isOverseas) game.osApiHost else game.cnApiHost

    val serverLabel: String
        get() = if (isOverseas) "国际服 (Overseas)" else "国服 (CN)"
}

@Immutable
data class FetchProgress(
    val game: GameType,
    val currentBannerName: String,
    val currentBannerIndex: Int,
    val totalBanners: Int,
    val currentPage: Int,
    val totalFetched: Int,
    val statusText: String
)

@Immutable
data class HighRankPull(
    val recordId: String,
    val itemId: String = "",
    val name: String,
    val time: String,
    val pityUsed: Int,
    val itemType: String,
    val isOffBanner: Boolean,
    val isGuaranteed: Boolean,
    val isCapturingRadiance: Boolean = false,
    val iconUrl: String? = null,
    val isOfficialHistoryOnly: Boolean = false,
    val officialIconUrl: String? = null
)

@Immutable
data class BannerStats(
    val bannerCode: String,
    val bannerName: String,
    val maxPity: Int,
    val softPity: Int,
    val tracksFiftyFifty: Boolean,
    val totalPulls: Int,
    val currentPity: Int,
    val currentMidRankPity: Int,
    val highRankCount: Int,
    val midRankCount: Int,
    val lowRankCount: Int,
    val averageHighRankPulls: Float,
    val fiftyFiftyWins: Int,
    val fiftyFiftyLosses: Int,
    val nextIsGuaranteed: Boolean,
    val highRankHistory: List<HighRankPull>,
    val unknownNonHighCount: Int = 0,
    val hasOfficialHistorySupplement: Boolean = false,
    val hasDetailedRecords: Boolean = true,
    val capturingRadianceCount: Int = 0
) {
    val fiftyFiftyTotal: Int
        get() = fiftyFiftyWins + fiftyFiftyLosses

    val fiftyFiftyWinRate: Float?
        get() = if (fiftyFiftyTotal > 0) fiftyFiftyWins.toFloat() / fiftyFiftyTotal.toFloat() else null
}

@Immutable
data class AccountOverviewStats(
    val totalPulls: Int,
    val totalHighRank: Int,
    val totalMidRank: Int,
    val totalLowRank: Int,
    val overallAveragePulls: Float,
    val overallFiftyFiftyWinRate: Float?,
    val fiftyFiftyWins: Int,
    val fiftyFiftyLosses: Int,
    val bannerStats: List<BannerStats>,
    val totalUnknownNonHigh: Int = 0,
    val hasOfficialHistorySupplement: Boolean = false,
    val detailedRecordsCount: Int = 0
) {
    companion object {
        val EMPTY = AccountOverviewStats(
            totalPulls = 0,
            totalHighRank = 0,
            totalMidRank = 0,
            totalLowRank = 0,
            overallAveragePulls = 0f,
            overallFiftyFiftyWinRate = null,
            fiftyFiftyWins = 0,
            fiftyFiftyLosses = 0,
            bannerStats = emptyList(),
            totalUnknownNonHigh = 0,
            hasOfficialHistorySupplement = false,
            detailedRecordsCount = 0
        )
    }
}

data class SyncResultSummary(
    val game: GameType,
    val uid: String,
    val region: String,
    val fetchedCount: Int,
    val newlyAddedCount: Int,
    val totalStoredCount: Int
)

data class ImportResultSummary(
    val totalAccounts: Int,
    val totalRecords: Int,
    val affectedGames: Set<GameType>,
    val firstImportedGame: GameType?,
    val firstImportedUid: String?
)
