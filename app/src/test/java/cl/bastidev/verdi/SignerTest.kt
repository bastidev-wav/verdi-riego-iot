package cl.bastidev.verdi

import cl.bastidev.verdi.data.Nonce
import cl.bastidev.verdi.data.Signer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SignerTest {
    private val key = "cambia-esta-clave-123"

    @Test
    fun firmaDeUnGet() {
        val sig = Signer.sign(key, "GET", "/status", 1700000000000L, "")
        assertEquals("93328f380a146da77c2e7c414c5d4a8f18aee480a3fa19492123c9048309964f", sig)
    }

    @Test
    fun firmaDeUnPostConCuerpo() {
        val sig = Signer.sign(key, "POST", "/pump", 1700000000001L, "{\"segundos\":8}")
        assertEquals("b48809585b7a021e021e63977840998589385302be519e11db7096da6b48808c", sig)
    }

    @Test
    fun cualquierCambioInvalidaLaFirma() {
        val original = Signer.sign(key, "POST", "/pump", 1L, "{\"segundos\":8}")
        assertNotEquals(original, Signer.sign(key, "POST", "/pump", 1L, "{\"segundos\":9}"))
        assertNotEquals(original, Signer.sign(key, "POST", "/pump", 2L, "{\"segundos\":8}"))
        assertNotEquals(original, Signer.sign("otra-clave-123", "POST", "/pump", 1L, "{\"segundos\":8}"))
    }

    @Test
    fun losNoncesSiempreCrecen() {
        var previous = Nonce.next()
        repeat(1000) {
            val next = Nonce.next()
            assertTrue(next > previous)
            previous = next
        }
    }
}
