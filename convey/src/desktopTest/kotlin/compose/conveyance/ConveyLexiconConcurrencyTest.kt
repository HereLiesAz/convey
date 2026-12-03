package compose.conveyance

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The lexicons parse lazily and `warmUp()` runs on a background dispatcher while composition may
 * classify from the main thread. The parse is a synchronized `lazy`, so every thread must see the
 * same, fully built data. A race on first use cannot be forced from inside a JVM that may already
 * have parsed (other tests share it), so this checks the observable guarantee: many threads
 * hitting the lexicons at once all get complete, identical answers and none throws.
 */
class ConveyLexiconConcurrencyTest {

    @Test
    fun manyThreadsClassifyConcurrentlyAndAgree() {
        val threads = 12
        val pool = Executors.newFixedThreadPool(threads)
        val start = CountDownLatch(1)
        try {
            val results = (0 until threads).map { i ->
                pool.submit<List<Any?>> {
                    start.await()
                    if (i % 3 == 0) {
                        ConveyVerbLexicon.warmUp()
                        ConveyNounLexicon.warmUp()
                    }
                    listOf(
                        ConveyVerbLexicon.classify("hunts", "The cheetah hunts the gazelle"),
                        ConveyVerbLexicon.classify("ran."),
                        ConveyNounLexicon.classify("gazelle"),
                        ConveyNounLexicon.classify("water")?.countability,
                    )
                }
            }
            start.countDown()
            val answers = results.map { it.get(60, TimeUnit.SECONDS) }
            val expected = listOf(
                ConveyVerbClass.Competition,
                ConveyVerbClass.MannerAgent,
                ConveyNounLexicon.classify("gazelle"),
                ConveyNounCountability.Mass,
            )
            answers.forEach { assertEquals(expected, it) }
            assertTrue(ConveyLexicons.isLoaded)
        } finally {
            pool.shutdownNow()
        }
    }
}
