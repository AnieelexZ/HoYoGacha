package com.hoyogacha.app.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.hoyogacha.app.BuildConfig
import com.hoyogacha.app.data.local.BoundGameRole
import com.hoyogacha.app.data.local.CachedSignedItem
import com.hoyogacha.app.data.local.CheckInCacheStore
import com.hoyogacha.app.data.local.DailyNoteCacheStore
import com.hoyogacha.app.data.local.GachaAccountEntity
import com.hoyogacha.app.data.local.GachaRecordEntity
import com.hoyogacha.app.data.local.PassportSessionStore
import com.hoyogacha.app.data.local.RedeemCodeCacheStore
import com.hoyogacha.app.data.local.SavedPassportSession
import com.hoyogacha.app.data.local.UserPreferencesStore
import com.hoyogacha.app.data.local.ZzzOfficialBannerSummaryEntity
import com.hoyogacha.app.data.local.ZzzOfficialSRankRecordEntity
import com.hoyogacha.app.data.remote.AppUpdateChecker
import com.hoyogacha.app.data.remote.AppUpdateDownloadState
import com.hoyogacha.app.data.remote.AppUpdateDownloader
import com.hoyogacha.app.data.remote.AppUpdateInfo
import com.hoyogacha.app.data.remote.AppUpdateState
import com.hoyogacha.app.data.remote.CheckInRemoteClient
import com.hoyogacha.app.data.remote.DailyNoteGeetestPrompt
import com.hoyogacha.app.data.remote.DailyNoteNeedGeetestException
import com.hoyogacha.app.data.remote.DailyNoteRemoteClient
import com.hoyogacha.app.data.remote.GachaApiException
import com.hoyogacha.app.data.remote.GachaUrlParser
import com.hoyogacha.app.data.remote.GameSignOutcome
import com.hoyogacha.app.data.remote.IconCatalogSnapshot
import com.hoyogacha.app.data.remote.ItemIconRepository
import com.hoyogacha.app.data.remote.PassportApiException
import com.hoyogacha.app.data.remote.PassportRemoteClient
import com.hoyogacha.app.data.remote.QrLoginTicket
import com.hoyogacha.app.data.remote.QrPollState
import com.hoyogacha.app.data.remote.RedeemCodeRemoteClient
import com.hoyogacha.app.data.remote.ZzzOfficialGachaRemoteClient
import com.hoyogacha.app.data.repository.GachaRepository
import com.hoyogacha.app.domain.GachaStatisticsCalculator
import com.hoyogacha.app.domain.UigfExportVersion
import com.hoyogacha.app.model.AccountOverviewStats
import com.hoyogacha.app.model.BannerConfig
import com.hoyogacha.app.model.CheckInRecordState
import com.hoyogacha.app.model.CheckInStatus
import com.hoyogacha.app.model.FetchProgress
import com.hoyogacha.app.model.GameType
import com.hoyogacha.app.model.GeetestChallengeRequest
import com.hoyogacha.app.model.GeetestProof
import com.hoyogacha.app.model.ParsedGachaUrl
import com.hoyogacha.app.model.RedeemCodeFeedState
import com.hoyogacha.app.model.RoleDailyNote
import com.hoyogacha.app.model.RoleDailyNoteState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

@Immutable
data class RecordsFilterState(
    val bannerCode: String? = null,
    val rankFilter: String? = null,
    val itemTypeFilter: String? = null,
    val searchQuery: String = "",
    val newestFirst: Boolean = true
)

@Immutable
data class RecordDisplayItem(
    val record: GachaRecordEntity,
    val bannerName: String,
    val iconUrl: String? = null,
    val pityUsed: Int? = null,
    val isCapturingRadiance: Boolean = false,
    val isOfficialHistoryOnly: Boolean = false
)

@Immutable
data class GameUiSlice(
    val game: GameType,
    val isLoaded: Boolean = false,
    val accounts: List<GachaAccountEntity> = emptyList(),
    val selectedAccount: GachaAccountEntity? = null,
    val overviewStats: AccountOverviewStats = AccountOverviewStats.EMPTY,
    val allRecordsCount: Int = 0,
    val visibleRecordsTotalCount: Int = 0,
    val filteredRecords: List<RecordDisplayItem> = emptyList(),
    val availableBannersForFilter: List<BannerConfig> = game.banners.filterNot { it.isUgcBanner || it.isOptionalBanner },
    val availableItemTypes: List<String> = emptyList(),
    val filterState: RecordsFilterState = RecordsFilterState()
)

@Immutable
data class QrLoginUiState(
    val visible: Boolean = false,
    val isLoading: Boolean = false,
    val qrUrl: String = "",
    val statusText: String = "",
    val isScanned: Boolean = false,
    val errorText: String? = null
)

@Immutable
data class MainUiState(
    val selectedGame: GameType = GameType.GENSHIN,
    val gameSlices: Map<GameType, GameUiSlice> = GameType.entries.associateWith { GameUiSlice(it) },
    val accountsForGame: List<GachaAccountEntity> = emptyList(),
    val allAccounts: List<GachaAccountEntity> = emptyList(),
    val selectedAccount: GachaAccountEntity? = null,
    val overviewStats: AccountOverviewStats = AccountOverviewStats.EMPTY,
    val allRecordsCount: Int = 0,
    val visibleRecordsTotalCount: Int = 0,
    val filteredRecords: List<RecordDisplayItem> = emptyList(),
    val availableBannersForFilter: List<BannerConfig> = GameType.GENSHIN.banners.filterNot { it.isUgcBanner || it.isOptionalBanner },
    val availableItemTypes: List<String> = emptyList(),
    val filterState: RecordsFilterState = RecordsFilterState(),
    val iconCatalog: IconCatalogSnapshot = IconCatalogSnapshot(),
    val isRefreshingIcons: Boolean = false,
    val uigfExportVersion: UigfExportVersion = UigfExportVersion.V4_2,
    val urlInput: String = "",
    val parsedUrlPreview: ParsedGachaUrl? = null,
    val urlPreviewError: String? = null,
    val fullSyncMode: Boolean = false,
    val isSyncing: Boolean = false,
    val isImporting: Boolean = false,
    val syncProgress: FetchProgress? = null,
    val passportSessions: List<SavedPassportSession> = emptyList(),
    val qrLoginState: QrLoginUiState = QrLoginUiState(),
    val isRefreshingPassportRoles: Boolean = false,
    val dailyNotesByKey: Map<String, RoleDailyNoteState> = emptyMap(),
    val isRefreshingAllDailyNotes: Boolean = false,
    val checkInStatesByKey: Map<String, CheckInRecordState> = emptyMap(),
    val isCheckingInAll: Boolean = false,
    val redeemCodeState: RedeemCodeFeedState = RedeemCodeFeedState(),
    val pendingGeetestChallenge: GeetestChallengeRequest? = null,
    val appUpdateState: AppUpdateState = AppUpdateState.Idle,
    val appUpdateDownloadState: AppUpdateDownloadState = AppUpdateDownloadState.Idle,
    val showUpdateDialog: Boolean = false
)

sealed interface UiEvent {
    data class ShowMessage(val text: String) : UiEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(
    private val repository: GachaRepository,
    private val iconRepository: ItemIconRepository,
    private val userPreferencesStore: UserPreferencesStore,
    private val passportSessionStore: PassportSessionStore,
    passportRemoteClientProvider: () -> PassportRemoteClient,
    zzzOfficialGachaRemoteClientProvider: () -> ZzzOfficialGachaRemoteClient,
    dailyNoteRemoteClientProvider: () -> DailyNoteRemoteClient,
    dailyNoteCacheStoreProvider: () -> DailyNoteCacheStore,
    checkInCacheStoreProvider: () -> CheckInCacheStore,
    checkInRemoteClientProvider: () -> CheckInRemoteClient,
    redeemCodeCacheStoreProvider: () -> RedeemCodeCacheStore,
    redeemCodeRemoteClientProvider: () -> RedeemCodeRemoteClient,
    appUpdateCheckerProvider: () -> AppUpdateChecker,
    appUpdateDownloaderProvider: () -> AppUpdateDownloader
) : ViewModel() {

    private val passportRemoteClient: PassportRemoteClient by lazy(passportRemoteClientProvider)
    private val zzzOfficialGachaRemoteClient: ZzzOfficialGachaRemoteClient by lazy(zzzOfficialGachaRemoteClientProvider)
    private val dailyNoteRemoteClient: DailyNoteRemoteClient by lazy(dailyNoteRemoteClientProvider)
    private val dailyNoteCacheStore: DailyNoteCacheStore by lazy(dailyNoteCacheStoreProvider)
    private val checkInCacheStore: CheckInCacheStore by lazy(checkInCacheStoreProvider)
    private val checkInRemoteClient: CheckInRemoteClient by lazy(checkInRemoteClientProvider)
    private val redeemCodeCacheStore: RedeemCodeCacheStore by lazy(redeemCodeCacheStoreProvider)
    private val redeemCodeRemoteClient: RedeemCodeRemoteClient by lazy(redeemCodeRemoteClientProvider)
    private val appUpdateChecker: AppUpdateChecker by lazy(appUpdateCheckerProvider)
    private val appUpdateDownloader: AppUpdateDownloader by lazy(appUpdateDownloaderProvider)

    private data class CheckInTarget(
        val session: SavedPassportSession,
        val role: BoundGameRole
    )

    private data class PausedDailyNoteVerify(
        val session: SavedPassportSession,
        val role: BoundGameRole,
        val prompt: DailyNoteGeetestPrompt,
        val previous: RoleDailyNote?
    )

    private val initialSelection = userPreferencesStore.loadSelection()
    private val selectedGameFlow = MutableStateFlow(initialSelection.selectedGame)
    private val selectedUidByGameFlow = MutableStateFlow(initialSelection.selectedUidByGame)
    private val activatedGamesFlow = MutableStateFlow(setOf(initialSelection.selectedGame))
    private val recordsTabActivatedGamesFlow = MutableStateFlow<Set<GameType>>(emptySet())
    private val filterStateByGameFlow = MutableStateFlow<Map<GameType, RecordsFilterState>>(emptyMap())
    private val uigfExportVersionFlow = MutableStateFlow(UigfExportVersion.V4_2)
    private val urlInputFlow = MutableStateFlow("")
    private val fullSyncModeFlow = MutableStateFlow(false)
    private val isSyncingFlow = MutableStateFlow(false)
    private val isImportingFlow = MutableStateFlow(false)
    private val syncProgressFlow = MutableStateFlow<FetchProgress?>(null)
    private val qrLoginStateFlow = MutableStateFlow(QrLoginUiState())
    private val isRefreshingPassportRolesFlow = MutableStateFlow(false)
    private val dailyNotesByKeyFlow = MutableStateFlow<Map<String, RoleDailyNoteState>>(emptyMap())
    private val isRefreshingAllDailyNotesFlow = MutableStateFlow(false)
    private val checkInStatesByKeyFlow = MutableStateFlow<Map<String, CheckInRecordState>>(emptyMap())
    private val isCheckingInAllFlow = MutableStateFlow(false)
    private val redeemCodeStateFlow = MutableStateFlow(RedeemCodeFeedState())
    private val pendingGeetestChallengeFlow = MutableStateFlow<GeetestChallengeRequest?>(null)
    private val appUpdateStateFlow = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    private val appUpdateDownloadStateFlow = MutableStateFlow<AppUpdateDownloadState>(AppUpdateDownloadState.Idle)
    private val showUpdateDialogFlow = MutableStateFlow(false)
    private var appUpdateDownloadJob: Job? = null
    private var autoUpdateCheckJob: Job? = null
    private val autoUpdateCheckedInProcess = AtomicBoolean(false)

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private sealed interface PendingGeetestFlow {
        val sessionKey: String

        data class CheckIn(
            val paused: CheckInTarget,
            val remainingQueue: List<CheckInTarget>
        ) : PendingGeetestFlow {
            override val sessionKey: String get() = paused.session.sessionKey
        }

        data class DailyNote(
            val paused: PausedDailyNoteVerify,
            val remainingQueue: List<Pair<SavedPassportSession, BoundGameRole>>
        ) : PendingGeetestFlow {
            override val sessionKey: String get() = paused.session.sessionKey
        }
    }

    private val geetestLock = Any()
    private val dailyNoteBatchLock = Any()
    private val checkInInfoQueryLock = Any()
    private val autoCheckInLock = Any()
    private val redeemCodeLock = Any()
    private val isLoadingDemoData = AtomicBoolean(false)

    private var syncJob: Job? = null
    private var qrPollJob: Job? = null
    private var dailyNoteBatchJob: Job? = null
    private var checkInJob: Job? = null
    private var autoCheckInJob: Job? = null
    private var redeemCodeJob: Job? = null
    private var lastManualRedeemRefreshMillis: Long = 0L
    private var activeGeetestFlow: PendingGeetestFlow? = null

    private var queriedCheckInKeysDate: String = ""
    private val queriedCheckInKeys = HashSet<String>()

    @Volatile
    private var dailyNoteCacheHydrated = false

    private fun tryClaimGeetest(
        request: GeetestChallengeRequest,
        flow: PendingGeetestFlow
    ): Boolean = synchronized(geetestLock) {
        if (activeGeetestFlow != null || pendingGeetestChallengeFlow.value != null) {
            return@synchronized false
        }
        activeGeetestFlow = flow
        pendingGeetestChallengeFlow.value = request
        true
    }

    private fun takeActiveGeetestFlow(): PendingGeetestFlow? = synchronized(geetestLock) {
        val current = activeGeetestFlow
        activeGeetestFlow = null
        pendingGeetestChallengeFlow.value = null
        current
    }

    private fun clearGeetestFlowForSession(sessionKey: String) {
        synchronized(geetestLock) {
            if (activeGeetestFlow?.sessionKey == sessionKey ||
                pendingGeetestChallengeFlow.value?.sessionKey == sessionKey
            ) {
                activeGeetestFlow = null
                pendingGeetestChallengeFlow.value = null
            }
        }
    }

    init {
        // Load cached icon index off the Main Thread immediately (no network)
        viewModelScope.launch(Dispatchers.IO) {
            iconRepository.loadDiskCacheIfNeeded()
        }
        // Defer Room housekeeping, Keystore decryption, and daily note cache hydration until first frame settles
        viewModelScope.launch(Dispatchers.IO) {
            delay(800L)
            repository.cleanupLegacyAndDemoData()
            passportSessionStore.ensureLoaded()
            hydrateDailyNoteCacheIfNeeded()
        }
        // Stagger pre-warming of inactive games and current game's records tab
        viewModelScope.launch(Dispatchers.Default) {
            delay(1000L)
            val activeGame = selectedGameFlow.value
            recordsTabActivatedGamesFlow.update { it + activeGame }
            for (game in GameType.entries) {
                if (game != activeGame) {
                    activatedGamesFlow.update { it + game }
                    delay(150L)
                }
            }
        }
        // Defer optional remote icon catalog refresh until app is completely idle
        viewModelScope.launch(Dispatchers.IO) {
            delay(1500L)
            iconRepository.ensureLoaded(forceRefresh = false)
        }
        // Silent daily auto check-in after 00:05 Beijing time, deferred well past cold-start settling
        triggerAutoDailyCheckInIfEligible(initialDelayMillis = 2500L)
    }

    fun markRecordsTabVisited(game: GameType) {
        recordsTabActivatedGamesFlow.update { current ->
            if (game in current) current else current + game
        }
    }

    fun ensurePassportSessionsLoaded() {
        viewModelScope.launch(Dispatchers.IO) {
            passportSessionStore.ensureLoaded()
        }
    }

    private val allAccountsFlow = repository.observeAllAccounts()
        .map { rawList ->
            val gamesWithRealAccounts = rawList
                .filterNot { it.isDemoAccount }
                .map { it.gameCode }
                .toHashSet()
            rawList.filterNot { it.isDemoAccount && it.gameCode in gamesWithRealAccounts }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Load active game on Frame 1; pre-warm remaining games staggered in the background
    private fun buildGameSliceFlow(game: GameType): Flow<GameUiSlice> {
        return activatedGamesFlow
            .map { game in it }
            .distinctUntilChanged()
            .flatMapLatest { active ->
                if (!active) {
                    flowOf(GameUiSlice(game))
                } else {
                    buildActiveGameSliceFlow(game)
                }
            }
    }

    private fun buildActiveGameSliceFlow(game: GameType): Flow<GameUiSlice> {
        // Share Room-backed and computed streams once per activated game so downstream
        // icon enrichment, filtered records, and slice assembly never multiply Room
        // observers or recompute statistics in parallel.
        val accountsFlow = repository.observeAccounts(game)
            .map { rawList ->
                val realAccounts = rawList.filterNot { it.isDemoAccount }
                if (realAccounts.isNotEmpty()) realAccounts else rawList
            }
            .distinctUntilChanged()
            .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5000), replay = 1)

        val selectedUidFlow = selectedUidByGameFlow
            .map { it[game] }
            .distinctUntilChanged()

        val activeAccountFlow = combine(accountsFlow, selectedUidFlow) { accounts, desiredUid ->
            accounts.firstOrNull { it.uid == desiredUid } ?: accounts.firstOrNull()
        }
            .distinctUntilChanged()
            .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5000), replay = 1)

        val activeUidFlow = activeAccountFlow
            .map { it?.uid }
            .distinctUntilChanged()

        val recordsFlow = activeUidFlow.flatMapLatest { uid ->
            if (uid == null) flowOf(emptyList()) else repository.observeRecords(game, uid)
        }

        val zzzOfficialSummariesFlow: Flow<List<ZzzOfficialBannerSummaryEntity>> =
            if (game == GameType.ZZZ) {
                activeUidFlow.flatMapLatest { uid ->
                    if (uid == null) flowOf(emptyList()) else repository.observeZzzOfficialBannerSummaries(uid)
                }
            } else {
                flowOf(emptyList())
            }

        val zzzOfficialSRanksFlow: Flow<List<ZzzOfficialSRankRecordEntity>> =
            if (game == GameType.ZZZ) {
                activeUidFlow.flatMapLatest { uid ->
                    if (uid == null) flowOf(emptyList()) else repository.observeZzzOfficialSRankRecords(uid)
                }
            } else {
                flowOf(emptyList())
            }

        val analyticsFlow = combine(
            recordsFlow,
            zzzOfficialSummariesFlow,
            zzzOfficialSRanksFlow
        ) { records, officialSummaries, officialSRanks ->
            val stats: AccountOverviewStats
            val supplementarySRanks: List<ZzzOfficialSRankRecordEntity>
            if (game == GameType.ZZZ && (officialSummaries.isNotEmpty() || officialSRanks.isNotEmpty())) {
                val merged = GachaStatisticsCalculator.calculateZzzMerged(
                    detailedRecords = records,
                    officialSummaries = officialSummaries,
                    officialSRecords = officialSRanks
                )
                stats = merged.overviewStats
                supplementarySRanks = merged.supplementarySRankRecords
            } else {
                stats = GachaStatisticsCalculator.calculate(game, records)
                supplementarySRanks = emptyList()
            }

            val pityMap = stats.bannerStats
                .flatMap { it.highRankHistory }
                .associate { it.recordId to it.pityUsed }
            val radianceRecordIds = stats.bannerStats
                .flatMap { it.highRankHistory }
                .filter { it.isCapturingRadiance }
                .mapTo(HashSet()) { it.recordId }

            val detailedNonLowRank = records.filterNot { game.isLowRank(it.rankType) }
            val officialOnlyRecordIds = HashSet<String>(supplementarySRanks.size)
            val officialIconUrlsById = HashMap<String, String>(supplementarySRanks.size)

            val combinedNonLowRank = if (supplementarySRanks.isEmpty()) {
                detailedNonLowRank
            } else {
                // UI-only projection for ZZZ Overview Details tab; never persisted into `gacha_records`
                val virtualOfficialRows = supplementarySRanks.map { off ->
                    val displayId = GachaStatisticsCalculator.officialRecordDisplayId(off.bannerCode, off.sort)
                    officialOnlyRecordIds.add(displayId)
                    if (off.iconUrl.isNotBlank()) {
                        officialIconUrlsById[displayId] = off.iconUrl
                    }
                    GachaRecordEntity(
                        id = displayId,
                        gameCode = GameType.ZZZ.code,
                        uid = off.uid,
                        gachaType = off.bannerCode,
                        uigfGachaType = GameType.ZZZ.normalizeBannerType(off.bannerCode),
                        itemId = off.itemId,
                        time = off.time,
                        name = off.name,
                        itemType = off.itemType,
                        rankType = GameType.ZZZ.highRankCode
                    )
                }
                (detailedNonLowRank + virtualOfficialRows).sortedWith(
                    compareByDescending<GachaRecordEntity> { it.time }
                        .thenByDescending { it.id.length }
                        .thenByDescending { it.id }
                )
            }

            val availableTypes = game.sortItemTypes(combinedNonLowRank.map { it.itemType })
            val optionalBannerCodesPresent = (
                records.map { game.normalizeBannerType(it.uigfGachaType.ifBlank { it.gachaType }) } +
                    supplementarySRanks.map { game.normalizeBannerType(it.bannerCode) }
                ).toHashSet()
            val filterBanners = game.banners.filter { banner ->
                (!banner.isUgcBanner && !banner.isOptionalBanner) || banner.code in optionalBannerCodesPresent
            }

            ComputedAnalytics(
                overviewStats = stats,
                highRankPityMap = pityMap,
                capturingRadianceRecordIds = radianceRecordIds,
                allRecordsCount = records.size,
                nonLowRankRecords = combinedNonLowRank,
                officialOnlyRecordIds = officialOnlyRecordIds,
                officialIconUrlsById = officialIconUrlsById,
                availableBannersForFilter = filterBanners,
                availableItemTypes = availableTypes
            )
        }
            .flowOn(Dispatchers.Default)
            .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5000), replay = 1)

        val enrichedAnalyticsFlow = combine(analyticsFlow, iconRepository.catalog) { analytics, catalog ->
            val enrichedBanners = analytics.overviewStats.bannerStats.map { banner ->
                if (banner.highRankHistory.isEmpty()) {
                    banner
                } else {
                    banner.copy(
                        highRankHistory = banner.highRankHistory.map { pull ->
                            val resolvedIcon = ItemIconRepository.resolveIconUrlFromSnapshot(
                                game = game,
                                itemId = pull.itemId,
                                itemName = pull.name,
                                itemType = pull.itemType,
                                snapshot = catalog
                            ) ?: pull.officialIconUrl
                            pull.copy(iconUrl = resolvedIcon)
                        }
                    )
                }
            }
            analytics to analytics.overviewStats.copy(bannerStats = enrichedBanners)
        }.distinctUntilChanged().flowOn(Dispatchers.Default)

        val gameFilterFlow = filterStateByGameFlow
            .map { it[game] ?: RecordsFilterState() }
            .distinctUntilChanged()

        val filteredRecordsFlow = recordsTabActivatedGamesFlow
            .map { game in it }
            .distinctUntilChanged()
            .flatMapLatest { recordsActive ->
                if (!recordsActive) {
                    flowOf(emptyList())
                } else {
                    combine(
                        analyticsFlow,
                        gameFilterFlow,
                        iconRepository.catalog
                    ) { analytics, filter, iconCatalog ->
                        buildFilteredDisplayItems(
                            game = game,
                            records = analytics.nonLowRankRecords,
                            filter = filter,
                            highRankPityMap = analytics.highRankPityMap,
                            capturingRadianceRecordIds = analytics.capturingRadianceRecordIds,
                            officialOnlyRecordIds = analytics.officialOnlyRecordIds,
                            officialIconUrlsById = analytics.officialIconUrlsById,
                            iconCatalog = iconCatalog
                        )
                    }.flowOn(Dispatchers.Default)
                }
            }

        return combine(
            accountsFlow,
            activeAccountFlow,
            enrichedAnalyticsFlow,
            filteredRecordsFlow,
            gameFilterFlow
        ) { accounts, activeAccount, (analytics, statsWithIcons), filtered, filter ->
            GameUiSlice(
                game = game,
                isLoaded = true,
                accounts = accounts,
                selectedAccount = activeAccount,
                overviewStats = statsWithIcons,
                allRecordsCount = analytics.allRecordsCount,
                visibleRecordsTotalCount = analytics.nonLowRankRecords.size,
                filteredRecords = filtered,
                availableBannersForFilter = analytics.availableBannersForFilter,
                availableItemTypes = analytics.availableItemTypes,
                filterState = filter
            )
        }
    }

    private val gameSlicesFlow: StateFlow<Map<GameType, GameUiSlice>> = combine(
        buildGameSliceFlow(GameType.GENSHIN),
        buildGameSliceFlow(GameType.STAR_RAIL),
        buildGameSliceFlow(GameType.ZZZ)
    ) { genshin, hsr, zzz ->
        mapOf(
            GameType.GENSHIN to genshin,
            GameType.STAR_RAIL to hsr,
            GameType.ZZZ to zzz
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        GameType.entries.associateWith { GameUiSlice(it) }
    )

    @Suppress("UNCHECKED_CAST")
    private val passportMetaFlow = combine(
        passportSessionStore.sessions,
        qrLoginStateFlow,
        isRefreshingPassportRolesFlow,
        dailyNotesByKeyFlow,
        isRefreshingAllDailyNotesFlow,
        checkInStatesByKeyFlow,
        isCheckingInAllFlow,
        redeemCodeStateFlow,
        pendingGeetestChallengeFlow
    ) { values ->
        PassportMetaBundle(
            sessions = values[0] as List<SavedPassportSession>,
            qrLoginState = values[1] as QrLoginUiState,
            isRefreshingRoles = values[2] as Boolean,
            dailyNotesByKey = values[3] as Map<String, RoleDailyNoteState>,
            isRefreshingAllDailyNotes = values[4] as Boolean,
            checkInStatesByKey = values[5] as Map<String, CheckInRecordState>,
            isCheckingInAll = values[6] as Boolean,
            redeemCodeState = values[7] as RedeemCodeFeedState,
            pendingGeetestChallenge = values[8] as GeetestChallengeRequest?
        )
    }

    private val urlPreviewFlow: Flow<Pair<String, Result<ParsedGachaUrl>?>> = urlInputFlow
        .map { input ->
            input to if (input.isBlank()) null else GachaUrlParser.parse(input)
        }
        .flowOn(Dispatchers.Default)

    @Suppress("UNCHECKED_CAST")
    private val syncAndMetaFlow = combine(
        urlPreviewFlow,
        fullSyncModeFlow,
        isSyncingFlow,
        isImportingFlow,
        syncProgressFlow,
        uigfExportVersionFlow,
        iconRepository.catalog,
        iconRepository.isRefreshing,
        appUpdateStateFlow,
        appUpdateDownloadStateFlow,
        showUpdateDialogFlow
    ) { values ->
        val (urlInput, previewResult) = values[0] as Pair<String, Result<ParsedGachaUrl>?>
        val fullSync = values[1] as Boolean
        val isSyncing = values[2] as Boolean
        val isImporting = values[3] as Boolean
        val progress = values[4] as FetchProgress?
        val exportVersion = values[5] as UigfExportVersion
        val iconCatalog = values[6] as IconCatalogSnapshot
        val refreshingIcons = values[7] as Boolean
        val appUpdateState = values[8] as AppUpdateState
        val appUpdateDownloadState = values[9] as AppUpdateDownloadState
        val showUpdateDialog = values[10] as Boolean
        SyncMetaBundle(
            urlInput = urlInput,
            parsedPreview = previewResult?.getOrNull(),
            previewError = previewResult?.exceptionOrNull()?.message,
            fullSyncMode = fullSync,
            isSyncing = isSyncing,
            isImporting = isImporting,
            syncProgress = progress,
            uigfExportVersion = exportVersion,
            iconCatalog = iconCatalog,
            isRefreshingIcons = refreshingIcons,
            appUpdateState = appUpdateState,
            appUpdateDownloadState = appUpdateDownloadState,
            showUpdateDialog = showUpdateDialog
        )
    }

    val uiState: StateFlow<MainUiState> = combine(
        selectedGameFlow,
        gameSlicesFlow,
        allAccountsFlow,
        syncAndMetaFlow,
        passportMetaFlow
    ) { selectedGame, slices, allAccounts, meta, passportMeta ->
        val activeSlice = slices[selectedGame] ?: GameUiSlice(selectedGame)
        MainUiState(
            selectedGame = selectedGame,
            gameSlices = slices,
            accountsForGame = activeSlice.accounts,
            allAccounts = allAccounts,
            selectedAccount = activeSlice.selectedAccount,
            overviewStats = activeSlice.overviewStats,
            allRecordsCount = activeSlice.allRecordsCount,
            visibleRecordsTotalCount = activeSlice.visibleRecordsTotalCount,
            filteredRecords = activeSlice.filteredRecords,
            availableBannersForFilter = activeSlice.availableBannersForFilter,
            availableItemTypes = activeSlice.availableItemTypes,
            filterState = activeSlice.filterState,
            iconCatalog = meta.iconCatalog,
            isRefreshingIcons = meta.isRefreshingIcons,
            uigfExportVersion = meta.uigfExportVersion,
            urlInput = meta.urlInput,
            parsedUrlPreview = meta.parsedPreview,
            urlPreviewError = meta.previewError,
            fullSyncMode = meta.fullSyncMode,
            isSyncing = meta.isSyncing,
            isImporting = meta.isImporting,
            syncProgress = meta.syncProgress,
            passportSessions = passportMeta.sessions,
            qrLoginState = passportMeta.qrLoginState,
            isRefreshingPassportRoles = passportMeta.isRefreshingRoles,
            dailyNotesByKey = passportMeta.dailyNotesByKey,
            isRefreshingAllDailyNotes = passportMeta.isRefreshingAllDailyNotes,
            checkInStatesByKey = passportMeta.checkInStatesByKey,
            isCheckingInAll = passportMeta.isCheckingInAll,
            redeemCodeState = passportMeta.redeemCodeState,
            pendingGeetestChallenge = passportMeta.pendingGeetestChallenge,
            appUpdateState = meta.appUpdateState,
            appUpdateDownloadState = meta.appUpdateDownloadState,
            showUpdateDialog = meta.showUpdateDialog
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        MainUiState(
            selectedGame = initialSelection.selectedGame,
            availableBannersForFilter = initialSelection.selectedGame.banners.filterNot { it.isUgcBanner || it.isOptionalBanner }
        )
    )

    // =========================================================================
    // 米游社 (CN) QR Login + Local Persistent One-Tap Sync
    // =========================================================================

    fun startCnQrLogin() {
        qrPollJob?.cancel()
        qrLoginStateFlow.value = QrLoginUiState(
            visible = true,
            isLoading = true,
            statusText = "正在向米游社请求登录二维码..."
        )

        qrPollJob = viewModelScope.launch {
            val deviceId = withContext(Dispatchers.IO) {
                passportSessionStore.getOrCreateDeviceId()
            }
            val ticketResult = passportRemoteClient.createCnQrLogin(deviceId)
            val qrTicket = ticketResult.getOrElse { err ->
                qrLoginStateFlow.value = QrLoginUiState(
                    visible = true,
                    isLoading = false,
                    errorText = err.message ?: "生成二维码失败，请检查网络后重试"
                )
                return@launch
            }

            qrLoginStateFlow.value = QrLoginUiState(
                visible = true,
                isLoading = false,
                qrUrl = qrTicket.url,
                statusText = "请用米游社 App 扫描二维码（单手机可保存图片后在米游社相册识别）"
            )

            pollQrLoop(qrTicket)
        }
    }

    private suspend fun pollQrLoop(qrTicket: QrLoginTicket) {
        var consecutiveNetworkErrors = 0
        while (viewModelScope.isActive && qrLoginStateFlow.value.visible) {
            delay(2000L)
            val pollResult = passportRemoteClient.pollCnQrStatus(qrTicket)
            pollResult.onSuccess { state ->
                consecutiveNetworkErrors = 0
                when (state) {
                    QrPollState.Waiting -> Unit
                    QrPollState.Scanned -> {
                        qrLoginStateFlow.value = qrLoginStateFlow.value.copy(
                            isScanned = true,
                            statusText = "已扫描！请在米游社 App 中点击「确认登录」"
                        )
                    }

                    is QrPollState.ExpiredOrCancelled -> {
                        qrLoginStateFlow.value = qrLoginStateFlow.value.copy(
                            isScanned = false,
                            errorText = state.reason
                        )
                        return
                    }

                    is QrPollState.Confirmed -> {
                        val saveResult = withContext(Dispatchers.IO) {
                            passportSessionStore.upsertSession(state.session)
                        }
                        qrLoginStateFlow.value = QrLoginUiState(visible = false)
                        saveResult.onSuccess {
                            val roleCount = state.session.boundRoles.size
                            _events.tryEmit(
                                UiEvent.ShowMessage(
                                    "米游社登录成功并已本地加密保存，检测到 $roleCount 个绑定游戏角色"
                                )
                            )
                        }.onFailure { err ->
                            _events.tryEmit(
                                UiEvent.ShowMessage(err.message ?: "本地安全加密存储失败，未能保存登录态")
                            )
                        }
                        return
                    }
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                val isTransientNetworkError = err !is PassportApiException
                if (isTransientNetworkError && consecutiveNetworkErrors < MAX_QR_POLL_NETWORK_RETRIES) {
                    consecutiveNetworkErrors += 1
                    return@onFailure
                }
                qrLoginStateFlow.value = qrLoginStateFlow.value.copy(
                    errorText = err.message ?: "扫码状态轮询失败"
                )
                return
            }
        }
    }

    fun cancelQrLogin() {
        qrPollJob?.cancel()
        qrPollJob = null
        qrLoginStateFlow.value = QrLoginUiState(visible = false)
    }

    private fun persistSessionUpdateIfActive(updated: SavedPassportSession) {
        passportSessionStore.updateExistingSession(
            sessionKey = updated.sessionKey,
            preserveHiddenRoles = true
        ) { existing ->
            existing.copy(
                aid = updated.aid.ifBlank { existing.aid },
                mid = updated.mid.ifBlank { existing.mid },
                stoken = updated.stoken.ifBlank { existing.stoken },
                ltoken = updated.ltoken.ifBlank { existing.ltoken },
                cookieToken = updated.cookieToken.ifBlank { existing.cookieToken },
                nickname = updated.nickname.ifBlank { existing.nickname },
                deviceId = updated.deviceId.ifBlank { existing.deviceId }
            )
        }
    }

    fun refreshPassportRoles(session: SavedPassportSession) {
        if (isRefreshingPassportRolesFlow.value) return
        viewModelScope.launch {
            isRefreshingPassportRolesFlow.value = true
            try {
                val latest = passportSessionStore.sessions.value
                    .firstOrNull { it.sessionKey == session.sessionKey }
                    ?: return@launch
                passportRemoteClient.fetchBoundRoles(latest)
                    .onSuccess { roles ->
                        var restoredCount = 0
                        val saveResult = withContext(Dispatchers.IO) {
                            passportSessionStore.updateExistingSession(
                                sessionKey = latest.sessionKey,
                                preserveHiddenRoles = false
                            ) { existing ->
                                restoredCount = existing.hiddenRoleKeys.size
                                existing.copy(
                                    boundRoles = roles,
                                    hiddenRoleKeys = emptySet(),
                                    nickname = existing.nickname.ifBlank { roles.firstOrNull()?.nickname.orEmpty() }
                                )
                            }
                        }
                        saveResult
                            .onSuccess { stillPresent ->
                                if (stillPresent) {
                                    val tip = if (restoredCount > 0) {
                                        "已重新获取 ${latest.region.badgeLabel} 全部 ${roles.size} 个绑定角色（已恢复此前移除的角色）"
                                    } else {
                                        "已刷新 ${latest.region.badgeLabel} 绑定角色，共 ${roles.size} 个"
                                    }
                                    _events.tryEmit(UiEvent.ShowMessage(tip))
                                }
                            }
                            .onFailure { err ->
                                _events.tryEmit(
                                    UiEvent.ShowMessage(err.message ?: "保存刷新后的角色列表失败")
                                )
                            }
                    }
                    .onFailure { err ->
                        _events.tryEmit(UiEvent.ShowMessage("刷新角色失败：${err.message ?: "登录态可能已过期"}"))
                    }
            } finally {
                isRefreshingPassportRolesFlow.value = false
            }
        }
    }

    private fun latestSessionOrNull(sessionKey: String): SavedPassportSession? =
        passportSessionStore.sessions.value.firstOrNull { it.sessionKey == sessionKey }

    fun removeBoundRole(sessionKey: String, role: BoundGameRole) {
        viewModelScope.launch(Dispatchers.IO) {
            passportSessionStore.removeRoleFromSession(sessionKey, role.roleKey)
                .onSuccess {
                    val noteKey = dailyNoteKey(sessionKey, role.roleKey)
                    dailyNotesByKeyFlow.update { it - noteKey }
                    dailyNoteCacheStore.removeKey(noteKey)
                    val checkInKey = gameCheckInKey(sessionKey, role.roleKey)
                    checkInStatesByKeyFlow.update { it - checkInKey }
                    synchronized(checkInInfoQueryLock) {
                        queriedCheckInKeys.remove(checkInKey)
                    }
                    checkInCacheStore.removeKey(checkInKey)
                    _events.tryEmit(
                        UiEvent.ShowMessage("已移除 ${role.gameType.shortName} · ${role.displayName}（误移除可点击右上角刷新按钮重新获取）")
                    )
                }
                .onFailure { err ->
                    _events.tryEmit(UiEvent.ShowMessage(err.message ?: "保存变更失败"))
                }
        }
    }

    fun removePassportSession(sessionKey: String) {
        clearGeetestFlowForSession(sessionKey)
        cancelAutoCheckInJob()
        synchronized(dailyNoteBatchLock) {
            dailyNoteBatchJob?.cancel()
            dailyNoteBatchJob = null
            isRefreshingAllDailyNotesFlow.value = false
        }
        checkInJob?.cancel()
        checkInJob = null
        isCheckingInAllFlow.value = false
        viewModelScope.launch(Dispatchers.IO) {
            passportSessionStore.removeSession(sessionKey)
                .onSuccess {
                    val prefix = "$sessionKey::"
                    val matchesCheckInPrefix: (String) -> Boolean = { key ->
                        key.startsWith(prefix) || key.contains("::$prefix")
                    }
                    dailyNotesByKeyFlow.update { map -> map.filterKeys { !it.startsWith(prefix) } }
                    dailyNoteCacheStore.removeBySessionPrefix(prefix)
                    checkInStatesByKeyFlow.update { map -> map.filterKeys { !matchesCheckInPrefix(it) } }
                    synchronized(checkInInfoQueryLock) {
                        queriedCheckInKeys.removeAll(matchesCheckInPrefix)
                    }
                    checkInCacheStore.removeBySessionPrefix(prefix)
                    _events.tryEmit(UiEvent.ShowMessage("已退出并清除该通行证的本地加密凭证"))
                }
                .onFailure { err ->
                    _events.tryEmit(UiEvent.ShowMessage(err.message ?: "清除通行证凭证失败"))
                }
        }
    }

    // =========================================================================
    // 每日签到（游戏福利签到，支持北京时间 00:05 后静默自动签到与手动签到）
    // =========================================================================

    private sealed interface SingleCheckInResult {
        data class Signed(val summary: String) : SingleCheckInResult
        data class AlreadySigned(val summary: String) : SingleCheckInResult
        data class NeedGeetest(val request: GeetestChallengeRequest) : SingleCheckInResult
        data class Failed(val message: String) : SingleCheckInResult
    }

    private fun updateCheckInState(
        key: String,
        transform: (CheckInRecordState?) -> CheckInRecordState
    ) {
        checkInStatesByKeyFlow.update { current ->
            current + (key to transform(current[key]))
        }
    }

    private fun recordCheckInSigned(
        key: String,
        gameType: GameType,
        todayKey: String,
        totalSignDays: Int,
        awardText: String
    ) {
        checkInCacheStore.markSigned(
            key = key,
            todayKey = todayKey,
            totalSignDays = totalSignDays,
            awardText = awardText
        )
        updateCheckInState(key) {
            CheckInRecordState(
                key = key,
                gameType = gameType,
                status = CheckInStatus.SIGNED,
                isRunning = false,
                totalSignDays = totalSignDays,
                todayAwardText = awardText,
                dateKey = todayKey
            )
        }
    }

    private fun cancelAutoCheckInJob() {
        synchronized(autoCheckInLock) {
            autoCheckInJob?.cancel()
            autoCheckInJob = null
        }
    }

    private fun hydrateTodayCheckInCache(
        sessions: List<SavedPassportSession>,
        todayKey: String,
        cachedSigned: Map<String, CachedSignedItem>
    ) {
        checkInStatesByKeyFlow.update { current ->
            val merged = LinkedHashMap(current)
            merged.entries.removeAll { (_, state) ->
                state.dateKey.isNotBlank() && state.dateKey != todayKey
            }
            for (session in sessions) {
                for (role in session.boundRoles) {
                    val key = gameCheckInKey(session.sessionKey, role.roleKey)
                    val cached = cachedSigned[key]
                    if (cached != null) {
                        merged[key] = CheckInRecordState(
                            key = key,
                            gameType = role.gameType,
                            status = CheckInStatus.SIGNED,
                            totalSignDays = cached.totalSignDays,
                            todayAwardText = cached.awardText,
                            dateKey = todayKey
                        )
                    }
                }
            }
            merged
        }
    }

    /**
     * Silently runs daily game-benefit check-in for unsigned bound roles once Beijing time (UTC+8)
     * reaches 00:05. Deferred off the cold-start critical path and skips interactive CAPTCHA dialogs
     * (marking challenged roles NEED_VERIFY for manual handling in the Profile tab).
     */
    fun triggerAutoDailyCheckInIfEligible(initialDelayMillis: Long = 0L) {
        if (initialDelayMillis <= 0L && !CheckInCacheStore.isAfterDailyAutoCheckInWindow()) return
        if (isCheckingInAllFlow.value || checkInJob?.isActive == true) return
        lateinit var currentJob: Job
        currentJob = viewModelScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            try {
                if (initialDelayMillis > 0L) {
                    delay(initialDelayMillis)
                }
                val now = System.currentTimeMillis()
                if (!CheckInCacheStore.isAfterDailyAutoCheckInWindow(now)) return@launch
                if (isCheckingInAllFlow.value || checkInJob?.isActive == true) return@launch

                passportSessionStore.ensureLoaded()
                val sessions = passportSessionStore.sessions.value
                val allRoles = sessions.flatMap { session ->
                    session.boundRoles.map { role -> CheckInTarget(session, role) }
                }
                if (allRoles.isEmpty()) return@launch

                val todayKey = CheckInCacheStore.todayBeijingDateKey(now)
                val cachedSigned = checkInCacheStore.loadTodaySignedMap(todayKey)
                hydrateTodayCheckInCache(sessions, todayKey, cachedSigned)

                val states = checkInStatesByKeyFlow.value
                val eligibleTargets = allRoles.filter { target ->
                    val key = gameCheckInKey(target.session.sessionKey, target.role.roleKey)
                    val state = states[key]
                    if (state?.isRunning == true) return@filter false
                    if (state?.status == CheckInStatus.SIGNED && state.dateKey == todayKey) {
                        return@filter false
                    }
                    checkInCacheStore.shouldAutoCheckInRole(
                        key = key,
                        todayKey = todayKey,
                        nowMillis = now
                    )
                }
                if (eligibleTargets.isEmpty()) return@launch

                checkInCacheStore.recordAutoCheckInAttempt(
                    keys = eligibleTargets.map { gameCheckInKey(it.session.sessionKey, it.role.roleKey) },
                    todayKey = todayKey,
                    nowMillis = now
                )

                var signedCount = 0
                var lastSignedSummary = ""
                eligibleTargets.forEachIndexed { index, target ->
                    if (!isActive || isCheckingInAllFlow.value || checkInJob?.isActive == true) {
                        return@launch
                    }
                    val latest = latestSessionOrNull(target.session.sessionKey) ?: return@forEachIndexed
                    val key = gameCheckInKey(latest.sessionKey, target.role.roleKey)
                    val outcome = checkInRemoteClient.performGameBenefitSign(
                        session = latest,
                        role = target.role,
                        proof = null
                    )
                    when (outcome) {
                        is GameSignOutcome.Signed -> {
                            outcome.updatedSession?.let { persistSessionUpdateIfActive(it) }
                            recordCheckInSigned(
                                key = key,
                                gameType = target.role.gameType,
                                todayKey = todayKey,
                                totalSignDays = outcome.totalSignDays,
                                awardText = outcome.awardText
                            )
                            signedCount += 1
                            val label = "${target.role.gameType.shortName} · ${target.role.displayName}"
                            lastSignedSummary = if (outcome.awardText.isNotBlank()) {
                                "$label（${outcome.awardText}）"
                            } else {
                                label
                            }
                        }

                        is GameSignOutcome.AlreadySigned -> {
                            outcome.updatedSession?.let { persistSessionUpdateIfActive(it) }
                            recordCheckInSigned(
                                key = key,
                                gameType = target.role.gameType,
                                todayKey = todayKey,
                                totalSignDays = outcome.totalSignDays,
                                awardText = outcome.awardText
                            )
                        }

                        is GameSignOutcome.NeedGeetest -> {
                            outcome.updatedSession?.let { persistSessionUpdateIfActive(it) }
                            updateCheckInState(key) { prev ->
                                (prev ?: CheckInRecordState(
                                    key = key,
                                    gameType = target.role.gameType
                                )).copy(
                                    status = CheckInStatus.NEED_VERIFY,
                                    isRunning = false,
                                    message = "自动签到触发人机验证，请前往「我的」手动验证",
                                    dateKey = todayKey
                                )
                            }
                        }

                        is GameSignOutcome.Failed -> {
                            updateCheckInState(key) { prev ->
                                (prev ?: CheckInRecordState(
                                    key = key,
                                    gameType = target.role.gameType
                                )).copy(
                                    status = CheckInStatus.ERROR,
                                    isRunning = false,
                                    message = outcome.message,
                                    dateKey = todayKey
                                )
                            }
                        }
                    }
                    if (index < eligibleTargets.lastIndex) {
                        delay(400L)
                    }
                }

                if (signedCount > 0) {
                    val toast = if (signedCount == 1 && lastSignedSummary.isNotBlank()) {
                        "每日签到成功：$lastSignedSummary"
                    } else {
                        "每日签到成功：已自动完成 $signedCount 个角色福利签到"
                    }
                    _events.tryEmit(UiEvent.ShowMessage(toast))
                }
            } finally {
                synchronized(autoCheckInLock) {
                    if (autoCheckInJob === currentJob) {
                        autoCheckInJob = null
                    }
                }
            }
        }
        val started = synchronized(autoCheckInLock) {
            if (autoCheckInJob?.isActive == true) {
                false
            } else {
                autoCheckInJob = currentJob
                true
            }
        }
        if (started) {
            currentJob.start()
        } else {
            currentJob.cancel()
        }
    }

    fun loadTodayCheckInStatusIfNeeded() {
        viewModelScope.launch(Dispatchers.IO) {
            passportSessionStore.ensureLoaded()
            val sessions = passportSessionStore.sessions.value
            if (sessions.none { it.boundRoles.isNotEmpty() }) return@launch

            val todayKey = CheckInCacheStore.todayBeijingDateKey()
            val cachedSigned = checkInCacheStore.loadTodaySignedMap(todayKey)
            hydrateTodayCheckInCache(sessions, todayKey, cachedSigned)

            val allTargets = sessions.flatMap { session ->
                session.boundRoles.map { role -> session to role }
            }
            val pendingTargets = synchronized(checkInInfoQueryLock) {
                if (queriedCheckInKeysDate != todayKey) {
                    queriedCheckInKeysDate = todayKey
                    queriedCheckInKeys.clear()
                }
                allTargets.filter { (session, role) ->
                    val key = gameCheckInKey(session.sessionKey, role.roleKey)
                    val current = checkInStatesByKeyFlow.value[key]
                    key !in cachedSigned &&
                        key !in queriedCheckInKeys &&
                        current?.isRunning != true &&
                        !(current?.status == CheckInStatus.SIGNED && current.dateKey == todayKey)
                }
            }
            if (pendingTargets.isEmpty()) return@launch
            delay(400L)

            pendingTargets.forEachIndexed { index, (session, role) ->
                if (!isActive) return@launch
                val key = gameCheckInKey(session.sessionKey, role.roleKey)
                val current = checkInStatesByKeyFlow.value[key]
                if (current?.isRunning == true ||
                    (current?.status == CheckInStatus.SIGNED && current.dateKey == todayKey)
                ) {
                    return@forEachIndexed
                }
                val latestSession = latestSessionOrNull(session.sessionKey) ?: return@forEachIndexed
                checkInRemoteClient.fetchGameSignInfo(latestSession, role).onSuccess { info ->
                    synchronized(checkInInfoQueryLock) {
                        if (queriedCheckInKeysDate == todayKey) {
                            queriedCheckInKeys.add(key)
                        }
                    }
                    info.updatedSession?.let { persistSessionUpdateIfActive(it) }
                    val existing = checkInStatesByKeyFlow.value[key]
                    if (existing?.isRunning == true) return@onSuccess
                    if (info.isSigned) {
                        recordCheckInSigned(
                            key = key,
                            gameType = role.gameType,
                            todayKey = todayKey,
                            totalSignDays = info.totalSignDays,
                            awardText = info.todayAwardText
                        )
                    } else {
                        updateCheckInState(key) {
                            CheckInRecordState(
                                key = key,
                                gameType = role.gameType,
                                status = CheckInStatus.NOT_SIGNED,
                                totalSignDays = info.totalSignDays,
                                todayAwardText = info.todayAwardText,
                                dateKey = todayKey
                            )
                        }
                    }
                }
                if (index < pendingTargets.lastIndex) {
                    delay(200L)
                }
            }
        }
    }

    fun runAllCheckIns() {
        if (isCheckingInAllFlow.value || checkInJob?.isActive == true) return
        cancelAutoCheckInJob()
        checkInJob = viewModelScope.launch(Dispatchers.IO) {
            passportSessionStore.ensureLoaded()
            val sessions = passportSessionStore.sessions.value
            val allRoles = sessions.flatMap { session ->
                session.boundRoles.map { role -> CheckInTarget(session, role) }
            }
            if (allRoles.isEmpty()) {
                _events.tryEmit(UiEvent.ShowMessage("暂无已登录的绑定角色，请先在「同步」页扫码登录"))
                return@launch
            }

            val todayKey = CheckInCacheStore.todayBeijingDateKey()
            val cachedSigned = checkInCacheStore.loadTodaySignedMap(todayKey)
            hydrateTodayCheckInCache(sessions, todayKey, cachedSigned)

            val states = checkInStatesByKeyFlow.value
            val queue = allRoles.filterNot { target ->
                val key = gameCheckInKey(target.session.sessionKey, target.role.roleKey)
                if (key in cachedSigned) {
                    true
                } else {
                    val state = states[key]
                    state?.status == CheckInStatus.SIGNED && state.dateKey == todayKey
                }
            }

            if (queue.isNotEmpty()) {
                runCheckInQueueInternal(queue, firstProof = null)
                return@launch
            }

            val missingInfoTargets = allRoles.filter { target ->
                val key = gameCheckInKey(target.session.sessionKey, target.role.roleKey)
                val state = states[key]
                state == null || state.totalSignDays <= 0 || state.todayAwardText.isBlank()
            }
            if (missingInfoTargets.isNotEmpty()) {
                isCheckingInAllFlow.value = true
                try {
                    missingInfoTargets.forEachIndexed { index, target ->
                        if (!isActive) return@launch
                        val latestSession = latestSessionOrNull(target.session.sessionKey)
                            ?: return@forEachIndexed
                        val key = gameCheckInKey(latestSession.sessionKey, target.role.roleKey)
                        checkInRemoteClient.fetchGameSignInfo(latestSession, target.role).onSuccess { info ->
                            info.updatedSession?.let { persistSessionUpdateIfActive(it) }
                            if (info.isSigned) {
                                recordCheckInSigned(
                                    key = key,
                                    gameType = target.role.gameType,
                                    todayKey = todayKey,
                                    totalSignDays = info.totalSignDays,
                                    awardText = info.todayAwardText
                                )
                            }
                        }
                        if (index < missingInfoTargets.lastIndex) {
                            delay(200L)
                        }
                    }
                } finally {
                    isCheckingInAllFlow.value = false
                }
            }
            _events.tryEmit(UiEvent.ShowMessage("今日全部角色均已完成签到"))
        }
    }

    fun runSingleGameBenefitSign(session: SavedPassportSession, role: BoundGameRole) {
        if (isCheckingInAllFlow.value || checkInJob?.isActive == true) return
        cancelAutoCheckInJob()
        val latestSession = latestSessionOrNull(session.sessionKey) ?: return
        processCheckInQueue(
            queue = listOf(CheckInTarget(latestSession, role)),
            firstProof = null
        )
    }

    private fun processCheckInQueue(
        queue: List<CheckInTarget>,
        firstProof: GeetestProof?
    ) {
        if (queue.isEmpty()) return
        checkInJob = viewModelScope.launch(Dispatchers.IO) {
            runCheckInQueueInternal(queue, firstProof)
        }
    }

    private suspend fun runCheckInQueueInternal(
        queue: List<CheckInTarget>,
        firstProof: GeetestProof?
    ) {
        isCheckingInAllFlow.value = true
        var signedCount = 0
        var alreadyCount = 0
        var failedCount = 0
        var lastSummary = ""
        var pausedForGeetest = false
        try {
            for (index in queue.indices) {
                if (!kotlin.coroutines.coroutineContext.isActive) break
                val rawTarget = queue[index]
                val latest = latestSessionOrNull(rawTarget.session.sessionKey) ?: continue
                val target = rawTarget.copy(session = latest)
                val proofForItem = if (index == 0) firstProof else null
                when (val result = executeSingleCheckIn(target, proofForItem)) {
                    is SingleCheckInResult.Signed -> {
                        signedCount += 1
                        lastSummary = result.summary
                    }

                    is SingleCheckInResult.AlreadySigned -> {
                        alreadyCount += 1
                        lastSummary = result.summary
                    }

                    is SingleCheckInResult.NeedGeetest -> {
                        val claimed = tryClaimGeetest(
                            request = result.request,
                            flow = PendingGeetestFlow.CheckIn(
                                paused = target,
                                remainingQueue = queue.drop(index + 1)
                            )
                        )
                        if (claimed) {
                            pausedForGeetest = true
                            break
                        } else {
                            failedCount += 1
                            lastSummary = "已有其他安全验证正在进行，请完成后重试签到"
                            val key = gameCheckInKey(target.session.sessionKey, target.role.roleKey)
                            updateCheckInState(key) { prev ->
                                (prev ?: CheckInRecordState(
                                    key = key,
                                    gameType = target.role.gameType
                                )).copy(
                                    status = CheckInStatus.NEED_VERIFY,
                                    isRunning = false,
                                    message = lastSummary,
                                    dateKey = CheckInCacheStore.todayBeijingDateKey()
                                )
                            }
                        }
                    }

                    is SingleCheckInResult.Failed -> {
                        failedCount += 1
                        lastSummary = result.message
                    }
                }
                if (index < queue.lastIndex) {
                    delay(350L)
                }
            }
        } finally {
            isCheckingInAllFlow.value = false
        }

        if (!pausedForGeetest) {
            val toast = if (queue.size == 1 && lastSummary.isNotBlank()) {
                lastSummary
            } else {
                buildString {
                    append("签到完成：成功 $signedCount 项")
                    if (alreadyCount > 0) append("，已签 $alreadyCount 项")
                    if (failedCount > 0) append("，失败 $failedCount 项")
                }
            }
            _events.tryEmit(UiEvent.ShowMessage(toast))
        }
    }

    private suspend fun executeSingleCheckIn(
        target: CheckInTarget,
        proof: GeetestProof?
    ): SingleCheckInResult {
        val todayKey = CheckInCacheStore.todayBeijingDateKey()
        val key = gameCheckInKey(target.session.sessionKey, target.role.roleKey)
        updateCheckInState(key) { prev ->
            (prev ?: CheckInRecordState(
                key = key,
                gameType = target.role.gameType
            )).copy(isRunning = true, message = "")
        }
        val outcome = try {
            checkInRemoteClient.performGameBenefitSign(target.session, target.role, proof)
        } catch (e: CancellationException) {
            updateCheckInState(key) { prev ->
                (prev ?: CheckInRecordState(
                    key = key,
                    gameType = target.role.gameType,
                    dateKey = todayKey
                )).copy(isRunning = false)
            }
            throw e
        }
        return when (outcome) {
            is GameSignOutcome.Signed -> {
                outcome.updatedSession?.let { persistSessionUpdateIfActive(it) }
                recordCheckInSigned(
                    key = key,
                    gameType = target.role.gameType,
                    todayKey = todayKey,
                    totalSignDays = outcome.totalSignDays,
                    awardText = outcome.awardText
                )
                val label = "${target.role.gameType.shortName} · ${target.role.displayName}"
                val summary = if (outcome.awardText.isNotBlank()) {
                    "$label 签到成功（${outcome.awardText}）"
                } else {
                    "$label 签到成功"
                }
                SingleCheckInResult.Signed(summary)
            }

            is GameSignOutcome.AlreadySigned -> {
                outcome.updatedSession?.let { persistSessionUpdateIfActive(it) }
                recordCheckInSigned(
                    key = key,
                    gameType = target.role.gameType,
                    todayKey = todayKey,
                    totalSignDays = outcome.totalSignDays,
                    awardText = outcome.awardText
                )
                SingleCheckInResult.AlreadySigned(
                    "${target.role.gameType.shortName} · ${target.role.displayName} 今日已签到"
                )
            }

            is GameSignOutcome.NeedGeetest -> {
                outcome.updatedSession?.let { persistSessionUpdateIfActive(it) }
                updateCheckInState(key) { prev ->
                    (prev ?: CheckInRecordState(
                        key = key,
                        gameType = target.role.gameType
                    )).copy(
                        status = CheckInStatus.NEED_VERIFY,
                        isRunning = false,
                        message = "需要完成人机验证",
                        dateKey = todayKey
                    )
                }
                SingleCheckInResult.NeedGeetest(
                    GeetestChallengeRequest(
                        targetKey = key,
                        title = "${target.role.gameType.shortName} · 游戏福利安全验证",
                        subtitle = "${target.role.displayName} (UID ${target.role.gameUid}) 触发人机验证，完成后自动继续签到",
                        gt = outcome.gt,
                        challenge = outcome.challenge,
                        fallbackWebUrl = outcome.fallbackWebUrl,
                        sessionKey = target.session.sessionKey,
                        gameType = target.role.gameType,
                        roleKey = target.role.roleKey
                    )
                )
            }

            is GameSignOutcome.Failed -> {
                updateCheckInState(key) { prev ->
                    (prev ?: CheckInRecordState(
                        key = key,
                        gameType = target.role.gameType
                    )).copy(
                        status = CheckInStatus.ERROR,
                        isRunning = false,
                        message = outcome.message,
                        dateKey = todayKey
                    )
                }
                SingleCheckInResult.Failed(outcome.message)
            }
        }
    }

    fun submitGeetestProof(proof: GeetestProof) {
        when (val flow = takeActiveGeetestFlow()) {
            is PendingGeetestFlow.DailyNote -> {
                val pausedDailyNote = flow.paused
                val remainingBatch = flow.remainingQueue
                viewModelScope.launch(Dispatchers.IO) {
                    val latestSession = latestSessionOrNull(pausedDailyNote.session.sessionKey)
                        ?: return@launch
                    fetchDailyNoteInternal(
                        session = latestSession,
                        role = pausedDailyNote.role,
                        allowInteractiveVerify = false,
                        geetestProof = proof,
                        geetestPrompt = pausedDailyNote.prompt
                    )
                    if (remainingBatch.isNotEmpty()) {
                        delay(500L)
                        launchDailyNoteBatch(remainingBatch, allowInteractiveVerify = true)
                    }
                }
            }

            is PendingGeetestFlow.CheckIn -> {
                val resumeQueue = listOf(flow.paused) + flow.remainingQueue
                processCheckInQueue(resumeQueue, firstProof = proof)
            }

            null -> Unit
        }
    }

    fun cancelGeetestChallenge() {
        when (val flow = takeActiveGeetestFlow()) {
            is PendingGeetestFlow.DailyNote -> {
                val pausedDailyNote = flow.paused
                val key = dailyNoteKey(pausedDailyNote.session.sessionKey, pausedDailyNote.role.roleKey)
                dailyNotesByKeyFlow.update { current ->
                    current + (
                        key to RoleDailyNoteState.Error(
                            message = "已取消安全验证，点击右上角刷新可重新验证",
                            previous = pausedDailyNote.previous
                        )
                    )
                }
            }

            is PendingGeetestFlow.CheckIn -> {
                isCheckingInAllFlow.value = false
                val paused = flow.paused
                val todayKey = CheckInCacheStore.todayBeijingDateKey()
                val key = gameCheckInKey(paused.session.sessionKey, paused.role.roleKey)
                updateCheckInState(key) { prev ->
                    (prev ?: CheckInRecordState(key = key, gameType = paused.role.gameType)).copy(
                        status = CheckInStatus.NEED_VERIFY,
                        isRunning = false,
                        message = "已取消验证，点击可重新验证",
                        dateKey = todayKey
                    )
                }
            }

            null -> Unit
        }
    }

    // =========================================================================
    // 正式版更新检查（手动触发 + 48 小时静默自动检查）
    // =========================================================================

    private fun isAppUpdateDownloadingOrVerifying(): Boolean {
        val state = appUpdateDownloadStateFlow.value
        return appUpdateDownloadJob?.isActive == true ||
            state is AppUpdateDownloadState.Downloading ||
            state is AppUpdateDownloadState.Verifying
    }

    private fun resetStaleDownloadIfDifferentTag(targetTagName: String) {
        val currentDownloadTag = when (val dl = appUpdateDownloadStateFlow.value) {
            is AppUpdateDownloadState.Downloading -> dl.tagName
            is AppUpdateDownloadState.Verifying -> dl.tagName
            is AppUpdateDownloadState.ReadyToInstall -> dl.tagName
            is AppUpdateDownloadState.Failed -> dl.tagName
            AppUpdateDownloadState.Idle -> null
        }
        if (currentDownloadTag != null && currentDownloadTag != targetTagName) {
            resetAppUpdateDownloadState()
        }
    }

    fun triggerAutoUpdateCheckIfEligible(initialDelayMillis: Long = 2500L) {
        if (autoUpdateCheckedInProcess.get()) return
        if (autoUpdateCheckJob?.isActive == true) return
        if (appUpdateStateFlow.value is AppUpdateState.Checking) return
        if (isAppUpdateDownloadingOrVerifying()) return

        autoUpdateCheckJob = viewModelScope.launch(Dispatchers.IO) {
            if (initialDelayMillis > 0L) {
                delay(initialDelayMillis)
            }
            if (autoUpdateCheckedInProcess.get()) return@launch
            if (appUpdateStateFlow.value is AppUpdateState.Checking) return@launch
            if (isAppUpdateDownloadingOrVerifying()) return@launch

            val now = System.currentTimeMillis()
            val lastCheck = userPreferencesStore.loadLastAutoUpdateCheckMillis()
            if (!isAutoUpdateCheckDue(lastCheckMillis = lastCheck, nowMillis = now)) {
                autoUpdateCheckedInProcess.set(true)
                return@launch
            }
            if (!autoUpdateCheckedInProcess.compareAndSet(false, true)) return@launch

            when (
                val result = appUpdateChecker.checkLatestFormalRelease(
                    currentVersion = BuildConfig.VERSION_NAME,
                    currentVersionCode = BuildConfig.VERSION_CODE,
                    forceRefresh = false
                )
            ) {
                is AppUpdateState.UpToDate -> {
                    userPreferencesStore.saveLastAutoUpdateCheckMillis(now)
                    if (appUpdateStateFlow.value is AppUpdateState.Idle) {
                        appUpdateStateFlow.value = result
                    }
                }

                is AppUpdateState.UpdateAvailable -> {
                    userPreferencesStore.saveLastAutoUpdateCheckMillis(now)
                    resetStaleDownloadIfDifferentTag(result.info.tagName)
                    appUpdateStateFlow.value = result
                    val shouldPrompt = shouldAutoPromptUpdate(
                        tagName = result.info.tagName,
                        dismissedTag = userPreferencesStore.loadDismissedUpdateTag(),
                        isSyncing = isSyncingFlow.value,
                        hasPendingGeetest = pendingGeetestChallengeFlow.value != null
                    )
                    if (shouldPrompt) {
                        showUpdateDialogFlow.value = true
                    }
                }

                is AppUpdateState.Error,
                AppUpdateState.Idle,
                AppUpdateState.Checking -> Unit
            }
        }
    }

    fun checkForFormalUpdate(forceRefresh: Boolean = false) {
        if (appUpdateStateFlow.value is AppUpdateState.Checking) return
        autoUpdateCheckJob?.cancel()
        autoUpdateCheckJob = null
        if (forceRefresh) {
            resetAppUpdateDownloadState()
        }
        appUpdateStateFlow.value = AppUpdateState.Checking
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            when (
                val result = appUpdateChecker.checkLatestFormalRelease(
                    currentVersion = BuildConfig.VERSION_NAME,
                    currentVersionCode = BuildConfig.VERSION_CODE,
                    forceRefresh = forceRefresh
                )
            ) {
                is AppUpdateState.UpdateAvailable -> {
                    userPreferencesStore.saveLastAutoUpdateCheckMillis(now)
                    autoUpdateCheckedInProcess.set(true)
                    resetStaleDownloadIfDifferentTag(result.info.tagName)
                    appUpdateStateFlow.value = result
                    showUpdateDialogFlow.value = true
                }

                is AppUpdateState.UpToDate -> {
                    userPreferencesStore.saveLastAutoUpdateCheckMillis(now)
                    autoUpdateCheckedInProcess.set(true)
                    resetAppUpdateDownloadState()
                    appUpdateStateFlow.value = result
                    _events.tryEmit(UiEvent.ShowMessage("当前已是最新正式版 (v${BuildConfig.VERSION_NAME})"))
                }

                is AppUpdateState.Error -> {
                    appUpdateStateFlow.value = result
                    _events.tryEmit(UiEvent.ShowMessage(result.message))
                }

                else -> {
                    appUpdateStateFlow.value = result
                }
            }
        }
    }

    fun startAppUpdateDownload(info: AppUpdateInfo) {
        val currentState = appUpdateDownloadStateFlow.value
        val activeSameTag = appUpdateDownloadJob?.isActive == true && (
            (currentState is AppUpdateDownloadState.Downloading && currentState.tagName == info.tagName) ||
                (currentState is AppUpdateDownloadState.Verifying && currentState.tagName == info.tagName)
            )
        if (activeSameTag) return

        appUpdateDownloadJob?.cancel()
        appUpdateDownloadJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val finalState = appUpdateDownloader.downloadApk(info) { state ->
                    appUpdateDownloadStateFlow.value = state
                }
                appUpdateDownloadStateFlow.value = finalState
                if (finalState is AppUpdateDownloadState.Failed) {
                    _events.tryEmit(UiEvent.ShowMessage(finalState.message))
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                val failed = AppUpdateDownloadState.Failed(
                    tagName = info.tagName,
                    message = "下载更新失败，请重试或改用浏览器下载"
                )
                appUpdateDownloadStateFlow.value = failed
                _events.tryEmit(UiEvent.ShowMessage(failed.message))
            }
        }
    }

    fun cancelAppUpdateDownload() {
        appUpdateDownloadJob?.cancel()
        appUpdateDownloadJob = null
        appUpdateDownloadStateFlow.value = AppUpdateDownloadState.Idle
    }

    fun resetAppUpdateDownloadState() {
        appUpdateDownloadJob?.cancel()
        appUpdateDownloadJob = null
        appUpdateDownloadStateFlow.value = AppUpdateDownloadState.Idle
    }

    fun openUpdateDialog() {
        if (appUpdateStateFlow.value is AppUpdateState.UpdateAvailable) {
            showUpdateDialogFlow.value = true
        }
    }

    fun dismissUpdateDialog() {
        showUpdateDialogFlow.value = false
    }

    fun dismissUpdateForVersion(tagName: String) {
        userPreferencesStore.saveDismissedUpdateTag(tagName)
        showUpdateDialogFlow.value = false
    }

    // =========================================================================
    // 实时便笺（原神 / 崩坏：星穹铁道 / 绝区零）
    // =========================================================================

    private fun hydrateDailyNoteCacheIfNeeded() {
        if (dailyNoteCacheHydrated) return
        val snapshot = dailyNoteCacheStore.loadSnapshot()
        if (snapshot.notesByKey.isNotEmpty()) {
            dailyNotesByKeyFlow.update { currentMap ->
                val merged = LinkedHashMap(currentMap)
                var changed = false
                for ((key, note) in snapshot.notesByKey) {
                    if (key !in merged) {
                        merged[key] = RoleDailyNoteState.Success(note)
                        changed = true
                    }
                }
                if (changed) merged else currentMap
            }
        }
        dailyNoteCacheHydrated = true
    }

    fun persistDailyNotesSnapshot() {
        val currentMap = dailyNotesByKeyFlow.value
        if (currentMap.isEmpty()) return
        val notes = LinkedHashMap<String, RoleDailyNote>()
        for ((key, state) in currentMap) {
            val note = when (state) {
                is RoleDailyNoteState.Success -> state.note
                is RoleDailyNoteState.Loading -> state.previous
                is RoleDailyNoteState.Error -> state.previous
                RoleDailyNoteState.Idle -> null
            }
            if (note != null) {
                notes[key] = note
            }
        }
        if (notes.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                dailyNoteCacheStore.persistCurrentState(notes)
            }
        }
    }

    fun loadDailyNotesIfNeeded() {
        viewModelScope.launch(Dispatchers.IO) {
            passportSessionStore.ensureLoaded()
            hydrateDailyNoteCacheIfNeeded()
            val snapshot = dailyNoteCacheStore.loadSnapshot()
            val sessions = passportSessionStore.sessions.value
            val now = System.currentTimeMillis()
            val currentMap = dailyNotesByKeyFlow.value
            val targets = buildList {
                for (session in sessions) {
                    for (role in session.boundRoles) {
                        val key = dailyNoteKey(session.sessionKey, role.roleKey)
                        val existing = currentMap[key]
                        if (existing is RoleDailyNoteState.Loading) continue
                        val cachedNote = (existing as? RoleDailyNoteState.Success)?.note
                            ?: snapshot.notesByKey[key]
                        val lastAutoAt = snapshot.lastAutoQueryAtByKey[key]
                        if (DailyNoteCacheStore.shouldAutoRefreshRole(
                                cachedNote = cachedNote,
                                lastAutoQueryAtMillis = lastAutoAt,
                                nowMillis = now
                            )
                        ) {
                            add(session to role)
                        }
                    }
                }
            }
            val shouldSkip = synchronized(dailyNoteBatchLock) { dailyNoteBatchJob?.isActive == true }
            if (targets.isEmpty() || shouldSkip) return@launch
            dailyNoteCacheStore.recordAutoQueryAttempt(
                keys = targets.map { (session, role) -> dailyNoteKey(session.sessionKey, role.roleKey) },
                timestampMillis = now
            )
            launchDailyNoteBatch(targets, allowInteractiveVerify = false)
        }
    }

    fun refreshAllDailyNotes() {
        synchronized(dailyNoteBatchLock) {
            if (isRefreshingAllDailyNotesFlow.value || dailyNoteBatchJob?.isActive == true) return
            isRefreshingAllDailyNotesFlow.value = true
        }
        viewModelScope.launch(Dispatchers.IO) {
            passportSessionStore.ensureLoaded()
            hydrateDailyNoteCacheIfNeeded()
            val targets = passportSessionStore.sessions.value.flatMap { session ->
                session.boundRoles.map { role -> session to role }
            }
            if (targets.isEmpty()) {
                isRefreshingAllDailyNotesFlow.value = false
                _events.tryEmit(UiEvent.ShowMessage("暂无已登录的绑定角色，请先在「同步」页扫码登录"))
                return@launch
            }
            launchDailyNoteBatch(targets, allowInteractiveVerify = true)
        }
    }

    private fun launchDailyNoteBatch(
        targets: List<Pair<SavedPassportSession, BoundGameRole>>,
        allowInteractiveVerify: Boolean
    ) {
        lateinit var currentJob: Job
        currentJob = viewModelScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            isRefreshingAllDailyNotesFlow.value = true
            try {
                for (index in targets.indices) {
                    if (!isActive) return@launch
                    val (session, role) = targets[index]
                    val latestSession = passportSessionStore.sessions.value
                        .firstOrNull { it.sessionKey == session.sessionKey } ?: continue
                    val pausedForGeetest = fetchDailyNoteInternal(
                        session = latestSession,
                        role = role,
                        allowInteractiveVerify = allowInteractiveVerify,
                        remainingBatch = targets.drop(index + 1)
                    )
                    if (pausedForGeetest) {
                        break
                    }
                    if (index < targets.lastIndex) {
                        delay(500L)
                    }
                }
            } finally {
                synchronized(dailyNoteBatchLock) {
                    if (dailyNoteBatchJob === currentJob) {
                        dailyNoteBatchJob = null
                        isRefreshingAllDailyNotesFlow.value = false
                    }
                }
            }
        }
        synchronized(dailyNoteBatchLock) {
            dailyNoteBatchJob?.cancel()
            dailyNoteBatchJob = currentJob
        }
        currentJob.start()
    }

    fun refreshSingleDailyNote(session: SavedPassportSession, role: BoundGameRole) {
        val key = dailyNoteKey(session.sessionKey, role.roleKey)
        if (dailyNotesByKeyFlow.value[key] is RoleDailyNoteState.Loading) return
        viewModelScope.launch(Dispatchers.IO) {
            val latestSession = passportSessionStore.sessions.value
                .firstOrNull { it.sessionKey == session.sessionKey } ?: return@launch
            fetchDailyNoteInternal(
                session = latestSession,
                role = role,
                allowInteractiveVerify = true
            )
        }
    }

    private suspend fun fetchDailyNoteInternal(
        session: SavedPassportSession,
        role: BoundGameRole,
        allowInteractiveVerify: Boolean = false,
        geetestProof: GeetestProof? = null,
        geetestPrompt: DailyNoteGeetestPrompt? = null,
        remainingBatch: List<Pair<SavedPassportSession, BoundGameRole>> = emptyList()
    ): Boolean {
        val key = dailyNoteKey(session.sessionKey, role.roleKey)
        val previous = when (val prevState = dailyNotesByKeyFlow.value[key]) {
            is RoleDailyNoteState.Success -> prevState.note
            is RoleDailyNoteState.Loading -> prevState.previous
            is RoleDailyNoteState.Error -> prevState.previous
            else -> null
        }
        dailyNotesByKeyFlow.update { it + (key to RoleDailyNoteState.Loading(previous)) }

        val allowWidgetFallback = session.boundRoles.count { it.gameType == role.gameType } == 1
        var pausedForGeetest = false
        val fetchResult = try {
            dailyNoteRemoteClient.fetchRoleDailyNote(
                session = session,
                role = role,
                allowWidgetFallback = allowWidgetFallback,
                allowInteractiveVerify = allowInteractiveVerify,
                geetestProof = geetestProof,
                geetestPrompt = geetestPrompt
            )
        } catch (e: CancellationException) {
            dailyNotesByKeyFlow.update { current ->
                if (previous != null) current + (key to RoleDailyNoteState.Success(previous)) else current - key
            }
            throw e
        }

        fetchResult.onSuccess { outcome ->
            val updatedSession = outcome.updatedSession
            if (updatedSession != null) {
                persistSessionUpdateIfActive(updatedSession)
            }
            dailyNoteCacheStore.saveNote(
                key = key,
                note = outcome.note,
                markAutoQueryTimestamp = true
            )
            dailyNotesByKeyFlow.update { it + (key to RoleDailyNoteState.Success(outcome.note)) }
        }.onFailure { err ->
            if (err is CancellationException) {
                dailyNotesByKeyFlow.update { current ->
                    if (previous != null) current + (key to RoleDailyNoteState.Success(previous)) else current - key
                }
                throw err
            }
            if (err is DailyNoteNeedGeetestException) {
                err.prompt.updatedSession?.let { persistSessionUpdateIfActive(it) }
                val claimed = tryClaimGeetest(
                    request = GeetestChallengeRequest(
                        targetKey = key,
                        title = "${role.gameType.shortName} · 实时便笺安全验证",
                        subtitle = "${role.displayName} (UID ${role.gameUid}) 触发米游社人机验证，完成后自动刷新便笺",
                        gt = err.prompt.gt,
                        challenge = err.prompt.challenge,
                        fallbackWebUrl = err.prompt.fallbackWebUrl,
                        sessionKey = session.sessionKey,
                        gameType = role.gameType,
                        roleKey = role.roleKey
                    ),
                    flow = PendingGeetestFlow.DailyNote(
                        paused = PausedDailyNoteVerify(
                            session = err.prompt.updatedSession ?: session,
                            role = role,
                            prompt = err.prompt,
                            previous = previous
                        ),
                        remainingQueue = remainingBatch
                    )
                )
                if (claimed) {
                    pausedForGeetest = true
                    // Keep card in Loading state while Geetest dialog is open instead of flashing red Error
                    return@onFailure
                }
                dailyNotesByKeyFlow.update { current ->
                    current + (
                        key to RoleDailyNoteState.Error(
                            message = "已有其他安全验证正在进行，请完成后刷新重试",
                            previous = previous
                        )
                    )
                }
                return@onFailure
            }
            dailyNotesByKeyFlow.update { current ->
                current + (
                    key to RoleDailyNoteState.Error(
                        message = err.message ?: "获取实时便笺失败，请稍后重试",
                        previous = previous
                    )
                )
            }
        }
        return pausedForGeetest
    }

    private data class PassportRoleSyncOutcome(
        val game: GameType,
        val uid: String,
        val detailedNewlyAdded: Int,
        val detailedTotalStored: Int,
        val officialSCount: Int? = null,
        val officialWarning: String? = null
    )

    private suspend fun syncSinglePassportRole(
        session: SavedPassportSession,
        role: BoundGameRole,
        fullSync: Boolean,
        progressPrefix: String = ""
    ): PassportRoleSyncOutcome {
        fun prefixStatus(text: String): String =
            if (progressPrefix.isBlank()) text else "$progressPrefix$text"

        var detailedNewlyAdded = 0
        var detailedTotalStored = 0
        var resolvedUid = role.gameUid.trim()
        var detailedSyncError: Exception? = null

        // Phase 1: Standard 6-month detailed records -> `gacha_records` (UIGF-compliant)
        try {
            val parsedUrl = passportRemoteClient.generateGachaUrl(session, role).getOrThrow()
            val summary = repository.syncFromParsedUrl(
                parsedUrl = parsedUrl,
                fullSync = fullSync,
                preferredNickname = role.nickname,
                onProgress = { p ->
                    syncProgressFlow.value = p.copy(statusText = prefixStatus(p.statusText))
                }
            ).getOrThrow()
            resolvedUid = summary.uid
            detailedNewlyAdded = summary.newlyAddedCount
            detailedTotalStored = summary.totalStoredCount
        } catch (err: CancellationException) {
            throw err
        } catch (err: Exception) {
            // For ZZZ, if no detailed records exist in the past 6 months (retcode 0), still attempt Phase 2
            val isZzzEmptyRecent = role.gameType == GameType.ZZZ &&
                err is GachaApiException &&
                err.retcode == 0
            if (isZzzEmptyRecent) {
                detailedSyncError = err
            } else {
                throw err
            }
        }

        // Phase 2: ZZZ Miyoushe all-time S-rank stats -> isolated `zzz_official_*` tables only
        var officialSCount: Int? = null
        var officialWarning: String? = null
        if (role.gameType == GameType.ZZZ) {
            val latestSession = passportSessionStore.sessions.value
                .firstOrNull { it.sessionKey == session.sessionKey } ?: session
            val officialResult = zzzOfficialGachaRemoteClient.fetchOfficialGachaData(
                session = latestSession,
                role = role,
                onProgress = { p ->
                    syncProgressFlow.value = p.copy(statusText = prefixStatus(p.statusText))
                }
            )
            officialResult.onSuccess { outcome ->
                outcome.updatedSession?.let { persistSessionUpdateIfActive(it) }
                val hasOfficialData = outcome.summaries.any { it.totalCount > 0 } ||
                    outcome.sRankRecords.isNotEmpty()
                if (hasOfficialData) {
                    repository.saveZzzOfficialGachaData(
                        uid = outcome.uid,
                        region = outcome.region,
                        preferredNickname = role.nickname,
                        summaries = outcome.summaries,
                        sRankRecords = outcome.sRankRecords
                    )
                    resolvedUid = outcome.uid
                    officialSCount = outcome.sRankRecords.size
                } else if (detailedSyncError != null) {
                    throw detailedSyncError
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                if (detailedSyncError != null) {
                    throw detailedSyncError
                }
                officialWarning = err.message ?: "米游社开服统计接口暂不可用"
            }
        }

        return PassportRoleSyncOutcome(
            game = role.gameType,
            uid = resolvedUid,
            detailedNewlyAdded = detailedNewlyAdded,
            detailedTotalStored = detailedTotalStored,
            officialSCount = officialSCount,
            officialWarning = officialWarning
        )
    }

    /**
     * Launches a single-flight sync job using CoroutineStart.LAZY so `syncJob` is assigned before
     * the coroutine body starts (preventing UninitializedPropertyAccessException or stuck
     * `isSyncingFlow` when a synchronous failure completes before `launch` returns on Main.immediate).
     */
    private fun launchSyncJob(
        initialProgress: FetchProgress? = null,
        block: suspend CoroutineScope.() -> Unit
    ) {
        if (isSyncingFlow.value) return
        isSyncingFlow.value = true
        syncProgressFlow.value = initialProgress
        lateinit var currentJob: Job
        currentJob = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                block()
            } finally {
                if (syncJob === currentJob) {
                    syncJob = null
                    isSyncingFlow.value = false
                    syncProgressFlow.value = null
                }
            }
        }
        syncJob = currentJob
        currentJob.start()
    }

    fun syncBoundRole(session: SavedPassportSession, role: BoundGameRole) {
        if (isSyncingFlow.value) return
        if (!role.supportsDirectPassportSync(session.region)) {
            _events.tryEmit(
                UiEvent.ShowMessage(
                    "${role.gameType.displayName}国服受米游社接口限制，请使用下方「云游戏」或「抽卡链接 URL」拉取"
                )
            )
            return
        }
        val fullSync = fullSyncModeFlow.value

        launchSyncJob(
            initialProgress = FetchProgress(
                game = role.gameType,
                currentBannerName = role.displayName,
                currentBannerIndex = 0,
                totalBanners = role.gameType.banners.size,
                currentPage = 0,
                totalFetched = 0,
                statusText = "正在通过 ${session.region.badgeLabel} 申请 ${role.gameType.shortName} 抽卡凭证..."
            )
        ) {
            try {
                val outcome = syncSinglePassportRole(
                    session = session,
                    role = role,
                    fullSync = fullSync
                )
                persistActiveSelection(outcome.game, outcome.uid)
                val msg = buildString {
                    append("${outcome.game.shortName} ${role.displayName} 同步完成！")
                    if (outcome.detailedTotalStored > 0 || outcome.officialSCount == null) {
                        append("详细记录新增 ${outcome.detailedNewlyAdded} 条（共 ${outcome.detailedTotalStored} 条）")
                    } else {
                        append("近 6 月暂无详细记录")
                    }
                    if (outcome.officialSCount != null) {
                        append("，已同步开服 S 级统计（${outcome.officialSCount} 个 S 级）")
                    } else if (!outcome.officialWarning.isNullOrBlank()) {
                        append("；开服 S 级统计拉取失败：${outcome.officialWarning}")
                    }
                }
                _events.tryEmit(UiEvent.ShowMessage(msg))
            } catch (err: CancellationException) {
                throw err
            } catch (err: Exception) {
                _events.tryEmit(
                    UiEvent.ShowMessage("${role.gameType.shortName} 同步失败：${err.message ?: "请检查登录态或网络"}")
                )
            }
        }
    }

    fun startSyncFromCapturedCloudUrl(capturedUrl: String, sourceLabel: String) {
        if (isSyncingFlow.value) return
        urlInputFlow.value = capturedUrl
        _events.tryEmit(UiEvent.ShowMessage("已从 $sourceLabel 自动捕获抽卡凭证，正在同步..."))
        startSyncFromUrl()
    }

    fun syncAllBoundRoles(session: SavedPassportSession) {
        if (isSyncingFlow.value || session.boundRoles.isEmpty()) return
        val syncableRoles = session.boundRoles.filter { it.supportsDirectPassportSync(session.region) }
        val skippedCount = session.boundRoles.size - syncableRoles.size
        if (syncableRoles.isEmpty()) {
            _events.tryEmit(
                UiEvent.ShowMessage("当前账号下的角色受米游社接口限制，请使用下方「云游戏」或「抽卡链接 URL」拉取")
            )
            return
        }
        val fullSync = fullSyncModeFlow.value

        launchSyncJob {
            var successRoles = 0
            var totalAdded = 0
            var syncedZzzOfficial = false
            var lastError: String? = null
            for ((idx, role) in syncableRoles.withIndex()) {
                syncProgressFlow.value = FetchProgress(
                    game = role.gameType,
                    currentBannerName = role.displayName,
                    currentBannerIndex = idx,
                    totalBanners = syncableRoles.size,
                    currentPage = 0,
                    totalFetched = totalAdded,
                    statusText = "[${idx + 1}/${syncableRoles.size}] 正在同步 ${role.gameType.shortName} · ${role.displayName}..."
                )
                val latestSession = passportSessionStore.sessions.value
                    .firstOrNull { it.sessionKey == session.sessionKey } ?: session
                val res = runCatching {
                    syncSinglePassportRole(
                        session = latestSession,
                        role = role,
                        fullSync = fullSync,
                        progressPrefix = "[${idx + 1}/${syncableRoles.size}] ${role.gameType.shortName} · "
                    )
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                }
                res.onSuccess { outcome ->
                    successRoles += 1
                    totalAdded += outcome.detailedNewlyAdded
                    if (outcome.officialSCount != null) {
                        syncedZzzOfficial = true
                    }
                    persistActiveSelection(outcome.game, outcome.uid, switchGame = false)
                }.onFailure { err ->
                    lastError = "${role.gameType.shortName}: ${err.message}"
                }
            }

            val officialNote = if (syncedZzzOfficial) "，含绝区零开服 S 级统计" else ""
            val skippedNote = if (skippedCount > 0) "（已跳过 $skippedCount 个需云游戏/链接同步的角色）" else ""
            val msg = if (lastError == null) {
                "已完成 $successRoles 个角色一键同步，共新增 $totalAdded 条抽卡记录$officialNote$skippedNote"
            } else {
                "已完成 $successRoles/${syncableRoles.size} 个角色（新增 $totalAdded 条$officialNote）$skippedNote，部分失败：$lastError"
            }
            _events.tryEmit(UiEvent.ShowMessage(msg))
        }
    }

    // =========================================================================
    // Existing App Actions (Icons, Filters, URL Sync, UIGF Import/Export)
    // =========================================================================

    fun refreshIconCatalog() {
        viewModelScope.launch {
            iconRepository.ensureLoaded(forceRefresh = true)
                .onSuccess { count ->
                    _events.tryEmit(UiEvent.ShowMessage("头像图库已更新，共索引 $count 个角色、武器、光锥、代理人、音擎与邦布图标"))
                }
                .onFailure { err ->
                    _events.tryEmit(UiEvent.ShowMessage("图库更新失败：${err.message ?: "请检查网络"}"))
                }
        }
    }

    fun loadRedeemCodesIfNeeded() {
        viewModelScope.launch {
            val cached = withContext(Dispatchers.IO) {
                redeemCodeCacheStore.loadActive()
            }
            val shouldRefresh = withContext(Dispatchers.IO) {
                redeemCodeCacheStore.isStale()
            }
            redeemCodeStateFlow.update { current ->
                current.copy(
                    items = cached.items,
                    lastFetchedAtMillis = cached.fetchedAtMillis,
                    errorMessage = if (cached.items.isNotEmpty()) null else current.errorMessage
                )
            }
            if (shouldRefresh) {
                refreshRedeemCodes(userInitiated = false)
            }
        }
    }

    fun refreshRedeemCodes(userInitiated: Boolean = true) {
        val now = System.currentTimeMillis()
        synchronized(redeemCodeLock) {
            if (redeemCodeJob?.isActive == true) return
            if (userInitiated && now - lastManualRedeemRefreshMillis in 0L until MANUAL_REDEEM_REFRESH_COOLDOWN_MILLIS) {
                return
            }
            if (userInitiated) {
                lastManualRedeemRefreshMillis = now
            }
            redeemCodeJob = viewModelScope.launch {
                redeemCodeStateFlow.update { it.copy(isLoading = true, errorMessage = null) }
                try {
                    val result = redeemCodeRemoteClient.fetchAllActiveCodes()
                    result.onSuccess { fetched ->
                        val saved = withContext(Dispatchers.IO) {
                            redeemCodeCacheStore.saveFetched(fetched.items)
                        }
                        redeemCodeStateFlow.value = RedeemCodeFeedState(
                            items = saved.items,
                            isLoading = false,
                            lastFetchedAtMillis = saved.fetchedAtMillis,
                            errorMessage = null
                        )
                        if (userInitiated) {
                            val msg = if (saved.items.isEmpty()) {
                                "当前暂无有效的前瞻兑换码"
                            } else {
                                "已获取 ${saved.items.size} 条有效前瞻兑换码"
                            }
                            _events.tryEmit(UiEvent.ShowMessage(msg))
                        }
                    }.onFailure { err ->
                        val reason = err.message ?: "请检查网络后重试"
                        redeemCodeStateFlow.update { current ->
                            current.copy(
                                isLoading = false,
                                errorMessage = if (current.items.isEmpty()) reason else null
                            )
                        }
                        if (userInitiated) {
                            _events.tryEmit(UiEvent.ShowMessage("前瞻兑换码更新失败：$reason"))
                        }
                    }
                } finally {
                    redeemCodeStateFlow.update { it.copy(isLoading = false) }
                }
            }
        }
    }

    private fun buildFilteredDisplayItems(
        game: GameType,
        records: List<GachaRecordEntity>,
        filter: RecordsFilterState,
        highRankPityMap: Map<String, Int>,
        capturingRadianceRecordIds: Set<String>,
        officialOnlyRecordIds: Set<String>,
        officialIconUrlsById: Map<String, String>,
        iconCatalog: IconCatalogSnapshot
    ): List<RecordDisplayItem> {
        val query = filter.searchQuery.trim().lowercase()
        val matched = records.asSequence()
            .filter { rec ->
                val normBanner = game.normalizeBannerType(rec.uigfGachaType.ifBlank { rec.gachaType })
                (filter.bannerCode == null || normBanner == filter.bannerCode) &&
                    (filter.rankFilter == null || rec.rankType == filter.rankFilter) &&
                    (filter.itemTypeFilter == null || rec.itemType == filter.itemTypeFilter) &&
                    (query.isEmpty() ||
                        rec.name.lowercase().contains(query) ||
                        rec.itemType.lowercase().contains(query) ||
                        rec.time.lowercase().contains(query))
            }
            .map { rec ->
                val bannerName = game.bannerByCode(rec.uigfGachaType.ifBlank { rec.gachaType })?.name
                    ?: "卡池 ${rec.gachaType}"
                val iconUrl = iconRepository.resolveIconUrl(
                    game = game,
                    itemId = rec.itemId,
                    itemName = rec.name,
                    itemType = rec.itemType,
                    snapshot = iconCatalog
                ) ?: officialIconUrlsById[rec.id]
                RecordDisplayItem(
                    record = rec,
                    bannerName = bannerName,
                    iconUrl = iconUrl,
                    pityUsed = highRankPityMap[rec.id],
                    isCapturingRadiance = rec.id in capturingRadianceRecordIds,
                    isOfficialHistoryOnly = rec.id in officialOnlyRecordIds
                )
            }
            .toList()

        return if (filter.newestFirst) {
            matched
        } else {
            matched.reversed()
        }
    }

    private fun updateFilterForGame(
        game: GameType,
        transform: (RecordsFilterState) -> RecordsFilterState
    ) {
        val currentMap = filterStateByGameFlow.value
        val current = currentMap[game] ?: RecordsFilterState()
        filterStateByGameFlow.value = currentMap + (game to transform(current))
    }

    private fun persistActiveSelection(
        game: GameType,
        uid: String? = null,
        switchGame: Boolean = true
    ) {
        activatedGamesFlow.update { current ->
            if (game in current) current else current + game
        }
        if (switchGame) {
            if (selectedGameFlow.value != game) {
                selectedGameFlow.value = game
            }
            userPreferencesStore.saveSelectedGame(game)
        }
        val cleanedUid = uid?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanedUid != null) {
            selectedUidByGameFlow.value = selectedUidByGameFlow.value + (game to cleanedUid)
            userPreferencesStore.saveSelectedUid(game, cleanedUid)
        }
    }

    fun selectGame(game: GameType) {
        val resolvedUid = selectedUidByGameFlow.value[game]
            ?: gameSlicesFlow.value[game]?.selectedAccount?.uid
        persistActiveSelection(game, resolvedUid, switchGame = true)
    }

    fun selectAccount(game: GameType, uid: String) {
        persistActiveSelection(game, uid, switchGame = true)
        updateFilterForGame(game) { RecordsFilterState() }
    }

    fun updateUrlInput(input: String) {
        urlInputFlow.value = input
    }

    fun setFullSyncMode(enabled: Boolean) {
        fullSyncModeFlow.value = enabled
    }

    fun setUigfExportVersion(version: UigfExportVersion) {
        uigfExportVersionFlow.value = version
    }

    fun updateSearchQuery(game: GameType, query: String) {
        updateFilterForGame(game) { it.copy(searchQuery = query) }
    }

    fun updateBannerFilter(game: GameType, bannerCode: String?) {
        updateFilterForGame(game) { it.copy(bannerCode = bannerCode) }
    }

    fun openBannerRecords(game: GameType, bannerCode: String) {
        updateFilterForGame(game) { current ->
            RecordsFilterState(
                bannerCode = bannerCode,
                newestFirst = current.newestFirst
            )
        }
    }

    fun updateRankFilter(game: GameType, rankCode: String?) {
        updateFilterForGame(game) { it.copy(rankFilter = rankCode) }
    }

    fun updateItemTypeFilter(game: GameType, itemType: String?) {
        updateFilterForGame(game) { it.copy(itemTypeFilter = itemType) }
    }

    fun toggleSortOrder(game: GameType) {
        updateFilterForGame(game) { it.copy(newestFirst = !it.newestFirst) }
    }

    fun resetFilters(game: GameType) {
        updateFilterForGame(game) { RecordsFilterState() }
    }

    fun startSyncFromUrl() {
        if (isSyncingFlow.value) return
        val rawInput = urlInputFlow.value
        val fullSync = fullSyncModeFlow.value

        launchSyncJob {
            val result = repository.syncFromUrl(
                rawUrlInput = rawInput,
                fullSync = fullSync,
                onProgress = { progress ->
                    syncProgressFlow.value = progress
                }
            )
            result.onSuccess { summary ->
                persistActiveSelection(summary.game, summary.uid)
                _events.tryEmit(
                    UiEvent.ShowMessage(
                        "${summary.game.shortName} UID ${summary.uid} 同步完成！本次拉取 ${summary.fetchedCount} 条，新增 ${summary.newlyAddedCount} 条（共 ${summary.totalStoredCount} 条）"
                    )
                )
            }.onFailure { err ->
                _events.tryEmit(
                    UiEvent.ShowMessage("同步失败：${err.message ?: "未知错误"}")
                )
            }
        }
    }

    fun cancelSync() {
        val activeJob = syncJob
        syncJob = null
        activeJob?.cancel()
        isSyncingFlow.value = false
        syncProgressFlow.value = null
        _events.tryEmit(UiEvent.ShowMessage("已取消本次同步"))
    }

    fun importUigfJson(rawJson: String) {
        if (isImportingFlow.value) return
        viewModelScope.launch {
            isImportingFlow.value = true
            try {
                repository.importFromUigfJson(rawJson)
                    .onSuccess { summary ->
                        if (summary.firstImportedGame != null && summary.firstImportedUid != null) {
                            persistActiveSelection(summary.firstImportedGame, summary.firstImportedUid)
                        }
                        val gamesText = summary.affectedGames.joinToString(" / ") { it.shortName }
                        _events.tryEmit(
                            UiEvent.ShowMessage(
                                "UIGF 导入成功！共导入 ${summary.totalAccounts} 个账号、${summary.totalRecords} 条记录（$gamesText）"
                            )
                        )
                    }
                    .onFailure { err ->
                        _events.tryEmit(
                            UiEvent.ShowMessage("导入失败：${err.message ?: "JSON 解析出错"}")
                        )
                    }
            } finally {
                isImportingFlow.value = false
            }
        }
    }

    suspend fun buildExportJson(
        exportAll: Boolean,
        targetGame: GameType? = null,
        targetUid: String? = null,
        version: UigfExportVersion = uigfExportVersionFlow.value
    ): Result<String> {
        return if (exportAll) {
            repository.exportAllAccountsToUigfJson(version = version)
        } else {
            val state = uiState.value
            val resolvedGame = targetGame ?: state.selectedGame
            val resolvedUid = targetUid?.takeIf { it.isNotBlank() }
                ?: state.selectedAccount?.uid
                ?: selectedUidByGameFlow.value[resolvedGame]
                ?: repository.observeAccounts(resolvedGame).first()
                    .let { raw -> raw.filterNot { it.isDemoAccount }.ifEmpty { raw } }
                    .firstOrNull()?.uid
                ?: return Result.failure(IllegalStateException("当前游戏下暂无已选账号"))
            repository.exportAccountToUigfJson(resolvedGame, resolvedUid, version = version)
        }
    }

    fun notifyMessage(text: String) {
        _events.tryEmit(UiEvent.ShowMessage(text))
    }

    fun renameAccount(game: GameType, uid: String, nickname: String) {
        val trimmed = nickname.trim()
        if (uid !in GachaAccountEntity.DEMO_UIDS &&
            trimmed.startsWith(GachaAccountEntity.DEMO_NICKNAME_PREFIX)
        ) {
            _events.tryEmit(UiEvent.ShowMessage("备注不能以「${GachaAccountEntity.DEMO_NICKNAME_PREFIX}」开头"))
            return
        }
        viewModelScope.launch {
            repository.updateAccountNickname(game, uid, trimmed)
            _events.tryEmit(UiEvent.ShowMessage("已更新账号备注"))
        }
    }

    fun deleteAccount(game: GameType, uid: String) {
        if (isSyncingFlow.value) {
            _events.tryEmit(UiEvent.ShowMessage("同步进行中，请等待同步完成或取消后再删除账号"))
            return
        }
        viewModelScope.launch {
            repository.deleteAccount(game, uid)
            if (selectedUidByGameFlow.value[game] == uid) {
                selectedUidByGameFlow.value = selectedUidByGameFlow.value - game
                userPreferencesStore.saveSelectedUid(game, null)
            }
            updateFilterForGame(game) { RecordsFilterState() }
            _events.tryEmit(UiEvent.ShowMessage("已删除 ${game.shortName} UID $uid 及其抽卡记录"))
        }
    }

    fun loadDemoData() {
        if (!isLoadingDemoData.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                repository.loadDemoData()
                _events.tryEmit(UiEvent.ShowMessage("已为暂无真实账号的游戏加载演示数据"))
            } finally {
                isLoadingDemoData.set(false)
            }
        }
    }

    private data class ComputedAnalytics(
        val overviewStats: AccountOverviewStats = AccountOverviewStats.EMPTY,
        val highRankPityMap: Map<String, Int> = emptyMap(),
        val capturingRadianceRecordIds: Set<String> = emptySet(),
        val allRecordsCount: Int = 0,
        val nonLowRankRecords: List<GachaRecordEntity> = emptyList(),
        val officialOnlyRecordIds: Set<String> = emptySet(),
        val officialIconUrlsById: Map<String, String> = emptyMap(),
        val availableBannersForFilter: List<BannerConfig> = GameType.GENSHIN.banners.filterNot { it.isUgcBanner || it.isOptionalBanner },
        val availableItemTypes: List<String> = emptyList()
    )

    private data class SyncMetaBundle(
        val urlInput: String,
        val parsedPreview: ParsedGachaUrl?,
        val previewError: String?,
        val fullSyncMode: Boolean,
        val isSyncing: Boolean,
        val isImporting: Boolean,
        val syncProgress: FetchProgress?,
        val uigfExportVersion: UigfExportVersion,
        val iconCatalog: IconCatalogSnapshot,
        val isRefreshingIcons: Boolean,
        val appUpdateState: AppUpdateState,
        val appUpdateDownloadState: AppUpdateDownloadState,
        val showUpdateDialog: Boolean
    )

    private data class PassportMetaBundle(
        val sessions: List<SavedPassportSession>,
        val qrLoginState: QrLoginUiState,
        val isRefreshingRoles: Boolean,
        val dailyNotesByKey: Map<String, RoleDailyNoteState>,
        val isRefreshingAllDailyNotes: Boolean,
        val checkInStatesByKey: Map<String, CheckInRecordState>,
        val isCheckingInAll: Boolean,
        val redeemCodeState: RedeemCodeFeedState,
        val pendingGeetestChallenge: GeetestChallengeRequest?
    )

    class Factory(
        private val repository: GachaRepository,
        private val iconRepository: ItemIconRepository,
        private val userPreferencesStore: UserPreferencesStore,
        private val passportSessionStore: PassportSessionStore,
        private val passportRemoteClientProvider: () -> PassportRemoteClient,
        private val zzzOfficialGachaRemoteClientProvider: () -> ZzzOfficialGachaRemoteClient,
        private val dailyNoteRemoteClientProvider: () -> DailyNoteRemoteClient,
        private val dailyNoteCacheStoreProvider: () -> DailyNoteCacheStore,
        private val checkInCacheStoreProvider: () -> CheckInCacheStore,
        private val checkInRemoteClientProvider: () -> CheckInRemoteClient,
        private val redeemCodeCacheStoreProvider: () -> RedeemCodeCacheStore,
        private val redeemCodeRemoteClientProvider: () -> RedeemCodeRemoteClient,
        private val appUpdateCheckerProvider: () -> AppUpdateChecker,
        private val appUpdateDownloaderProvider: () -> AppUpdateDownloader
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(
                repository = repository,
                iconRepository = iconRepository,
                userPreferencesStore = userPreferencesStore,
                passportSessionStore = passportSessionStore,
                passportRemoteClientProvider = passportRemoteClientProvider,
                zzzOfficialGachaRemoteClientProvider = zzzOfficialGachaRemoteClientProvider,
                dailyNoteRemoteClientProvider = dailyNoteRemoteClientProvider,
                dailyNoteCacheStoreProvider = dailyNoteCacheStoreProvider,
                checkInCacheStoreProvider = checkInCacheStoreProvider,
                checkInRemoteClientProvider = checkInRemoteClientProvider,
                redeemCodeCacheStoreProvider = redeemCodeCacheStoreProvider,
                redeemCodeRemoteClientProvider = redeemCodeRemoteClientProvider,
                appUpdateCheckerProvider = appUpdateCheckerProvider,
                appUpdateDownloaderProvider = appUpdateDownloaderProvider
            ) as T
        }
    }

    companion object {
        internal const val MAX_QR_POLL_NETWORK_RETRIES = 3
        private const val MANUAL_REDEEM_REFRESH_COOLDOWN_MILLIS = 3_000L
        internal const val AUTO_UPDATE_CHECK_INTERVAL_MILLIS = 48L * 60L * 60L * 1000L

        internal fun isAutoUpdateCheckDue(
            lastCheckMillis: Long,
            nowMillis: Long,
            intervalMillis: Long = AUTO_UPDATE_CHECK_INTERVAL_MILLIS
        ): Boolean {
            if (lastCheckMillis <= 0L) return true
            val elapsed = nowMillis - lastCheckMillis
            return elapsed !in 0 until intervalMillis
        }

        internal fun shouldAutoPromptUpdate(
            tagName: String,
            dismissedTag: String?,
            isSyncing: Boolean = false,
            hasPendingGeetest: Boolean = false
        ): Boolean {
            val cleanedTag = tagName.trim()
            if (cleanedTag.isEmpty()) return false
            if (isSyncing || hasPendingGeetest) return false
            return cleanedTag != dismissedTag?.trim()
        }

        private fun dailyNoteKey(sessionKey: String, roleKey: String): String =
            "$sessionKey::$roleKey"

        private fun gameCheckInKey(sessionKey: String, roleKey: String): String =
            "game::$sessionKey::$roleKey"
    }
}
