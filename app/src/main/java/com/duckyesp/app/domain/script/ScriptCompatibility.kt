package com.duckyesp.app.domain.script

import com.duckyesp.app.domain.firmware.FirmwareVersion

enum class Severity { BLOCKER, WARNING, INFO }

data class CompatibilityFinding(
    val severity: Severity,
    val title: String,
    val detail: String,
    val line: Int? = null
)

data class CompatibilityReport(val findings: List<CompatibilityFinding>) {
    val blocked: Boolean get() = findings.any { it.severity == Severity.BLOCKER }
    val warnings: Int get() = findings.count { it.severity == Severity.WARNING }
    val isClean: Boolean get() = findings.isEmpty()

    companion object {
        val Empty = CompatibilityReport(emptyList())
    }
}

data class DeviceCapabilities(val firmware: FirmwareVersion, val maxScriptBytes: Long)

object ScriptCompatibility {
    val CONTROL_FLOW_MIN_FIRMWARE = FirmwareVersion(1, 1, 0)

    private const val USAGE_R = 0x15
    private const val USAGE_TAB = 0x2B
    private const val USAGE_DELETE = 0x4C

    fun check(
        parsed: ParsedScript,
        byteCount: Int,
        device: DeviceCapabilities?,
        phoneTarget: Boolean
    ): CompatibilityReport {
        val findings = ArrayList<CompatibilityFinding>()
        val firstAdvanced = parsed.lines.firstOrNull { line ->
            val c = line.command
            line.issue == null && c != null && c.usesExpression
        }
        if (firstAdvanced != null) {
            val needed = CONTROL_FLOW_MIN_FIRMWARE
            if (device == null) {
                findings.add(
                    CompatibilityFinding(
                        Severity.INFO,
                        "Needs firmware $needed or newer",
                        "This script uses variables, IF or WHILE. Connect a device to confirm it supports them.",
                        firstAdvanced.number
                    )
                )
            } else if (device.firmware < needed) {
                findings.add(
                    CompatibilityFinding(
                        Severity.BLOCKER,
                        "Device firmware is too old",
                        "This script uses variables, IF or WHILE, which need firmware $needed or newer. The device runs ${device.firmware}. Update the firmware to run this script.",
                        firstAdvanced.number
                    )
                )
            }
        }
        if (device != null && byteCount > device.maxScriptBytes) {
            findings.add(
                CompatibilityFinding(
                    Severity.BLOCKER,
                    "Script is too large for the device",
                    "The script is $byteCount bytes but the device accepts at most ${device.maxScriptBytes} bytes."
                )
            )
        }
        for (line in parsed.lines) {
            val c = line.command
            if (line.issue != null || c == null) continue
            if (c is ScriptCommand.While && (c.expression.trim() == "TRUE" || c.expression.trim() == "1")) {
                findings.add(
                    CompatibilityFinding(
                        Severity.WARNING,
                        "Loop never ends on its own",
                        "WHILE ${c.expression.trim()} repeats until you stop or abort the script.",
                        line.number
                    )
                )
            }
            if (phoneTarget && c is ScriptCommand.Key && c.hasKey) {
                val gui = c.modifiers and (0x08 or 0x80) != 0
                val ctrl = c.modifiers and (0x01 or 0x10) != 0
                val alt = c.modifiers and (0x04 or 0x40) != 0
                val shortcut = when {
                    gui && c.usage == USAGE_R -> "GUI r"
                    ctrl && alt && c.usage == USAGE_DELETE -> "CTRL ALT DELETE"
                    alt && !ctrl && !gui && c.usage == USAGE_TAB -> "ALT TAB"
                    else -> null
                }
                if (shortcut != null) {
                    findings.add(
                        CompatibilityFinding(
                            Severity.WARNING,
                            "PC shortcut on a phone",
                            "$shortcut has no matching control on a phone and may do nothing.",
                            line.number
                        )
                    )
                }
            }
        }
        return CompatibilityReport(findings)
    }
}
