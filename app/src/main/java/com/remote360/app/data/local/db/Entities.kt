package com.remote360.app.data.local.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "devices")
data class DeviceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val manufacturer: String,
    val model: String,
    val category: String,
    val protocol: String,
    val host: String?,
    val port: Int?,
    val macAddress: String?,
    val room: String,
    val isPaired: Boolean,
    val pairingCredentialRefId: String?,
    val irProfileId: String?,
    val irHubHost: String?,
    val firmwareVersion: String?,
    val capabilitiesJson: String,
    val isFavorite: Boolean,
    val lastConnectedAtEpochMs: Long?,
    val createdAtEpochMs: Long
)

/**
 * Stores ONLY references to Android Keystore entries and pinned certificate fingerprints.
 * Raw tokens, client keys, PSKs, and passwords are NEVER stored in Room.
 */
@Entity(
    tableName = "pairing_credentials",
    foreignKeys = [
        ForeignKey(
            entity = DeviceEntity::class,
            parentColumns = ["id"],
            childColumns = ["deviceId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("deviceId")]
)
data class PairingCredentialRefEntity(
    @PrimaryKey val refId: String,
    val deviceId: String,
    val protocol: String,
    val keystoreAlias: String,
    val certFingerprintSha256: String?,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "device_profiles")
data class DeviceProfileEntity(
    @PrimaryKey val id: String,
    val manufacturer: String,
    val modelSeries: String,
    val category: String,
    val protocol: String,
    val frequencyHz: Int,
    val signalsJson: String,
    val notes: String
)

@Entity(
    tableName = "remote_layouts",
    foreignKeys = [
        ForeignKey(
            entity = DeviceEntity::class,
            parentColumns = ["id"],
            childColumns = ["deviceId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("deviceId")]
)
data class RemoteLayoutEntity(
    @PrimaryKey val id: String,
    val deviceId: String,
    val name: String,
    val buttonsJson: String,
    val updatedAtEpochMs: Long
)

@Entity(
    tableName = "favorites",
    foreignKeys = [
        ForeignKey(
            entity = DeviceEntity::class,
            parentColumns = ["id"],
            childColumns = ["deviceId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("deviceId")]
)
data class FavoriteEntity(
    @PrimaryKey val id: String,
    val deviceId: String,
    val label: String,
    val commandJson: String?,
    val sortOrder: Int
)

@Entity(
    tableName = "command_history",
    indices = [Index("deviceId"), Index("timestampEpochMs")]
)
data class CommandHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val deviceId: String,
    val deviceName: String,
    val protocol: String,
    val commandName: String,
    val success: Boolean,
    val resultDetail: String,
    val isOneWayUnconfirmed: Boolean,
    val timestampEpochMs: Long
)

@Entity(tableName = "automation_sequences")
data class AutomationSequenceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val stepsJson: String,
    val isEnabled: Boolean,
    val lastRunAtEpochMs: Long?,
    val createdAtEpochMs: Long
)
