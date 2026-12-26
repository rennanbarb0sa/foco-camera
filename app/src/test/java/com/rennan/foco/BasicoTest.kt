package com.rennan.foco

import com.rennan.foco.camera.rotuloVelocidade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BasicoTest {
    @Test fun lerTagDeVersao() {
        assertEquals("0.7.0" to 14, lerTag("v0.7.0-build14"))
        assertEquals("1.0.0" to 20, lerTag("1.0.0-build20"))
        assertNull(lerTag("v1.0.0"))
        assertNull(lerTag("qualquer-coisa"))
    }

    @Test fun hexDoSha() {
        assertEquals("00ff10", hex(byteArrayOf(0, -1, 16)))
    }

    @Test fun rotuloDaVelocidade() {
        assertEquals("1/250", rotuloVelocidade(4_000_000L))
        assertEquals("2 s", rotuloVelocidade(2_000_000_000L))
    }
}
