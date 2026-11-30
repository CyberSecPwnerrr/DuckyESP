package com.duckyesp.app.data.ble

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import java.util.UUID

object BleUuids {
    val SERVICE: UUID = UUID.fromString("d5c70001-6b3e-4c0a-9a53-4d7e5e2f0001")
    val RX: UUID = UUID.fromString("d5c70002-6b3e-4c0a-9a53-4d7e5e2f0001")
    val TX: UUID = UUID.fromString("d5c70003-6b3e-4c0a-9a53-4d7e5e2f0001")
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
}

object BlePermissions {
    fun required(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    fun hasAll(context: Context): Boolean = required().all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }
}

data class DiscoveredDevice(
    val address: String,
    val name: String?,
    val rssi: Int,
    val lastSeenMs: Long
) {
    val displayName: String get() = name?.takeIf { it.isNotBlank() } ?: "DuckyESP"

    val signalLevel: Int
        get() = when {
            rssi >= -55 -> 4
            rssi >= -65 -> 3
            rssi >= -75 -> 2
            rssi >= -85 -> 1
            else -> 0
        }
}
