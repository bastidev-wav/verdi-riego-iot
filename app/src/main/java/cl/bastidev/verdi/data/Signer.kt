package cl.bastidev.verdi.data

import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object Signer {
    fun sign(key: String, method: String, path: String, nonce: Long, body: String): String {
        val canonical = "$method\n$path\n$nonce\n$body"
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val bytes = mac.doFinal(canonical.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}

object Nonce {
    private val last = AtomicLong(0)

    fun next(): Long {
        while (true) {
            val prev = last.get()
            val candidate = maxOf(prev + 1, System.currentTimeMillis())
            if (last.compareAndSet(prev, candidate)) return candidate
        }
    }
}
