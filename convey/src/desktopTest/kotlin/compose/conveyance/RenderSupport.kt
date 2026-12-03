package compose.conveyance

import androidx.compose.ui.ImageComposeScene
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

/** Pixel helpers for the render tests: ink is anything that differs visibly from the flat background. */
internal object Pixels {
    private const val THRESHOLD = 48

    fun isInk(argb: Int, background: Int): Boolean {
        fun ch(v: Int, shift: Int) = (v shr shift) and 0xFF
        return kotlin.math.abs(ch(argb, 16) - ch(background, 16)) > THRESHOLD ||
            kotlin.math.abs(ch(argb, 8) - ch(background, 8)) > THRESHOLD ||
            kotlin.math.abs(ch(argb, 0) - ch(background, 0)) > THRESHOLD
    }

    fun inkCount(image: BufferedImage, background: Int): Int {
        var n = 0
        for (y in 0 until image.height) for (x in 0 until image.width) if (isInk(image.getRGB(x, y), background)) n++
        return n
    }

    /** Smallest box containing all ink, or null for a blank image. Right/bottom are exclusive. */
    fun inkBounds(image: BufferedImage, background: Int, rows: IntRange = 0 until image.height): InkBox? {
        var minX = Int.MAX_VALUE; var minY = Int.MAX_VALUE; var maxX = -1; var maxY = -1
        for (y in rows) for (x in 0 until image.width) {
            if (isInk(image.getRGB(x, y), background)) {
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
        }
        return if (maxX < 0) null else InkBox(minX, minY, maxX + 1, maxY + 1)
    }

    /** Runs of rows that contain ink, merging gaps up to [mergeGap] rows (an i-dot is not a new line). */
    fun rowGroups(image: BufferedImage, background: Int, mergeGap: Int = 3): List<IntRange> {
        val groups = mutableListOf<IntRange>()
        var start = -1
        var lastInk = -1
        for (y in 0 until image.height) {
            val has = (0 until image.width).any { isInk(image.getRGB(it, y), background) }
            if (has) {
                if (start < 0) start = y else if (y - lastInk > mergeGap + 1) {
                    groups += start..lastInk
                    start = y
                }
                lastInk = y
            }
        }
        if (start >= 0) groups += start..lastInk
        return groups
    }

    fun identical(a: BufferedImage, b: BufferedImage): Boolean {
        if (a.width != b.width || a.height != b.height) return false
        for (y in 0 until a.height) for (x in 0 until a.width) if (a.getRGB(x, y) != b.getRGB(x, y)) return false
        return true
    }
}

internal data class InkBox(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
}

internal fun ImageComposeScene.frame(nanos: Long): BufferedImage =
    ImageIO.read(render(nanos).encodeToData()!!.bytes.inputStream())

/**
 * Renders until two consecutive frames are pixel-identical (fonts and lexicons load off the
 * composition thread, so the first frames are not the final ones), sleeping briefly between
 * frames. Returns the settled frame. For static content only: an animation never settles.
 */
internal fun ImageComposeScene.settled(startNanos: Long = 0L, maxFrames: Int = 120): BufferedImage {
    var nanos = startNanos
    var previous: BufferedImage? = null
    var stableRuns = 0
    repeat(maxFrames) {
        nanos += 16_000_000L
        val image = frame(nanos)
        val last = previous
        if (last != null && Pixels.identical(last, image)) {
            stableRuns++
            if (stableRuns >= 5) return image
        } else {
            stableRuns = 0
        }
        previous = image
        Thread.sleep(20)
    }
    return previous!!
}
