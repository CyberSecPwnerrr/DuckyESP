package com.duckyesp.app.domain.firmware

data class FirmwareVersion(val major: Int, val minor: Int, val patch: Int) : Comparable<FirmwareVersion> {
    override fun compareTo(other: FirmwareVersion): Int =
        compareValuesBy(this, other, FirmwareVersion::major, FirmwareVersion::minor, FirmwareVersion::patch)

    override fun toString(): String = "$major.$minor.$patch"

    companion object {
        private val pattern = Regex("""(\d{1,4})\.(\d{1,4})(?:\.(\d{1,4}))?""")

        fun parse(text: String): FirmwareVersion? {
            val match = pattern.find(text) ?: return null
            val (major, minor, patch) = match.destructured
            return FirmwareVersion(major.toInt(), minor.toInt(), patch.ifEmpty { "0" }.toInt())
        }
    }
}

data class FirmwareRelease(val version: FirmwareVersion, val tag: String, val name: String, val url: String)

data class FirmwareUpdateState(
    val installed: FirmwareVersion? = null,
    val latest: FirmwareRelease? = null,
    val dismissedVersion: String? = null,
    val checking: Boolean = false,
    val error: String? = null,
    val checkedAt: Long = 0L
) {
    val available: FirmwareRelease?
        get() = latest?.takeIf { installed != null && it.version > installed }

    val showBanner: Boolean
        get() = available?.let { it.version.toString() != dismissedVersion } == true
}
