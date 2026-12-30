package com.remote360.app.data.local.db

import com.remote360.app.domain.model.DeviceCategory
import com.remote360.app.domain.model.IrEncodingProtocol
import com.remote360.app.domain.model.IrProfile
import com.remote360.app.domain.model.IrSignal

/**
 * Curated manufacturer-specific IR profile catalog using standard documented codesets.
 * Compatibility varies by model year and region — verify against real hardware.
 */
object DefaultIrProfiles {

    val all: List<IrProfile> = listOf(
        IrProfile(
            id = "ir_samsung_tv_standard",
            manufacturer = "Samsung",
            modelSeries = "Smart / LED TV (BN59 Series)",
            category = DeviceCategory.TV,
            protocol = IrEncodingProtocol.SAMSUNG32,
            frequencyHz = 38000,
            notes = "Standard Samsung 32-bit IR codes (address 0x0707). Compatible with most Samsung LED/QLED TVs.",
            signals = listOf(
                IrSignal("POWER", "Power", IrEncodingProtocol.SAMSUNG32, 38000, 0x0707, 0x02),
                IrSignal("VOL_UP", "Volume +", IrEncodingProtocol.SAMSUNG32, 38000, 0x0707, 0x07),
                IrSignal("VOL_DOWN", "Volume -", IrEncodingProtocol.SAMSUNG32, 38000, 0x0707, 0x0B),
                IrSignal("MUTE", "Mute", IrEncodingProtocol.SAMSUNG32, 38000, 0x0707, 0x0F),
                IrSignal("CH_UP", "Channel +", IrEncodingProtocol.SAMSUNG32, 38000, 0x0707, 0x12),
                IrSignal("CH_DOWN", "Channel -", IrEncodingProtocol.SAMSUNG32, 38000, 0x0707, 0x10),
                IrSignal("SOURCE", "Source", IrEncodingProtocol.SAMSUNG32, 38000, 0x0707, 0x01),
                IrSignal("HOME", "Smart Hub", IrEncodingProtocol.SAMSUNG32, 38000, 0x0707, 0x79),
                IrSignal("MENU", "Menu", IrEncodingProtocol.SAMSUNG32, 38000, 0x0707, 0x1A),
                IrSignal("UP", "Up", IrEncodingProtocol.SAMSUNG32, 38000, 0x0707, 0x60),
                IrSignal("DOWN", "Down", IrEncodingProtocol.SAMSUNG32, 38000, 0x0707, 0x61),
                IrSignal("LEFT", "Left", IrEncodingProtocol.SAMSUNG32, 38000, 0x0707, 0x65),
                IrSignal("RIGHT", "Right", IrEncodingProtocol.SAMSUNG32, 38000, 0x0707, 0x62),
                IrSignal("OK", "Enter / OK", IrEncodingProtocol.SAMSUNG32, 38000, 0x0707, 0x68),
                IrSignal("BACK", "Return", IrEncodingProtocol.SAMSUNG32, 38000, 0x0707, 0x58),
                IrSignal("PLAY", "Play", IrEncodingProtocol.SAMSUNG32, 38000, 0x0707, 0x47),
                IrSignal("PAUSE", "Pause", IrEncodingProtocol.SAMSUNG32, 38000, 0x0707, 0x4A),
                IrSignal("STOP", "Stop", IrEncodingProtocol.SAMSUNG32, 38000, 0x0707, 0x46)
            )
        ),
        IrProfile(
            id = "ir_lg_tv_nec",
            manufacturer = "LG",
            modelSeries = "LED / OLED / webOS TV",
            category = DeviceCategory.TV,
            protocol = IrEncodingProtocol.NEC,
            frequencyHz = 38000,
            notes = "Standard LG NEC 32-bit IR codes (address 0x04). Works on most LG TVs with IR receiver.",
            signals = listOf(
                IrSignal("POWER", "Power", IrEncodingProtocol.NEC, 38000, 0x04, 0x08),
                IrSignal("VOL_UP", "Volume +", IrEncodingProtocol.NEC, 38000, 0x04, 0x02),
                IrSignal("VOL_DOWN", "Volume -", IrEncodingProtocol.NEC, 38000, 0x04, 0x03),
                IrSignal("MUTE", "Mute", IrEncodingProtocol.NEC, 38000, 0x04, 0x09),
                IrSignal("CH_UP", "Channel +", IrEncodingProtocol.NEC, 38000, 0x04, 0x00),
                IrSignal("CH_DOWN", "Channel -", IrEncodingProtocol.NEC, 38000, 0x04, 0x01),
                IrSignal("SOURCE", "Input", IrEncodingProtocol.NEC, 38000, 0x04, 0x0B),
                IrSignal("HOME", "Home", IrEncodingProtocol.NEC, 38000, 0x04, 0x7C),
                IrSignal("MENU", "Settings", IrEncodingProtocol.NEC, 38000, 0x04, 0x43),
                IrSignal("UP", "Up", IrEncodingProtocol.NEC, 38000, 0x04, 0x40),
                IrSignal("DOWN", "Down", IrEncodingProtocol.NEC, 38000, 0x04, 0x41),
                IrSignal("LEFT", "Left", IrEncodingProtocol.NEC, 38000, 0x04, 0x07),
                IrSignal("RIGHT", "Right", IrEncodingProtocol.NEC, 38000, 0x04, 0x06),
                IrSignal("OK", "OK", IrEncodingProtocol.NEC, 38000, 0x04, 0x44),
                IrSignal("BACK", "Back", IrEncodingProtocol.NEC, 38000, 0x04, 0x28),
                IrSignal("PLAY", "Play", IrEncodingProtocol.NEC, 38000, 0x04, 0xB0),
                IrSignal("PAUSE", "Pause", IrEncodingProtocol.NEC, 38000, 0x04, 0xBA),
                IrSignal("STOP", "Stop", IrEncodingProtocol.NEC, 38000, 0x04, 0xB1)
            )
        ),
        IrProfile(
            id = "ir_sony_bravia_sirc12",
            manufacturer = "Sony",
            modelSeries = "Bravia TV (SIRC 12-bit)",
            category = DeviceCategory.TV,
            protocol = IrEncodingProtocol.SONY_SIRC_12,
            frequencyHz = 40000,
            notes = "Standard Sony SIRC 12-bit at 40 kHz (device address 0x01). Verify navigation keys on newer Google TV sets.",
            signals = listOf(
                IrSignal("POWER", "Power", IrEncodingProtocol.SONY_SIRC_12, 40000, 0x01, 0x15),
                IrSignal("VOL_UP", "Volume +", IrEncodingProtocol.SONY_SIRC_12, 40000, 0x01, 0x12),
                IrSignal("VOL_DOWN", "Volume -", IrEncodingProtocol.SONY_SIRC_12, 40000, 0x01, 0x13),
                IrSignal("MUTE", "Mute", IrEncodingProtocol.SONY_SIRC_12, 40000, 0x01, 0x14),
                IrSignal("CH_UP", "Channel +", IrEncodingProtocol.SONY_SIRC_12, 40000, 0x01, 0x10),
                IrSignal("CH_DOWN", "Channel -", IrEncodingProtocol.SONY_SIRC_12, 40000, 0x01, 0x11),
                IrSignal("SOURCE", "Input", IrEncodingProtocol.SONY_SIRC_12, 40000, 0x01, 0x25),
                IrSignal("HOME", "Menu/Home", IrEncodingProtocol.SONY_SIRC_12, 40000, 0x01, 0x60),
                IrSignal("UP", "Up", IrEncodingProtocol.SONY_SIRC_12, 40000, 0x01, 0x74),
                IrSignal("DOWN", "Down", IrEncodingProtocol.SONY_SIRC_12, 40000, 0x01, 0x75),
                IrSignal("LEFT", "Left", IrEncodingProtocol.SONY_SIRC_12, 40000, 0x01, 0x34),
                IrSignal("RIGHT", "Right", IrEncodingProtocol.SONY_SIRC_12, 40000, 0x01, 0x33),
                IrSignal("OK", "OK", IrEncodingProtocol.SONY_SIRC_12, 40000, 0x01, 0x65),
                IrSignal("BACK", "Back", IrEncodingProtocol.SONY_SIRC_12, 40000, 0x01, 0x23)
            )
        ),
        IrProfile(
            id = "ir_oneplus_tv_nec",
            manufacturer = "OnePlus",
            modelSeries = "U / Y / Q Series (IR Fallback)",
            category = DeviceCategory.ONEPLUS_TV,
            protocol = IrEncodingProtocol.NEC,
            frequencyHz = 38000,
            notes = "IR fallback profile for OnePlus TVs with IR receiver. Prefer Android TV Remote v2 over Wi-Fi for full features.",
            signals = listOf(
                IrSignal("POWER", "Power", IrEncodingProtocol.NEC, 38000, 0x00, 0x08),
                IrSignal("VOL_UP", "Volume +", IrEncodingProtocol.NEC, 38000, 0x00, 0x02),
                IrSignal("VOL_DOWN", "Volume -", IrEncodingProtocol.NEC, 38000, 0x00, 0x03),
                IrSignal("MUTE", "Mute", IrEncodingProtocol.NEC, 38000, 0x00, 0x09),
                IrSignal("UP", "Up", IrEncodingProtocol.NEC, 38000, 0x00, 0x40),
                IrSignal("DOWN", "Down", IrEncodingProtocol.NEC, 38000, 0x00, 0x41),
                IrSignal("LEFT", "Left", IrEncodingProtocol.NEC, 38000, 0x00, 0x07),
                IrSignal("RIGHT", "Right", IrEncodingProtocol.NEC, 38000, 0x00, 0x06),
                IrSignal("OK", "OK", IrEncodingProtocol.NEC, 38000, 0x00, 0x44),
                IrSignal("HOME", "Home", IrEncodingProtocol.NEC, 38000, 0x00, 0x10),
                IrSignal("BACK", "Back", IrEncodingProtocol.NEC, 38000, 0x00, 0x11)
            )
        ),
        IrProfile(
            id = "ir_daikin_ac_generic",
            manufacturer = "Daikin",
            modelSeries = "Split AC (ARC Series Profile)",
            category = DeviceCategory.AC,
            protocol = IrEncodingProtocol.NEC,
            frequencyHz = 38000,
            notes = "Baseline AC profile. Many split ACs transmit full state frames; verify exact model series against real hardware.",
            signals = listOf(
                IrSignal("POWER", "Power Toggle", IrEncodingProtocol.NEC, 38000, 0x16, 0x01),
                IrSignal("TEMP_UP", "Temp +", IrEncodingProtocol.NEC, 38000, 0x16, 0x02),
                IrSignal("TEMP_DOWN", "Temp -", IrEncodingProtocol.NEC, 38000, 0x16, 0x03),
                IrSignal("MODE", "Mode", IrEncodingProtocol.NEC, 38000, 0x16, 0x04),
                IrSignal("FAN", "Fan Speed", IrEncodingProtocol.NEC, 38000, 0x16, 0x05),
                IrSignal("SWING", "Swing", IrEncodingProtocol.NEC, 38000, 0x16, 0x06)
            )
        ),
        IrProfile(
            id = "ir_lg_ac_generic",
            manufacturer = "LG",
            modelSeries = "Dual Inverter AC",
            category = DeviceCategory.AC,
            protocol = IrEncodingProtocol.NEC,
            frequencyHz = 38000,
            notes = "LG AC profile. IR transmission is one-way and does not confirm room temperature or AC state.",
            signals = listOf(
                IrSignal("POWER", "Power Toggle", IrEncodingProtocol.NEC, 38000, 0x88, 0x00),
                IrSignal("TEMP_UP", "Temp +", IrEncodingProtocol.NEC, 38000, 0x88, 0x01),
                IrSignal("TEMP_DOWN", "Temp -", IrEncodingProtocol.NEC, 38000, 0x88, 0x02),
                IrSignal("MODE", "Mode", IrEncodingProtocol.NEC, 38000, 0x88, 0x03),
                IrSignal("FAN", "Fan Speed", IrEncodingProtocol.NEC, 38000, 0x88, 0x04),
                IrSignal("SWING", "Swing", IrEncodingProtocol.NEC, 38000, 0x88, 0x05)
            )
        ),
        IrProfile(
            id = "ir_voltas_ac_generic",
            manufacturer = "Voltas / Tata",
            modelSeries = "Split AC (Standard Series)",
            category = DeviceCategory.AC,
            protocol = IrEncodingProtocol.NEC,
            frequencyHz = 38000,
            notes = "Common Indian split AC profile; verify specific model codeset if unresponsive.",
            signals = listOf(
                IrSignal("POWER", "Power Toggle", IrEncodingProtocol.NEC, 38000, 0x45, 0x01),
                IrSignal("TEMP_UP", "Temp +", IrEncodingProtocol.NEC, 38000, 0x45, 0x02),
                IrSignal("TEMP_DOWN", "Temp -", IrEncodingProtocol.NEC, 38000, 0x45, 0x03),
                IrSignal("MODE", "Mode", IrEncodingProtocol.NEC, 38000, 0x45, 0x04),
                IrSignal("FAN", "Fan Speed", IrEncodingProtocol.NEC, 38000, 0x45, 0x05),
                IrSignal("SWING", "Swing", IrEncodingProtocol.NEC, 38000, 0x45, 0x06)
            )
        ),
        IrProfile(
            id = "ir_epson_projector",
            manufacturer = "Epson",
            modelSeries = "Home Cinema / PowerLite Projector",
            category = DeviceCategory.PROJECTOR,
            protocol = IrEncodingProtocol.NEC,
            frequencyHz = 38000,
            notes = "Standard Epson NEC extended address 0x8355 projector profile.",
            signals = listOf(
                IrSignal("POWER", "Power", IrEncodingProtocol.NEC, 38000, 0x83, 0x90),
                IrSignal("SOURCE", "Source Search", IrEncodingProtocol.NEC, 38000, 0x83, 0x96),
                IrSignal("MENU", "Menu", IrEncodingProtocol.NEC, 38000, 0x83, 0x91),
                IrSignal("UP", "Up", IrEncodingProtocol.NEC, 38000, 0x83, 0x98),
                IrSignal("DOWN", "Down", IrEncodingProtocol.NEC, 38000, 0x83, 0x99),
                IrSignal("LEFT", "Left", IrEncodingProtocol.NEC, 38000, 0x83, 0x9A),
                IrSignal("RIGHT", "Right", IrEncodingProtocol.NEC, 38000, 0x83, 0x9B),
                IrSignal("OK", "Enter", IrEncodingProtocol.NEC, 38000, 0x83, 0x9C),
                IrSignal("BACK", "Esc", IrEncodingProtocol.NEC, 38000, 0x83, 0x9D),
                IrSignal("VOL_UP", "Volume +", IrEncodingProtocol.NEC, 38000, 0x83, 0xC8),
                IrSignal("VOL_DOWN", "Volume -", IrEncodingProtocol.NEC, 38000, 0x83, 0xC9),
                IrSignal("MUTE", "A/V Mute", IrEncodingProtocol.NEC, 38000, 0x83, 0x92)
            )
        ),
        IrProfile(
            id = "ir_stb_tataplay_generic",
            manufacturer = "Tata Play / DTH",
            modelSeries = "HD Set-Top Box (NEC Profile)",
            category = DeviceCategory.SET_TOP_BOX,
            protocol = IrEncodingProtocol.NEC,
            frequencyHz = 38000,
            notes = "Baseline NEC set-top box codes. Older RC6 boxes require switching to RC6 profile.",
            signals = listOf(
                IrSignal("POWER", "Power", IrEncodingProtocol.NEC, 38000, 0x01, 0x0C),
                IrSignal("CH_UP", "Channel +", IrEncodingProtocol.NEC, 38000, 0x01, 0x20),
                IrSignal("CH_DOWN", "Channel -", IrEncodingProtocol.NEC, 38000, 0x01, 0x21),
                IrSignal("VOL_UP", "Volume +", IrEncodingProtocol.NEC, 38000, 0x01, 0x10),
                IrSignal("VOL_DOWN", "Volume -", IrEncodingProtocol.NEC, 38000, 0x01, 0x11),
                IrSignal("MUTE", "Mute", IrEncodingProtocol.NEC, 38000, 0x01, 0x0D),
                IrSignal("OK", "Select", IrEncodingProtocol.NEC, 38000, 0x01, 0x5C),
                IrSignal("BACK", "Back", IrEncodingProtocol.NEC, 38000, 0x01, 0x58),
                IrSignal("HOME", "Guide/Home", IrEncodingProtocol.NEC, 38000, 0x01, 0x54)
            )
        ),
        IrProfile(
            id = "ir_soundbar_samsung_generic",
            manufacturer = "Samsung",
            modelSeries = "HW Soundbar Series",
            category = DeviceCategory.SOUNDBAR,
            protocol = IrEncodingProtocol.SAMSUNG32,
            frequencyHz = 38000,
            notes = "Samsung soundbar NEC/Samsung32 codeset.",
            signals = listOf(
                IrSignal("POWER", "Power", IrEncodingProtocol.SAMSUNG32, 38000, 0x0707, 0x02),
                IrSignal("VOL_UP", "Volume +", IrEncodingProtocol.SAMSUNG32, 38000, 0x0707, 0x07),
                IrSignal("VOL_DOWN", "Volume -", IrEncodingProtocol.SAMSUNG32, 38000, 0x0707, 0x0B),
                IrSignal("MUTE", "Mute", IrEncodingProtocol.SAMSUNG32, 38000, 0x0707, 0x0F),
                IrSignal("SOURCE", "Source", IrEncodingProtocol.SAMSUNG32, 38000, 0x0707, 0x01),
                IrSignal("PLAY", "Play/Pause", IrEncodingProtocol.SAMSUNG32, 38000, 0x0707, 0x47)
            )
        )
    )
}
