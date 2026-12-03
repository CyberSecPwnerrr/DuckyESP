package com.duckyesp.app.data.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import com.duckyesp.app.domain.error.DuckyException
import com.duckyesp.app.domain.protocol.ProtocolConstants
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout

@SuppressLint("MissingPermission")
class GattConnection(
    private val context: Context,
    private val device: BluetoothDevice
) {
    private val incomingFlow = MutableSharedFlow<ByteArray>(extraBufferCapacity = 128)
    val incoming: SharedFlow<ByteArray> = incomingFlow

    private val connectedFlow = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = connectedFlow

    @Volatile
    var mtu: Int = DEFAULT_MTU
        private set

    private var gatt: BluetoothGatt? = null
    private var rxCharacteristic: BluetoothGattCharacteristic? = null
    private val writeLock = Mutex()

    @Volatile
    private var pending: CompletableDeferred<Int>? = null

    @Volatile
    private var closedByUs = false

    @Volatile
    var disconnectStatus: Int? = null
        private set

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                connectedFlow.value = true
                pending?.complete(status)
            } else {
                val wasConnected = connectedFlow.value
                if (!closedByUs && wasConnected) disconnectStatus = status
                connectedFlow.value = false
                val error: DuckyException = if (wasConnected || closedByUs) {
                    DuckyException.Disconnected(if (closedByUs) null else status)
                } else {
                    DuckyException.ConnectionFailed(status)
                }
                pending?.completeExceptionally(error)
                try {
                    g.close()
                } catch (_: SecurityException) {
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            pending?.complete(status)
        }

        override fun onMtuChanged(g: BluetoothGatt, newMtu: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) mtu = newMtu
            pending?.complete(status)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            pending?.complete(status)
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            pending?.complete(status)
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (characteristic.uuid == BleUuids.TX) incomingFlow.tryEmit(value.copyOf())
        }

        @Deprecated("Used on Android 12 and below")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && characteristic.uuid == BleUuids.TX) {
                characteristic.value?.let { incomingFlow.tryEmit(it.copyOf()) }
            }
        }
    }

    private suspend fun await(name: String, timeoutMs: Long, deferred: CompletableDeferred<Int>): Int =
        try {
            withTimeout(timeoutMs) { deferred.await() }
        } catch (e: TimeoutCancellationException) {
            throw DuckyException.Timeout(name)
        } finally {
            if (pending === deferred) pending = null
        }

    private suspend fun operation(name: String, timeoutMs: Long, start: () -> Boolean): Int {
        val deferred = CompletableDeferred<Int>()
        pending = deferred
        val started = try {
            start()
        } catch (e: SecurityException) {
            pending = null
            throw DuckyException.PermissionDenied()
        }
        if (!started) {
            pending = null
            throw DuckyException.GattOperation(name)
        }
        return await(name, timeoutMs, deferred)
    }

    suspend fun open() {
        val connectWaiter = CompletableDeferred<Int>()
        pending = connectWaiter
        val started: BluetoothGatt? = try {
            device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
        } catch (e: SecurityException) {
            pending = null
            throw DuckyException.PermissionDenied()
        }
        if (started == null) {
            pending = null
            throw DuckyException.GattOperation("could not start connection")
        }
        val g: BluetoothGatt = started
        gatt = g
        try {
            await("connect", CONNECT_TIMEOUT_MS, connectWaiter)

            val discovery = operation("service discovery", 8000) { g.discoverServices() }
            if (discovery != BluetoothGatt.GATT_SUCCESS) throw DuckyException.GattOperation("service discovery status $discovery")
            val service = g.getService(BleUuids.SERVICE)
                ?: throw DuckyException.GattOperation("DuckyESP service not found on this device")
            rxCharacteristic = service.getCharacteristic(BleUuids.RX)
                ?: throw DuckyException.GattOperation("control characteristic missing")
            val tx = service.getCharacteristic(BleUuids.TX)
                ?: throw DuckyException.GattOperation("notification characteristic missing")

            operation("MTU negotiation", 4000) { g.requestMtu(REQUESTED_MTU) }
            if (mtu < ProtocolConstants.MIN_MTU) {
                throw DuckyException.GattOperation("MTU $mtu is too small, at least ${ProtocolConstants.MIN_MTU} required")
            }
            g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)

            if (!g.setCharacteristicNotification(tx, true)) {
                throw DuckyException.GattOperation("could not enable notifications")
            }
            val cccd = tx.getDescriptor(BleUuids.CCCD)
                ?: throw DuckyException.GattOperation("notification descriptor missing")
            val status = operation("enable notifications", 4000) { writeDescriptor(g, cccd) }
            if (status != BluetoothGatt.GATT_SUCCESS) throw DuckyException.GattOperation("enable notifications status $status")
        } catch (e: Throwable) {
            close()
            throw e
        }
    }

    @Suppress("DEPRECATION")
    private fun writeDescriptor(g: BluetoothGatt, d: BluetoothGattDescriptor): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeDescriptor(d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothStatusCodes.SUCCESS
        } else {
            d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            g.writeDescriptor(d)
        }

    @Suppress("DEPRECATION")
    private fun writeCharacteristic(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeCharacteristic(c, value, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothStatusCodes.SUCCESS
        } else {
            c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            c.value = value
            g.writeCharacteristic(c)
        }

    suspend fun write(bytes: ByteArray) {
        if (!connectedFlow.value) throw DuckyException.Disconnected()
        val g = gatt ?: throw DuckyException.Disconnected()
        val c = rxCharacteristic ?: throw DuckyException.Disconnected()
        writeLock.withLock {
            val status = operation("write", WRITE_TIMEOUT_MS) { writeCharacteristic(g, c, bytes) }
            if (status != BluetoothGatt.GATT_SUCCESS) throw DuckyException.GattOperation("write status $status")
        }
    }

    fun close() {
        closedByUs = true
        val g = gatt
        gatt = null
        connectedFlow.value = false
        pending?.completeExceptionally(DuckyException.Disconnected())
        try {
            g?.disconnect()
            g?.close()
        } catch (_: SecurityException) {
        }
    }

    private companion object {
        const val DEFAULT_MTU = 23
        const val REQUESTED_MTU = 247
        const val CONNECT_TIMEOUT_MS = 15000L
        const val WRITE_TIMEOUT_MS = 3000L
    }
}
