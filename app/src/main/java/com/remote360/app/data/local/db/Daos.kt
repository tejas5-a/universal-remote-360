package com.remote360.app.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DeviceDao {
    @Query("SELECT * FROM devices ORDER BY isFavorite DESC, lastConnectedAtEpochMs DESC, name ASC")
    fun observeAll(): Flow<List<DeviceEntity>>

    @Query("SELECT * FROM devices WHERE isFavorite = 1 ORDER BY name ASC")
    fun observeFavorites(): Flow<List<DeviceEntity>>

    @Query("SELECT * FROM devices WHERE id = :deviceId LIMIT 1")
    suspend fun getById(deviceId: String): DeviceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DeviceEntity)

    @Query("UPDATE devices SET isFavorite = :favorite WHERE id = :deviceId")
    suspend fun updateFavorite(deviceId: String, favorite: Boolean)

    @Query("UPDATE devices SET lastConnectedAtEpochMs = :epochMs WHERE id = :deviceId")
    suspend fun updateLastConnected(deviceId: String, epochMs: Long)

    @Query("DELETE FROM devices WHERE id = :deviceId")
    suspend fun deleteById(deviceId: String)
}

@Dao
interface PairingCredentialRefDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PairingCredentialRefEntity)

    @Query("SELECT * FROM pairing_credentials WHERE deviceId = :deviceId LIMIT 1")
    suspend fun getForDevice(deviceId: String): PairingCredentialRefEntity?

    @Query("DELETE FROM pairing_credentials WHERE deviceId = :deviceId")
    suspend fun deleteForDevice(deviceId: String)
}

@Dao
interface DeviceProfileDao {
    @Query("SELECT * FROM device_profiles ORDER BY manufacturer ASC, modelSeries ASC")
    fun observeAll(): Flow<List<DeviceProfileEntity>>

    @Query("SELECT * FROM device_profiles WHERE id = :profileId LIMIT 1")
    suspend fun getById(profileId: String): DeviceProfileEntity?

    @Query("SELECT COUNT(*) FROM device_profiles")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<DeviceProfileEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DeviceProfileEntity)
}

@Dao
interface RemoteLayoutDao {
    @Query("SELECT * FROM remote_layouts WHERE deviceId = :deviceId ORDER BY updatedAtEpochMs DESC")
    fun observeForDevice(deviceId: String): Flow<List<RemoteLayoutEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: RemoteLayoutEntity)
}

@Dao
interface FavoriteDao {
    @Query("SELECT * FROM favorites ORDER BY sortOrder ASC, label ASC")
    fun observeAll(): Flow<List<FavoriteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface CommandHistoryDao {
    @Query("SELECT * FROM command_history ORDER BY timestampEpochMs DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<CommandHistoryEntity>>

    @Query("SELECT * FROM command_history WHERE deviceId = :deviceId ORDER BY timestampEpochMs DESC LIMIT :limit")
    fun observeForDevice(deviceId: String, limit: Int): Flow<List<CommandHistoryEntity>>

    @Insert
    suspend fun insert(entity: CommandHistoryEntity)

    @Query("DELETE FROM command_history")
    suspend fun clearAll()
}

@Dao
interface AutomationSequenceDao {
    @Query("SELECT * FROM automation_sequences ORDER BY createdAtEpochMs DESC")
    fun observeAll(): Flow<List<AutomationSequenceEntity>>

    @Query("SELECT * FROM automation_sequences WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): AutomationSequenceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AutomationSequenceEntity)

    @Query("UPDATE automation_sequences SET lastRunAtEpochMs = :epochMs WHERE id = :id")
    suspend fun updateLastRun(id: String, epochMs: Long)

    @Query("DELETE FROM automation_sequences WHERE id = :id")
    suspend fun deleteById(id: String)
}
