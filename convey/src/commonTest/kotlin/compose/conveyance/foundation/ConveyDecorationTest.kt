package compose.conveyance.foundation

import compose.conveyance.ConveyPracticeRegistry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConveyDecorationTest {
    @Test
    fun tellIsOwedUntilTheFirstRealOperation() {
        val registry = ConveyPracticeRegistry()
        assertTrue(conveyActTellDue(registry, "terms"))
        registry.recordOperation("terms")
        assertFalse(conveyActTellDue(registry, "terms"))
    }

    @Test
    fun aSeededKeyHasAlreadyBeenTaught() {
        val registry = ConveyPracticeRegistry()
        registry.seed("terms", 3)
        assertFalse(conveyActTellDue(registry, "terms"))
    }

    @Test
    fun otherKeysStayUntaught() {
        val registry = ConveyPracticeRegistry()
        registry.recordOperation("a")
        assertTrue(conveyActTellDue(registry, "b"))
    }

    @Test
    fun clickRecordsTheOperationAndRunsTheCallerHandler() {
        val registry = ConveyPracticeRegistry()
        var calls = 0
        val click = conveyActClick(registry, "k", { calls++ })
        click()
        click()
        assertEquals(2, calls)
        assertEquals(2, registry.operationCount("k"))
    }

    @Test
    fun handlerSeesTheOperationAlreadyRecorded() {
        val registry = ConveyPracticeRegistry()
        var seen = -1
        conveyActClick(registry, "k", { seen = registry.operationCount("k") })()
        assertEquals(1, seen)
    }
}
