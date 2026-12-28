package com.hoyogacha.app.data.remote

import android.content.Context
import com.hoyogacha.app.model.GameType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

@Serializable
data class IconCatalogSnapshot(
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
    private val json = Json { ignoreUnknownKeys = true }
    private val cacheFile: File
        get() = File(context.filesDir, "item_icon_catalog_v1.json")

    private val _catalog = MutableStateFlow(loadCachedCatalog())
    val catalog: StateFlow<IconCatalogSnapshot> = _catalog.asStateFlow()

    val isRefreshing = MutableStateFlow(false)

    suspend fun ensureLoaded(forceRefresh: Boolean = false): Result<Int> = withContext(Dispatchers.IO) {
        val current = _catalog.value
        val ageMillis = System.currentTimeMillis() - current.updatedAtMillis
        if (!forceRefresh && current.updatedAtMillis > 0L && ageMillis < CACHE_TTL_MILLIS &&
            current.genshinByName.isNotEmpty()
        ) {
            return@withContext Result.success(totalEntries(current))
        }

        if (isRefreshing.value) {
            return@withContext Result.success(totalEntries(current))
        }

        isRefreshing.value = true
        try {
            val genshinById = LinkedHashMap<String, String>(current.genshinById)
            val genshinByName = LinkedHashMap<String, String>(current.genshinByName)
            val hsrByName = LinkedHashMap<String, String>(current.hsrByName)
            val zzzById = LinkedHashMap<String, String>(current.zzzById)
            val zzzByName = LinkedHashMap<String, String>(current.zzzByName)

            fetchGenshinIndex(genshinById, genshinByName)
            fetchHsrIndex(hsrByName)
            fetchZzzIndex(zzzById, zzzByName)

            val updated = IconCatalogSnapshot(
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
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            isRefreshing.value = false
        }
    }

    fun resolveIconUrl(
        game: GameType,
        itemId: String,
        itemName: String,
        itemType: String,
        snapshot: IconCatalogSnapshot = _catalog.value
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
                snapshot.zzzById[id]
                    ?: snapshot.zzzByName[name]
                    ?: snapshot.zzzByName[normalizedName]
                    ?: BUILTIN_ZZZ_ICONS[name]
            }
        }
    }

    private fun fetchGenshinIndex(
        byId: MutableMap<String, String>,
        byName: MutableMap<String, String>
    ) {
        val endpoints = listOf(
            "https://gi.yatta.moe/api/v2/chs/avatar",
            "https://gi.yatta.moe/api/v2/chs/weapon"
        )
        for (url in endpoints) {
            val body = httpGetOrNull(url) ?: continue
            runCatching {
                val root = json.parseToJsonElement(body).jsonObject
                val items = root["data"]?.jsonObject?.get("items")?.jsonObject ?: return@runCatching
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
                    }
                }
            }
        }
    }

    private fun fetchHsrIndex(byName: MutableMap<String, String>) {
        val endpoints = listOf(
            "$HSR_CDN_BASE/index_new/cn/characters.json",
            "$HSR_CDN_BASE/index_new/cn/light_cones.json"
        )
        for (url in endpoints) {
            val body = httpGetOrNull(url) ?: continue
            runCatching {
                val items = json.parseToJsonElement(body).jsonObject
                for ((_, rawElement) in items) {
                    val obj = rawElement.jsonObject
                    val name = obj["name"]?.jsonPrimitive?.content?.trim().orEmpty()
                    val icon = obj["icon"]?.jsonPrimitive?.content?.trim().orEmpty()
                    if (name.isNotBlank() && icon.isNotBlank()) {
                        byName[name] = "$HSR_CDN_BASE/$icon"
                    }
                }
            }
        }
    }

    private fun fetchZzzIndex(
        byId: MutableMap<String, String>,
        byName: MutableMap<String, String>
    ) {
        val zhLoc = HashMap<String, String>()
        httpGetOrNull("https://cdn.jsdelivr.net/gh/EnkaNetwork/API-docs@master/store/zzz/locs.json")
            ?.let { body ->
                runCatching {
                    val root = json.parseToJsonElement(body).jsonObject
                    val zhObj = root["zh-cn"]?.jsonObject ?: return@runCatching
                    for ((k, v) in zhObj) {
                        zhLoc[k] = v.jsonPrimitive.content
                    }
                }
            }

        httpGetOrNull("https://cdn.jsdelivr.net/gh/EnkaNetwork/API-docs@master/store/zzz/avatars.json")
            ?.let { body ->
                runCatching {
                    val avatars = json.parseToJsonElement(body).jsonObject
                    for ((idKey, rawElement) in avatars) {
                        val obj = rawElement.jsonObject
                        val circleIcon = obj["CircleIcon"]?.jsonPrimitive?.content?.trim().orEmpty()
                        val image = obj["Image"]?.jsonPrimitive?.content?.trim().orEmpty()
                        val iconPath = circleIcon.ifBlank { image }
                        if (iconPath.isNotBlank()) {
                            val iconUrl = "https://enka.network$iconPath"
                            byId[idKey] = iconUrl
                            val nameKey = obj["Name"]?.jsonPrimitive?.content.orEmpty()
                            val localized = zhLoc[nameKey]
                            if (!localized.isNullOrBlank()) {
                                byName[localized.trim()] = iconUrl
                            }
                        }
                    }
                }
            }

        httpGetOrNull("https://cdn.jsdelivr.net/gh/EnkaNetwork/API-docs@master/store/zzz/weapons.json")
            ?.let { body ->
                runCatching {
                    val weapons = json.parseToJsonElement(body).jsonObject
                    for ((idKey, rawElement) in weapons) {
                        val obj = rawElement.jsonObject
                        val imagePath = obj["ImagePath"]?.jsonPrimitive?.content?.trim().orEmpty()
                        if (imagePath.isNotBlank()) {
                            val iconUrl = "https://enka.network$imagePath"
                            byId[idKey] = iconUrl
                            val nameKey = obj["ItemName"]?.jsonPrimitive?.content.orEmpty()
                            val localized = zhLoc[nameKey]
                            if (!localized.isNullOrBlank()) {
                                byName[localized.trim()] = iconUrl
                            }
                        }
                    }
                }
            }
    }

    private fun httpGetOrNull(url: String): String? {
        return try {
            val req = Request.Builder().url(url).get().build()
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
        runCatching {
            cacheFile.writeText(json.encodeToString(snapshot))
        }
    }

    private fun totalEntries(s: IconCatalogSnapshot): Int =
        s.genshinByName.size + s.hsrByName.size + s.zzzById.size

    companion object {
        private const val CACHE_TTL_MILLIS = 7L * 24 * 3600 * 1000
        private const val HSR_CDN_BASE = "https://cdn.jsdelivr.net/gh/Mar-7th/StarRailRes@master"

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
            "艾莲" to "https://enka.network/ui/zzz/IconRoleCircle19.png",
            "星见雅" to "https://enka.network/ui/zzz/IconRoleCircle09.png",
            "猫又" to "https://enka.network/ui/zzz/IconRoleCircle02.png",
            "苍角" to "https://enka.network/ui/zzz/IconRoleCircle13.png",
            "妮可" to "https://enka.network/ui/zzz/IconRoleCircle03.png",
            "露西" to "https://enka.network/ui/zzz/IconRoleCircle15.png",
            "安比" to "https://enka.network/ui/zzz/IconRoleCircle01.png"
        )
    }
}
