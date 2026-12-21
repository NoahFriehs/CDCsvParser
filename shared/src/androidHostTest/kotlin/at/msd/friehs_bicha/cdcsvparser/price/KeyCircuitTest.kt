package at.msd.friehs_bicha.cdcsvparser.price

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyCircuitTest {

    @Test
    fun `a rejected key stays closed, a new key reopens`() {
        val circuit = KeyCircuit()
        assertTrue(circuit.isOpen("K"))
        circuit.reject("K")
        assertFalse(circuit.isOpen("K"))
        assertTrue(circuit.isOpen("K2"))
    }

    @Test
    fun `a keyless rejection closes only the keyless calls`() {
        val circuit = KeyCircuit()
        circuit.reject("")
        assertFalse(circuit.isOpen(""))
        assertTrue(circuit.isOpen("K"))
    }

    @Test
    fun `401 and 403 are auth rejections, 429 is not`() {
        assertTrue(KeyCircuit.isAuthRejection(401))
        assertTrue(KeyCircuit.isAuthRejection(403))
        assertFalse(KeyCircuit.isAuthRejection(429))
        assertFalse(KeyCircuit.isAuthRejection(200))
    }
}
