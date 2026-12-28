package com.hoyogacha.app

import android.app.Application
import com.hoyogacha.app.data.local.AppDatabase
import com.hoyogacha.app.data.local.PassportSessionStore
import com.hoyogacha.app.data.remote.ItemIconRepository
import com.hoyogacha.app.data.remote.PassportRemoteClient
import com.hoyogacha.app.data.repository.GachaRepository

class HoYoGachaApplication : Application() {

    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }

    val repository: GachaRepository by lazy { GachaRepository(database.gachaDao()) }

    val iconRepository: ItemIconRepository by lazy { ItemIconRepository(this) }

    val passportSessionStore: PassportSessionStore by lazy { PassportSessionStore(this) }

    val passportRemoteClient: PassportRemoteClient by lazy { PassportRemoteClient() }
}
