package com.remote360.app.domain.repository

import com.remote360.app.domain.model.AppSettings
import com.remote360.app.domain.model.AutomationSequence
import com.remote360.app.domain.model.CommandHistoryEntry
import com.remote360.app.domain.model.Device
import com.remote360.app.domain.model.FavoriteItem
import com.remote360.app.domain.model.IrProfile
import com.remote360.app.domain.model.RemoteLayout
import kotlinx.coroutines.flow.Flow

interface DeviceRepository {
    fun observeDevices(): Flow<List<Device>>
    fun observeFavorites(): Flow<List<Device>>
    suspend fun getDeviceById(deviceId: String): Device?
    suspend fun saveDevice(device: Device)
    suspend fun updateFavorite(deviceId: String, favorite: Boolean)
    suspend fun updateLastConnected(deviceId: String, epochMs: Long)
    suspend fun deleteDevice(deviceId: String)
    suspend fun saveCredentialRef(refId: String, deviceId: String, protocol: String, keyAlias: String, certFingerprintSha256: String?)
    suspend fun getCertFingerprint(deviceId: String): String?
    suspend fun deleteCredentialRef(deviceId: String)
}

interface ProfileRepository {
    fun observeIrProfiles(): Flow<List<IrProfile>>
    suspend fun getIrProfileById(profileId: String): IrProfile?
    suspend fun saveIrProfile(profile: IrProfile)
    suspend fun ensureDefaultProfilesSeeded()
    fun observeRemoteLayouts(deviceId: String): Flow<List<RemoteLayout>>
    suspend fun saveRemoteLayout(layout: RemoteLayout)
    fun observeFavoriteActions(): Flow<List<FavoriteItem>>
    suspend fun saveFavoriteAction(item: FavoriteItem)
    suspend fun deleteFavoriteAction(id: String)
}

interface HistoryRepository {
    fun observeRecentHistory(limit: Int = 50): Flow<List<CommandHistoryEntry>>
    fun observeHistoryForDevice(deviceId: String, limit: Int = 50): Flow<List<CommandHistoryEntry>>
    suspend fun recordCommand(entry: CommandHistoryEntry)
    suspend fun clearHistory()
}

interface AutomationRepository {
    fun observeSequences(): Flow<List<AutomationSequence>>
    suspend fun getSequenceById(id: String): AutomationSequence?
    suspend fun saveSequence(sequence: AutomationSequence)
    suspend fun deleteSequence(id: String)
    suspend fun markLastRun(id: String, epochMs: Long)
}

interface SettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun updateSettings(transform: (AppSettings) -> AppSettings)
}
