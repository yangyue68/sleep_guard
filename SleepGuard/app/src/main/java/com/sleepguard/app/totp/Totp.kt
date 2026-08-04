package com.sleepguard.app.totp

import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** RFC 4648 Base32（无填充，大写） */
object Base32 {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun encode(data: ByteArray): String {
        val sb = StringBuilder()
        var buffer = 0
        var bits = 0
        for (b in data) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                sb.append(ALPHABET[(buffer shr (bits - 5)) and 31])
                bits -= 5
            }
        }
        if (bits > 0) sb.append(ALPHABET[(buffer shl (5 - bits)) and 31])
        return sb.toString()
    }

    fun decode(s0: String): ByteArray {
        val s = s0.uppercase().replace(" ", "").trimEnd('=')
        val out = ArrayList<Byte>()
        var buffer = 0
        var bits = 0
        for (c in s) {
            val v = ALPHABET.indexOf(c)
            if (v < 0) continue
            buffer = (buffer shl 5) or v
            bits += 5
            if (bits >= 8) {
                out.add(((buffer shr (bits - 8)) and 0xFF).toByte())
                bits -= 8
            }
        }
        return out.toByteArray()
    }
}

/** RFC 6238 TOTP：6位数字、30秒步长 */
object Totp {
    const val STEP_SECONDS = 30L
    /** 验证容忍窗口：前后各10个步长 = ±5分钟 */
    const val VERIFY_WINDOW_STEPS = 10

    fun generateSecret(): String {
        val b = ByteArray(20)
        SecureRandom().nextBytes(b)
        return Base32.encode(b)
    }

    fun isValidSecret(s: String): Boolean {
        val clean = s.replace(" ", "").trimEnd('=').uppercase()
        if (clean.length < 16) return false
        if (!clean.all { it in "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567" }) return false
        return Base32.decode(clean).size >= 10
    }

    fun code(secret: String, forTimeMillis: Long = System.currentTimeMillis()): String {
        val counter = (forTimeMillis / 1000) / STEP_SECONDS
        return codeForCounter(Base32.decode(secret), counter)
    }

    private fun codeForCounter(key: ByteArray, counter: Long): String {
        val msg = ByteArray(8)
        for (i in 7 downTo 0) {
            msg[i] = (counter shr (8 * (7 - i))).toByte()
        }
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(key, "HmacSHA1"))
        val hash = mac.doFinal(msg)
        val offset = hash[hash.size - 1].toInt() and 0x0F
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
                ((hash[offset + 1].toInt() and 0xFF) shl 16) or
                ((hash[offset + 2].toInt() and 0xFF) shl 8) or
                (hash[offset + 3].toInt() and 0xFF)
        val otp = binary % 1000000
        return otp.toString().padStart(6, '0')
    }

    fun verify(secret: String, input: String, windowSteps: Int = VERIFY_WINDOW_STEPS): Boolean {
        val clean = input.trim()
        if (clean.length != 6 || clean.any { !it.isDigit() }) return false
        val now = System.currentTimeMillis()
        for (w in -windowSteps..windowSteps) {
            if (code(secret, now + w * STEP_SECONDS * 1000) == clean) return true
        }
        return false
    }

    /** 当前口令剩余秒数 */
    fun remainSeconds(): Int {
        val sec = System.currentTimeMillis() / 1000
        return (STEP_SECONDS - sec % STEP_SECONDS).toInt()
    }

    /** 分组显示绑定码，便于口头转达 */
    fun groupSecret(secret: String): String = secret.chunked(4).joinToString(" ")
}