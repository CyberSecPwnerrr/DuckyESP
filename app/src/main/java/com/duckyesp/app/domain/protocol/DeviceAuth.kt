package com.duckyesp.app.domain.protocol

import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object DeviceAuth {
    private const val ALGORITHM = "HmacSHA256"
    private const val LABEL_CLIENT = 'C'.code
    private const val LABEL_SERVER = 'S'.code
    private const val LABEL_PAD = 'P'.code

    fun isValidPin(pin: String): Boolean = pin.length == 6 && pin.all { it in '0'..'9' }

    private fun mac(key: ByteArray): Mac {
        val m = Mac.getInstance(ALGORITHM)
        m.init(SecretKeySpec(key, ALGORITHM))
        return m
    }

    fun hmacSha256(key: ByteArray, vararg parts: ByteArray): ByteArray {
        val m = mac(key)
        for (p in parts) m.update(p)
        return m.doFinal()
    }

    fun pbkdf2(password: ByteArray, salt: ByteArray, iterations: Int, length: Int): ByteArray {
        require(password.isNotEmpty() && iterations > 0 && length > 0)
        val m = mac(password)
        val out = ByteArray(length)
        var produced = 0
        var block = 1
        while (produced < length) {
            m.update(salt)
            m.update(byteArrayOf((block shr 24).toByte(), (block shr 16).toByte(), (block shr 8).toByte(), block.toByte()))
            var u = m.doFinal()
            val t = u.copyOf()
            for (i in 1 until iterations) {
                u = m.doFinal(u)
                for (j in t.indices) t[j] = (t[j].toInt() xor u[j].toInt()).toByte()
            }
            val take = minOf(t.size, length - produced)
            System.arraycopy(t, 0, out, produced, take)
            produced += take
            block++
        }
        return out
    }

    fun deriveKey(pin: String, salt: ByteArray): ByteArray =
        pbkdf2(pin.toByteArray(Charsets.UTF_8), salt, ProtocolConstants.PIN_ITERATIONS, ProtocolConstants.KEY_BYTES)

    fun clientMac(key: ByteArray, serverNonce: ByteArray, clientNonce: ByteArray): ByteArray =
        hmacSha256(key, byteArrayOf(LABEL_CLIENT.toByte()), serverNonce, clientNonce)

    fun deviceProof(key: ByteArray, clientNonce: ByteArray, serverNonce: ByteArray): ByteArray =
        hmacSha256(key, byteArrayOf(LABEL_SERVER.toByte()), clientNonce, serverNonce)

    fun sessionPad(key: ByteArray, serverNonce: ByteArray, clientNonce: ByteArray): ByteArray =
        hmacSha256(key, byteArrayOf(LABEL_PAD.toByte()), serverNonce, clientNonce)

    fun verifyProof(expected: ByteArray, actual: ByteArray): Boolean = MessageDigest.isEqual(expected, actual)

    fun xor(a: ByteArray, b: ByteArray): ByteArray {
        require(a.size == b.size)
        return ByteArray(a.size) { (a[it].toInt() xor b[it].toInt()).toByte() }
    }
}
