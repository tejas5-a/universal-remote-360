package com.remote360.app.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        DeviceEntity::class,
        PairingCredentialRefEntity::class,
        DeviceProfileEntity::class,
        RemoteLayoutEntity::class,
        FavoriteEntity::class,
        CommandHistoryEntity::class,
        AutomationSequenceEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun deviceDao(): DeviceDao
    abstract fun pairingCredentialRefDao(): PairingCredentialRefDao
    abstract fun deviceProfileDao(): DeviceProfileDao
    abstract fun remoteLayoutDao(): RemoteLayoutDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun commandHistoryDao(): CommandHistoryDao
    abstract fun automationSequenceDao(): AutomationSequenceDao

    companion object {
        const val DATABASE_NAME = "universal_remote_360.db"
    }
}
