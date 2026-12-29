package com.hoyogacha.app.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.hoyogacha.app.BuildConfig
import com.hoyogacha.app.data.local.BoundGameRole
import com.hoyogacha.app.data.local.CheckInCacheStore
import com.hoyogacha.app.data.local.DailyNoteCacheStore
import com.hoyogacha.app.data.local.GachaAccountEntity
import com.hoyogacha.app.data.local.GachaRecordEntity
import com.hoyogacha.app.data.local.PassportRegion
import com.hoyogacha.app.data.local.PassportSessionStore
import com.hoyogacha.app.data.local.SavedPassportSession
import com.hoyogacha.app.data.local.UserPreferencesStore
import com.hoyogacha.app.data.remote.AppUpdateChecker
import com.hoyogacha.app.data.remote.AppUpdateState
import com.hoyogacha.app.data.remote.BbsSignOutcome
import com.hoyogacha.app.data.remote.CheckInRemoteClient
import com.hoyogacha.app.data.remote.DailyNoteRemoteClient
import com.hoyogacha.app.data.remote.GachaUrlParser
import com.hoyogacha.app.data.remote.GameSignOutcome
import com.hoyogacha.app.data.remote.IconCatalogSnapshot
import com.hoyogacha.app.data.remote.ItemIconRepository
import com.hoyogacha.app.data.remote.PassportRemoteClient
import com.hoyogacha.app.data.remote.QrLoginTicket
import com.hoyogacha.app.data.remote.QrPollState
import com.hoyogacha.app.data.repository.GachaRepository
import com.hoyogacha.app.domain.GachaStatisticsCalculator
import com.hoyogacha.app.domain.UigfExportVersion
import com.hoyogacha.app.model.AccountOverviewStats
import com.hoyogacha.app.model.BannerConfig
import com.hoyogacha.app.model.CheckInKind
import com.hoyogacha.app.model.CheckInRecordState
import com.hoyogacha.app.model.CheckInStatus
import com.hoyogacha.app.model.FetchProgress
import com.hoyogacha.app.model.GameType
import com.hoyogacha.app.model.GeetestChallengeRequest
import com.hoyogacha.app.model.GeetestProof
import com.hoyogacha.app.model.ParsedGachaUrl
import com.hoyogacha.app.model.RoleDailyNote
import com.hoyogacha.app.model.RoleDailyNoteState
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
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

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
    val pityUsed: Int? = null
)

@Immutable
data class GameUiSlice(
    val game: GameType,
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
    val syncProgress: FetchProgress? = null,
    val passportSessions: List<SavedPassportSession> = emptyList(),
    val qrLoginState: QrLoginUiState = QrLoginUiState(),
    val isRefreshingPassportRoles: Boolean = false,
    val dailyNotesByKey: Map<String, RoleDailyNoteState> = emptyMap(),
    val isRefreshingAllDailyNotes: Boolean = false,
    val checkInStatesByKey: Map<String, CheckInRecordState> = emptyMap(),
    val isCheckingInAll: Boolean = false,
    val pendingGeetestChallenge: GeetestChallengeRequest? = null,
    val appUpdateState: AppUpdateState = AppUpdateState.Idle,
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
    private val passportRemoteClient: PassportRemoteClient,
    private val dailyNoteRemoteClient: DailyNoteRemoteClient,
    private val dailyNoteCacheStore: DailyNoteCacheStore,
    private val checkInCacheStore: CheckInCacheStore,
    private val checkInRemoteClient: CheckInRemoteClient,
    private val appUpdateChecker: AppUpdateChecker
) : ViewModel() {

    private sealed interface CheckInTarget {
        data class GameBenefit(val session: SavedPassportSession, val role: BoundGameRole) : CheckInTarget
        data class BbsForum(val session: SavedPassportSession, val gameType: GameType) : CheckInTarget
    }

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
    private val syncProgressFlow = MutableStateFlow<FetchProgress?>(null)
    private val qrLoginStateFlow = MutableStateFlow(QrLoginUiState())
    private val isRefreshingPassportRolesFlow = MutableStateFlow(false)
    private val dailyNotesByKeyFlow = MutableStateFlow<Map<String, RoleDailyNoteState>>(emptyMap())
    private val isRefreshingAllDailyNotesFlow = MutableStateFlow(false)
    private val checkInStatesByKeyFlow = MutableStateFlow<Map<String, CheckInRecordState>>(emptyMap())
    private val isCheckingInAllFlow = MutableStateFlow(false)
    private val pendingGeetestChallengeFlow = MutableStateFlow<GeetestChallengeRequest?>(null)
    private val appUpdateStateFlow = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    private val showUpdateDialogFlow = MutableStateFlow(false)

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private var syncJob: Job? = null
    private var qrPollJob: Job? = null
    private var dailyNoteBatchJob: Job? = null
    private var checkInJob: Job? = null
    private var pendingBatchQueue: List<CheckInTarget> = emptyList()
    private var pausedTargetForGeetest: CheckInTarget? = null
    private var lastCheckInInfoQueryDateKey: String = ""

    @Volatile
    private var dailyNoteCacheHydrated = false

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
            recordsTabActivatedGamesFlow.value = recordsTabActivatedGamesFlow.value + activeGame
            for (game in GameType.entries) {
                if (game != activeGame) {
                    activatedGamesFlow.value = activatedGamesFlow.value + game
                    delay(150L)
                }
            }
        }
        // Defer optional remote icon catalog refresh until app is completely idle
        viewModelScope.launch(Dispatchers.IO) {
            delay(1500L)
            iconRepository.ensureLoaded(forceRefresh = false)
        }
    }

    fun markRecordsTabVisited(game: GameType) {
        val current = recordsTabActivatedGamesFlow.value
        if (game !in current) {
            recordsTabActivatedGamesFlow.value = current + game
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
        val accountsFlow = repository.observeAccounts(game)
            .map { rawList ->
                val realAccounts = rawList.filterNot { it.isDemoAccount }
                if (realAccounts.isNotEmpty()) realAccounts else rawList
            }
            .distinctUntilChanged()

        val selectedUidFlow = selectedUidByGameFlow
            .map { it[game] }
            .distinctUntilChanged()

        val activeAccountFlow = combine(accountsFlow, selectedUidFlow) { accounts, desiredUid ->
            accounts.firstOrNull { it.uid == desiredUid } ?: accounts.firstOrNull()
        }.distinctUntilChanged()

        val recordsFlow = activeAccountFlow
            .map { it?.uid }
            .distinctUntilChanged()
            .flatMapLatest { uid ->
                if (uid == null) flowOf(emptyList()) else repository.observeRecords(game, uid)
            }

        val analyticsFlow = recordsFlow
            .map { records ->
                val stats = GachaStatisticsCalculator.calculate(game, records)
                val pityMap = stats.bannerStats
                    .flatMap { it.highRankHistory }
                    .associate { it.recordId to it.pityUsed }
                val nonLowRank = records.filterNot { game.isLowRank(it.rankType) }
                val availableTypes = nonLowRank
                    .map { it.itemType }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .sorted()
                val optionalBannerCodesPresent = records
                    .map { game.normalizeBannerType(it.uigfGachaType.ifBlank { it.gachaType }) }
                    .toHashSet()
                val filterBanners = game.banners.filter { banner ->
                    (!banner.isUgcBanner && !banner.isOptionalBanner) || banner.code in optionalBannerCodesPresent
                }

                ComputedAnalytics(
                    overviewStats = stats,
                    highRankPityMap = pityMap,
                    allRecordsCount = records.size,
                    nonLowRankRecords = nonLowRank,
                    availableBannersForFilter = filterBanners,
                    availableItemTypes = availableTypes
                )
            }
            .flowOn(Dispatchers.Default)

        val statsWithIconsFlow = combine(analyticsFlow, iconRepository.catalog) { analytics, catalog ->
            val enrichedBanners = analytics.overviewStats.bannerStats.map { banner ->
                if (banner.highRankHistory.isEmpty()) {
                    banner
                } else {
                    banner.copy(
                        highRankHistory = banner.highRankHistory.map { pull ->
                            pull.copy(
                                iconUrl = ItemIconRepository.resolveIconUrlFromSnapshot(
                                    game = game,
                                    itemId = pull.itemId,
                                    itemName = pull.name,
                                    itemType = pull.itemType,
                                    snapshot = catalog
                                )
                            )
                        }
                    )
                }
            }
            analytics.overviewStats.copy(bannerStats = enrichedBanners)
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
                            iconCatalog = iconCatalog
                        )
                    }.flowOn(Dispatchers.Default)
                }
            }

        return combine(
            accountsFlow,
            activeAccountFlow,
            analyticsFlow,
            statsWithIconsFlow,
            filteredRecordsFlow,
            gameFilterFlow
        ) { values ->
            @Suppress("UNCHECKED_CAST")
            val accounts = values[0] as List<GachaAccountEntity>
            val activeAccount = values[1] as GachaAccountEntity?
            val analytics = values[2] as ComputedAnalytics
            val statsWithIcons = values[3] as AccountOverviewStats
            @Suppress("UNCHECKED_CAST")
            val filtered = values[4] as List<RecordDisplayItem>
            val filter = values[5] as RecordsFilterState
            GameUiSlice(
                game = game,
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
            pendingGeetestChallenge = values[7] as GeetestChallengeRequest?
        )
    }

    @Suppress("UNCHECKED_CAST")
    private val syncAndMetaFlow = combine(
        urlInputFlow,
        fullSyncModeFlow,
        isSyncingFlow,
        syncProgressFlow,
        uigfExportVersionFlow,
        iconRepository.catalog,
        iconRepository.isRefreshing,
        appUpdateStateFlow,
        showUpdateDialogFlow
    ) { values ->
        val urlInput = values[0] as String
        val fullSync = values[1] as Boolean
        val isSyncing = values[2] as Boolean
        val progress = values[3] as FetchProgress?
        val exportVersion = values[4] as UigfExportVersion
        val iconCatalog = values[5] as IconCatalogSnapshot
        val refreshingIcons = values[6] as Boolean
        val appUpdateState = values[7] as AppUpdateState
        val showUpdateDialog = values[8] as Boolean
        val previewResult = if (urlInput.isBlank()) null else GachaUrlParser.parse(urlInput)
        SyncMetaBundle(
            urlInput = urlInput,
            parsedPreview = previewResult?.getOrNull(),
            previewError = previewResult?.exceptionOrNull()?.message,
            fullSyncMode = fullSync,
            isSyncing = isSyncing,
            syncProgress = progress,
            uigfExportVersion = exportVersion,
            iconCatalog = iconCatalog,
            isRefreshingIcons = refreshingIcons,
            appUpdateState = appUpdateState,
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
            syncProgress = meta.syncProgress,
            passportSessions = passportMeta.sessions,
            qrLoginState = passportMeta.qrLoginState,
            isRefreshingPassportRoles = passportMeta.isRefreshingRoles,
            dailyNotesByKey = passportMeta.dailyNotesByKey,
            isRefreshingAllDailyNotes = passportMeta.isRefreshingAllDailyNotes,
            checkInStatesByKey = passportMeta.checkInStatesByKey,
            isCheckingInAll = passportMeta.isCheckingInAll,
            pendingGeetestChallenge = passportMeta.pendingGeetestChallenge,
            appUpdateState = meta.appUpdateState,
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
    // 米游社 (CN) QR Login & HoYoLAB (Global) Login + Local Persistent One-Tap Sync
    // =========================================================================

    fun startCnQrLogin() {
        qrPollJob?.cancel()
        qrLoginStateFlow.value = QrLoginUiState(
            visible = true,
            isLoading = true,
            statusText = "正在向米游社请求登录二维码..."
        )

        qrPollJob = viewModelScope.launch {
            val deviceId = passportSessionStore.getOrCreateDeviceId()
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
        while (viewModelScope.isActive && qrLoginStateFlow.value.visible) {
            delay(2000L)
            val pollResult = passportRemoteClient.pollCnQrStatus(qrTicket)
            pollResult.onSuccess { state ->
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
                        val saveResult = passportSessionStore.upsertSession(state.session)
                        qrLoginStateFlow.value = QrLoginUiState(visible = false)
                        saveResult.onSuccess {
                            val roleCount = state.session.boundRoles.size
                            _events.tryEmit(
                                UiEvent.ShowMessage(
                                    "米游社登录成功并已本地加密保存！检测到 $roleCount 个绑定游戏角色，点击即可一键同步"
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

    fun completeHoyolabWebLogin(rawCookies: String) {
        viewModelScope.launch {
            isRefreshingPassportRolesFlow.value = true
            try {
                val deviceId = passportSessionStore.getOrCreateDeviceId()
                passportRemoteClient.buildOsSessionFromCookies(rawCookies, deviceId)
                    .onSuccess { session ->
                        passportSessionStore.upsertSession(session)
                            .onSuccess {
                                _events.tryEmit(
                                    UiEvent.ShowMessage(
                                        "HoYoLAB 登录成功并已本地加密保存！检测到 ${session.boundRoles.size} 个国际服绑定角色"
                                    )
                                )
                            }
                            .onFailure { err ->
                                _events.tryEmit(
                                    UiEvent.ShowMessage(err.message ?: "本地安全加密存储失败，未能保存登录态")
                                )
                            }
                    }
                    .onFailure { err ->
                        _events.tryEmit(
                            UiEvent.ShowMessage("HoYoLAB 登录未完成：${err.message ?: "请重新登录"}")
                        )
                    }
            } finally {
                isRefreshingPassportRolesFlow.value = false
            }
        }
    }

    fun refreshPassportRoles(session: SavedPassportSession) {
        viewModelScope.launch {
            isRefreshingPassportRolesFlow.value = true
            try {
                passportRemoteClient.fetchBoundRoles(session)
                    .onSuccess { roles ->
                        val restoredCount = session.hiddenRoleKeys.size
                        val updated = session.copy(
                            boundRoles = roles,
                            hiddenRoleKeys = emptySet(),
                            nickname = session.nickname.ifBlank { roles.firstOrNull()?.nickname.orEmpty() }
                        )
                        passportSessionStore.upsertSession(updated, preserveHiddenRoles = false)
                            .onSuccess {
                                val tip = if (restoredCount > 0) {
                                    "已重新获取 ${session.region.badgeLabel} 全部 ${roles.size} 个绑定角色（已恢复此前移除的角色）"
                                } else {
                                    "已刷新 ${session.region.badgeLabel} 绑定角色，共 ${roles.size} 个"
                                }
                                _events.tryEmit(UiEvent.ShowMessage(tip))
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

    fun removeBoundRole(sessionKey: String, role: BoundGameRole) {
        passportSessionStore.removeRoleFromSession(sessionKey, role.roleKey)
            .onSuccess {
                val noteKey = dailyNoteKey(sessionKey, role.roleKey)
                dailyNotesByKeyFlow.value = dailyNotesByKeyFlow.value - noteKey
                dailyNoteCacheStore.removeKey(noteKey)
                val checkInKey = gameCheckInKey(sessionKey, role.roleKey)
                synchronized(checkInStatesByKeyFlow) {
                    checkInStatesByKeyFlow.value = checkInStatesByKeyFlow.value - checkInKey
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

    fun removePassportSession(sessionKey: String) {
        passportSessionStore.removeSession(sessionKey)
            .onSuccess {
                val prefix = "$sessionKey::"
                dailyNotesByKeyFlow.value = dailyNotesByKeyFlow.value.filterKeys { !it.startsWith(prefix) }
                dailyNoteCacheStore.removeBySessionPrefix(prefix)
                synchronized(checkInStatesByKeyFlow) {
                    checkInStatesByKeyFlow.value = checkInStatesByKeyFlow.value.filterKeys { !it.contains(prefix) }
                }
                checkInCacheStore.removeBySessionPrefix(prefix)
                _events.tryEmit(UiEvent.ShowMessage("已退出并清除该通行证的本地加密凭证"))
            }
            .onFailure { err ->
                _events.tryEmit(UiEvent.ShowMessage(err.message ?: "清除通行证凭证失败"))
            }
    }

    // =========================================================================
    // 每日签到（游戏福利签到 + 米游社社区讨论区打卡，仅限签到不含刷帖点赞）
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
        synchronized(checkInStatesByKeyFlow) {
            val current = checkInStatesByKeyFlow.value
            val updated = transform(current[key])
            checkInStatesByKeyFlow.value = current + (key to updated)
        }
    }

    fun loadTodayCheckInStatusIfNeeded() {
        viewModelScope.launch(Dispatchers.IO) {
            passportSessionStore.ensureLoaded()
            val sessions = passportSessionStore.sessions.value
            if (sessions.none { it.boundRoles.isNotEmpty() }) return@launch

            val todayKey = CheckInCacheStore.todayBeijingDateKey()
            val cachedSigned = checkInCacheStore.loadTodaySignedMap(todayKey)

            synchronized(checkInStatesByKeyFlow) {
                val merged = LinkedHashMap(checkInStatesByKeyFlow.value)
                // Drop stale previous-day states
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
                                kind = CheckInKind.GAME_BENEFIT,
                                gameType = role.gameType,
                                status = CheckInStatus.SIGNED,
                                totalSignDays = cached.totalSignDays,
                                todayAwardText = cached.awardText,
                                dateKey = todayKey
                            )
                        }
                    }
                    if (session.region == PassportRegion.CN_MIYOUSHE && session.stoken.isNotBlank()) {
                        for (game in GameType.entries) {
                            if (session.boundRoles.none { it.gameType == game }) continue
                            val key = bbsCheckInKey(session.sessionKey, game)
                            val cached = cachedSigned[key]
                            if (cached != null) {
                                merged[key] = CheckInRecordState(
                                    key = key,
                                    kind = CheckInKind.BBS_FORUM,
                                    gameType = game,
                                    status = CheckInStatus.SIGNED,
                                    todayAwardText = cached.awardText,
                                    dateKey = todayKey
                                )
                            }
                        }
                    }
                }
                checkInStatesByKeyFlow.value = merged
            }

            if (lastCheckInInfoQueryDateKey == todayKey) return@launch
            lastCheckInInfoQueryDateKey = todayKey

            val targets = sessions.flatMap { session ->
                session.boundRoles.map { role -> session to role }
            }
            targets.forEachIndexed { index, (session, role) ->
                if (!isActive) return@launch
                val key = gameCheckInKey(session.sessionKey, role.roleKey)
                val current = checkInStatesByKeyFlow.value[key]
                if (key in cachedSigned ||
                    current?.isRunning == true ||
                    (current?.status == CheckInStatus.SIGNED && current.dateKey == todayKey)
                ) {
                    return@forEachIndexed
                }
                val latestSession = passportSessionStore.sessions.value
                    .firstOrNull { it.sessionKey == session.sessionKey } ?: session
                checkInRemoteClient.fetchGameSignInfo(latestSession, role).onSuccess { info ->
                    val updatedSession = info.updatedSession
                    if (updatedSession != null) {
                        passportSessionStore.upsertSession(updatedSession, preserveHiddenRoles = true)
                    }
                    val existing = checkInStatesByKeyFlow.value[key]
                    if (existing?.isRunning == true) return@onSuccess
                    if (info.isSigned) {
                        checkInCacheStore.markSigned(
                            key = key,
                            todayKey = todayKey,
                            totalSignDays = info.totalSignDays,
                            awardText = info.todayAwardText
                        )
                        updateCheckInState(key) {
                            CheckInRecordState(
                                key = key,
                                kind = CheckInKind.GAME_BENEFIT,
                                gameType = role.gameType,
                                status = CheckInStatus.SIGNED,
                                totalSignDays = info.totalSignDays,
                                todayAwardText = info.todayAwardText,
                                dateKey = todayKey
                            )
                        }
                    } else {
                        updateCheckInState(key) {
                            CheckInRecordState(
                                key = key,
                                kind = CheckInKind.GAME_BENEFIT,
                                gameType = role.gameType,
                                status = CheckInStatus.NOT_SIGNED,
                                totalSignDays = info.totalSignDays,
                                todayAwardText = info.todayAwardText,
                                dateKey = todayKey
                            )
                        }
                    }
                }
                if (index < targets.lastIndex) {
                    delay(200L)
                }
            }
        }
    }

    fun runAllCheckIns() {
        if (isCheckingInAllFlow.value || checkInJob?.isActive == true) return
        val sessions = passportSessionStore.sessions.value
        val todayKey = CheckInCacheStore.todayBeijingDateKey()
        val cachedSigned = checkInCacheStore.loadTodaySignedMap(todayKey)
        val states = checkInStatesByKeyFlow.value

        fun isSignedToday(key: String): Boolean {
            if (key in cachedSigned) return true
            val state = states[key]
            return state?.status == CheckInStatus.SIGNED && state.dateKey == todayKey
        }

        val queue = buildList {
            for (session in sessions) {
                for (role in session.boundRoles) {
                    val key = gameCheckInKey(session.sessionKey, role.roleKey)
                    if (!isSignedToday(key)) {
                        add(CheckInTarget.GameBenefit(session, role))
                    }
                }
            }
            for (session in sessions) {
                if (session.region != PassportRegion.CN_MIYOUSHE || session.stoken.isBlank()) continue
                for (game in GameType.entries) {
                    if (session.boundRoles.none { it.gameType == game }) continue
                    val key = bbsCheckInKey(session.sessionKey, game)
                    if (!isSignedToday(key)) {
                        add(CheckInTarget.BbsForum(session, game))
                    }
                }
            }
        }

        if (queue.isEmpty()) {
            _events.tryEmit(UiEvent.ShowMessage("今日所有项目均已完成签到"))
            return
        }
        pendingBatchQueue = emptyList()
        pausedTargetForGeetest = null
        processCheckInQueue(queue, firstProof = null)
    }

    fun runSingleGameBenefitSign(session: SavedPassportSession, role: BoundGameRole) {
        if (isCheckingInAllFlow.value || checkInJob?.isActive == true) return
        val latestSession = passportSessionStore.sessions.value
            .firstOrNull { it.sessionKey == session.sessionKey } ?: session
        pendingBatchQueue = emptyList()
        pausedTargetForGeetest = null
        processCheckInQueue(
            queue = listOf(CheckInTarget.GameBenefit(latestSession, role)),
            firstProof = null
        )
    }

    fun runSingleBbsForumSign(session: SavedPassportSession, gameType: GameType) {
        if (isCheckingInAllFlow.value || checkInJob?.isActive == true) return
        val latestSession = passportSessionStore.sessions.value
            .firstOrNull { it.sessionKey == session.sessionKey } ?: session
        pendingBatchQueue = emptyList()
        pausedTargetForGeetest = null
        processCheckInQueue(
            queue = listOf(CheckInTarget.BbsForum(latestSession, gameType)),
            firstProof = null
        )
    }

    private fun processCheckInQueue(
        queue: List<CheckInTarget>,
        firstProof: GeetestProof?
    ) {
        if (queue.isEmpty()) return
        checkInJob = viewModelScope.launch(Dispatchers.IO) {
            isCheckingInAllFlow.value = true
            var signedCount = 0
            var alreadyCount = 0
            var failedCount = 0
            var lastSummary = ""
            var pausedForGeetest = false
            try {
                for (index in queue.indices) {
                    if (!isActive) break
                    val rawTarget = queue[index]
                    val target = when (rawTarget) {
                        is CheckInTarget.GameBenefit -> {
                            val latest = passportSessionStore.sessions.value
                                .firstOrNull { it.sessionKey == rawTarget.session.sessionKey }
                                ?: rawTarget.session
                            rawTarget.copy(session = latest)
                        }

                        is CheckInTarget.BbsForum -> {
                            val latest = passportSessionStore.sessions.value
                                .firstOrNull { it.sessionKey == rawTarget.session.sessionKey }
                                ?: rawTarget.session
                            rawTarget.copy(session = latest)
                        }
                    }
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
                            pendingBatchQueue = queue.drop(index + 1)
                            pausedTargetForGeetest = target
                            pendingGeetestChallengeFlow.value = result.request
                            pausedForGeetest = true
                            break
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
    }

    private suspend fun executeSingleCheckIn(
        target: CheckInTarget,
        proof: GeetestProof?
    ): SingleCheckInResult {
        val todayKey = CheckInCacheStore.todayBeijingDateKey()
        return when (target) {
            is CheckInTarget.GameBenefit -> {
                val key = gameCheckInKey(target.session.sessionKey, target.role.roleKey)
                updateCheckInState(key) { prev ->
                    (prev ?: CheckInRecordState(
                        key = key,
                        kind = CheckInKind.GAME_BENEFIT,
                        gameType = target.role.gameType
                    )).copy(isRunning = true, message = "")
                }
                when (val outcome = checkInRemoteClient.performGameBenefitSign(target.session, target.role, proof)) {
                    is GameSignOutcome.Signed -> {
                        outcome.updatedSession?.let {
                            passportSessionStore.upsertSession(it, preserveHiddenRoles = true)
                        }
                        checkInCacheStore.markSigned(
                            key = key,
                            todayKey = todayKey,
                            totalSignDays = outcome.totalSignDays,
                            awardText = outcome.awardText
                        )
                        updateCheckInState(key) {
                            CheckInRecordState(
                                key = key,
                                kind = CheckInKind.GAME_BENEFIT,
                                gameType = target.role.gameType,
                                status = CheckInStatus.SIGNED,
                                isRunning = false,
                                totalSignDays = outcome.totalSignDays,
                                todayAwardText = outcome.awardText,
                                dateKey = todayKey
                            )
                        }
                        val label = "${target.role.gameType.shortName} · ${target.role.displayName}"
                        val summary = if (outcome.awardText.isNotBlank()) {
                            "$label 签到成功（${outcome.awardText}）"
                        } else {
                            "$label 签到成功"
                        }
                        SingleCheckInResult.Signed(summary)
                    }

                    is GameSignOutcome.AlreadySigned -> {
                        outcome.updatedSession?.let {
                            passportSessionStore.upsertSession(it, preserveHiddenRoles = true)
                        }
                        checkInCacheStore.markSigned(
                            key = key,
                            todayKey = todayKey,
                            totalSignDays = outcome.totalSignDays,
                            awardText = outcome.awardText
                        )
                        updateCheckInState(key) {
                            CheckInRecordState(
                                key = key,
                                kind = CheckInKind.GAME_BENEFIT,
                                gameType = target.role.gameType,
                                status = CheckInStatus.SIGNED,
                                isRunning = false,
                                totalSignDays = outcome.totalSignDays,
                                todayAwardText = outcome.awardText,
                                dateKey = todayKey
                            )
                        }
                        SingleCheckInResult.AlreadySigned(
                            "${target.role.gameType.shortName} · ${target.role.displayName} 今日已签到"
                        )
                    }

                    is GameSignOutcome.NeedGeetest -> {
                        outcome.updatedSession?.let {
                            passportSessionStore.upsertSession(it, preserveHiddenRoles = true)
                        }
                        updateCheckInState(key) { prev ->
                            (prev ?: CheckInRecordState(
                                key = key,
                                kind = CheckInKind.GAME_BENEFIT,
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
                                isBbsVerification = false,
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
                                kind = CheckInKind.GAME_BENEFIT,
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

            is CheckInTarget.BbsForum -> {
                val key = bbsCheckInKey(target.session.sessionKey, target.gameType)
                updateCheckInState(key) { prev ->
                    (prev ?: CheckInRecordState(
                        key = key,
                        kind = CheckInKind.BBS_FORUM,
                        gameType = target.gameType
                    )).copy(isRunning = true, message = "")
                }
                when (val outcome = checkInRemoteClient.performBbsForumSign(target.session, target.gameType, proof)) {
                    is BbsSignOutcome.Signed -> {
                        val awardText = if (outcome.points > 0) "+${outcome.points} 米游币" else "今日已打卡"
                        checkInCacheStore.markSigned(
                            key = key,
                            todayKey = todayKey,
                            totalSignDays = 0,
                            awardText = awardText
                        )
                        updateCheckInState(key) {
                            CheckInRecordState(
                                key = key,
                                kind = CheckInKind.BBS_FORUM,
                                gameType = target.gameType,
                                status = CheckInStatus.SIGNED,
                                isRunning = false,
                                todayAwardText = awardText,
                                dateKey = todayKey
                            )
                        }
                        SingleCheckInResult.Signed("${target.gameType.shortName}讨论区打卡成功（$awardText）")
                    }

                    BbsSignOutcome.AlreadySigned -> {
                        checkInCacheStore.markSigned(
                            key = key,
                            todayKey = todayKey,
                            totalSignDays = 0,
                            awardText = "今日已打卡"
                        )
                        updateCheckInState(key) {
                            CheckInRecordState(
                                key = key,
                                kind = CheckInKind.BBS_FORUM,
                                gameType = target.gameType,
                                status = CheckInStatus.SIGNED,
                                isRunning = false,
                                todayAwardText = "今日已打卡",
                                dateKey = todayKey
                            )
                        }
                        SingleCheckInResult.AlreadySigned("${target.gameType.shortName}讨论区今日已打卡")
                    }

                    BbsSignOutcome.NeedCreateVerification -> {
                        val msg = "触发安全验证 (1034)，请重试"
                        updateCheckInState(key) { prev ->
                            (prev ?: CheckInRecordState(
                                key = key,
                                kind = CheckInKind.BBS_FORUM,
                                gameType = target.gameType
                            )).copy(
                                status = CheckInStatus.NEED_VERIFY,
                                isRunning = false,
                                message = msg,
                                dateKey = todayKey
                            )
                        }
                        SingleCheckInResult.Failed(msg)
                    }

                    is BbsSignOutcome.NeedGeetest -> {
                        updateCheckInState(key) { prev ->
                            (prev ?: CheckInRecordState(
                                key = key,
                                kind = CheckInKind.BBS_FORUM,
                                gameType = target.gameType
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
                                title = "${target.gameType.shortName} · 米游社社区打卡验证",
                                subtitle = "完成人机验证后将自动完成 ${target.gameType.shortName} 讨论区打卡",
                                gt = outcome.gt,
                                challenge = outcome.challenge,
                                isBbsVerification = true,
                                fallbackWebUrl = "https://www.miyoushe.com/",
                                sessionKey = target.session.sessionKey,
                                gameType = target.gameType,
                                roleKey = null
                            )
                        )
                    }

                    is BbsSignOutcome.Failed -> {
                        updateCheckInState(key) { prev ->
                            (prev ?: CheckInRecordState(
                                key = key,
                                kind = CheckInKind.BBS_FORUM,
                                gameType = target.gameType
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
        }
    }

    fun submitGeetestProof(proof: GeetestProof) {
        val paused = pausedTargetForGeetest ?: return
        pendingGeetestChallengeFlow.value = null
        pausedTargetForGeetest = null
        val resumeQueue = listOf(paused) + pendingBatchQueue
        pendingBatchQueue = emptyList()
        processCheckInQueue(resumeQueue, firstProof = proof)
    }

    fun cancelGeetestChallenge() {
        val paused = pausedTargetForGeetest
        pendingGeetestChallengeFlow.value = null
        pausedTargetForGeetest = null
        pendingBatchQueue = emptyList()
        isCheckingInAllFlow.value = false
        if (paused != null) {
            val todayKey = CheckInCacheStore.todayBeijingDateKey()
            val (key, kind, gameType) = when (paused) {
                is CheckInTarget.GameBenefit -> Triple(
                    gameCheckInKey(paused.session.sessionKey, paused.role.roleKey),
                    CheckInKind.GAME_BENEFIT,
                    paused.role.gameType
                )

                is CheckInTarget.BbsForum -> Triple(
                    bbsCheckInKey(paused.session.sessionKey, paused.gameType),
                    CheckInKind.BBS_FORUM,
                    paused.gameType
                )
            }
            updateCheckInState(key) { prev ->
                (prev ?: CheckInRecordState(key = key, kind = kind, gameType = gameType)).copy(
                    status = CheckInStatus.NEED_VERIFY,
                    isRunning = false,
                    message = "已取消验证，点击可重新验证",
                    dateKey = todayKey
                )
            }
        }
    }

    // =========================================================================
    // 正式版更新检查（仅手动触发）
    // =========================================================================

    fun checkForFormalUpdate() {
        if (appUpdateStateFlow.value is AppUpdateState.Checking) return
        appUpdateStateFlow.value = AppUpdateState.Checking
        viewModelScope.launch(Dispatchers.IO) {
            when (val result = appUpdateChecker.checkLatestFormalRelease(BuildConfig.VERSION_NAME)) {
                is AppUpdateState.UpdateAvailable -> {
                    appUpdateStateFlow.value = result
                    showUpdateDialogFlow.value = true
                }

                is AppUpdateState.UpToDate -> {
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

    fun openUpdateDialog() {
        if (appUpdateStateFlow.value is AppUpdateState.UpdateAvailable) {
            showUpdateDialogFlow.value = true
        }
    }

    fun dismissUpdateDialog() {
        showUpdateDialogFlow.value = false
    }

    // =========================================================================
    // 实时便笺（原神 / 崩坏：星穹铁道 / 绝区零）
    // =========================================================================

    private fun hydrateDailyNoteCacheIfNeeded() {
        if (dailyNoteCacheHydrated) return
        val snapshot = dailyNoteCacheStore.loadSnapshot()
        if (snapshot.notesByKey.isNotEmpty()) {
            val currentMap = dailyNotesByKeyFlow.value
            val merged = LinkedHashMap(currentMap)
            var changed = false
            for ((key, note) in snapshot.notesByKey) {
                if (key !in merged) {
                    merged[key] = RoleDailyNoteState.Success(note)
                    changed = true
                }
            }
            if (changed) {
                dailyNotesByKeyFlow.value = merged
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
            dailyNoteCacheStore.persistCurrentState(notes)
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
            if (targets.isEmpty() || dailyNoteBatchJob?.isActive == true) return@launch
            dailyNoteCacheStore.recordAutoQueryAttempt(
                keys = targets.map { (session, role) -> dailyNoteKey(session.sessionKey, role.roleKey) },
                timestampMillis = now
            )
            launchDailyNoteBatch(targets)
        }
    }

    fun refreshAllDailyNotes() {
        if (isRefreshingAllDailyNotesFlow.value) return
        viewModelScope.launch(Dispatchers.IO) {
            passportSessionStore.ensureLoaded()
            hydrateDailyNoteCacheIfNeeded()
            val targets = passportSessionStore.sessions.value.flatMap { session ->
                session.boundRoles.map { role -> session to role }
            }
            if (targets.isEmpty()) {
                _events.tryEmit(UiEvent.ShowMessage("暂无已登录的绑定角色，请先在「同步」页扫码登录"))
                return@launch
            }
            dailyNoteBatchJob?.cancel()
            launchDailyNoteBatch(targets)
        }
    }

    private fun launchDailyNoteBatch(targets: List<Pair<SavedPassportSession, BoundGameRole>>) {
        dailyNoteBatchJob = viewModelScope.launch(Dispatchers.IO) {
            isRefreshingAllDailyNotesFlow.value = true
            try {
                targets.forEachIndexed { index, (session, role) ->
                    if (!isActive) return@launch
                    val latestSession = passportSessionStore.sessions.value
                        .firstOrNull { it.sessionKey == session.sessionKey } ?: session
                    fetchDailyNoteInternal(latestSession, role)
                    if (index < targets.lastIndex) {
                        delay(250L)
                    }
                }
            } finally {
                isRefreshingAllDailyNotesFlow.value = false
            }
        }
    }

    fun refreshSingleDailyNote(session: SavedPassportSession, role: BoundGameRole) {
        val key = dailyNoteKey(session.sessionKey, role.roleKey)
        if (dailyNotesByKeyFlow.value[key] is RoleDailyNoteState.Loading) return
        viewModelScope.launch(Dispatchers.IO) {
            val latestSession = passportSessionStore.sessions.value
                .firstOrNull { it.sessionKey == session.sessionKey } ?: session
            fetchDailyNoteInternal(latestSession, role)
        }
    }

    private suspend fun fetchDailyNoteInternal(session: SavedPassportSession, role: BoundGameRole) {
        val key = dailyNoteKey(session.sessionKey, role.roleKey)
        val previous = when (val prevState = dailyNotesByKeyFlow.value[key]) {
            is RoleDailyNoteState.Success -> prevState.note
            is RoleDailyNoteState.Loading -> prevState.previous
            is RoleDailyNoteState.Error -> prevState.previous
            else -> null
        }
        dailyNotesByKeyFlow.value = dailyNotesByKeyFlow.value + (key to RoleDailyNoteState.Loading(previous))

        val allowWidgetFallback = session.boundRoles.count { it.gameType == role.gameType } == 1
        dailyNoteRemoteClient.fetchRoleDailyNote(
            session = session,
            role = role,
            allowWidgetFallback = allowWidgetFallback
        ).onSuccess { outcome ->
            val updatedSession = outcome.updatedSession
            if (updatedSession != null) {
                passportSessionStore.upsertSession(updatedSession, preserveHiddenRoles = true)
            }
            dailyNoteCacheStore.saveNote(
                key = key,
                note = outcome.note,
                markAutoQueryTimestamp = true
            )
            dailyNotesByKeyFlow.value = dailyNotesByKeyFlow.value + (key to RoleDailyNoteState.Success(outcome.note))
        }.onFailure { err ->
            dailyNotesByKeyFlow.value = dailyNotesByKeyFlow.value + (
                key to RoleDailyNoteState.Error(
                    message = err.message ?: "获取实时便笺失败，请稍后重试",
                    previous = previous
                )
            )
        }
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

        syncJob = viewModelScope.launch {
            isSyncingFlow.value = true
            syncProgressFlow.value = FetchProgress(
                game = role.gameType,
                currentBannerName = role.displayName,
                currentBannerIndex = 0,
                totalBanners = role.gameType.banners.size,
                currentPage = 0,
                totalFetched = 0,
                statusText = "正在通过 ${session.region.badgeLabel} 申请 ${role.gameType.shortName} 抽卡凭证..."
            )
            try {
                val parsedUrl = passportRemoteClient.generateGachaUrl(session, role).getOrThrow()
                val summary = repository.syncFromParsedUrl(
                    parsedUrl = parsedUrl,
                    fullSync = fullSync,
                    preferredNickname = role.nickname,
                    onProgress = { progress -> syncProgressFlow.value = progress }
                ).getOrThrow()

                persistActiveSelection(summary.game, summary.uid)
                _events.tryEmit(
                    UiEvent.ShowMessage(
                        "${summary.game.shortName} ${role.displayName} 同步完成！新增 ${summary.newlyAddedCount} 条（共 ${summary.totalStoredCount} 条）"
                    )
                )
            } catch (err: Exception) {
                _events.tryEmit(
                    UiEvent.ShowMessage("${role.gameType.shortName} 同步失败：${err.message ?: "请检查登录态或网络"}")
                )
            } finally {
                isSyncingFlow.value = false
                syncProgressFlow.value = null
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

        syncJob = viewModelScope.launch {
            isSyncingFlow.value = true
            var successRoles = 0
            var totalAdded = 0
            var lastError: String? = null
            try {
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
                    val res = runCatching {
                        val parsedUrl = passportRemoteClient.generateGachaUrl(session, role).getOrThrow()
                        repository.syncFromParsedUrl(
                            parsedUrl = parsedUrl,
                            fullSync = fullSync,
                            preferredNickname = role.nickname,
                            onProgress = { p ->
                                syncProgressFlow.value = p.copy(
                                    statusText = "[${idx + 1}/${syncableRoles.size}] ${role.gameType.shortName} · ${p.statusText}"
                                )
                            }
                        ).getOrThrow()
                    }
                    res.onSuccess { summary ->
                        successRoles += 1
                        totalAdded += summary.newlyAddedCount
                        persistActiveSelection(summary.game, summary.uid, switchGame = false)
                    }.onFailure { err ->
                        lastError = "${role.gameType.shortName}: ${err.message}"
                    }
                }

                val skippedNote = if (skippedCount > 0) "（已跳过 $skippedCount 个仅支持链接同步的角色）" else ""
                val msg = if (lastError == null) {
                    "已完成 $successRoles 个角色一键同步，共新增 $totalAdded 条抽卡记录$skippedNote"
                } else {
                    "已完成 $successRoles/${syncableRoles.size} 个角色（新增 $totalAdded 条）$skippedNote，部分失败：$lastError"
                }
                _events.tryEmit(UiEvent.ShowMessage(msg))
            } finally {
                isSyncingFlow.value = false
                syncProgressFlow.value = null
            }
        }
    }

    // =========================================================================
    // Existing App Actions (Icons, Filters, URL Sync, UIGF Import/Export)
    // =========================================================================

    fun resolveIconUrl(
        game: GameType,
        itemId: String,
        itemName: String,
        itemType: String,
        catalog: IconCatalogSnapshot = uiState.value.iconCatalog
    ): String? = iconRepository.resolveIconUrl(
        game = game,
        itemId = itemId,
        itemName = itemName,
        itemType = itemType,
        snapshot = catalog
    )

    fun refreshIconCatalog() {
        viewModelScope.launch {
            iconRepository.ensureLoaded(forceRefresh = true)
                .onSuccess { count ->
                    _events.tryEmit(UiEvent.ShowMessage("头像图库已更新，共索引 $count 个角色、武器与邦布图标"))
                }
                .onFailure { err ->
                    _events.tryEmit(UiEvent.ShowMessage("图库更新失败：${err.message ?: "请检查网络"}"))
                }
        }
    }

    private fun buildFilteredDisplayItems(
        game: GameType,
        records: List<GachaRecordEntity>,
        filter: RecordsFilterState,
        highRankPityMap: Map<String, Int>,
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
                )
                RecordDisplayItem(
                    record = rec,
                    bannerName = bannerName,
                    iconUrl = iconUrl,
                    pityUsed = highRankPityMap[rec.id]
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
        val currentActivated = activatedGamesFlow.value
        if (game !in currentActivated) {
            activatedGamesFlow.value = currentActivated + game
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

        syncJob = viewModelScope.launch {
            isSyncingFlow.value = true
            syncProgressFlow.value = null
            try {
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
            } finally {
                isSyncingFlow.value = false
                syncProgressFlow.value = null
            }
        }
    }

    fun cancelSync() {
        syncJob?.cancel()
        syncJob = null
        isSyncingFlow.value = false
        syncProgressFlow.value = null
        _events.tryEmit(UiEvent.ShowMessage("已取消本次同步"))
    }

    fun importUigfJson(rawJson: String) {
        viewModelScope.launch {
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
        }
    }

    suspend fun buildExportJson(exportAll: Boolean): Result<String> {
        val version = uigfExportVersionFlow.value
        return if (exportAll) {
            repository.exportAllAccountsToUigfJson(version = version)
        } else {
            val state = uiState.value
            val account = state.selectedAccount
                ?: return Result.failure(IllegalStateException("当前游戏下暂无已选账号"))
            repository.exportAccountToUigfJson(state.selectedGame, account.uid, version = version)
        }
    }

    fun notifyMessage(text: String) {
        _events.tryEmit(UiEvent.ShowMessage(text))
    }

    fun renameAccount(game: GameType, uid: String, nickname: String) {
        viewModelScope.launch {
            repository.updateAccountNickname(game, uid, nickname)
            _events.tryEmit(UiEvent.ShowMessage("已更新账号备注"))
        }
    }

    fun deleteAccount(game: GameType, uid: String) {
        viewModelScope.launch {
            repository.deleteAccount(game, uid)
            if (selectedUidByGameFlow.value[game] == uid) {
                selectedUidByGameFlow.value = selectedUidByGameFlow.value - game
                userPreferencesStore.saveSelectedUid(game, null)
            }
            _events.tryEmit(UiEvent.ShowMessage("已删除 ${game.shortName} UID $uid 及其抽卡记录"))
        }
    }

    fun loadDemoData() {
        viewModelScope.launch {
            repository.loadDemoData()
            _events.tryEmit(UiEvent.ShowMessage("已为暂无真实账号的游戏加载演示数据"))
        }
    }

    private data class ComputedAnalytics(
        val overviewStats: AccountOverviewStats = AccountOverviewStats.EMPTY,
        val highRankPityMap: Map<String, Int> = emptyMap(),
        val allRecordsCount: Int = 0,
        val nonLowRankRecords: List<GachaRecordEntity> = emptyList(),
        val availableBannersForFilter: List<BannerConfig> = GameType.GENSHIN.banners.filterNot { it.isUgcBanner || it.isOptionalBanner },
        val availableItemTypes: List<String> = emptyList()
    )

    private data class SyncMetaBundle(
        val urlInput: String,
        val parsedPreview: ParsedGachaUrl?,
        val previewError: String?,
        val fullSyncMode: Boolean,
        val isSyncing: Boolean,
        val syncProgress: FetchProgress?,
        val uigfExportVersion: UigfExportVersion,
        val iconCatalog: IconCatalogSnapshot,
        val isRefreshingIcons: Boolean,
        val appUpdateState: AppUpdateState,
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
        val pendingGeetestChallenge: GeetestChallengeRequest?
    )

    class Factory(
        private val repository: GachaRepository,
        private val iconRepository: ItemIconRepository,
        private val userPreferencesStore: UserPreferencesStore,
        private val passportSessionStore: PassportSessionStore,
        private val passportRemoteClient: PassportRemoteClient,
        private val dailyNoteRemoteClient: DailyNoteRemoteClient,
        private val dailyNoteCacheStore: DailyNoteCacheStore,
        private val checkInCacheStore: CheckInCacheStore,
        private val checkInRemoteClient: CheckInRemoteClient,
        private val appUpdateChecker: AppUpdateChecker
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(
                repository = repository,
                iconRepository = iconRepository,
                userPreferencesStore = userPreferencesStore,
                passportSessionStore = passportSessionStore,
                passportRemoteClient = passportRemoteClient,
                dailyNoteRemoteClient = dailyNoteRemoteClient,
                dailyNoteCacheStore = dailyNoteCacheStore,
                checkInCacheStore = checkInCacheStore,
                checkInRemoteClient = checkInRemoteClient,
                appUpdateChecker = appUpdateChecker
            ) as T
        }
    }

    companion object {
        private fun dailyNoteKey(sessionKey: String, roleKey: String): String =
            "$sessionKey::$roleKey"

        private fun gameCheckInKey(sessionKey: String, roleKey: String): String =
            "game::$sessionKey::$roleKey"

        private fun bbsCheckInKey(sessionKey: String, gameType: GameType): String =
            "bbs::$sessionKey::${gameType.code}"
    }
}
