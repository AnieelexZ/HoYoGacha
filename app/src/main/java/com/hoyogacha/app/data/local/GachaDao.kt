package com.hoyogacha.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface GachaDao {

    @Query("SELECT * FROM gacha_accounts WHERE gameCode = :gameCode ORDER BY lastSyncTime DESC, uid ASC")
    fun observeAccountsByGame(gameCode: String): Flow<List<GachaAccountEntity>>

    @Query("SELECT * FROM gacha_accounts ORDER BY gameCode ASC, lastSyncTime DESC")
    fun observeAllAccounts(): Flow<List<GachaAccountEntity>>

    @Query("SELECT * FROM gacha_accounts ORDER BY gameCode ASC, uid ASC")
    suspend fun getAllAccountsSync(): List<GachaAccountEntity>

    @Query("SELECT * FROM gacha_accounts WHERE gameCode = :gameCode AND uid = :uid LIMIT 1")
    suspend fun getAccount(gameCode: String, uid: String): GachaAccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAccount(account: GachaAccountEntity)

    @Query("UPDATE gacha_accounts SET nickname = :nickname WHERE gameCode = :gameCode AND uid = :uid")
    suspend fun updateAccountNickname(gameCode: String, uid: String, nickname: String)

    @Query("DELETE FROM gacha_accounts WHERE gameCode = :gameCode AND uid = :uid")
    suspend fun deleteAccount(gameCode: String, uid: String)

    @Query("DELETE FROM gacha_records WHERE gameCode = :gameCode AND uid = :uid")
    suspend fun deleteRecordsByAccount(gameCode: String, uid: String)

    @Query("SELECT * FROM gacha_accounts WHERE gameCode = :gameCode ORDER BY lastSyncTime DESC, uid ASC")
    suspend fun getAccountsByGameSync(gameCode: String): List<GachaAccountEntity>

    @Query(
        """
        DELETE FROM gacha_records
        WHERE gameCode = :gameCode
          AND uid IN ('100088888', '100066666', '100099999')
          AND uid IN (
              SELECT uid FROM gacha_accounts
              WHERE gameCode = :gameCode
                AND uid IN ('100088888', '100066666', '100099999')
                AND nickname LIKE :prefix
          )
        """
    )
    suspend fun deleteDemoRecordsByGame(gameCode: String, prefix: String)

    @Query(
        """
        DELETE FROM gacha_accounts
        WHERE gameCode = :gameCode
          AND uid IN ('100088888', '100066666', '100099999')
          AND nickname LIKE :prefix
        """
    )
    suspend fun deleteDemoAccountsByGame(gameCode: String, prefix: String)

    @Transaction
    suspend fun purgeDemoAccountsForGame(gameCode: String, prefix: String) {
        deleteDemoRecordsByGame(gameCode, prefix)
        deleteDemoAccountsByGame(gameCode, prefix)
    }

    @Query("SELECT EXISTS(SELECT 1 FROM gacha_records WHERE gameCode = 'hk4e_ugc') OR EXISTS(SELECT 1 FROM gacha_accounts WHERE gameCode = 'hk4e_ugc')")
    suspend fun hasLegacyUgcData(): Boolean

    @Query(
        """
        INSERT OR IGNORE INTO gacha_accounts (gameCode, uid, region, lang, nickname, lastUrl, lastSyncTime, timezoneOffset)
        SELECT 'hk4e', uid, region, lang, nickname, '', lastSyncTime, timezoneOffset
        FROM gacha_accounts
        WHERE gameCode = 'hk4e_ugc'
        """
    )
    suspend fun ensureGenshinAccountsForLegacyUgc()

    @Query("UPDATE OR IGNORE gacha_records SET gameCode = 'hk4e' WHERE gameCode = 'hk4e_ugc'")
    suspend fun migrateLegacyUgcRecordsToGenshin()

    @Query("DELETE FROM gacha_records WHERE gameCode = 'hk4e_ugc'")
    suspend fun deleteRemainingLegacyUgcRecords()

    @Query("DELETE FROM gacha_accounts WHERE gameCode = 'hk4e_ugc'")
    suspend fun deleteLegacyUgcAccounts()

    @Transaction
    suspend fun migrateLegacyUgcDataAtomically() {
        ensureGenshinAccountsForLegacyUgc()
        migrateLegacyUgcRecordsToGenshin()
        deleteRemainingLegacyUgcRecords()
        deleteLegacyUgcAccounts()
    }

    @Query("SELECT EXISTS(SELECT 1 FROM gacha_accounts WHERE lastUrl != '')")
    suspend fun hasStoredAccountUrls(): Boolean

    @Query("UPDATE gacha_accounts SET lastUrl = '' WHERE lastUrl != ''")
    suspend fun clearStoredAccountUrls()

    @Transaction
    suspend fun deleteAccountAndRecords(gameCode: String, uid: String) {
        deleteRecordsByAccount(gameCode, uid)
        if (gameCode == "nap") {
            deleteZzzOfficialSummariesByUid(uid)
            deleteZzzOfficialSRankRecordsByUid(uid)
        }
        deleteAccount(gameCode, uid)
    }

    @Query(
        """
        SELECT * FROM gacha_records
        WHERE gameCode = :gameCode AND uid = :uid
        ORDER BY LENGTH(id) DESC, id DESC
        """
    )
    fun observeRecords(gameCode: String, uid: String): Flow<List<GachaRecordEntity>>

    @Query(
        """
        SELECT * FROM gacha_records
        WHERE gameCode = :gameCode AND uid = :uid
        ORDER BY LENGTH(id) ASC, id ASC
        """
    )
    suspend fun getRecordsAscending(gameCode: String, uid: String): List<GachaRecordEntity>

    @Query(
        """
        SELECT id FROM gacha_records
        WHERE gameCode = :gameCode AND uid = :uid AND uigfGachaType = :uigfGachaType
        """
    )
    suspend fun getExistingIdsForBanner(
        gameCode: String,
        uid: String,
        uigfGachaType: String
    ): List<String>

    @Query("SELECT COUNT(*) FROM gacha_records WHERE gameCode = :gameCode AND uid = :uid")
    suspend fun getRecordCount(gameCode: String, uid: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecords(records: List<GachaRecordEntity>)

    // =========================================================================
    // Isolated Miyoushe ZZZ Official All-Time S-Rank Statistics (Never exported to UIGF)
    // =========================================================================

    @Query("SELECT * FROM zzz_official_banner_summary WHERE uid = :uid")
    fun observeZzzOfficialBannerSummaries(uid: String): Flow<List<ZzzOfficialBannerSummaryEntity>>

    @Query(
        """
        SELECT * FROM zzz_official_s_records
        WHERE uid = :uid
        ORDER BY bannerCode ASC, sort ASC, recordTimeSec ASC
        """
    )
    fun observeZzzOfficialSRankRecords(uid: String): Flow<List<ZzzOfficialSRankRecordEntity>>

    @Query("DELETE FROM zzz_official_banner_summary WHERE uid = :uid")
    suspend fun deleteZzzOfficialSummariesByUid(uid: String)

    @Query("DELETE FROM zzz_official_s_records WHERE uid = :uid")
    suspend fun deleteZzzOfficialSRankRecordsByUid(uid: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertZzzOfficialSummaries(summaries: List<ZzzOfficialBannerSummaryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertZzzOfficialSRankRecords(records: List<ZzzOfficialSRankRecordEntity>)

    @Transaction
    suspend fun saveSyncBatch(
        account: GachaAccountEntity,
        records: List<GachaRecordEntity>,
        demoPrefix: String
    ) {
        upsertAccount(account)
        if (records.isNotEmpty()) {
            upsertRecords(records)
        }
        purgeDemoAccountsForGame(account.gameCode, demoPrefix)
    }

    @Transaction
    suspend fun saveImportedBatch(
        accounts: List<GachaAccountEntity>,
        records: List<GachaRecordEntity>,
        affectedGameCodes: Set<String>,
        demoPrefix: String
    ) {
        for (account in accounts) {
            upsertAccount(account)
        }
        if (records.isNotEmpty()) {
            upsertRecords(records)
        }
        for (gameCode in affectedGameCodes) {
            purgeDemoAccountsForGame(gameCode, demoPrefix)
        }
    }

    @Transaction
    suspend fun saveZzzOfficialAccountAndData(
        account: GachaAccountEntity,
        summaries: List<ZzzOfficialBannerSummaryEntity>,
        records: List<ZzzOfficialSRankRecordEntity>,
        demoPrefix: String
    ) {
        upsertAccount(account)
        replaceZzzOfficialData(
            uid = account.uid,
            summaries = summaries,
            records = records
        )
        purgeDemoAccountsForGame(account.gameCode, demoPrefix)
    }

    @Transaction
    suspend fun replaceZzzOfficialData(
        uid: String,
        summaries: List<ZzzOfficialBannerSummaryEntity>,
        records: List<ZzzOfficialSRankRecordEntity>
    ) {
        deleteZzzOfficialSummariesByUid(uid)
        deleteZzzOfficialSRankRecordsByUid(uid)
        if (summaries.isNotEmpty()) {
            upsertZzzOfficialSummaries(summaries)
        }
        if (records.isNotEmpty()) {
            upsertZzzOfficialSRankRecords(records)
        }
    }
}
