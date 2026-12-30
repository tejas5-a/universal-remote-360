package com.remote360.app.domain.adapter

import com.remote360.app.domain.model.CommandResult
import com.remote360.app.domain.model.ConnectionState
import com.remote360.app.domain.model.Device
import com.remote360.app.domain.model.DeviceCapability
import com.remote360.app.domain.model.DiscoveredDevice
import com.remote360.app.domain.model.PairingRequest
import com.remote360.app.domain.model.PairingResult
import com.remote360.app.domain.model.ProtocolType
import com.remote360.app.domain.model.RemoteCommand
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Shared contract implemented by every protocol adapter.
 * No adapter may simulate pairing, fake connections, or claim unsupported commands succeed.
 */
interface DeviceAdapter {
    val protocol: ProtocolType
    val displayName: String

    /**
     * Capabilities this adapter can potentially support for a given device before/after pairing.
     */
    fun getSupportedCapabilities(device: Device): Set<DeviceCapability>

    /**
     * Begins or continues pairing using protocol-specific handshake (e.g., PIN, token, PSK, client key).
     */
    suspend fun pair(request: PairingRequest): PairingResult

    /**
     * Opens a live local connection to the device.
     */
    suspend fun connect(device: Device): Result<Unit>

    /**
     * Closes the active session for this device.
     */
    suspend fun disconnect(deviceId: String)

    /**
     * Removes stored session state and pairing references if the adapter keeps any local cache.
     */
    suspend fun forget(device: Device)

    /**
     * Returns the current live connection state for the specified device.
     */
    fun observeConnectionState(deviceId: String): StateFlow<ConnectionState>

    /**
     * Executes a single command against the real device transport.
     */
    suspend fun sendCommand(device: Device, command: RemoteCommand): CommandResult
}

/**
 * Protocol discovery source (mDNS, SSDP, BLE scan, Classic bonded lookup, etc.).
 */
interface DiscoveryProvider {
    val name: String
    fun discover(): Flow<DiscoveredDevice>
}
