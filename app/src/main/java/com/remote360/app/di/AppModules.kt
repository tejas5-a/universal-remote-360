package com.remote360.app.di

import android.content.Context
import androidx.room.Room
import com.remote360.app.data.local.db.AppDatabase
import com.remote360.app.data.repository.DataStoreSettingsRepository
import com.remote360.app.data.repository.RoomAutomationRepository
import com.remote360.app.data.repository.RoomDeviceRepository
import com.remote360.app.data.repository.RoomHistoryRepository
import com.remote360.app.data.repository.RoomProfileRepository
import com.remote360.app.domain.adapter.DeviceAdapter
import com.remote360.app.domain.model.ProtocolType
import com.remote360.app.domain.repository.AutomationRepository
import com.remote360.app.domain.repository.DeviceRepository
import com.remote360.app.domain.repository.HistoryRepository
import com.remote360.app.domain.repository.ProfileRepository
import com.remote360.app.domain.repository.SettingsRepository
import com.remote360.app.protocol.androidtv.AndroidTvRemoteV2Adapter
import com.remote360.app.protocol.ble.BluetoothBleAdapter
import com.remote360.app.protocol.btclassic.BluetoothClassicAdapter
import com.remote360.app.protocol.infrared.InfraredAdapter
import com.remote360.app.protocol.lg.LgWebOsAdapter
import com.remote360.app.protocol.samsung.SamsungTizenAdapter
import com.remote360.app.protocol.smarthome.HomeAssistantAdapter
import com.remote360.app.protocol.smarthome.MatterAdapter
import com.remote360.app.protocol.smarthome.MqttAdapter
import com.remote360.app.protocol.sony.SonyBraviaAdapter
import com.remote360.app.security.CredentialVault
import com.remote360.app.security.KeystoreCredentialVault
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModules {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.DATABASE_NAME)
            .fallbackToDestructiveMigrationOnDowngrade()
            .build()

    @Provides
    @Singleton
    fun provideCredentialVault(@ApplicationContext context: Context): CredentialVault =
        KeystoreCredentialVault(context)

    @Provides
    @Singleton
    fun provideDeviceRepository(db: AppDatabase): DeviceRepository = RoomDeviceRepository(db)

    @Provides
    @Singleton
    fun provideProfileRepository(db: AppDatabase): ProfileRepository = RoomProfileRepository(db)

    @Provides
    @Singleton
    fun provideHistoryRepository(db: AppDatabase): HistoryRepository = RoomHistoryRepository(db)

    @Provides
    @Singleton
    fun provideAutomationRepository(db: AppDatabase): AutomationRepository = RoomAutomationRepository(db)

    @Provides
    @Singleton
    fun provideSettingsRepository(@ApplicationContext context: Context): SettingsRepository =
        DataStoreSettingsRepository(context)

    @Provides
    @Singleton
    fun provideAndroidTvAdapter(
        deviceRepository: DeviceRepository,
        vault: CredentialVault
    ): AndroidTvRemoteV2Adapter = AndroidTvRemoteV2Adapter(deviceRepository, vault)

    @Provides
    @Singleton
    fun provideSamsungAdapter(
        deviceRepository: DeviceRepository,
        vault: CredentialVault
    ): SamsungTizenAdapter = SamsungTizenAdapter(deviceRepository, vault)

    @Provides
    @Singleton
    fun provideLgAdapter(
        deviceRepository: DeviceRepository,
        vault: CredentialVault
    ): LgWebOsAdapter = LgWebOsAdapter(deviceRepository, vault)

    @Provides
    @Singleton
    fun provideSonyAdapter(
        deviceRepository: DeviceRepository,
        vault: CredentialVault
    ): SonyBraviaAdapter = SonyBraviaAdapter(deviceRepository, vault)

    @Provides
    @Singleton
    fun provideBleAdapter(@ApplicationContext context: Context): BluetoothBleAdapter =
        BluetoothBleAdapter(context)

    @Provides
    @Singleton
    fun provideBtClassicAdapter(@ApplicationContext context: Context): BluetoothClassicAdapter =
        BluetoothClassicAdapter(context)

    @Provides
    @Singleton
    fun provideInfraredAdapter(
        @ApplicationContext context: Context,
        profileRepository: ProfileRepository
    ): InfraredAdapter = InfraredAdapter(context, profileRepository)

    @Provides
    @Singleton
    fun provideHomeAssistantAdapter(
        deviceRepository: DeviceRepository,
        vault: CredentialVault
    ): HomeAssistantAdapter = HomeAssistantAdapter(deviceRepository, vault)

    @Provides
    @Singleton
    fun provideMqttAdapter(
        deviceRepository: DeviceRepository,
        vault: CredentialVault
    ): MqttAdapter = MqttAdapter(deviceRepository, vault)

    @Provides
    @Singleton
    fun provideMatterAdapter(): MatterAdapter = MatterAdapter()

    @Provides
    @Singleton
    fun provideAdapterMap(
        androidTv: AndroidTvRemoteV2Adapter,
        samsung: SamsungTizenAdapter,
        lg: LgWebOsAdapter,
        sony: SonyBraviaAdapter,
        ble: BluetoothBleAdapter,
        btClassic: BluetoothClassicAdapter,
        infrared: InfraredAdapter,
        homeAssistant: HomeAssistantAdapter,
        mqtt: MqttAdapter,
        matter: MatterAdapter
    ): Map<ProtocolType, @JvmSuppressWildcards DeviceAdapter> = mapOf(
        ProtocolType.ANDROID_TV_V2 to androidTv,
        ProtocolType.SAMSUNG_TIZEN to samsung,
        ProtocolType.LG_WEBOS to lg,
        ProtocolType.SONY_BRAVIA to sony,
        ProtocolType.BLUETOOTH_BLE to ble,
        ProtocolType.BLUETOOTH_CLASSIC to btClassic,
        ProtocolType.INFRARED to infrared,
        ProtocolType.HOME_ASSISTANT to homeAssistant,
        ProtocolType.MQTT to mqtt,
        ProtocolType.MATTER to matter
    )

    @Provides
    @Singleton
    fun provideNsdProvider(@ApplicationContext context: Context) =
        com.remote360.app.data.discovery.NsdMdnsDiscoveryProvider(context)

    @Provides
    @Singleton
    fun provideSsdpProvider(@ApplicationContext context: Context) =
        com.remote360.app.data.discovery.SsdpDiscoveryProvider(context)
}
