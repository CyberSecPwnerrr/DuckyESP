package com.duckyesp.app.domain.error

import com.duckyesp.app.domain.script.ScriptIssue

sealed class DuckyException(message: String, cause: Throwable? = null) : Exception(message, cause) {

    class BluetoothUnavailable : DuckyException("This device does not support Bluetooth Low Energy.")

    class BluetoothDisabled : DuckyException("Bluetooth is turned off. Turn it on and try again.")

    class PermissionDenied : DuckyException("Bluetooth permission was denied. Grant it to scan for and connect to DuckyESP.")

    class ScanFailed(val code: Int) : DuckyException("Bluetooth scan failed (${scanReason(code)}).")

    class ConnectionFailed(val status: Int) : DuckyException("Could not connect to the device (GATT status $status).")

    class Disconnected(val status: Int? = null) : DuckyException(disconnectMessage(status))

    class Timeout(what: String) : DuckyException("The device did not respond in time ($what).")

    class GattOperation(what: String) : DuckyException("Bluetooth operation failed: $what.")

    class MalformedResponse(detail: String) : DuckyException("Malformed response from firmware: $detail.")

    class DeviceError(val code: Int, val opcode: Int, val detail: Int, val deviceMessage: String) :
        DuckyException(describe(code, deviceMessage, detail))

    class AuthenticationFailed(val attemptsLeft: Int) :
        DuckyException("Wrong PIN. $attemptsLeft attempt${if (attemptsLeft == 1) "" else "s"} left before lockout.")

    class LockedOut(val seconds: Int) : DuckyException("Too many wrong PINs. Try again in $seconds s.")

    class PinRequired(val reason: String) : DuckyException(reason)

    class DeviceProofInvalid : DuckyException("The device could not prove it knows the PIN. Connection refused.")

    class InvalidScript(val issues: List<ScriptIssue>) :
        DuckyException(
            issues.firstOrNull()?.let { "Invalid script, line ${it.line}: ${it.message}" } ?: "Invalid script."
        )

    class TransferFailed(detail: String) : DuckyException("Script transfer failed: $detail.")

    class NotConnected : DuckyException("No DuckyESP device is connected.")

    class InvalidName : DuckyException("Use 1 to 20 letters, digits, spaces, underscores or dashes, without leading or trailing spaces.")

    companion object {
        fun disconnectMessage(status: Int?): String {
            val reason = status?.let { gattReason(it) } ?: return "The device disconnected."
            return "The device disconnected ($reason)."
        }

        fun gattReason(status: Int): String? = when (status) {
            0 -> null
            8 -> "link timed out, signal lost or device out of range"
            19 -> "the device ended the connection"
            22 -> "the phone ended the connection"
            34 -> "Bluetooth link response timed out"
            62 -> "connection could not be established"
            133 -> "Bluetooth stack error 133"
            else -> "Bluetooth status $status"
        }

        fun scanReason(code: Int): String = when (code) {
            1 -> "already started"
            2 -> "app registration failed"
            3 -> "internal error"
            4 -> "feature unsupported"
            5 -> "out of hardware resources"
            6 -> "scanning too frequently"
            else -> "code $code"
        }

        fun describe(code: Int, deviceMessage: String, detail: Int): String {
            val base = when (code) {
                1 -> "The device rejected a malformed packet"
                2 -> "A packet arrived corrupted"
                3 -> "The device does not know that command"
                4 -> "The device requires authentication"
                5 -> "Authentication failed"
                6 -> "The device is locked after too many attempts"
                7 -> "That action is not allowed in the current device state"
                8 -> "No script is loaded on the device"
                9 -> "The script is too large for the device"
                10 -> "Script data arrived out of order"
                11 -> "The script transfer is incomplete"
                12 -> "The script checksum did not match"
                13 -> "The device rejected the script"
                14 -> "The device rejected a setting"
                15 -> "The USB host is not ready"
                16 -> "Script execution failed on the device"
                17 -> "Execution was aborted"
                19 -> "The device is busy"
                else -> "Device error $code"
            }
            return if (deviceMessage.isNotBlank()) "$base ($deviceMessage, detail $detail)." else "$base."
        }
    }
}
