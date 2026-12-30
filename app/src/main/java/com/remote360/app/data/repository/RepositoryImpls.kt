package com.remote360.app.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.remote360.app.data.local.db.AppDatabase
import com.remote360.app.data.local.db.AutomationSequenceEntity
import com.remote360.app.data.local.db.CommandHistoryEntity
import com.remote360.app.data.local.db.DefaultIrProfiles
import com.remote360.app.data.local.db.DeviceEntity
import com.remote360.app.data.local.db.DeviceProfileEntity
import com.remote360.app.data.local.db.FavoriteEntity
import com.remote360.app.data.local.db.PairingCredentialRefEntity
import com.remote360.app.data.local.db.RemoteLayoutEntity
import com.remote360.app.domain.model.AppSettings
import com.remote360.app.domain.model.AutomationSequence
import com.remote360.app.domain.model.AutomationStep
import com.remote360.app.domain.model.CommandHistoryEntry
import com.remote360.app.domain.model.Device
import com.remote360.app.domain.model.DeviceCapability
import com.remote360.app.domain.model.DeviceCategory
import com.remote360.app.domain.model.FavoriteItem
import com.remote360.app.domain.model.IrEncodingProtocol
import com.remote360.app.domain.model.IrProfile
import com.remote360.app.domain.model.IrSignal
import com.remote360.app.domain.model.ProtocolType
import com.remote360.app.domain.model.RemoteCommand
import com.remote360.app.domain.model.RemoteLayout
import com.remote360.app.domain.model.RemoteLayoutButton
import com.remote360.app.domain.model.ThemeMode
import com.remote360.app.domain.repository.AutomationRepository
import com.remote360.app.domain.repository.DeviceRepository
import com.remote360.app.domain.repository.HistoryRepository
import com.remote360.app.domain.repository.ProfileRepository
import com.remote360.app.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "remote360_settings")

private val repoJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

@Singleton
class RoomDeviceRepository @Inject constructor(
    private val db: AppDatabase
) : DeviceRepository {

    override fun observeDevices(): Flow<List<Device>> =
        db.deviceDao().observeAll().map { list -> list.map { it.toDomain() } }

    override fun observeFavorites(): Flow<List<Device>> =
        db.deviceDao().observeFavorites().map { list -> list.map { it.toDomain() } }

    override suspend fun getDeviceById(deviceId: String): Device? =
        db.deviceDao().getById(deviceId)?.toDomain()

    override suspend fun saveDevice(device: Device) {
        db.deviceDao().upsert(device.toEntity())
    }

    override suspend fun updateFavorite(deviceId: String, favorite: Boolean) {
        db.deviceDao().updateFavorite(deviceId, favorite)
    }

    override suspend fun updateLastConnected(deviceId: String, epochMs: Long) {
        db.deviceDao().updateLastConnected(deviceId, epochMs)
    }

    override suspend fun deleteDevice(deviceId: String) {
        db.deviceDao().deleteById(deviceId)
    }

    override suspend fun saveCredentialRef(
        refId: String,
        deviceId: String,
        protocol: String,
        keyAlias: String,
        certFingerprintSha256: String?
    ) {
        db.pairingCredentialRefDao().upsert(
            PairingCredentialRefEntity(
                refId = refId,
                deviceId = deviceId,
                protocol = protocol,
                keystoreAlias = keyAlias,
                certFingerprintSha256 = certFingerprintSha256
            )
        )
    }

    override suspend fun getCertFingerprint(deviceId: String): String? =
        db.pairingCredentialRefDao().getForDevice(deviceId)?.certFingerprintSha256

    override suspend fun deleteCredentialRef(deviceId: String) {
        db.pairingCredentialRefDao().deleteForDevice(deviceId)
    }

    private fun DeviceEntity.toDomain(): Device = Device(
        id = id,
        name = name,
        manufacturer = manufacturer,
        model = model,
        category = runCatching { DeviceCategory.valueOf(category) }.getOrDefault(DeviceCategory.GENERIC_APPLIANCE),
        protocol = runCatching { ProtocolType.valueOf(protocol) }.getOrDefault(ProtocolType.INFRARED),
        host = host,
        port = port,
        macAddress = macAddress,
        room = room,
        isPaired = isPaired,
        pairingCredentialRefId = pairingCredentialRefId,
        irProfileId = irProfileId,
        irHubHost = irHubHost,
        firmwareVersion = firmwareVersion,
        capabilities = runCatching {
            repoJson.decodeFromString<Set<DeviceCapability>>(capabilitiesJson)
        }.getOrDefault(emptySet()),
        isFavorite = isFavorite,
        lastConnectedAtEpochMs = lastConnectedAtEpochMs,
        createdAtEpochMs = createdAtEpochMs
    )

    private fun Device.toEntity(): DeviceEntity = DeviceEntity(
        id = id,
        name = name,
        manufacturer = manufacturer,
        model = model,
        category = category.name,
        protocol = protocol.name,
        host = host,
        port = port,
        macAddress = macAddress,
        room = room,
        isPaired = isPaired,
        pairingCredentialRefId = pairingCredentialRefId,
        irProfileId = irProfileId,
        irHubHost = irHubHost,
        firmwareVersion = firmwareVersion,
        capabilitiesJson = repoJson.encodeToString(capabilities),
        isFavorite = isFavorite,
        lastConnectedAtEpochMs = lastConnectedAtEpochMs,
        createdAtEpochMs = createdAtEpochMs
    )
}

@Singleton
class RoomProfileRepository @Inject constructor(
    private val db: AppDatabase
) : ProfileRepository {

    override fun observeIrProfiles(): Flow<List<IrProfile>> =
        db.deviceProfileDao().observeAll().map { rows -> rows.map { it.toDomain() } }

    override suspend fun getIrProfileById(profileId: String): IrProfile? =
        db.deviceProfileDao().getById(profileId)?.toDomain()

    override suspend fun saveIrProfile(profile: IrProfile) {
        db.deviceProfileDao().upsert(profile.toEntity())
    }

    override suspend fun ensureDefaultProfilesSeeded() {
        if (db.deviceProfileDao().count() == 0) {
            db.deviceProfileDao().upsertAll(DefaultIrProfiles.all.map { it.toEntity() })
        }
    }

    override fun observeRemoteLayouts(deviceId: String): Flow<List<RemoteLayout>> =
        db.remoteLayoutDao().observeForDevice(deviceId).map { list ->
            list.map {
                RemoteLayout(
                    id = it.id,
                    deviceId = it.deviceId,
                    name = it.name,
                    buttons = runCatching {
                        repoJson.decodeFromString<List<RemoteLayoutButton>>(it.buttonsJson)
                    }.getOrDefault(emptyList()),
                    updatedAtEpochMs = it.updatedAtEpochMs
                )
            }
        }

    override suspend fun saveRemoteLayout(layout: RemoteLayout) {
        db.remoteLayoutDao().upsert(
            RemoteLayoutEntity(
                id = layout.id,
                deviceId = layout.deviceId,
                name = layout.name,
                buttonsJson = repoJson.encodeToString(layout.buttons),
                updatedAtEpochMs = layout.updatedAtEpochMs
            )
        )
    }

    override fun observeFavoriteActions(): Flow<List<FavoriteItem>> =
        db.favoriteDao().observeAll().map { list ->
            list.map {
                FavoriteItem(
                    id = it.id,
                    deviceId = it.deviceId,
                    label = it.label,
                    command = it.commandJson?.let { raw ->
                        runCatching { repoJson.decodeFromString<RemoteCommand>(raw) }.getOrNull()
                    },
                    sortOrder = it.sortOrder
                )
            }
        }

    override suspend fun saveFavoriteAction(item: FavoriteItem) {
        db.favoriteDao().upsert(
            FavoriteEntity(
                id = item.id,
                deviceId = item.deviceId,
                label = item.label,
                commandJson = item.command?.let { repoJson.encodeToString(it) },
                sortOrder = item.sortOrder
            )
        )
    }

    override suspend fun deleteFavoriteAction(id: String) {
        db.favoriteDao().deleteById(id)
    }

    private fun DeviceProfileEntity.toDomain(): IrProfile = IrProfile(
        id = id,
        manufacturer = manufacturer,
        modelSeries = modelSeries,
        category = runCatching { DeviceCategory.valueOf(category) }.getOrDefault(DeviceCategory.TV),
        protocol = runCatching { IrEncodingProtocol.valueOf(protocol) }.getOrDefault(IrEncodingProtocol.NEC),
        frequencyHz = frequencyHz,
        signals = runCatching {
            repoJson.decodeFromString<List<IrSignal>>(signalsJson)
        }.getOrDefault(emptyList()),
        notes = notes
    )

    private fun IrProfile.toEntity(): DeviceProfileEntity = DeviceProfileEntity(
        id = id,
        manufacturer = manufacturer,
        modelSeries = modelSeries,
        category = category.name,
        protocol = protocol.name,
        frequencyHz = frequencyHz,
        signalsJson = repoJson.encodeToString(signals),
        notes = notes
    )
}

@Singleton
class RoomHistoryRepository @Inject constructor(
    private val db: AppDatabase
) : HistoryRepository {

    override fun observeRecentHistory(limit: Int): Flow<List<CommandHistoryEntry>> =
        db.commandHistoryDao().observeRecent(limit).map { list -> list.map { it.toDomain() } }

    override fun observeHistoryForDevice(deviceId: String, limit: Int): Flow<List<CommandHistoryEntry>> =
        db.commandHistoryDao().observeForDevice(deviceId, limit).map { list -> list.map { it.toDomain() } }

    override suspend fun recordCommand(entry: CommandHistoryEntry) {
        db.commandHistoryDao().insert(
            CommandHistoryEntity(
                deviceId = entry.deviceId,
                deviceName = entry.deviceName,
                protocol = entry.protocol.name,
                commandName = entry.commandName,
                success = entry.success,
                resultDetail = entry.resultDetail,
                isOneWayUnconfirmed = entry.isOneWayUnconfirmed,
                timestampEpochMs = entry.timestampEpochMs
            )
        )
    }

    override suspend fun clearHistory() {
        db.commandHistoryDao().clearAll()
    }

    private fun CommandHistoryEntity.toDomain() = CommandHistoryEntry(
        id = id,
        deviceId = deviceId,
        deviceName = deviceName,
        protocol = runCatching { ProtocolType.valueOf(protocol) }.getOrDefault(ProtocolType.INFRARED),
        commandName = commandName,
        success = success,
        resultDetail = resultDetail,
        isOneWayUnconfirmed = isOneWayUnconfirmed,
        timestampEpochMs = timestampEpochMs
    )
}

@Singleton
class RoomAutomationRepository @Inject constructor(
    private val db: AppDatabase
) : AutomationRepository {

    override fun observeSequences(): Flow<List<AutomationSequence>> =
        db.automationSequenceDao().observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun getSequenceById(id: String): AutomationSequence? =
        db.automationSequenceDao().getById(id)?.toDomain()

    override suspend fun saveSequence(sequence: AutomationSequence) {
        db.automationSequenceDao().upsert(
            AutomationSequenceEntity(
                id = sequence.id,
                name = sequence.name,
                description = sequence.description,
                stepsJson = repoJson.encodeToString(sequence.steps),
                isEnabled = sequence.isEnabled,
                lastRunAtEpochMs = sequence.lastRunAtEpochMs,
                createdAtEpochMs = sequence.createdAtEpochMs
            )
        )
    }

    override suspend fun deleteSequence(id: String) {
        db.automationSequenceDao().deleteById(id)
    }

    override suspend fun markLastRun(id: String, epochMs: Long) {
        db.automationSequenceDao().updateLastRun(id, epochMs)
    }

    private fun AutomationSequenceEntity.toDomain() = AutomationSequence(
        id = id,
        name = name,
        description = description,
        steps = runCatching {
            repoJson.decodeFromString<List<AutomationStep>>(stepsJson)
        }.getOrDefault(emptyList()),
        isEnabled = isEnabled,
        lastRunAtEpochMs = lastRunAtEpochMs,
        createdAtEpochMs = createdAtEpochMs
    )
}

@Singleton
class DataStoreSettingsRepository @Inject constructor(
    private val context: Context
) : SettingsRepository {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val HAPTICS = booleanPreferencesKey("haptics_enabled")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val REQUIRE_TLS = booleanPreferencesKey("require_tls")
        val ALLOW_LOCAL_HTTP = booleanPreferencesKey("allow_local_http_fallback")
        val IR_HUB_URL = stringPreferencesKey("ir_hub_base_url")
        val HA_URL = stringPreferencesKey("home_assistant_url")
        val MQTT_HOST = stringPreferencesKey("mqtt_broker_host")
        val MQTT_PORT = intPreferencesKey("mqtt_broker_port")
        val MQTT_TLS = booleanPreferencesKey("mqtt_use_tls")
        val REDACTED_LOGS = booleanPreferencesKey("redacted_diagnostics_logging")
    }

    override val settings: Flow<AppSettings> = context.settingsDataStore.data.map { p ->
        AppSettings(
            themeMode = runCatching { ThemeMode.valueOf(p[Keys.THEME_MODE] ?: "DARK") }.getOrDefault(ThemeMode.DARK),
            hapticsEnabled = p[Keys.HAPTICS] ?: true,
            autoReconnect = p[Keys.AUTO_RECONNECT] ?: true,
            requireTlsWhenSupported = p[Keys.REQUIRE_TLS] ?: true,
            allowLocalHttpFallback = p[Keys.ALLOW_LOCAL_HTTP] ?: false,
            irHubBaseUrl = p[Keys.IR_HUB_URL] ?: "",
            homeAssistantUrl = p[Keys.HA_URL] ?: "",
            mqttBrokerHost = p[Keys.MQTT_HOST] ?: "",
            mqttBrokerPort = p[Keys.MQTT_PORT] ?: 8883,
            mqttUseTls = p[Keys.MQTT_TLS] ?: true,
            redactedDiagnosticsLogging = p[Keys.REDACTED_LOGS] ?: true
        )
    }

    override suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        context.settingsDataStore.edit { prefs ->
            val current = AppSettings(
                themeMode = runCatching { ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: "DARK") }.getOrDefault(ThemeMode.DARK),
                hapticsEnabled = prefs[Keys.HAPTICS] ?: true,
                autoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true,
                requireTlsWhenSupported = prefs[Keys.REQUIRE_TLS] ?: true,
                allowLocalHttpFallback = prefs[Keys.ALLOW_LOCAL_HTTP] ?: false,
                irHubBaseUrl = prefs[Keys.IR_HUB_URL] ?: "",
                homeAssistantUrl = prefs[Keys.HA_URL] ?: "",
                mqttBrokerHost = prefs[Keys.MQTT_HOST] ?: "",
                mqttBrokerPort = prefs[Keys.MQTT_PORT] ?: 8883,
                mqttUseTls = prefs[Keys.MQTT_TLS] ?: true,
                redactedDiagnosticsLogging = prefs[Keys.REDACTED_LOGS] ?: true
            )
            val next = transform(current)
            prefs[Keys.THEME_MODE] = next.themeMode.name
            prefs[Keys.HAPTICS] = next.hapticsEnabled
            prefs[Keys.AUTO_RECONNECT] = next.autoReconnect
            prefs[Keys.REQUIRE_TLS] = next.requireTlsWhenSupported
            prefs[Keys.ALLOW_LOCAL_HTTP] = next.allowLocalHttpFallback
            prefs[Keys.IR_HUB_URL] = next.irHubBaseUrl
            prefs[Keys.HA_URL] = next.homeAssistantUrl
            prefs[Keys.MQTT_HOST] = next.mqttBrokerHost
            prefs[Keys.MQTT_PORT] = next.mqttBrokerPort
            prefs[Keys.MQTT_TLS] = next.mqttUseTls
            prefs[Keys.REDACTED_LOGS] = next.redactedDiagnosticsLogging
        }
    }
}
