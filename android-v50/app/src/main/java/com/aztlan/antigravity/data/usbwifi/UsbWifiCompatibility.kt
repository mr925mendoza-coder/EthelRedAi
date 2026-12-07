package com.aztlan.antigravity.data.usbwifi

import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import java.net.NetworkInterface

/**
 * USB Wi-Fi adapter discovery and compatibility diagnostics.
 *
 * This intentionally does not install kernel drivers or claim that an adapter is supported
 * merely because its USB ID is recognized. Android must expose a usable network interface
 * for the adapter; Fleet then uses Android's networking stack for connections.
 */
object UsbWifiCompatibility {
    data class Profile(val vendorId: Int, val productId: Int, val chipset: String, val driverFamily: String, val note: String)
    data class AdapterReport(val usbName: String, val vendorId: Int, val productId: Int, val chipsetGuess: String, val driverNote: String, val interfaces: List<String>) {
        fun summary(): String = buildString {
            append(usbName).append(" (VID:PID ").append(vendorId.toString(16).padStart(4, '0'))
            append(':').append(productId.toString(16).padStart(4, '0')).append(") — ").append(chipsetGuess)
            append(". ").append(driverNote)
            if (interfaces.isNotEmpty()) append("; visible network interfaces: ").append(interfaces.joinToString())
            else append("; no external Wi-Fi interface currently visible to Android")
        }
    }

    // USB IDs are hardware-identification hints, not driver compatibility guarantees.
    private val profiles = listOf(
        Profile(0x0bda, 0x8179, "Realtek RTL8188EU/EUS", "8188eu/rtl8xxxu family", "Driver support depends on the phone kernel/build."),
        Profile(0x0bda, 0x0179, "Realtek RTL8188EU variant", "8188eu family", "Driver support depends on the phone kernel/build."),
        Profile(0x0bda, 0xf179, "Realtek RTL8188FU", "8188fu/rtl8xxxu family", "Driver support depends on the phone kernel/build."),
        Profile(0x0bda, 0xb82c, "Realtek RTL8822BU", "8822bu family", "Driver support depends on the phone kernel/build."),
        Profile(0x0bda, 0x8194, "Realtek RTL8192DU", "8192du family", "Driver support depends on the phone kernel/build."),
        Profile(0x0bda, 0x8812, "Realtek RTL8812AU", "8812au family", "Driver support depends on the phone kernel/build."),
        Profile(0x148f, 0x7601, "MediaTek/Ralink MT7601U", "mt7601u family", "Driver support depends on the phone kernel/build."),
        Profile(0x148f, 0x3070, "Ralink RT3070 family", "rt2800usb family", "Driver support depends on the phone kernel/build."),
        Profile(0x148f, 0x5370, "Ralink RT5370 family", "rt2800usb family", "USB IDs can vary by vendor/rebrand."),
        Profile(0x0cf3, 0x9271, "Atheros AR9271", "ath9k_htc family", "Driver support depends on the phone kernel/build."),
    )

    fun listUsbWifiCandidates(context: Context): List<AdapterReport> {
        val usb = context.getSystemService(Context.USB_SERVICE) as UsbManager
        return usb.deviceList.values.mapNotNull { identify(it) }
    }

    fun identify(device: UsbDevice): AdapterReport? {
        val profile = profiles.firstOrNull { it.vendorId == device.vendorId && it.productId == device.productId } ?: return null
        return AdapterReport(device.deviceName, device.vendorId, device.productId, profile.chipset, profile.note, visibleWirelessInterfaces())
    }

    fun knownProfile(vendorId: Int, productId: Int): Profile? = profiles.firstOrNull { it.vendorId == vendorId && it.productId == productId }

    /** Reports interfaces Android has already exposed; does not change routes or disconnect Wi-Fi. */
    fun visibleWirelessInterfaces(): List<String> = try {
        NetworkInterface.getNetworkInterfaces()?.toList()?.filter { iface ->
            val n = iface.name.lowercase()
            (n.startsWith("wlan") || n.startsWith("wifi") || n.startsWith("wl")) && iface.isUp
        }?.map { iface -> "${iface.name} (up)" } ?: emptyList()
    } catch (_: Exception) { emptyList() }

    fun diagnostics(context: Context): String {
        val candidates = listUsbWifiCandidates(context)
        val interfaces = visibleWirelessInterfaces()
        return buildString {
            append("USB Wi-Fi candidates: ").append(if (candidates.isEmpty()) "none recognized" else candidates.joinToString(" | ") { it.summary() })
            append(". Android-visible wireless interfaces: ").append(if (interfaces.isEmpty()) "none detected" else interfaces.joinToString())
            append(". USB ID recognition does not mean a compatible kernel driver is loaded.")
        }
    }
}
