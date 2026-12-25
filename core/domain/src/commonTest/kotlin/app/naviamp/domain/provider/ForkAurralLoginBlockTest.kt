package app.naviamp.domain.provider

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ForkAurralLoginBlockTest {
    @Test fun serverWaitCountsDownAndDisablesConnect() {
        val block = ForkAurralLoginBlock.parse(ForkAurralLoginBlock(840_000, true).statusKey)!!
        assertEquals("Demasiados intentos. Podrás volver a probar en 14 min", block.message(0))
        assertEquals("Demasiados intentos. Podrás volver a probar en 30 s", block.message(810_000))
        assertTrue(block.disablesConnect(0))
        assertFalse(block.disablesConnect(840_000))
        assertEquals("Ya puedes volver a probar", block.message(840_000))
    }

    @Test fun proxyBrakeAsksForAMinute() {
        val block = ForkAurralLoginBlock(60_000, false)
        assertEquals("Demasiados intentos seguidos. Espera un minuto", block.message(0))
        assertFalse(block.disablesConnect(0))
    }

    @Test fun otherStatusesAreNotABlock() {
        assertNull(ForkAurralLoginBlock.parse("connection_save_failed"))
        assertNull(ForkAurralLoginBlock.parse(null))
    }
}
