package com.remote360.app

import com.remote360.app.data.discovery.NsdMdnsDiscoveryProvider
import com.remote360.app.data.discovery.SsdpDiscoveryProvider
import com.remote360.app.domain.model.Device
import com.remote360.app.domain.model.DeviceCategory
import com.remote360.app.domain.model.IrEncodingProtocol
import com.remote360.app.domain.model.IrSignal
import com.remote360.app.domain.model.ProtocolType
import com.remote360.app.domain.model.RemoteColor
import com.remote360.app.domain.model.RemoteCommand
import com.remote360.app.protocol.androidtv.AndroidTvPairingMessages
import com.remote360.app.protocol.androidtv.AndroidTvPairingSecret
import com.remote360.app.protocol.androidtv.AndroidTvRemoteMessages
import com.remote360.app.protocol.androidtv.AndroidTvRemoteV2Adapter
import com.remote360.app.protocol.androidtv.ProtoWireCodec
import com.remote360.app.protocol.ble.BluetoothBleAdapter
import com.remote360.app.protocol.infrared.IrSignalEncoder
import com.remote360.app.protocol.lg.LgWebOsAdapter
import com.remote360.app.protocol.samsung.SamsungTizenAdapter
import com.remote360.app.protocol.smarthome.MqttPacketCodec
import com.remote360.app.protocol.sony.SonyBraviaAdapter
import com.remote360.app.security.CredentialVault
import com.remote360.app.domain.repository.DeviceRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPublicKey
import java.util.UUID

class ProtocolCodecAndAdaptersTest {

    @Test
    fun protoVarintRoundTrip() {
        for (v in listOf(0L, 1L, 127L, 128L, 300L, 6467L, 65535L, 1_000_000L)) {
            val encoded = ProtoWireCodec.encodeVarint(v)
            val decoded = ProtoWireCodec.decodeVarint(encoded)
            assertNotNull(decoded)
            assertEquals(v, decoded!!.first)
            assertEquals(encoded.size, decoded.second)
        }
    }

    @Test
    fun androidTvPairingAndRemoteMessagesEncodeCorrectly() {
        val req = AndroidTvPairingMessages.pairingRequest(clientName = "360 Test")
        assertEquals(200L, AndroidTvPairingMessages.extractStatus(req))

        val ping = ProtoWireCodec.fieldBytes(8, ProtoWireCodec.fieldVarint(1, 42L))
        assertEquals(42L, AndroidTvRemoteMessages.extractPingVal(ping))

        val keyMsg = AndroidTvRemoteMessages.keyInject(AndroidTvRemoteMessages.KEYCODE_HOME)
        assertTrue(keyMsg.isNotEmpty())
        assertEquals(AndroidTvRemoteMessages.KEYCODE_DPAD_CENTER, AndroidTvRemoteV2Adapter.mapToKeyCode(RemoteCommand.DpadOk))
        assertEquals(AndroidTvRemoteMessages.KEYCODE_VOLUME_MUTE, AndroidTvRemoteV2Adapter.mapToKeyCode(RemoteCommand.Mute))
        assertNull(AndroidTvRemoteV2Adapter.mapToKeyCode(RemoteCommand.AcPowerToggle))
    }

    @Test
    fun androidTvPairingSecretHashMatchesSpec() {
        assertTrue(AndroidTvPairingSecret.isValidHexPin("A1B2C3"))
        assertFalse(AndroidTvPairingSecret.isValidHexPin("12345"))
        assertFalse(AndroidTvPairingSecret.isValidHexPin("ZZZZZZ"))

        val kpg = KeyPairGenerator.getInstance("RSA").apply { initialize(1024) }
        val clientPub = kpg.generateKeyPair().public as RSAPublicKey
        val serverPub = kpg.generateKeyPair().public as RSAPublicKey
        val hash = AndroidTvPairingSecret.computeExpectedHash(clientPub, serverPub, "1A2B3C")
        assertEquals(32, hash.size) // SHA-256 digest length
    }

    @Test
    fun samsungTizenPayloadsAndMagicPacket() {
        val url = SamsungTizenAdapter.buildRemoteControlUrl("192.168.1.10", token = "secret123")
        assertTrue(url.startsWith("wss://192.168.1.10:8002/"))
        assertTrue(url.contains("token=secret123"))

        val keyJson = SamsungTizenAdapter.buildKeyCommandPayload("KEY_VOLUP")
        assertTrue(keyJson.contains("\"method\":\"ms.remote.control\""))
        assertTrue(keyJson.contains("KEY_VOLUP"))

        val appJson = SamsungTizenAdapter.buildAppLaunchPayload("111299001912")
        assertTrue(appJson.contains("ed.apps.launch"))
        assertTrue(appJson.contains("111299001912"))

        assertEquals("KEY_RED", SamsungTizenAdapter.mapKey(RemoteCommand.ColorKey(RemoteColor.RED)))
        val wol = SamsungTizenAdapter.buildMagicPacket("AA:BB:CC:DD:EE:FF")
        assertNotNull(wol)
        assertEquals(102, wol!!.size)
        assertEquals(0xFF.toByte(), wol[0])
        assertEquals(0xAA.toByte(), wol[6])
        assertNull(SamsungTizenAdapter.buildMagicPacket("invalid-mac"))
    }

    @Test
    fun lgWebOsPayloads() {
        val reg = LgWebOsAdapter.buildRegisterPayload("client-abc")
        assertTrue(reg.contains("\"type\":\"register\""))
        assertTrue(reg.contains("\"client-key\":\"client-abc\""))

        val vol = LgWebOsAdapter.buildCommandPayload("5", RemoteCommand.SetVolume(25))
        assertNotNull(vol)
        assertTrue(vol!!.contains("ssap://audio/setVolume"))
        assertTrue(vol.contains("25"))

        val app = LgWebOsAdapter.buildCommandPayload("6", RemoteCommand.LaunchApp("netflix", "Netflix"))
        assertTrue(app!!.contains("ssap://system.launcher/launch"))
        assertNull(LgWebOsAdapter.buildCommandPayload("7", RemoteCommand.ColorKey(RemoteColor.BLUE)))
    }

    @Test
    fun sonyBraviaPayloadsAndMockServer() = runTest {
        val soap = SonyBraviaAdapter.buildIrccSoapEnvelope(SonyBraviaAdapter.mapToIrccCode(RemoteCommand.PowerToggle)!!)
        assertTrue(soap.contains("X_SendIRCC"))
        assertEquals(true, SonyBraviaAdapter.parsePowerStatus("""{"result":[{"status":"active"}]}"""))
        assertEquals(false, SonyBraviaAdapter.parsePowerStatus("""{"result":[{"status":"standby"}]}"""))
        assertEquals(18, SonyBraviaAdapter.parseVolumeLevel("""{"result":[[{"target":"speaker","volume":18}]]}"""))

        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"result":[{"status":"active"}]}"""))
            val deviceRepo = mockk<DeviceRepository>(relaxed = true)
            val vault = mockk<CredentialVault>(relaxed = true)
            val adapter = SonyBraviaAdapter(deviceRepo, vault)
            val dev = Device(
                id = "sony1",
                name = "Sony Test",
                category = DeviceCategory.TV,
                protocol = ProtocolType.SONY_BRAVIA,
                host = "127.0.0.1",
                port = server.port
            )
            val res = adapter.pair(
                com.remote360.app.domain.model.PairingRequest(
                    device = dev,
                    preSharedKey = "test-psk",
                    useTls = false,
                    allowLocalHttpFallback = true
                )
            )
            assertTrue(res is com.remote360.app.domain.model.PairingResult.Success)
            val recorded = server.takeRequest()
            assertEquals("test-psk", recorded.getHeader("X-Auth-PSK"))
            assertEquals("/sony/system", recorded.path)
            coVerify { deviceRepo.saveCredentialRef(any(), "sony1", ProtocolType.SONY_BRAVIA.name, any(), null) }
            coEvery { vault.retrieveSecret(any()) } returns "test-psk"
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun irEncodersProduceValidTimings() {
        val nec = IrSignalEncoder.encodeNec(0x04, 0x08)
        assertEquals(9000, nec[0])
        assertEquals(4500, nec[1])
        assertEquals(67, nec.size) // 2 leader + 64 bit pulses + 1 stop mark

        val samsung = IrSignalEncoder.encodeSamsung32(0x0707, 0x02)
        assertEquals(4500, samsung[0])
        assertEquals(4500, samsung[1])
        assertEquals(67, samsung.size)

        val sirc = IrSignalEncoder.encodeSonySirc(0x01, 0x15, totalBits = 12)
        assertEquals(2400, sirc[0])
        assertEquals(600, sirc[1])
        assertEquals(26, sirc.size) // 2 leader + 12*2 bits

        val rc5 = IrSignalEncoder.encodeRc5(0x00, 0x0C)
        assertTrue(rc5.isNotEmpty() && rc5.all { it > 0 })

        val rawSig = IrSignal("RAW", "Custom", IrEncodingProtocol.RAW_TIMING, 38000, rawPatternUs = listOf(1000, 500, 1000))
        assertArrayEquals(intArrayOf(1000, 500, 1000), IrSignalEncoder.encode(rawSig))
    }

    @Test
    fun mqttPacketCodecEncodesAndDecodes() {
        val connect = MqttPacketCodec.buildConnect("client1", "user", "pass")
        assertEquals(0x10.toByte(), connect[0])
        assertTrue(String(connect, Charsets.UTF_8).contains("MQTT"))

        val pub = MqttPacketCodec.buildPublish("home/tv/power", "ON", qos = 1, retained = true, packetId = 7)
        assertEquals(0x33.toByte(), pub[0]) // PUBLISH + QoS1 + RETAIN

        assertEquals(0, MqttPacketCodec.readConnAckReturnCode(ByteArrayInputStream(byteArrayOf(0x20, 0x02, 0x00, 0x00))))
        assertEquals(5, MqttPacketCodec.readConnAckReturnCode(ByteArrayInputStream(byteArrayOf(0x20, 0x02, 0x00, 0x05))))
        assertEquals("Not authorized", MqttPacketCodec.connAckErrorMessage(5))
    }

    @Test
    fun bleHelpersAndDiscoveryParsers() {
        assertEquals("Battery Service", BluetoothBleAdapter.labelForService(BluetoothBleAdapter.BATTERY_SERVICE_UUID))
        assertEquals("Human Interface Device (HID)", BluetoothBleAdapter.labelForService(UUID.fromString("00001812-0000-1000-8000-00805f9b34fb")))
        assertArrayEquals(byteArrayOf(0x01, 0x0A, 0xFF.toByte()), BluetoothBleAdapter.parseHex("01 0A:ff"))
        assertNull(BluetoothBleAdapter.parseHex("XYZ"))

        val ssdpRaw = """
            HTTP/1.1 200 OK
            LOCATION: http://192.168.1.44:9197/dmr
            SERVER: Samsung/Tizen UPnP/1.0
            ST: urn:samsung.com:device:RemoteControlReceiver:1
        """.trimIndent()
        val parsedSsdp = SsdpDiscoveryProvider.parseSsdpResponse("192.168.1.44", ssdpRaw)
        assertNotNull(parsedSsdp)
        assertEquals(ProtocolType.SAMSUNG_TIZEN, parsedSsdp!!.protocol)
        assertEquals("Living Room", SsdpDiscoveryProvider.extractXmlTag("<friendlyName>Living Room</friendlyName>", "friendlyName"))

        val mdnsOnePlus = NsdMdnsDiscoveryProvider.mapServiceToDevice(
            "OnePlusTV",
            "192.168.1.25",
            6466,
            "_androidtvremote2._tcp.",
            mapOf("fn" to "OnePlus TV U1S")
        )
        assertEquals(DeviceCategory.ONEPLUS_TV, mdnsOnePlus.category)
        assertEquals(ProtocolType.ANDROID_TV_V2, mdnsOnePlus.protocol)
    }
}
