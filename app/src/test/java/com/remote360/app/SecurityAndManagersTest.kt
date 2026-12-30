package com.remote360.app

import android.Manifest
import android.os.Build
import com.remote360.app.domain.adapter.DeviceAdapter
import com.remote360.app.domain.manager.CommandRouter
import com.remote360.app.domain.manager.ConnectionManager
import com.remote360.app.domain.manager.DeviceCapabilityManager
import com.remote360.app.domain.manager.PermissionHelper
import com.remote360.app.domain.model.CommandResult
import com.remote360.app.domain.model.ConnectionState
import com.remote360.app.domain.model.Device
import com.remote360.app.domain.model.DeviceCapability
import com.remote360.app.domain.model.DeviceCategory
import com.remote360.app.domain.model.PairingRequest
import com.remote360.app.domain.model.PairingResult
import com.remote360.app.domain.model.ProtocolType
import com.remote360.app.domain.model.RemoteCommand
import com.remote360.app.domain.repository.DeviceRepository
import com.remote360.app.domain.repository.HistoryRepository
import com.remote360.app.protocol.smarthome.HomeAssistantAdapter
import com.remote360.app.protocol.smarthome.MatterAdapter
import com.remote360.app.security.NetworkSafetyGuard
import com.remote360.app.security.SecureLogger
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityAndManagersTest {

    @Test
    fun secureLoggerRedactsSensitiveValues() {
        val raw = "Authorization: Bearer supersecret123 token=my_tok_456 psk=bravia999 \"client-key\":\"lg_secret\""
        val redacted = SecureLogger.redact(raw)
        assertFalse(redacted.contains("supersecret123"))
        assertFalse(redacted.contains("my_tok_456"))
        assertFalse(redacted.contains("bravia999"))
        assertFalse(redacted.contains("lg_secret"))
        assertTrue(redacted.contains("[REDACTED]"))
    }

    @Test
    fun networkSafetyGuardAllowsOnlyLocalAddresses() {
        assertTrue(NetworkSafetyGuard.isValidLocalHost("192.168.1.45"))
        assertTrue(NetworkSafetyGuard.isValidLocalHost("10.0.0.5"))
        assertTrue(NetworkSafetyGuard.isValidLocalHost("172.16.4.2"))
        assertTrue(NetworkSafetyGuard.isValidLocalHost("127.0.0.1"))
        assertTrue(NetworkSafetyGuard.isValidLocalHost("livingroom.local"))
        assertFalse(NetworkSafetyGuard.isValidLocalHost("8.8.8.8"))
        assertFalse(NetworkSafetyGuard.isValidLocalHost("1.1.1.1"))
        assertFalse(NetworkSafetyGuard.isValidLocalHost("example.com"))
        assertTrue(NetworkSafetyGuard.isValidPort(6466))
        assertFalse(NetworkSafetyGuard.isValidPort(70000))
    }

    @Test
    fun permissionHelperAdaptsByAndroidVersion() {
        val api33 = PermissionHelper.bluetoothPermissions(Build.VERSION_CODES.TIRAMISU)
        assertTrue(api33.contains(Manifest.permission.BLUETOOTH_SCAN))
        assertTrue(api33.contains(Manifest.permission.BLUETOOTH_CONNECT))
        assertFalse(api33.contains(Manifest.permission.ACCESS_FINE_LOCATION))

        val api26 = PermissionHelper.bluetoothPermissions(Build.VERSION_CODES.O)
        assertTrue(api26.contains(Manifest.permission.BLUETOOTH))
        assertTrue(api26.contains(Manifest.permission.ACCESS_FINE_LOCATION))
    }

    @Test
    fun commandRouterEnforcesCapabilitiesAndRecordsHistory() = runTest {
        val historyRepo = mockk<HistoryRepository>(relaxed = true)
        val fakeIrAdapter = object : DeviceAdapter {
            override val protocol = ProtocolType.INFRARED
            override val displayName = "IR"
            override fun getSupportedCapabilities(device: Device) = setOf(
                DeviceCapability.IR_TRANSMIT,
                DeviceCapability.POWER_TOGGLE
            )
            override suspend fun pair(request: PairingRequest) = PairingResult.Success("ref", "ok")
            override suspend fun connect(device: Device) = Result.success(Unit)
            override suspend fun disconnect(deviceId: String) {}
            override suspend fun forget(device: Device) {}
            override fun observeConnectionState(deviceId: String) = MutableStateFlow(ConnectionState.ONE_WAY_READY)
            override suspend fun sendCommand(device: Device, command: RemoteCommand) =
                CommandResult.TransmittedUnconfirmed("One-way IR blasted")
        }

        val adapters = mapOf<ProtocolType, DeviceAdapter>(ProtocolType.INFRARED to fakeIrAdapter)
        val capMgr = DeviceCapabilityManager(adapters)
        val router = CommandRouter(adapters, capMgr, historyRepo)
        val irTv = Device(
            id = "ir1",
            name = "Old IR TV",
            category = DeviceCategory.TV,
            protocol = ProtocolType.INFRARED
        )

        // Unsupported command should be blocked before hitting adapter
        val unsupported = router.send(irTv, RemoteCommand.SendText("hello"))
        assertTrue(unsupported is CommandResult.Unsupported)

        // Supported IR command must return TransmittedUnconfirmed and flag history
        val sent = router.send(irTv, RemoteCommand.PowerToggle)
        assertTrue(sent is CommandResult.TransmittedUnconfirmed)
        coVerify { historyRepo.recordCommand(match { it.isOneWayUnconfirmed && it.success }) }
    }

    @Test
    fun connectionManagerHandlesPairingAndForget() = runTest {
        val deviceRepo = mockk<DeviceRepository>(relaxed = true)
        val state = MutableStateFlow(ConnectionState.DISCONNECTED)
        val adapter = object : DeviceAdapter {
            override val protocol = ProtocolType.ANDROID_TV_V2
            override val displayName = "ATV"
            override fun getSupportedCapabilities(device: Device) = setOf(DeviceCapability.DPAD_NAVIGATION)
            override suspend fun pair(request: PairingRequest) =
                PairingResult.Success("cred1", "Paired", setOf(DeviceCapability.DPAD_NAVIGATION))
            override suspend fun connect(device: Device): Result<Unit> {
                state.value = ConnectionState.CONNECTED
                return Result.success(Unit)
            }
            override suspend fun disconnect(deviceId: String) {
                state.value = ConnectionState.DISCONNECTED
            }
            override suspend fun forget(device: Device) {}
            override fun observeConnectionState(deviceId: String) = state
            override suspend fun sendCommand(device: Device, command: RemoteCommand) = CommandResult.Acknowledged()
        }
        val mgr = ConnectionManager(mapOf(ProtocolType.ANDROID_TV_V2 to adapter), deviceRepo)
        val dev = Device("d1", "ATV", category = DeviceCategory.ANDROID_TV, protocol = ProtocolType.ANDROID_TV_V2, host = "192.168.1.5")

        val pairRes = mgr.pair(PairingRequest(dev))
        assertTrue(pairRes is PairingResult.Success)
        assertEquals(ConnectionState.CONNECTED, mgr.stateOf("d1"))
        coVerify { deviceRepo.saveDevice(match { it.isPaired && it.pairingCredentialRefId == "cred1" }) }

        mgr.forget(dev)
        coVerify { deviceRepo.deleteCredentialRef("d1") }
        coVerify { deviceRepo.deleteDevice("d1") }
    }

    @Test
    fun homeAssistantUrlGuardAndMockServer() = runTest {
        assertNull(HomeAssistantAdapter.normalizeUrl("http://remote-ha.example.com:8123"))
        assertNotNull(HomeAssistantAdapter.normalizeUrl("https://remote-ha.example.com"))
        assertNotNull(HomeAssistantAdapter.normalizeUrl("http://192.168.1.50:8123"))

        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"message":"API running."}"""))
            server.enqueue(MockResponse().setResponseCode(200).setBody("""[{"entity_id":"light.sofa","state":"on","attributes":{"friendly_name":"Sofa Light"}}]"""))
            val repo = mockk<DeviceRepository>(relaxed = true)
            val vault = mockk<com.remote360.app.security.CredentialVault>(relaxed = true)
            coEvery { vault.retrieveSecret(any()) } returns "ha_tok"
            val ha = HomeAssistantAdapter(repo, vault)
            val dev = Device("ha1", "HA", category = DeviceCategory.SMART_SWITCH, protocol = ProtocolType.HOME_ASSISTANT, host = "http://127.0.0.1:${server.port}")
            val res = ha.pair(PairingRequest(dev, token = "ha_tok"))
            assertTrue(res is PairingResult.Success)
            assertEquals(1, ha.entities.value.size)
            assertEquals("Sofa Light", ha.entities.value.first().friendlyName)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun matterAdapterReportsHonestUnsupportedStatus() = runTest {
        val matter = MatterAdapter()
        val dev = Device("m1", "Matter Plug", category = DeviceCategory.SMART_SWITCH, protocol = ProtocolType.MATTER)
        val res = matter.sendCommand(dev, RemoteCommand.PowerToggle)
        assertTrue(res is CommandResult.Unsupported)
    }
}
