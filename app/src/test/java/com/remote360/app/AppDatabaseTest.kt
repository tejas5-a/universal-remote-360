package com.remote360.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.remote360.app.data.local.db.AppDatabase
import com.remote360.app.data.repository.RoomAutomationRepository
import com.remote360.app.data.repository.RoomDeviceRepository
import com.remote360.app.data.repository.RoomHistoryRepository
import com.remote360.app.data.repository.RoomProfileRepository
import com.remote360.app.domain.model.AutomationSequence
import com.remote360.app.domain.model.AutomationStep
import com.remote360.app.domain.model.CommandHistoryEntry
import com.remote360.app.domain.model.Device
import com.remote360.app.domain.model.DeviceCapability
import com.remote360.app.domain.model.DeviceCategory
import com.remote360.app.domain.model.FavoriteItem
import com.remote360.app.domain.model.ProtocolType
import com.remote360.app.domain.model.RemoteCommand
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AppDatabaseTest {

    private lateinit var db: AppDatabase
    private lateinit var deviceRepo: RoomDeviceRepository
    private lateinit var profileRepo: RoomProfileRepository
    private lateinit var historyRepo: RoomHistoryRepository
    private lateinit var automationRepo: RoomAutomationRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        deviceRepo = RoomDeviceRepository(db)
        profileRepo = RoomProfileRepository(db)
        historyRepo = RoomHistoryRepository(db)
        automationRepo = RoomAutomationRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun deviceCrudCredentialRefCascadeAndFavorites() = runTest {
        val tv = Device(
            id = "tv1",
            name = "Living Room Google TV",
            manufacturer = "Google",
            model = "Chromecast",
            category = DeviceCategory.ANDROID_TV,
            protocol = ProtocolType.ANDROID_TV_V2,
            host = "192.168.1.40",
            port = 6466,
            isPaired = true,
            pairingCredentialRefId = "ref1",
            capabilities = setOf(DeviceCapability.DPAD_NAVIGATION, DeviceCapability.HOME)
        )
        deviceRepo.saveDevice(tv)
        deviceRepo.saveCredentialRef("ref1", "tv1", ProtocolType.ANDROID_TV_V2.name, "alias1", "AA:BB:CC")

        assertEquals("AA:BB:CC", deviceRepo.getCertFingerprint("tv1"))
        deviceRepo.updateFavorite("tv1", true)
        assertEquals(1, deviceRepo.observeFavorites().first().size)

        deviceRepo.deleteDevice("tv1")
        assertNull(deviceRepo.getDeviceById("tv1"))
        assertNull(deviceRepo.getCertFingerprint("tv1")) // Foreign key cascade verified
    }

    @Test
    fun defaultIrProfilesSeedHistoryAndAutomationPersist() = runTest {
        profileRepo.ensureDefaultProfilesSeeded()
        val profiles = profileRepo.observeIrProfiles().first()
        assertTrue(profiles.size >= 8)
        assertNotNull(profileRepo.getIrProfileById("ir_samsung_tv_standard"))

        val dev = Device("d2", "Samsung TV", category = DeviceCategory.TV, protocol = ProtocolType.SAMSUNG_TIZEN)
        deviceRepo.saveDevice(dev)
        profileRepo.saveFavoriteAction(FavoriteItem("fav1", "d2", "Mute", RemoteCommand.Mute))
        assertEquals(1, profileRepo.observeFavoriteActions().first().size)

        historyRepo.recordCommand(
            CommandHistoryEntry(
                deviceId = "d2",
                deviceName = "Samsung TV",
                protocol = ProtocolType.SAMSUNG_TIZEN,
                commandName = "Volume Up",
                success = true,
                resultDetail = "Sent"
            )
        )
        assertEquals(1, historyRepo.observeRecentHistory().first().size)

        automationRepo.saveSequence(
            AutomationSequence(
                id = "seq1",
                name = "Movie Night",
                steps = listOf(AutomationStep("s1", "d2", "Samsung TV", RemoteCommand.PowerToggle, 200L))
            )
        )
        assertEquals("Movie Night", automationRepo.getSequenceById("seq1")?.name)
        automationRepo.deleteSequence("seq1")
        assertNull(automationRepo.getSequenceById("seq1"))
    }
}
