package com.duckyesp.app.data.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.ParcelUuid
import android.os.SystemClock
import com.duckyesp.app.domain.error.DuckyException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class BleScanner(context: Context) {
    private val appContext = context.applicationContext

    private val adapter: BluetoothAdapter?
        get() = appContext.getSystemService(BluetoothManager::class.java)?.adapter

    fun isSupported(): Boolean =
        appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE) && adapter != null

    fun isEnabled(): Boolean = adapter?.isEnabled == true

    fun remoteDevice(address: String): BluetoothDevice {
        val a = adapter ?: throw DuckyException.BluetoothUnavailable()
        if (!BluetoothAdapter.checkBluetoothAddress(address)) {
            throw DuckyException.GattOperation("invalid device address")
        }
        return a.getRemoteDevice(address)
    }

    @SuppressLint("MissingPermission")
    fun scan(): Flow<DiscoveredDevice> = callbackFlow {
        if (!isSupported()) {
            close(DuckyException.BluetoothUnavailable())
            awaitClose { }
            return@callbackFlow
        }
        if (!isEnabled()) {
            close(DuckyException.BluetoothDisabled())
            awaitClose { }
            return@callbackFlow
        }
        val scanner = adapter?.bluetoothLeScanner
        if (scanner == null) {
            close(DuckyException.BluetoothDisabled())
            awaitClose { }
            return@callbackFlow
        }
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                trySend(result.toDiscovered())
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                results.forEach { trySend(it.toDiscovered()) }
            }

            override fun onScanFailed(errorCode: Int) {
                close(DuckyException.ScanFailed(errorCode))
            }
        }
        val filters = listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(BleUuids.SERVICE)).build())
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        try {
            scanner.startScan(filters, settings, callback)
        } catch (e: SecurityException) {
            close(DuckyException.PermissionDenied())
        } catch (e: IllegalStateException) {
            close(DuckyException.BluetoothDisabled())
        }
        awaitClose {
            try {
                scanner.stopScan(callback)
            } catch (_: SecurityException) {
            } catch (_: IllegalStateException) {
            }
        }
    }

    private fun ScanResult.toDiscovered(): DiscoveredDevice = DiscoveredDevice(
        address = device.address,
        name = scanRecord?.deviceName,
        rssi = rssi,
        lastSeenMs = SystemClock.elapsedRealtime()
    )
}
