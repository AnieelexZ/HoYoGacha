package com.hoyogacha.app.data.remote

import android.content.Context
import androidx.compose.runtime.Immutable
import com.hoyogacha.app.BuildConfig
import com.hoyogacha.app.model.GameType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

@Immutable
@Serializable
data class IconCatalogSnapshot(
    val catalogVersion: Int = 1,
    val updatedAtMillis: Long = 0L,
    val genshinById: Map<String, String> = emptyMap(),
    val genshinByName: Map<String, String> = emptyMap(),
    val hsrByName: Map<String, String> = emptyMap(),
    val zzzById: Map<String, String> = emptyMap(),
    val zzzByName: Map<String, String> = emptyMap()
)

class ItemIconRepository(
    private val context: Context,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    private val json = CATALOG_JSON
    private val cacheFile: File
        get() = File(context.filesDir, "item_icon_catalog_v1.json")

    private val _catalog = MutableStateFlow(IconCatalogSnapshot())
    val catalog: StateFlow<IconCatalogSnapshot> = _catalog.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    @Volatile
    private var diskCacheLoaded = false

    suspend fun loadDiskCacheIfNeeded() = withContext(Dispatchers.IO) {
        if (diskCacheLoaded) return@withContext
        val cached = loadCachedCatalog()
        diskCacheLoaded = true
        if (cached.updatedAtMillis > 0L && _catalog.value.updatedAtMillis == 0L) {
            _catalog.value = cached
        }
    }

    suspend fun ensureLoaded(forceRefresh: Boolean = false): Result<Int> = withContext(Dispatchers.IO) {
        loadDiskCacheIfNeeded()
        val current = _catalog.value
        val nowMillis = System.currentTimeMillis()
        if (!forceRefresh && isFreshEnoughCache(current, nowMillis)) {
            return@withContext Result.success(totalEntries(current))
        }

        if (!_isRefreshing.compareAndSet(false, true)) {
            return@withContext Result.success(totalEntries(_catalog.value))
        }

        try {
            val base = _catalog.value
            val genshinById = LinkedHashMap<String, String>(base.genshinById)
            val genshinByName = LinkedHashMap<String, String>(base.genshinByName)
            val hsrByName = LinkedHashMap<String, String>(base.hsrByName)
            val zzzById = LinkedHashMap<String, String>(base.zzzById)
            val zzzByName = LinkedHashMap<String, String>(base.zzzByName)

            currentCoroutineContext().ensureActive()
            val genshinSucceeded = fetchGenshinIndex(genshinById, genshinByName)
            currentCoroutineContext().ensureActive()
            val hsrSucceeded = fetchHsrIndex(hsrByName)
            currentCoroutineContext().ensureActive()
            val zzzSucceeded = fetchZzzIndex(zzzById, zzzByName)
            val succeededSources = genshinSucceeded + hsrSucceeded + zzzSucceeded
            if (succeededSources == 0) {
                return@withContext Result.failure(IOException("无法连接在线图标数据源，请检查网络后重试"))
            }

            val updated = IconCatalogSnapshot(
                catalogVersion = CURRENT_CATALOG_VERSION,
                updatedAtMillis = System.currentTimeMillis(),
                genshinById = genshinById,
                genshinByName = genshinByName,
                hsrByName = hsrByName,
                zzzById = zzzById,
                zzzByName = zzzByName
            )
            saveCachedCatalog(updated)
            _catalog.value = updated
            Result.success(totalEntries(updated))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            _isRefreshing.value = false
        }
    }

    fun resolveIconUrl(
        game: GameType,
        itemId: String,
        itemName: String,
        itemType: String,
        snapshot: IconCatalogSnapshot = _catalog.value
    ): String? = resolveIconUrlFromSnapshot(
        game = game,
        itemId = itemId,
        itemName = itemName,
        itemType = itemType,
        snapshot = snapshot
    )

    private fun fetchGenshinIndex(
        byId: MutableMap<String, String>,
        byName: MutableMap<String, String>
    ): Int {
        var succeeded = 0
        val endpoints = listOf(
            "https://gi.yatta.moe/api/v2/chs/avatar",
            "https://gi.yatta.moe/api/v2/chs/weapon"
        )
        for (url in endpoints) {
            val body = httpGetOrNull(url) ?: continue
            val ok = runCatching {
                val root = json.parseToJsonElement(body).jsonObject
                val items = root["data"]?.jsonObject?.get("items")?.jsonObject ?: return@runCatching false
                var addedAny = false
                for ((idKey, rawElement) in items) {
                    val obj = rawElement.jsonObject
                    val name = obj["name"]?.jsonPrimitive?.content?.trim().orEmpty()
                    val icon = obj["icon"]?.jsonPrimitive?.content?.trim().orEmpty()
                    if (icon.isNotBlank()) {
                        val iconUrl = "https://gi.yatta.moe/assets/UI/$icon.png"
                        byId[idKey] = iconUrl
                        if (name.isNotBlank()) {
                            byName[name] = iconUrl
                        }
                        addedAny = true
                    }
                }
                addedAny
            }.getOrDefault(false)
            if (ok) succeeded++
        }
        return succeeded
    }

    private fun fetchHsrIndex(byName: MutableMap<String, String>): Int {
        var succeeded = 0
        val endpoints = listOf(
            "$HSR_CDN_BASE/index_new/cn/characters.json",
            "$HSR_CDN_BASE/index_new/cn/light_cones.json"
        )
        for (url in endpoints) {
            val body = httpGetOrNull(url) ?: continue
            val ok = runCatching {
                val items = json.parseToJsonElement(body).jsonObject
                var addedAny = false
                for ((_, rawElement) in items) {
                    val obj = rawElement.jsonObject
                    val name = obj["name"]?.jsonPrimitive?.content?.trim().orEmpty()
                    val icon = obj["icon"]?.jsonPrimitive?.content?.trim().orEmpty()
                    if (name.isNotBlank() && icon.isNotBlank()) {
                        byName[name] = "$HSR_CDN_BASE/$icon"
                        addedAny = true
                    }
                }
                addedAny
            }.getOrDefault(false)
            if (ok) succeeded++
        }
        return succeeded
    }

    private fun fetchZzzIndex(
        byId: MutableMap<String, String>,
        byName: MutableMap<String, String>
    ): Int {
        var succeeded = 0
        val zhLoc = HashMap<String, String>()
        httpGetOrNull("https://cdn.jsdelivr.net/gh/EnkaNetwork/API-docs@master/store/zzz/locs.json")
            ?.let { body ->
                try {
                    val root = json.parseToJsonElement(body).jsonObject
                    val zhObj = root["zh-cn"]?.jsonObject
                    if (zhObj != null) {
                        for ((k, v) in zhObj) {
                            zhLoc[k] = v.jsonPrimitive.content
                        }
                    }
                } catch (_: Exception) {
                }
            }

        httpGetOrNull("https://cdn.jsdelivr.net/gh/EnkaNetwork/API-docs@master/store/zzz/avatars.json")
            ?.let { body ->
                val ok = runCatching {
                    val avatars = json.parseToJsonElement(body).jsonObject
                    var addedAny = false
                    for ((idKey, rawElement) in avatars) {
                        val obj = rawElement.jsonObject
                        val circleIcon = obj["CircleIcon"]?.jsonPrimitive?.content?.trim().orEmpty()
                        val image = obj["Image"]?.jsonPrimitive?.content?.trim().orEmpty()
                        val iconPath = circleIcon.ifBlank { image }
                        if (iconPath.isNotBlank()) {
                            val iconUrl = "https://enka.network$iconPath"
                            byId[idKey] = iconUrl
                            addedAny = true
                            val nameKey = obj["Name"]?.jsonPrimitive?.content.orEmpty()
                            val localized = zhLoc[nameKey]
                            if (!localized.isNullOrBlank()) {
                                val trimmed = localized.trim()
                                byName[trimmed] = iconUrl
                                val stripped = stripZzzBrackets(trimmed)
                                if (stripped.isNotBlank() && stripped != trimmed) {
                                    byName[stripped] = iconUrl
                                }
                                for (alias in ZZZ_ID_TO_ALIASES[idKey].orEmpty()) {
                                    byName[alias] = iconUrl
                                }
                            }
                        }
                    }
                    addedAny
                }.getOrDefault(false)
                if (ok) succeeded++
            }

        httpGetOrNull("https://cdn.jsdelivr.net/gh/EnkaNetwork/API-docs@master/store/zzz/weapons.json")
            ?.let { body ->
                val ok = runCatching {
                    val weapons = json.parseToJsonElement(body).jsonObject
                    var addedAny = false
                    for ((idKey, rawElement) in weapons) {
                        val obj = rawElement.jsonObject
                        val imagePath = obj["ImagePath"]?.jsonPrimitive?.content?.trim().orEmpty()
                        if (imagePath.isNotBlank()) {
                            val iconUrl = "https://enka.network$imagePath"
                            byId[idKey] = iconUrl
                            addedAny = true
                            val nameKey = obj["ItemName"]?.jsonPrimitive?.content.orEmpty()
                            val localized = zhLoc[nameKey]
                            if (!localized.isNullOrBlank()) {
                                val trimmed = localized.trim()
                                byName[trimmed] = iconUrl
                                val stripped = stripZzzBrackets(trimmed)
                                if (stripped.isNotBlank() && stripped != trimmed) {
                                    byName[stripped] = iconUrl
                                }
                            }
                        }
                    }
                    addedAny
                }.getOrDefault(false)
                if (ok) succeeded++
            }

        // 1) Hakush.in Bangboo catalog (provides numeric ID <-> CN/EN name + WebP fallback)
        val hakushNameToIds = httpGetOrNull(ZZZ_HAKUSH_BANGBOO_URL)
            ?.let { body ->
                val parsed = parseZzzHakushBangboos(body, byId, byName)
                if (parsed.isNotEmpty()) succeeded++
                parsed
            }
            .orEmpty()

        // 2) Official miHoYo ZZZ Wiki channel 44 (Bangboos)
        httpGetOrNull(ZZZ_OFFICIAL_WIKI_BANGBOO_URL)?.let { body ->
            val beforeSize = byName.size + byId.size
            parseZzzOfficialWikiBangboos(body, byId, byName, hakushNameToIds)
            if (byName.size + byId.size > beforeSize) succeeded++
        }
        return succeeded
    }

    private fun httpGetOrNull(url: String): String? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", ICON_USER_AGENT)
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun loadCachedCatalog(): IconCatalogSnapshot {
        return try {
            if (cacheFile.exists()) {
                json.decodeFromString<IconCatalogSnapshot>(cacheFile.readText())
            } else {
                IconCatalogSnapshot()
            }
        } catch (_: Exception) {
            IconCatalogSnapshot()
        }
    }

    private fun saveCachedCatalog(snapshot: IconCatalogSnapshot) {
        try {
            val payload = json.encodeToString(snapshot)
            val tmpFile = File(cacheFile.parentFile, "${cacheFile.name}.tmp")
            tmpFile.writeText(payload)
            if (!tmpFile.renameTo(cacheFile)) {
                cacheFile.writeText(payload)
                tmpFile.delete()
            }
        } catch (_: Exception) {
        }
    }

    private fun totalEntries(s: IconCatalogSnapshot): Int =
        s.genshinByName.size + s.hsrByName.size + s.zzzById.size

    companion object {
        internal const val CURRENT_CATALOG_VERSION = 2
        private const val CACHE_TTL_MILLIS = 7L * 24 * 3600 * 1000
        private const val PARTIAL_CACHE_RETRY_MILLIS = 15L * 60 * 1000

        internal fun isFreshEnoughCache(
            snapshot: IconCatalogSnapshot,
            nowMillis: Long
        ): Boolean {
            if (snapshot.updatedAtMillis <= 0L || snapshot.catalogVersion < CURRENT_CATALOG_VERSION) {
                return false
            }
            val ageMillis = nowMillis - snapshot.updatedAtMillis
            if (ageMillis < 0L) return false
            val allGamesPresent = snapshot.genshinByName.isNotEmpty() &&
                snapshot.hsrByName.isNotEmpty() &&
                snapshot.zzzById.isNotEmpty()
            return if (allGamesPresent) {
                ageMillis < CACHE_TTL_MILLIS
            } else {
                // Partial fetch succeeded for only some games: avoid hammering on every frame,
                // but allow retrying shortly instead of locking empty games for 7 days.
                val hasAny = snapshot.genshinByName.isNotEmpty() ||
                    snapshot.hsrByName.isNotEmpty() ||
                    snapshot.zzzById.isNotEmpty()
                hasAny && ageMillis < PARTIAL_CACHE_RETRY_MILLIS
            }
        }
        private const val ICON_USER_AGENT =
            "HoYoWish/${BuildConfig.VERSION_NAME} (Android; +https://github.com/AnieelexZ/HoYoGacha)"
        private const val HSR_CDN_BASE = "https://cdn.jsdelivr.net/gh/Mar-7th/StarRailRes@master"
        private const val ZZZ_HAKUSH_BANGBOO_URL = "https://api.hakush.in/zzz/data/bangboo.json"
        private const val ZZZ_OFFICIAL_WIKI_BANGBOO_URL =
            "https://api-takumi-static.mihoyo.com/common/blackboard/zzz_wiki/v1/home/content/list?app_sn=zzz_wiki&channel_id=44"

        private val CATALOG_JSON = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        internal fun parseZzzHakushBangboos(
            body: String,
            byId: MutableMap<String, String>,
            byName: MutableMap<String, String>
        ): Map<String, List<String>> {
            val nameToIds = HashMap<String, MutableList<String>>()
            try {
                val root = CATALOG_JSON.parseToJsonElement(body).jsonObject
                for ((idKey, rawElement) in root) {
                    val obj = rawElement as? JsonObject ?: continue
                    val rawIcon = obj["icon"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (rawIcon.isBlank()) continue
                    val stem = rawIcon.substringAfterLast('/').substringBeforeLast('.')
                    if (stem.isBlank()) continue
                    val iconUrl = "https://api.hakush.in/zzz/UI/$stem.webp"
                    byId[idKey] = iconUrl

                    val chs = obj["CHS"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (chs.isNotBlank()) {
                        byName[chs] = iconUrl
                        nameToIds.getOrPut(chs) { ArrayList() }.add(idKey)
                        val stripped = stripZzzBrackets(chs)
                        if (stripped.isNotBlank()) {
                            byName[stripped] = iconUrl
                            if (stripped != chs) {
                                nameToIds.getOrPut(stripped) { ArrayList() }.add(idKey)
                            }
                        }
                    }
                    val en = obj["EN"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (en.isNotBlank()) {
                        byName[en] = iconUrl
                        byName[en.lowercase()] = iconUrl
                    }
                }
            } catch (_: Exception) {
            }
            return nameToIds
        }

        internal fun parseZzzOfficialWikiBangboos(
            body: String,
            byId: MutableMap<String, String>,
            byName: MutableMap<String, String>,
            hakushNameToIds: Map<String, List<String>>
        ) {
            try {
                val root = CATALOG_JSON.parseToJsonElement(body).jsonObject
                val groups = root["data"]?.jsonObject?.get("list") as? JsonArray ?: return
                for (groupElem in groups) {
                    val groupObj = groupElem as? JsonObject ?: continue
                    val items = groupObj["list"] as? JsonArray ?: continue
                    for (itemElem in items) {
                        val obj = itemElem as? JsonObject ?: continue
                        val iconUrl = obj["icon"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                        if (iconUrl.isBlank() || !iconUrl.startsWith("http")) continue
                        val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                        val alias = obj["alias_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                        val candidates = listOf(title, stripZzzBrackets(title), alias, stripZzzBrackets(alias))
                            .filter { it.isNotBlank() }
                            .distinct()
                        for (name in candidates) {
                            putBangbooName(byName, name, iconUrl)
                            hakushNameToIds[name]?.forEach { id ->
                                byId[id] = iconUrl
                            }
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }

        private fun putBangbooName(
            byName: MutableMap<String, String>,
            rawName: String,
            iconUrl: String
        ) {
            byName[rawName] = iconUrl
            val stripped = stripZzzBrackets(rawName)
            if (stripped.isNotBlank()) {
                byName[stripped] = iconUrl
                val corner = "「$stripped」"
                val doubleCorner = "『$stripped』"
                if (byName.containsKey(corner)) byName[corner] = iconUrl
                if (byName.containsKey(doubleCorner)) byName[doubleCorner] = iconUrl
            }
        }

        internal fun resolveIconUrlFromSnapshot(
            game: GameType,
            itemId: String,
            itemName: String,
            itemType: String,
            snapshot: IconCatalogSnapshot
        ): String? {
            val id = itemId.trim()
            val name = itemName.trim()
            val normalizedName = name.lowercase()

            return when (game) {
                GameType.GENSHIN -> {
                    snapshot.genshinById[id]
                        ?: snapshot.genshinByName[name]
                        ?: snapshot.genshinByName[normalizedName]
                        ?: BUILTIN_GENSHIN_ICONS[name]
                }

                GameType.STAR_RAIL -> {
                    // StarRailRes maps numeric item_id directly without waiting for metadata
                    if (id.isNotBlank() && id.all { it.isDigit() }) {
                        val isLightCone = id.length >= 5 ||
                            itemType.contains("光锥") ||
                            itemType.contains("Light Cone", ignoreCase = true)
                        val path = if (isLightCone) "icon/light_cone/$id.png" else "icon/character/$id.png"
                        "$HSR_CDN_BASE/$path"
                    } else {
                        snapshot.hsrByName[name]
                            ?: snapshot.hsrByName[normalizedName]
                            ?: BUILTIN_HSR_ICONS[name]
                    }
                }

                GameType.ZZZ -> {
                    val stripped = stripZzzBrackets(name)
                    val alias = ZZZ_NAME_ALIASES[name] ?: ZZZ_NAME_ALIASES[stripped]
                    val bracketed = if (stripped.isNotBlank() && stripped == name) "「$stripped」" else null
                    snapshot.zzzById[id]
                        ?: snapshot.zzzByName[name]
                        ?: snapshot.zzzByName[normalizedName]
                        ?: snapshot.zzzByName[stripped]
                        ?: bracketed?.let { snapshot.zzzByName[it] }
                        ?: alias?.let { snapshot.zzzByName[it] }
                        ?: BUILTIN_ZZZ_ICONS[name]
                        ?: BUILTIN_ZZZ_ICONS[stripped]
                        ?: alias?.let { BUILTIN_ZZZ_ICONS[it] }
                }
            }
        }

        private fun stripZzzBrackets(raw: String): String = raw
            .replace("「", "")
            .replace("」", "")
            .replace("『", "")
            .replace("』", "")
            .trim()

        private val ZZZ_NAME_ALIASES = mapOf(
            "星见雅" to "雅",
            "月城柳" to "柳",
            "浅羽悠真" to "悠真",
            "浮波柚叶" to "柚叶",
            "狛野真斗" to "真斗",
            "安比·德玛拉" to "安比",
            "比利·奇德" to "比利",
            "妮可·德玛拉" to "妮可",
            "猫宫又奈" to "猫又",
            "艾莲·乔" to "艾莲",
            "冯·莱卡恩" to "莱卡恩",
            "可琳·威克斯" to "可琳",
            "亚历山德丽娜·莎芭丝提安" to "丽娜",
            "珂蕾妲·贝洛伯格" to "珂蕾妲",
            "本·比格" to "本",
            "安东·伊万诺夫" to "安东",
            "格莉丝·霍华德" to "格莉丝",
            "派派·韦尔" to "派派",
            "露西亚娜·德·蒙特夫" to "露西",
            "凯撒·金" to "凯撒",
            "柏妮思·怀特" to "柏妮思",
            "简·杜" to "简",
            "赛斯·洛威尔" to "赛斯",
            "伊芙琳·舒瓦利耶" to "伊芙琳",
            "雨果·维拉德" to "雨果",
            "薇薇安·班希" to "薇薇安",
            "爱丽丝·泰姆菲尔德" to "爱丽丝",
            "奥菲丝&鬼火" to "奥菲丝&「鬼火」"
        )

        private val ZZZ_ID_TO_ALIASES = mapOf(
            "1091" to listOf("星见雅"),
            "1221" to listOf("月城柳"),
            "1201" to listOf("浅羽悠真"),
            "1411" to listOf("浮波柚叶"),
            "1441" to listOf("狛野真斗"),
            "1041" to listOf("11号"),
            "1361" to listOf("扳机"),
            "1461" to listOf("席德"),
            "1301" to listOf("奥菲丝&鬼火")
        )

        // Curated instant-hit map for popular/demo items before network catalog loads
        private val BUILTIN_GENSHIN_ICONS = mapOf(
            "芙宁娜" to "https://gi.yatta.moe/assets/UI/UI_AvatarIcon_Furina.png",
            "那维莱特" to "https://gi.yatta.moe/assets/UI/UI_AvatarIcon_Neuvillette.png",
            "玛薇卡" to "https://gi.yatta.moe/assets/UI/UI_AvatarIcon_Mavuika.png",
            "刻晴" to "https://gi.yatta.moe/assets/UI/UI_AvatarIcon_Keqing.png",
            "莫娜" to "https://gi.yatta.moe/assets/UI/UI_AvatarIcon_Mona.png",
            "七七" to "https://gi.yatta.moe/assets/UI/UI_AvatarIcon_Qiqi.png",
            "迪卢克" to "https://gi.yatta.moe/assets/UI/UI_AvatarIcon_Diluc.png",
            "琴" to "https://gi.yatta.moe/assets/UI/UI_AvatarIcon_Qin.png",
            "提纳里" to "https://gi.yatta.moe/assets/UI/UI_AvatarIcon_Tighnari.png",
            "迪希雅" to "https://gi.yatta.moe/assets/UI/UI_AvatarIcon_Dehya.png",
            "班尼特" to "https://gi.yatta.moe/assets/UI/UI_AvatarIcon_Bennett.png",
            "行秋" to "https://gi.yatta.moe/assets/UI/UI_AvatarIcon_Xingqiu.png",
            "香菱" to "https://gi.yatta.moe/assets/UI/UI_AvatarIcon_Xiangling.png",
            "菲谢尔" to "https://gi.yatta.moe/assets/UI/UI_AvatarIcon_Fischl.png",
            "静水流涌之辉" to "https://gi.yatta.moe/assets/UI/UI_EquipIcon_Sword_Regalis.png",
            "万世流涌大典" to "https://gi.yatta.moe/assets/UI/UI_EquipIcon_Catalyst_Iudex.png",
            "阿莫斯之弓" to "https://gi.yatta.moe/assets/UI/UI_EquipIcon_Bow_Amos.png"
        )

        private val BUILTIN_HSR_ICONS = mapOf(
            "黄泉" to "$HSR_CDN_BASE/icon/character/1308.png",
            "流萤" to "$HSR_CDN_BASE/icon/character/1310.png",
            "星期日" to "$HSR_CDN_BASE/icon/character/1313.png",
            "彦卿" to "$HSR_CDN_BASE/icon/character/1209.png",
            "姬子" to "$HSR_CDN_BASE/icon/character/1003.png",
            "瓦尔特" to "$HSR_CDN_BASE/icon/character/1004.png",
            "布洛妮娅" to "$HSR_CDN_BASE/icon/character/1101.png",
            "杰帕德" to "$HSR_CDN_BASE/icon/character/1104.png",
            "克拉拉" to "$HSR_CDN_BASE/icon/character/1107.png",
            "白露" to "$HSR_CDN_BASE/icon/character/1211.png",
            "停云" to "$HSR_CDN_BASE/icon/character/1202.png",
            "佩拉" to "$HSR_CDN_BASE/icon/character/1106.png",
            "加拉赫" to "$HSR_CDN_BASE/icon/character/1301.png",
            "行于流逝的岸" to "$HSR_CDN_BASE/icon/light_cone/23024.png"
        )

        private val BUILTIN_ZZZ_ICONS = mapOf(
            "艾莲" to "https://enka.network/ui/zzz/IconRoleCircle21.png",
            "星见雅" to "https://enka.network/ui/zzz/IconRoleCircle13.png",
            "雅" to "https://enka.network/ui/zzz/IconRoleCircle13.png",
            "猫又" to "https://enka.network/ui/zzz/IconRoleCircle11.png",
            "11号" to "https://enka.network/ui/zzz/IconRoleCircle05.png",
            "「11号」" to "https://enka.network/ui/zzz/IconRoleCircle05.png",
            "珂蕾妲" to "https://enka.network/ui/zzz/IconRoleCircle14.png",
            "莱卡恩" to "https://enka.network/ui/zzz/IconRoleCircle18.png",
            "格莉丝" to "https://enka.network/ui/zzz/IconRoleCircle20.png",
            "丽娜" to "https://enka.network/ui/zzz/IconRoleCircle22.png",
            "苍角" to "https://enka.network/ui/zzz/IconRoleCircle17.png",
            "妮可" to "https://enka.network/ui/zzz/IconRoleCircle12.png",
            "露西" to "https://enka.network/ui/zzz/IconRoleCircle27.png",
            "安比" to "https://enka.network/ui/zzz/IconRoleCircle01.png",
            "霰落星殿" to "https://enka.network/ui/zzz/Weapon_S_1091.png"
        )
    }
}
