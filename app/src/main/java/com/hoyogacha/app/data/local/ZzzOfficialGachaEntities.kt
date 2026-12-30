package com.hoyogacha.app.data.local

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.Index

/**
 * Isolated Room entities for ZZZ all-time S-rank statistics fetched from Miyoushe's
 * Signal Search Statistical Tool (`act-api-takumi.mihoyo.com/event/nap_gacha_record`).
 *
 * Kept completely separate from `gacha_records` so that UIGF exports and incremental
 * `getGachaLog` syncs are never polluted by records lacking A/B-rank detail rows.
 */
@Immutable
@Entity(
    tableName = "zzz_official_banner_summary",
    primaryKeys = ["uid", "bannerCode"]
)
data class ZzzOfficialBannerSummaryEntity(
    val uid: String,
    val bannerCode: String,
    val totalCount: Int,
    val sCount: Int,
    val upCount: Int,
    val currentPity: Int,
    val maxPityRemaining: Int,
    val fetchedAt: Long
)

@Immutable
@Entity(
    tableName = "zzz_official_s_records",
    primaryKeys = ["uid", "bannerCode", "sort"],
    indices = [
        Index(value = ["uid", "bannerCode"]),
        Index(value = ["uid", "recordTimeSec"])
    ]
)
data class ZzzOfficialSRankRecordEntity(
    val uid: String,
    val bannerCode: String,
    val sort: Int,
    val itemId: String,
    val name: String,
    val itemType: String,
    val pityUsed: Int,
    val recordTimeSec: Long,
    val time: String,
    val isUp: Boolean,
    val upTag: String = "",
    val version: String = "",
    val iconUrl: String = ""
)
