package com.remote360.app.data.discovery

import android.content.Context
import android.net.wifi.WifiManager
import com.remote360.app.domain.adapter.DiscoveryProvider
import com.remote360.app.domain.model.DeviceCategory
import com.remote360.app.domain.model.DiscoveredDevice
import com.remote360.app.domain.model.ProtocolType
import com.remote360.app.security.NetworkSafetyGuard
import com.remote360.app.security.SecureLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Real SSDP (UPnP M-SEARCH) discovery over UDP multicast 239.255.255.250:1900.
 * Validates all returned locations are RFC1918/local addresses before fetching metadata.
 */
@Singleton
class SsdpDiscoveryProvider @Inject constructor(
    private val context: Context
) : DiscoveryProvider {

    override val name: String = "SSDP (UPnP)"

    private val metadataClient = OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.SECONDS)
        .build()

    private val searchTargets = listOf(
        "urn:samsung.com:device:RemoteControlReceiver:1",
        "urn:dial-multiscreen-org:service:dial:1",
        "urn:schemas-upnp-org:device:MediaRenderer:1",
        "urn:lge-com:service:webos-second-screen:1",
        "urn:schemas-sony-com:service:IRCC:1",
        "ssdp:all"
    )

    override fun discover(): Flow<DiscoveredDevice> = callbackFlow {
        val job = launch(Dispatchers.IO) {
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val multicastLock = runCatching {
                wifiManager?.createMulticastLock("remote360_ssdp")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }.getOrNull()

            val seenHosts = ConcurrentHashMap.newKeySet<String>()
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket().apply { soTimeout = 1000 }
                val multicastAddr = InetAddress.getByName("239.255.255.250")

                for (st in searchTargets) {
                    val mSearch = buildString {
                        append("M-SEARCH * HTTP/1.1\r\n")
                        append("HOST: 239.255.255.250:1900\r\n")
                        append("MAN: \"ssdp:discover\"\r\n")
                        append("MX: 2\r\n")
                        append("ST: $st\r\n")
                        append("\r\n")
                    }.toByteArray(Charsets.UTF_8)
                    runCatching {
                        socket.send(DatagramPacket(mSearch, mSearch.size, multicastAddr, 1900))
                    }
                }

                val deadline = System.currentTimeMillis() + 6_000L
                val buf = ByteArray(4096)
                while (isActive && System.currentTimeMillis() < deadline) {
                    try {
                        val packet = DatagramPacket(buf, buf.size)
                        socket.receive(packet)
                        val senderIp = packet.address?.hostAddress ?: continue
                        if (!NetworkSafetyGuard.isValidLocalHost(senderIp)) continue

                        val response = String(packet.data, 0, packet.length, Charsets.UTF_8)
                        val parsed = parseSsdpResponse(senderIp, response) ?: continue
                        if (!seenHosts.add("${parsed.host}|${parsed.protocol}")) continue

                        val enriched = enrichFromLocation(parsed, parsed.txtRecords["location"])
                        trySend(enriched)
                    } catch (_: SocketTimeoutException) {
                        // Continue waiting until deadline
                    }
                }
            } catch (e: Exception) {
                SecureLogger.w("SSDP", "SSDP discovery interrupted: ${e.message}")
            } finally {
                runCatching { socket?.close() }
                runCatching { if (multicastLock?.isHeld == true) multicastLock.release() }
                close()
            }
        }

        awaitClose { job.cancel() }
    }

    private fun enrichFromLocation(device: DiscoveredDevice, locationUrl: String?): DiscoveredDevice {
        if (locationUrl.isNullOrBlank()) return device
        val uri = runCatching { URI(locationUrl) }.getOrNull() ?: return device
        val host = uri.host ?: return device
        if (!NetworkSafetyGuard.isValidLocalHost(host)) return device

        return runCatching {
            val req = Request.Builder().url(locationUrl).get().build()
            metadataClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return device
                val xml = resp.body?.string()?.take(16_384) ?: return device
                val friendlyName = extractXmlTag(xml, "friendlyName") ?: device.name
                val manufacturer = extractXmlTag(xml, "manufacturer") ?: device.manufacturer
                val model = extractXmlTag(xml, "modelName") ?: device.model
                classifyDevice(host, friendlyName, manufacturer, model, device.serviceType, locationUrl)
            }
        }.getOrDefault(device)
    }

    companion object {
        fun parseSsdpResponse(senderIp: String, raw: String): DiscoveredDevice? {
            if (!raw.startsWith("HTTP/1.1 200") && !raw.startsWith("NOTIFY")) return null
            val headers = mutableMapOf<String, String>()
            raw.lines().drop(1).forEach { line ->
                val idx = line.indexOf(':')
                if (idx > 0) {
                    headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
                }
            }
            val server = headers["server"].orEmpty()
            val st = headers["st"] ?: headers["nt"].orEmpty()
            val usn = headers["usn"].orEmpty()
            val location = headers["location"].orEmpty()
            val combined = "$server $st $usn".lowercase()

            val protocol = when {
                combined.contains("samsung") || combined.contains("tizen") -> ProtocolType.SAMSUNG_TIZEN
                combined.contains("webos") || combined.contains("lge") -> ProtocolType.LG_WEBOS
                combined.contains("sony") || combined.contains("bravia") || combined.contains("ircc") -> ProtocolType.SONY_BRAVIA
                combined.contains("android") || combined.contains("google") -> ProtocolType.ANDROID_TV_V2
                else -> return null
            }

            return classifyDevice(
                host = senderIp,
                friendlyName = when (protocol) {
                    ProtocolType.SAMSUNG_TIZEN -> "Samsung TV ($senderIp)"
                    ProtocolType.LG_WEBOS -> "LG webOS TV ($senderIp)"
                    ProtocolType.SONY_BRAVIA -> "Sony Bravia ($senderIp)"
                    ProtocolType.ANDROID_TV_V2 -> "Android TV ($senderIp)"
                    else -> "Smart Device ($senderIp)"
                },
                manufacturer = protocol.displayName.substringBefore(" "),
                model = "Smart TV",
                serviceType = st.ifEmpty { "ssdp" },
                location = location
            )
        }

        private fun classifyDevice(
            host: String,
            friendlyName: String,
            manufacturer: String,
            model: String,
            serviceType: String,
            location: String
        ): DiscoveredDevice {
            val lowered = "$friendlyName $manufacturer $model $serviceType".lowercase()
            val protocol = when {
                lowered.contains("samsung") -> ProtocolType.SAMSUNG_TIZEN
                lowered.contains("lg") || lowered.contains("webos") -> ProtocolType.LG_WEBOS
                lowered.contains("sony") || lowered.contains("bravia") || lowered.contains("ircc") -> ProtocolType.SONY_BRAVIA
                lowered.contains("oneplus") || lowered.contains("android") || lowered.contains("google") -> ProtocolType.ANDROID_TV_V2
                else -> ProtocolType.SAMSUNG_TIZEN
            }
            val port = when (protocol) {
                ProtocolType.SAMSUNG_TIZEN -> 8002
                ProtocolType.LG_WEBOS -> 3001
                ProtocolType.SONY_BRAVIA -> 80
                ProtocolType.ANDROID_TV_V2 -> 6466
                else -> 80
            }
            val category = when {
                lowered.contains("oneplus") -> DeviceCategory.ONEPLUS_TV
                protocol == ProtocolType.ANDROID_TV_V2 -> DeviceCategory.ANDROID_TV
                lowered.contains("soundbar") -> DeviceCategory.SOUNDBAR
                else -> DeviceCategory.TV
            }
            return DiscoveredDevice(
                discoveryId = "ssdp_${host}_${protocol.name}",
                name = friendlyName,
                manufacturer = manufacturer,
                model = model,
                host = host,
                port = port,
                protocol = protocol,
                category = category,
                serviceType = serviceType,
                txtRecords = if (location.isNotBlank()) mapOf("location" to location) else emptyMap()
            )
        }

        fun extractXmlTag(xml: String, tag: String): String? {
            val regex = Regex("""<$tag[^>]*>([^<]+)</$tag>""", RegexOption.IGNORE_CASE)
            return regex.find(xml)?.groupValues?.getOrNull(1)?.trim()
        }
    }
}
