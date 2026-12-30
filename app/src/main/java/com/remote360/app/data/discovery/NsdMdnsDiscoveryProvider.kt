package com.remote360.app.data.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.remote360.app.domain.adapter.DiscoveryProvider
import com.remote360.app.domain.model.DeviceCategory
import com.remote360.app.domain.model.DiscoveredDevice
import com.remote360.app.domain.model.ProtocolType
import com.remote360.app.security.NetworkSafetyGuard
import com.remote360.app.security.SecureLogger
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Real mDNS / DNS-SD discovery using Android's native NsdManager.
 * Only accepts local RFC1918 / link-local endpoints.
 */
@Singleton
class NsdMdnsDiscoveryProvider @Inject constructor(
    private val context: Context
) : DiscoveryProvider {

    override val name: String = "mDNS (NsdManager)"

    private val serviceTypes = listOf(
        "_androidtvremote2._tcp.",
        "_googlecast._tcp.",
        "_matter._tcp.",
        "_home-assistant._tcp.",
        "_mqtt._tcp."
    )

    override fun discover(): Flow<DiscoveredDevice> = callbackFlow {
        val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
        if (nsdManager == null) {
            SecureLogger.w("mDNS", "NsdManager unavailable on this device")
            close()
            return@callbackFlow
        }

        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val multicastLock = runCatching {
            wifiManager?.createMulticastLock("remote360_mdns")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()

        val seenKeys = ConcurrentHashMap.newKeySet<String>()
        val listeners = mutableListOf<NsdManager.DiscoveryListener>()

        fun emitResolved(info: NsdServiceInfo, serviceType: String) {
            val host = info.host?.hostAddress ?: return
            if (!NetworkSafetyGuard.isValidLocalHost(host)) {
                SecureLogger.w("mDNS", "Ignoring non-local address from mDNS response")
                return
            }
            val txt = extractTxtRecords(info)
            val key = "$serviceType|$host:${info.port}|${info.serviceName}"
            if (!seenKeys.add(key)) return

            val mapped = mapServiceToDevice(info.serviceName, host, info.port, serviceType, txt)
            trySend(mapped)
        }

        for (serviceType in serviceTypes) {
            val listener = object : NsdManager.DiscoveryListener {
                override fun onStartDiscoveryFailed(type: String, errorCode: Int) {
                    SecureLogger.w("mDNS", "Start discovery failed for $type code=$errorCode")
                }

                override fun onStopDiscoveryFailed(type: String, errorCode: Int) {
                    SecureLogger.w("mDNS", "Stop discovery failed for $type code=$errorCode")
                }

                override fun onDiscoveryStarted(type: String) {
                    SecureLogger.d("mDNS", "Started scanning $type")
                }

                override fun onDiscoveryStopped(type: String) {
                    SecureLogger.d("mDNS", "Stopped scanning $type")
                }

                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    runCatching {
                        @Suppress("DEPRECATION")
                        nsdManager.resolveService(
                            serviceInfo,
                            object : NsdManager.ResolveListener {
                                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                                    SecureLogger.d("mDNS", "Resolve failed for ${info.serviceName} code=$errorCode")
                                }

                                override fun onServiceResolved(info: NsdServiceInfo) {
                                    emitResolved(info, serviceType)
                                }
                            }
                        )
                    }
                }

                override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                    SecureLogger.d("mDNS", "Service lost: ${serviceInfo.serviceName}")
                }
            }
            listeners += listener
            runCatching {
                nsdManager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
            }.onFailure {
                SecureLogger.w("mDNS", "Failed to start NSD for $serviceType: ${it.message}")
            }
        }

        awaitClose {
            listeners.forEach { listener ->
                runCatching { nsdManager.stopServiceDiscovery(listener) }
            }
            runCatching { if (multicastLock?.isHeld == true) multicastLock.release() }
        }
    }

    private fun extractTxtRecords(info: NsdServiceInfo): Map<String, String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            info.attributes.mapValues { (_, bytes) ->
                bytes?.toString(Charsets.UTF_8) ?: ""
            }
        } else {
            emptyMap()
        }
    }

    companion object {
        internal fun mapServiceToDevice(
            serviceName: String,
            host: String,
            port: Int,
            serviceType: String,
            txt: Map<String, String>
        ): DiscoveredDevice {
            val friendlyName = txt["fn"] ?: serviceName
            val model = txt["md"] ?: txt["model"] ?: "Unknown"
            val isOnePlus = friendlyName.contains("OnePlus", ignoreCase = true) ||
                model.contains("OnePlus", ignoreCase = true)
            return when {
                serviceType.startsWith("_androidtvremote2") || serviceType.startsWith("_googlecast") -> DiscoveredDevice(
                    discoveryId = "mdns_${host}_${port}_atv",
                    name = friendlyName,
                    manufacturer = if (isOnePlus) "OnePlus" else "Android TV / Google",
                    model = model,
                    host = host,
                    port = if (serviceType.startsWith("_androidtvremote2")) port else 6466,
                    protocol = ProtocolType.ANDROID_TV_V2,
                    category = if (isOnePlus) DeviceCategory.ONEPLUS_TV else DeviceCategory.ANDROID_TV,
                    serviceType = serviceType,
                    txtRecords = txt,
                    notes = if (serviceType.startsWith("_googlecast")) {
                        "Detected via Google Cast; Android TV Remote v2 service required on port 6466/6467 for remote control."
                    } else null
                )
                serviceType.startsWith("_matter") -> DiscoveredDevice(
                    discoveryId = "mdns_${host}_${port}_matter",
                    name = friendlyName,
                    manufacturer = txt["VP"]?.let { "Matter Vendor $it" } ?: "Matter",
                    model = model,
                    host = host,
                    port = port,
                    protocol = ProtocolType.MATTER,
                    category = DeviceCategory.SMART_SWITCH,
                    serviceType = serviceType,
                    txtRecords = txt,
                    requiresManualSetup = true,
                    notes = "Matter commissioning requires platform Matter SDK / Google Play Services Home APIs."
                )
                serviceType.startsWith("_home-assistant") -> DiscoveredDevice(
                    discoveryId = "mdns_${host}_${port}_ha",
                    name = friendlyName,
                    manufacturer = "Home Assistant",
                    model = txt["version"] ?: "Core",
                    host = host,
                    port = port,
                    protocol = ProtocolType.HOME_ASSISTANT,
                    category = DeviceCategory.SMART_SWITCH,
                    serviceType = serviceType,
                    txtRecords = txt,
                    requiresManualSetup = true,
                    notes = "Add a Long-Lived Access Token to connect securely."
                )
                else -> DiscoveredDevice(
                    discoveryId = "mdns_${host}_${port}_mqtt",
                    name = friendlyName,
                    manufacturer = "MQTT Broker",
                    model = model,
                    host = host,
                    port = port,
                    protocol = ProtocolType.MQTT,
                    category = DeviceCategory.SMART_SWITCH,
                    serviceType = serviceType,
                    txtRecords = txt,
                    requiresManualSetup = true
                )
            }
        }
    }
}
