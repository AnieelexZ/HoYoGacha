package com.hoyogacha.app.data.local

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.Index

@Immutable
@Entity(
    tableName = "gacha_records",
    primaryKeys = ["gameCode", "uid", "id"],
    indices = [
        Index(value = ["gameCode", "uid", "uigfGachaType"]),
        Index(value = ["gameCode", "uid", "time"])
    ]
)
data class GachaRecordEntity(
    val id: String,
    val gameCode: String,
    val uid: String,
    val gachaType: String,
    val uigfGachaType: String,
    val gachaId: String = "",
    val itemId: String = "",
    val count: String = "1",
    val time: String,
    val name: String,
    val itemType: String,
    val rankType: String,
    val lang: String = "zh-cn"
)
