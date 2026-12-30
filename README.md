# 360 — Universal Remote Control

A production-oriented Android universal remote control app built with **Kotlin**, **Jetpack Compose**, **Material 3**, **MVVM + Clean Architecture**, **Room**, **Hilt**, **Coroutines/Flow**, **OkHttp**, **Android Bluetooth APIs**, **ConsumerIrManager**, and **Android Keystore AES-256-GCM encryption**.

Minimum supported Android version: **Android 8.0 (API 26)** (individual OS features such as `BluetoothHidDevice` report API 28+ requirements transparently).

## Architecture

```
app/src/main/java/com/remote360/app/
├── domain/
│   ├── adapter/      # Shared DeviceAdapter & DiscoveryProvider contracts
│   ├── manager/      # ConnectionManager, CommandRouter, DeviceCapabilityManager, AutomationEngine, PermissionHelper
│   ├── model/        # Device, ProtocolType, RemoteCommand, DeviceCapability, CommandResult, IR, AC, SmartHome
│   └── repository/   # Repository interfaces
├── security/
│   ├── KeystoreCredentialVault.kt  # Android Keystore AES-256-GCM encryption
│   ├── TlsPinningManager.kt        # Strict TLS + per-device TOFU SHA-256 cert pinning
│   ├── NetworkSafetyGuard.kt       # RFC1918 local-only network guard
│   └── SecureLogger.kt             # Redacts tokens, PINs, PSKs, Authorization headers
├── data/
│   ├── local/db/     # Room AppDatabase (7 tables) + pre-seeded manufacturer IR profile catalog
│   ├── discovery/    # NsdManager mDNS & UDP multicast SSDP providers
│   └── repository/   # Room & DataStore repository implementations
├── protocol/
│   ├── androidtv/    # Android TV Remote v2 (mutual TLS 6467/6466 + protobuf wire codec)
│   ├── samsung/      # Samsung Tizen WSS 8002 + Wake-on-LAN
│   ├── lg/           # LG webOS SSAP WSS 3001 / optional WS 3000
│   ├── sony/         # Sony Bravia JSON-RPC 2.0 & IRCC-IP SOAP
│   ├── ble/          # Bluetooth LE Scanner + GATT lifecycle & service detection
│   ├── btclassic/    # Bluetooth Classic bonded lookup, SPP & HID API check
│   ├── infrared/     # ConsumerIrManager + NEC/Samsung32/SIRC/RC5 encoders + Wi-Fi IR hub bridge
│   └── smarthome/    # Home Assistant REST, MQTT 3.1.1 (TLS), honest Matter SDK check
├── di/               # Hilt AppModules
└── ui/
    ├── theme/        # Dark-first charcoal (#0E0F12) + orange (#FF6B1A) Material 3 theme + Light theme
    ├── components/   # Tactile D-Pad, Rocker pills, badges, IR one-way notice banner
    └── screens/      # Home, Devices, Discovery, Pairing, Details, Remote (TV/AC/BT/IR), Automation, Smart Home, Settings
```

## Security Guarantees

- **No global TLS bypass**: `network_security_config.xml` enforces HTTPS with system trust anchors by default. Local TV protocols that use self-signed certificates use **explicit per-device TOFU SHA-256 certificate pinning** (`TlsPinningManager`) stored in Room `pairing_credentials`.
- **Encrypted credentials**: Pairing tokens, LG `client-key`s, Sony PSKs, Home Assistant bearer tokens, and MQTT passwords are encrypted with **AES-256-GCM** backed by **Android Keystore**. Raw secrets are never written to Room or logs.
- **No cloud backups of secrets**: `allowBackup="false"` and `data_extraction_rules.xml` exclude preferences and database from cloud backup.
- **Redacted logs**: `SecureLogger` masks tokens, PSKs, Authorization headers, and client keys.
- **Local network safety**: `NetworkSafetyGuard` restricts scanning and local device connections to RFC1918 / link-local / `.local` addresses.
- **Scoped runtime permissions**: Bluetooth permissions are requested only when scanning/connecting and adapt between Android 8–11 and Android 12+.

## Honest Protocol Behavior

- **No fake devices or simulated pairing**: Every discovery hit comes from real mDNS, SSDP, BLE, or bonded Bluetooth APIs (or manual IP/IR profile entry).
- **One-way Infrared notice**: `InfraredAdapter` always returns `CommandResult.TransmittedUnconfirmed` and surfaces an explicit warning that IR cannot confirm appliance state.
- **Matter honesty**: Checks for Google Play Services Home/Matter SDK at runtime. When absent, clearly directs users to bridge Matter devices via Home Assistant or MQTT rather than simulating commissioning.

## Database Schema (Room v1)

1. `devices` — saved devices, protocol, host/port/MAC, room, capability flags, favorites
2. `pairing_credentials` — Keystore alias references & pinned SHA-256 cert fingerprints (foreign key cascade)
3. `device_profiles` — manufacturer-specific IR signal profiles (pre-seeded on first launch)
4. `remote_layouts` — customizable button layouts per device
5. `favorites` — pinned favorite device actions
6. `command_history` — command execution audit log (distinguishing `isOneWayUnconfirmed` IR sends)
7. `automation_sequences` — multi-step local automation routines

## Build & Test

```bash
# Run unit, protocol, MockWebServer, security, Room DB, and Compose UI tests
gradle :app:testDebugUnitTest

# Build Debug APK
gradle :app:assembleDebug
```

Output Debug APK: `app/build/outputs/apk/debug/app-debug.apk`
