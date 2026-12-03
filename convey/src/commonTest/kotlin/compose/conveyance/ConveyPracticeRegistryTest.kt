package compose.conveyance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConveyPracticeRegistryTest {

    @Test
    fun operationsAreCountedPerKey() {
        val registry = ConveyPracticeRegistry()
        registry.recordOperation("send")
        registry.recordOperation("send")

        assertEquals(2, registry.operationCount("send"))
        assertEquals(0, registry.operationCount("archive"))
    }

    @Test
    fun seedRestoresACountFromYourOwnStorage() {
        val registry = ConveyPracticeRegistry()
        registry.seed("send", 40)
        registry.recordOperation("send")

        assertEquals(41, registry.operationCount("send"))
    }

    @Test
    fun seedRejectsANegativeCount() {
        assertFailsWith<IllegalArgumentException> { ConveyPracticeRegistry().seed("send", -1) }
    }

    @Test
    fun aTellIsTaughtOnlyOnceMarked() {
        val registry = ConveyPracticeRegistry()
        assertFalse(registry.isTaught("send"))

        registry.markTaught("send")

        assertTrue(registry.isTaught("send"))
        assertFalse(registry.isTaught("archive"))
        assertEquals(0, registry.operationCount("send"), "being taught is not an operation")
    }

    @Test
    fun registriesDoNotShareState() {
        val a = ConveyPracticeRegistry()
        val b = ConveyPracticeRegistry()
        a.recordOperation("send")
        a.markTaught("send")

        assertEquals(0, b.operationCount("send"))
        assertFalse(b.isTaught("send"))
    }
}
