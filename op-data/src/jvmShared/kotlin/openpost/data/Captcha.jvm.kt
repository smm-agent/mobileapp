package openpost.data

import java.math.BigInteger
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal actual suspend fun solveCaptcha(task: ByteArray): String = withContext(Dispatchers.Default) {
    var at = 0
    fun int(from: Int): Int = (0..3).fold(0) { acc, i -> (acc shl 8) or (task[from + i].toInt() and 0xff) }
    fun number(): BigInteger {
        val length = int(at)
        val bytes = task.copyOfRange(at + 4, at + 4 + length)
        at += 4 + length
        return BigInteger(1, bytes)
    }
    val n = number()
    val a = number()
    val t = number()
    val ck = number()
    val sealed = task.copyOfRange(at, task.size)

    // t squarings: a^(2^t) mod n.
    val b = a.modPow(BigInteger.ONE.shiftLeft(t.intValueExact()), n)
    val key = ck.subtract(b).toByteArray().dropWhile { it == 0.toByte() }.toByteArray()

    require(sealed[0] == 1.toByte()) { "unsupported captcha version" }
    val salt = sealed.copyOfRange(1, 33)
    val rounds = (33..36).fold(0) { acc, i -> (acc shl 8) or (sealed[i].toInt() and 0xff) }
    val iv = sealed.copyOfRange(37, 53)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(pbkdf2(key, salt, rounds), "AES"), GCMParameterSpec(128, iv))
    cipher.doFinal(sealed, 53, sealed.size - 53).decodeToString()
}

/** PBKDF2-HMAC-SHA256 over raw key bytes (the platform's factory takes characters), one 32-byte block. */
private fun pbkdf2(password: ByteArray, salt: ByteArray, rounds: Int): ByteArray {
    val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(password, "HmacSHA256")) }
    var u = mac.doFinal(salt + byteArrayOf(0, 0, 0, 1))
    val out = u.copyOf()
    repeat(rounds - 1) {
        u = mac.doFinal(u)
        for (i in out.indices) out[i] = (out[i].toInt() xor u[i].toInt()).toByte()
    }
    return out
}
