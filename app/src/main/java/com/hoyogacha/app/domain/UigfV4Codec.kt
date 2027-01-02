package com.hoyogacha.app.domain

import com.hoyogacha.app.BuildConfig
import com.hoyogacha.app.data.local.GachaAccountEntity
import com.hoyogacha.app.data.local.GachaRecordEntity
import com.hoyogacha.app.model.GameType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

enum class UigfExportVersion(
    val versionString: String,
    val displayLabel: String,
    val summary: String
) {
    V4_2(
        versionString = "v4.2",
        displayLabel = "UIGF v4.2（最新推荐）",
        summary = "支持原神、千星奇域 (hk4e_ugc)、星铁联动池与绝区零"
    ),
    V4_1(
        versionString = "v4.1",
        displayLabel = "UIGF v4.1",
        summary = "支持原神、星铁（含联动跃迁 21/22）与绝区零"
    ),
    V4_0(
        versionString = "v4.0",
        displayLabel = "UIGF v4.0（经典兼容）",
        summary = "经典三游基础卡池格式，兼容旧版 UIGF v4.0 工具"
    )
}

@Serializable
data class UigfV4Document(
    val info: UigfV4Info = UigfV4Info(),
    val hk4e: List<UigfV4Hk4eAccount>? = null,
    val hkrpg: List<UigfV4HkrpgAccount>? = null,
    val nap: List<UigfV4NapAccount>? = null,
    @SerialName("hk4e_ugc")
    val hk4eUgc: List<UigfV4Hk4eUgcAccount>? = null
)

@Serializable
data class UigfV4Info(
    @SerialName("export_timestamp")
    val exportTimestamp: JsonPrimitive = JsonPrimitive(0),
    @SerialName("export_app")
    val exportApp: String = "HoYo Wish",
    @SerialName("export_app_version")
    val exportAppVersion: String = BuildConfig.VERSION_NAME,
    val version: String = UigfExportVersion.V4_2.versionString
)

@Serializable
data class UigfV4Hk4eAccount(
    val uid: JsonPrimitive = JsonNull,
    val timezone: Int = 8,
    val lang: String = "zh-cn",
    val list: List<UigfV4Hk4eItem> = emptyList()
)

@Serializable
data class UigfV4Hk4eItem(
    @SerialName("uigf_gacha_type")
    val uigfGachaType: String = "",
    @SerialName("gacha_type")
    val gachaType: String = "",
    @SerialName("item_id")
    val itemId: String = "",
    val count: String = "1",
    val time: String = "",
    val name: String = "",
    @SerialName("item_type")
    val itemType: String = "",
    @SerialName("rank_type")
    val rankType: String = "",
    val id: String = ""
)

@Serializable
data class UigfV4HkrpgAccount(
    val uid: JsonPrimitive = JsonNull,
    val timezone: Int = 8,
    val lang: String = "zh-cn",
    val list: List<UigfV4HkrpgItem> = emptyList()
)

@Serializable
data class UigfV4HkrpgItem(
    @SerialName("gacha_id")
    val gachaId: String = "",
    @SerialName("gacha_type")
    val gachaType: String = "",
    @SerialName("item_id")
    val itemId: String = "",
    val count: String = "1",
    val time: String = "",
    val name: String = "",
    @SerialName("item_type")
    val itemType: String = "",
    @SerialName("rank_type")
    val rankType: String = "",
    val id: String = ""
)

@Serializable
data class UigfV4NapAccount(
    val uid: JsonPrimitive = JsonNull,
    val timezone: Int = 8,
    val lang: String = "zh-cn",
    val list: List<UigfV4NapItem> = emptyList()
)

@Serializable
data class UigfV4NapItem(
    @SerialName("gacha_id")
    val gachaId: String = "",
    @SerialName("gacha_type")
    val gachaType: String = "",
    @SerialName("item_id")
    val itemId: String = "",
    val count: String = "1",
    val time: String = "",
    val name: String = "",
    @SerialName("item_type")
    val itemType: String = "",
    @SerialName("rank_type")
    val rankType: String = "",
    val id: String = ""
)

@Serializable
data class UigfV4Hk4eUgcAccount(
    val uid: JsonPrimitive = JsonNull,
    val timezone: Int = 8,
    val lang: String = "zh-cn",
    val list: List<UigfV4Hk4eUgcItem> = emptyList()
)

@Serializable
data class UigfV4Hk4eUgcItem(
    val id: String = "",
    @SerialName("schedule_id")
    val scheduleId: String = "0",
    @SerialName("item_type")
    val itemType: String = "",
    @SerialName("item_id")
    val itemId: String = "0",
    @SerialName("item_name")
    val itemName: String = "",
    @SerialName("rank_type")
    val rankType: String = "",
    val time: String = "",
    @SerialName("op_gacha_type")
    val opGachaType: String = ""
)

// Legacy single-game UIGF v2/v3 & SRGF v1 import compatibility
@Serializable
private data class LegacyUigfDocument(
    val info: LegacyUigfInfo = LegacyUigfInfo(),
    val list: List<LegacyUigfItem> = emptyList()
)

@Serializable
private data class LegacyUigfInfo(
    val uid: JsonPrimitive = JsonNull,
    val lang: String = "zh-cn",
    @SerialName("region_time_zone")
    val regionTimeZone: Int = 8,
    @SerialName("uigf_version")
    val uigfVersion: String? = null,
    @SerialName("srgf_version")
    val srgfVersion: String? = null
)

@Serializable
private data class LegacyUigfItem(
    @SerialName("uigf_gacha_type")
    val uigfGachaType: String = "",
    @SerialName("gacha_type")
    val gachaType: String = "",
    @SerialName("gacha_id")
    val gachaId: String = "",
    @SerialName("item_id")
    val itemId: String = "",
    val count: String = "1",
    val time: String = "",
    val name: String = "",
    @SerialName("item_type")
    val itemType: String = "",
    @SerialName("rank_type")
    val rankType: String = "",
    val id: String = ""
)

data class ImportedAccountBundle(
    val account: GachaAccountEntity,
    val records: List<GachaRecordEntity>
)

object UigfV4Codec {

    private val HSR_V4_1_ONLY_BANNERS = setOf("21", "22")

    private val prettyJson = Json {
        prettyPrint = true
        encodeDefaults = true
        explicitNulls = false
        ignoreUnknownKeys = true
    }

    private val tolerantJson = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    fun exportToJson(
        bundles: List<Pair<GachaAccountEntity, List<GachaRecordEntity>>>,
        version: UigfExportVersion = UigfExportVersion.V4_2,
        exportTimestampSeconds: Long = System.currentTimeMillis() / 1000L
    ): String {
        val hk4eAccounts = ArrayList<UigfV4Hk4eAccount>()
        val hkrpgAccounts = ArrayList<UigfV4HkrpgAccount>()
        val napAccounts = ArrayList<UigfV4NapAccount>()
        val hk4eUgcAccounts = ArrayList<UigfV4Hk4eUgcAccount>()

        for ((account, records) in bundles) {
            val sorted = records.sortedWith(compareBy({ it.id.length }, { it.id }))
            when (GameType.fromCode(account.gameCode)) {
                GameType.GENSHIN -> {
                    val (ugcRecords, normalRecords) = sorted.partition { rec ->
                        GameType.isGenshinUgcBanner(rec.gachaType) ||
                            GameType.isGenshinUgcBanner(rec.uigfGachaType)
                    }
                    if (normalRecords.isNotEmpty()) {
                        hk4eAccounts.add(
                            UigfV4Hk4eAccount(
                                uid = JsonPrimitive(account.uid),
                                timezone = account.timezoneOffset,
                                lang = account.lang.ifBlank { "zh-cn" },
                                list = normalRecords.map { rec ->
                                    UigfV4Hk4eItem(
                                        uigfGachaType = rec.uigfGachaType.ifBlank {
                                            GameType.GENSHIN.normalizeBannerType(rec.gachaType)
                                        },
                                        gachaType = rec.gachaType,
                                        itemId = rec.itemId,
                                        count = rec.count.ifBlank { "1" },
                                        time = rec.time,
                                        name = rec.name,
                                        itemType = rec.itemType,
                                        rankType = rec.rankType,
                                        id = rec.id
                                    )
                                }
                            )
                        )
                    }
                    if (version == UigfExportVersion.V4_2 && ugcRecords.isNotEmpty()) {
                        hk4eUgcAccounts.add(
                            UigfV4Hk4eUgcAccount(
                                uid = JsonPrimitive(account.uid),
                                timezone = account.timezoneOffset,
                                lang = account.lang.ifBlank { "zh-cn" },
                                list = ugcRecords.map { rec ->
                                    UigfV4Hk4eUgcItem(
                                        id = rec.id,
                                        scheduleId = rec.gachaId.ifBlank { "0" },
                                        itemType = rec.itemType,
                                        itemId = rec.itemId.ifBlank { "0" },
                                        itemName = rec.name,
                                        rankType = rec.rankType,
                                        time = rec.time,
                                        opGachaType = rec.gachaType
                                    )
                                }
                            )
                        )
                    }
                }

                GameType.STAR_RAIL -> {
                    val hsrRecords = if (version == UigfExportVersion.V4_0) {
                        sorted.filterNot { it.gachaType in HSR_V4_1_ONLY_BANNERS }
                    } else {
                        sorted
                    }
                    if (hsrRecords.isNotEmpty()) {
                        hkrpgAccounts.add(
                            UigfV4HkrpgAccount(
                                uid = JsonPrimitive(account.uid),
                                timezone = account.timezoneOffset,
                                lang = account.lang.ifBlank { "zh-cn" },
                                list = hsrRecords.map { rec ->
                                    UigfV4HkrpgItem(
                                        gachaId = rec.gachaId,
                                        gachaType = rec.gachaType,
                                        itemId = rec.itemId,
                                        count = rec.count.ifBlank { "1" },
                                        time = rec.time,
                                        name = rec.name,
                                        itemType = rec.itemType,
                                        rankType = rec.rankType,
                                        id = rec.id
                                    )
                                }
                            )
                        )
                    }
                }

                GameType.ZZZ -> {
                    if (sorted.isNotEmpty()) {
                        napAccounts.add(
                            UigfV4NapAccount(
                                uid = JsonPrimitive(account.uid),
                                timezone = account.timezoneOffset,
                                lang = account.lang.ifBlank { "zh-cn" },
                                list = sorted.map { rec ->
                                    UigfV4NapItem(
                                        gachaId = rec.gachaId,
                                        gachaType = rec.gachaType,
                                        itemId = rec.itemId,
                                        count = rec.count.ifBlank { "1" },
                                        time = rec.time,
                                        name = rec.name,
                                        itemType = rec.itemType,
                                        rankType = rec.rankType,
                                        id = rec.id
                                    )
                                }
                            )
                        )
                    }
                }
            }
        }

        if (hk4eAccounts.isEmpty() && hkrpgAccounts.isEmpty() && napAccounts.isEmpty() && hk4eUgcAccounts.isEmpty()) {
            throw IllegalStateException("所选格式 ${version.versionString} 下暂无可导出的抽卡记录（请尝试切换更高版本如 UIGF v4.2）")
        }

        val doc = UigfV4Document(
            info = UigfV4Info(
                exportTimestamp = JsonPrimitive(exportTimestampSeconds),
                version = version.versionString
            ),
            hk4e = hk4eAccounts.ifEmpty { null },
            hkrpg = hkrpgAccounts.ifEmpty { null },
            nap = napAccounts.ifEmpty { null },
            hk4eUgc = hk4eUgcAccounts.ifEmpty { null }
        )

        return prettyJson.encodeToString(doc)
    }

    internal enum class DetectedFormat {
        V4,
        LEGACY,
        UNSUPPORTED
    }

    fun importFromJson(rawJson: String): Result<List<ImportedAccountBundle>> = runCatching {
        val bundles = when (detectJsonFormat(rawJson)) {
            DetectedFormat.V4 -> parseV4(rawJson)
            DetectedFormat.LEGACY -> parseLegacy(rawJson)
            DetectedFormat.UNSUPPORTED -> throw IllegalArgumentException(
                "不支持的 JSON 格式，请选择标准的 UIGF v4.2 / v4.1 / v4.0 / v3.0 或 SRGF v1.0 抽卡记录文件"
            )
        }

        if (bundles.isEmpty()) {
            throw IllegalArgumentException("JSON 文件中未包含任何有效的抽卡记录")
        }

        bundles
    }

    /**
     * Scans only top-level keys of the JSON object without allocating a full JsonElement DOM tree.
     * Avoids holding both a 100+ MB DOM and decoded DTOs in memory during large 25 MB UIGF imports.
     */
    internal fun detectJsonFormat(rawJson: String): DetectedFormat {
        val len = rawJson.length
        var i = skipWhitespace(rawJson, 0)
        // Strip optional UTF-8 BOM
        if (i < len && rawJson[i] == '\uFEFF') {
            i = skipWhitespace(rawJson, i + 1)
        }
        if (i >= len || rawJson[i] != '{') {
            return DetectedFormat.UNSUPPORTED
        }
        i = skipWhitespace(rawJson, i + 1)
        var hasInfo = false
        var hasList = false
        var infoVersionIsV4 = false

        while (i < len && rawJson[i] != '}') {
            if (rawJson[i] == ',') {
                i = skipWhitespace(rawJson, i + 1)
                continue
            }
            if (rawJson[i] != '"') return DetectedFormat.UNSUPPORTED
            val (key, afterKey) = readJsonString(rawJson, i) ?: return DetectedFormat.UNSUPPORTED
            i = skipWhitespace(rawJson, afterKey)
            if (i >= len || rawJson[i] != ':') return DetectedFormat.UNSUPPORTED
            i = skipWhitespace(rawJson, i + 1)
            val valueStart = i
            val valueEnd = skipJsonValue(rawJson, valueStart) ?: return DetectedFormat.UNSUPPORTED

            when (key) {
                "hk4e", "hkrpg", "nap", "hk4e_ugc" -> return DetectedFormat.V4
                "list" -> hasList = true
                "info" -> {
                    hasInfo = true
                    if (valueStart < valueEnd && rawJson[valueStart] == '{') {
                        val infoSnippet = rawJson.substring(valueStart, valueEnd)
                        if (V4_VERSION_REGEX.containsMatchIn(infoSnippet)) {
                            infoVersionIsV4 = true
                        }
                    }
                }
            }
            i = skipWhitespace(rawJson, valueEnd)
        }

        return when {
            infoVersionIsV4 -> DetectedFormat.V4
            hasInfo && hasList -> DetectedFormat.LEGACY
            else -> DetectedFormat.UNSUPPORTED
        }
    }

    private val V4_VERSION_REGEX = Regex(""""version"\s*:\s*"v4""", RegexOption.IGNORE_CASE)

    private fun skipWhitespace(s: String, start: Int): Int {
        var i = start
        val len = s.length
        while (i < len) {
            when (s[i]) {
                ' ', '\t', '\r', '\n' -> i++
                else -> return i
            }
        }
        return i
    }

    private fun readJsonString(s: String, start: Int): Pair<String, Int>? {
        val len = s.length
        if (start >= len || s[start] != '"') return null
        val sb = StringBuilder()
        var i = start + 1
        while (i < len) {
            val c = s[i]
            if (c == '\\') {
                if (i + 1 >= len) return null
                val next = s[i + 1]
                when (next) {
                    '"', '\\', '/' -> {
                        sb.append(next)
                        i += 2
                    }
                    'b' -> {
                        sb.append('\b')
                        i += 2
                    }
                    'f' -> {
                        sb.append('\u000C')
                        i += 2
                    }
                    'n' -> {
                        sb.append('\n')
                        i += 2
                    }
                    'r' -> {
                        sb.append('\r')
                        i += 2
                    }
                    't' -> {
                        sb.append('\t')
                        i += 2
                    }
                    'u' -> {
                        if (i + 6 > len) return null
                        val code = s.substring(i + 2, i + 6).toIntOrNull(16) ?: return null
                        sb.append(code.toChar())
                        i += 6
                    }
                    else -> return null
                }
            } else if (c == '"') {
                return sb.toString() to (i + 1)
            } else {
                sb.append(c)
                i++
            }
        }
        return null
    }

    private fun skipJsonString(s: String, start: Int): Int? {
        val len = s.length
        var i = start + 1
        while (i < len) {
            val c = s[i]
            if (c == '\\') {
                i += 2
            } else if (c == '"') {
                return i + 1
            } else {
                i++
            }
        }
        return null
    }

    private fun skipJsonValue(s: String, start: Int): Int? {
        val len = s.length
        if (start >= len) return null
        return when (s[start]) {
            '"' -> skipJsonString(s, start)
            '{', '[' -> {
                var depth = 0
                var i = start
                while (i < len) {
                    when (s[i]) {
                        '"' -> {
                            i = skipJsonString(s, i) ?: return null
                            continue
                        }
                        '{', '[' -> depth++
                        '}', ']' -> {
                            depth--
                            if (depth == 0) return i + 1
                        }
                    }
                    i++
                }
                null
            }
            else -> {
                var i = start
                while (i < len) {
                    when (s[i]) {
                        ',', '}', ']', ' ', '\t', '\r', '\n' -> return i
                        else -> i++
                    }
                }
                i
            }
        }
    }

    private fun parseV4(rawJson: String): List<ImportedAccountBundle> {
        val doc = tolerantJson.decodeFromString<UigfV4Document>(rawJson)
        val now = System.currentTimeMillis()
        val result = ArrayList<ImportedAccountBundle>()

        doc.hk4e.orEmpty().forEach { acc ->
            val uidStr = acc.uid.contentOrNull?.trim().orEmpty()
            if (uidStr.isBlank()) return@forEach
            val records = acc.list.mapNotNull { item ->
                if (item.id.isBlank()) return@mapNotNull null
                val rawType = item.gachaType.ifBlank { item.uigfGachaType }
                val normType = GameType.GENSHIN.normalizeBannerType(item.uigfGachaType.ifBlank { rawType })
                GachaRecordEntity(
                    id = item.id,
                    gameCode = GameType.GENSHIN.code,
                    uid = uidStr,
                    gachaType = rawType,
                    uigfGachaType = normType,
                    itemId = item.itemId,
                    count = item.count.ifBlank { "1" },
                    time = item.time,
                    name = item.name,
                    itemType = item.itemType,
                    rankType = item.rankType,
                    lang = acc.lang.ifBlank { "zh-cn" }
                )
            }
            result.add(
                ImportedAccountBundle(
                    account = GachaAccountEntity(
                        gameCode = GameType.GENSHIN.code,
                        uid = uidStr,
                        lang = acc.lang.ifBlank { "zh-cn" },
                        lastSyncTime = now,
                        timezoneOffset = acc.timezone
                    ),
                    records = records
                )
            )
        }

        doc.hk4eUgc.orEmpty().forEach { acc ->
            val uidStr = acc.uid.contentOrNull?.trim().orEmpty()
            if (uidStr.isBlank()) return@forEach
            val records = acc.list.mapNotNull { item ->
                if (item.id.isBlank()) return@mapNotNull null
                GachaRecordEntity(
                    id = item.id,
                    gameCode = GameType.GENSHIN.code,
                    uid = uidStr,
                    gachaType = item.opGachaType,
                    uigfGachaType = item.opGachaType,
                    gachaId = item.scheduleId,
                    itemId = item.itemId,
                    count = "1",
                    time = item.time,
                    name = item.itemName,
                    itemType = item.itemType,
                    rankType = item.rankType,
                    lang = acc.lang.ifBlank { "zh-cn" }
                )
            }
            result.add(
                ImportedAccountBundle(
                    account = GachaAccountEntity(
                        gameCode = GameType.GENSHIN.code,
                        uid = uidStr,
                        lang = acc.lang.ifBlank { "zh-cn" },
                        lastSyncTime = now,
                        timezoneOffset = acc.timezone
                    ),
                    records = records
                )
            )
        }

        doc.hkrpg.orEmpty().forEach { acc ->
            val uidStr = acc.uid.contentOrNull?.trim().orEmpty()
            if (uidStr.isBlank()) return@forEach
            val records = acc.list.mapNotNull { item ->
                if (item.id.isBlank()) return@mapNotNull null
                GachaRecordEntity(
                    id = item.id,
                    gameCode = GameType.STAR_RAIL.code,
                    uid = uidStr,
                    gachaType = item.gachaType,
                    uigfGachaType = item.gachaType,
                    gachaId = item.gachaId,
                    itemId = item.itemId,
                    count = item.count.ifBlank { "1" },
                    time = item.time,
                    name = item.name,
                    itemType = item.itemType,
                    rankType = item.rankType,
                    lang = acc.lang.ifBlank { "zh-cn" }
                )
            }
            result.add(
                ImportedAccountBundle(
                    account = GachaAccountEntity(
                        gameCode = GameType.STAR_RAIL.code,
                        uid = uidStr,
                        lang = acc.lang.ifBlank { "zh-cn" },
                        lastSyncTime = now,
                        timezoneOffset = acc.timezone
                    ),
                    records = records
                )
            )
        }

        doc.nap.orEmpty().forEach { acc ->
            val uidStr = acc.uid.contentOrNull?.trim().orEmpty()
            if (uidStr.isBlank()) return@forEach
            val records = acc.list.mapNotNull { item ->
                if (item.id.isBlank()) return@mapNotNull null
                GachaRecordEntity(
                    id = item.id,
                    gameCode = GameType.ZZZ.code,
                    uid = uidStr,
                    gachaType = item.gachaType,
                    uigfGachaType = item.gachaType,
                    gachaId = item.gachaId,
                    itemId = item.itemId,
                    count = item.count.ifBlank { "1" },
                    time = item.time,
                    name = item.name,
                    itemType = item.itemType,
                    rankType = item.rankType,
                    lang = acc.lang.ifBlank { "zh-cn" }
                )
            }
            result.add(
                ImportedAccountBundle(
                    account = GachaAccountEntity(
                        gameCode = GameType.ZZZ.code,
                        uid = uidStr,
                        lang = acc.lang.ifBlank { "zh-cn" },
                        lastSyncTime = now,
                        timezoneOffset = acc.timezone
                    ),
                    records = records
                )
            )
        }

        return result
    }

    private fun parseLegacy(rawJson: String): List<ImportedAccountBundle> {
        val doc = tolerantJson.decodeFromString<LegacyUigfDocument>(rawJson)
        val uidStr = doc.info.uid.contentOrNull?.trim().orEmpty()
        if (uidStr.isBlank()) {
            throw IllegalArgumentException("旧版 UIGF/SRGF 文件缺少 UID 信息")
        }
        val game = if (!doc.info.srgfVersion.isNullOrBlank()) {
            GameType.STAR_RAIL
        } else {
            GameType.GENSHIN
        }
        val records = doc.list.mapNotNull { item ->
            if (item.id.isBlank()) return@mapNotNull null
            val rawType = item.gachaType.ifBlank { item.uigfGachaType }
            val normType = game.normalizeBannerType(item.uigfGachaType.ifBlank { rawType })
            GachaRecordEntity(
                id = item.id,
                gameCode = game.code,
                uid = uidStr,
                gachaType = rawType,
                uigfGachaType = normType,
                gachaId = item.gachaId,
                itemId = item.itemId,
                count = item.count.ifBlank { "1" },
                time = item.time,
                name = item.name,
                itemType = item.itemType,
                rankType = item.rankType,
                lang = doc.info.lang.ifBlank { "zh-cn" }
            )
        }

        return listOf(
            ImportedAccountBundle(
                account = GachaAccountEntity(
                    gameCode = game.code,
                    uid = uidStr,
                    lang = doc.info.lang.ifBlank { "zh-cn" },
                    lastSyncTime = System.currentTimeMillis(),
                    timezoneOffset = doc.info.regionTimeZone
                ),
                records = records
            )
        )
    }
}
