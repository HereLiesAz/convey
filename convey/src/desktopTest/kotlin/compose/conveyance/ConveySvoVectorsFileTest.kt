package compose.conveyance

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** Keeps `svo-vectors.json`, the copy other chunker implementations read, equal to [SVO_VECTORS]. */
class ConveySvoVectorsFileTest {

    // \x22 is the double quote; a JSON string is a quote, then escaped or ordinary characters, then a quote.
    private val string = "\\x22(?:[^\\x22\\\\]|\\\\.)*\\x22"
    private val nullable = "(?:null|$string)"
    private val entry = Regex(
        "\\x22sentence\\x22:\\s*($string),\\s*\\x22subject\\x22:\\s*($nullable),\\s*" +
            "\\x22verb\\x22:\\s*($nullable),\\s*\\x22object\\x22:\\s*($nullable)",
    )

    private fun value(json: String): String? =
        if (json == "null") null else json.substring(1, json.length - 1).replace("\\\"", "\"")

    @Test
    fun jsonFileEqualsTheKotlinVectors() {
        val text = File("src/commonTest/resources/svo-vectors.json").readText()
        val fromFile = entry.findAll(text).map { m ->
            SvoVector(
                value(m.groupValues[1])!!,
                value(m.groupValues[2]),
                value(m.groupValues[3]),
                value(m.groupValues[4]),
            )
        }.toList()
        assertEquals(SVO_VECTORS, fromFile)
    }
}
