package compose.conveyance

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertTrue

class ConveyLexiconsTest {
    @Test
    fun warmUpLoadsBothLexicons() = runTest {
        ConveyLexicons.warmUp()
        assertTrue(ConveyVerbLexicon.isLoaded)
        assertTrue(ConveyNounLexicon.isLoaded)
        assertTrue(ConveyLexicons.isLoaded)
    }

    @Test
    fun warmUpIsIdempotent() = runTest {
        ConveyLexicons.warmUp()
        ConveyLexicons.warmUp()
        assertTrue(ConveyLexicons.isLoaded)
    }
}
