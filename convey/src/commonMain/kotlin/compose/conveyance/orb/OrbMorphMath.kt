package compose.conveyance.orb

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * The geometry of the orb's icon morph, kept free of Compose so it can be tested as arithmetic.
 *
 * An icon is its silhouette: a square grid of coverage values. Each silhouette becomes a signed distance
 * field (negative inside); a morph is a blend of two fields, cut at whatever level keeps the covered area
 * in step between the two. Keeping the area is what makes it read as liquid: a plain blend of two thin,
 * non-overlapping strokes vanishes halfway, where a fixed amount of ink has to go somewhere.
 */

private const val FAR = 1e12

private const val NUDGE = 0.02f

private const val TIE = 1e-4f

/** Squared distance from each cell to the nearest cell where [source] is true (Felzenszwalb and Huttenlocher). */
private fun squaredDistance(n: Int, source: (Int) -> Boolean): DoubleArray {
    val grid = DoubleArray(n * n) { if (source(it)) 0.0 else FAR }
    val f = DoubleArray(n)
    val v = IntArray(n)
    val z = DoubleArray(n + 1)

    fun line(start: Int, stride: Int) {
        for (q in 0 until n) f[q] = grid[start + q * stride]
        var k = 0
        v[0] = 0
        z[0] = -FAR * n
        z[1] = FAR * n
        for (q in 1 until n) {
            var s: Double
            while (true) {
                val p = v[k]
                s = ((f[q] + q.toDouble() * q) - (f[p] + p.toDouble() * p)) / (2.0 * (q - p))
                if (s > z[k]) break
                k--
            }
            k++
            v[k] = q
            z[k] = s
            z[k + 1] = FAR * n
        }
        k = 0
        for (q in 0 until n) {
            while (z[k + 1] < q) k++
            val d = (q - v[k]).toDouble()
            grid[start + q * stride] = d * d + f[v[k]]
        }
    }
    for (x in 0 until n) line(x, n)
    for (y in 0 until n) line(y * n, 1)
    return grid
}

/** The signed distance field of an [n] by [n] coverage grid: negative inside, in cells. */
internal fun signedDistance(coverage: FloatArray, n: Int): FloatArray {
    val inside = BooleanArray(coverage.size) { coverage[it] >= 0.5f }
    val toInside = squaredDistance(n) { inside[it] }
    val toOutside = squaredDistance(n) { !inside[it] }
    val limit = n.toDouble()
    return FloatArray(coverage.size) { i ->
        val c = coverage[i]
        // An antialiased cell says where the edge is more finely than the grid does.
        if (c > 0f && c < 1f) 0.5f - c
        else if (inside[i]) -(sqrt(toOutside[i]).coerceAtMost(limit) - 0.5).toFloat()
        else (sqrt(toInside[i]).coerceAtMost(limit) - 0.5).toFloat()
    }
}

/** How many cells of [field] are covered. */
internal fun coveredArea(field: FloatArray): Int = field.count { it < 0f }

/** The middle of the covered cells of an [n] by [n] [field], or of the grid when nothing is covered. */
private fun centre(field: FloatArray, n: Int): Pair<Float, Float> {
    var x = 0f
    var y = 0f
    var count = 0
    for (i in field.indices) if (field[i] < 0f) {
        x += i % n
        y += i / n
        count++
    }
    return if (count == 0) (n - 1) / 2f to (n - 1) / 2f else x / count to y / count
}

/** [field] read between its cells at [x], [y]; past the grid, the nearest cell's value and the way there. */
private fun sample(field: FloatArray, n: Int, x: Float, y: Float): Float {
    val cx = x.coerceIn(0f, n - 1f)
    val cy = y.coerceIn(0f, n - 1f)
    val x0 = cx.toInt().coerceAtMost(n - 2)
    val y0 = cy.toInt().coerceAtMost(n - 2)
    val fx = cx - x0
    val fy = cy - y0
    val top = field[y0 * n + x0] * (1 - fx) + field[y0 * n + x0 + 1] * fx
    val bottom = field[(y0 + 1) * n + x0] * (1 - fx) + field[(y0 + 1) * n + x0 + 1] * fx
    return top * (1 - fy) + bottom * fy + abs(x - cx) + abs(y - cy)
}

/**
 * The field [t] of the way from [from] to [to], both [n] by [n]. The shapes blend while their centres
 * travel from the one to the other, so ink moves rather than fading here and appearing there, and the
 * covered area is also [t] of the way between theirs.
 */
internal fun morphField(from: FloatArray, to: FloatArray, n: Int, t: Float): FloatArray {
    if (t <= 0f) return from.copyOf()
    if (t >= 1f) return to.copyOf()
    val (fromX, fromY) = centre(from, n)
    val (toX, toY) = centre(to, n)
    val dx = toX - fromX
    val dy = toY - fromY
    // Two shapes can still blend flat, and a flat field has nowhere to be cut: the nudge toward whichever
    // is nearer breaks the tie.
    val blend = FloatArray(from.size) { i ->
        val a = sample(from, n, i % n - dx * t, i / n - dy * t)
        val b = sample(to, n, i % n + dx * (1 - t), i / n + dy * (1 - t))
        a + (b - a) * t + NUDGE * minOf(a, b)
    }
    val a = coveredArea(from)
    val area = (a + (coveredArea(to) - a) * t).roundToInt().coerceIn(0, blend.size)
    val sorted = blend.copyOf().also { it.sort() }
    val level = when (area) {
        0 -> sorted.first()
        // Cells that tie for the last place all get in: too much ink for a frame beats none.
        else -> sorted[area - 1] + TIE
    }
    for (i in blend.indices) blend[i] -= level
    return blend
}

/**
 * The outlines of the region where [field] is negative, by marching squares: each a closed loop of
 * `x, y` pairs in cell units, `0..n`. Fill them even-odd, so a loop inside another is a hole.
 */
internal fun contours(field: FloatArray, n: Int): List<FloatArray> {
    // One ring of "outside" round the grid, so every loop closes.
    val side = n + 2
    val outside = n.toFloat()
    fun at(x: Int, y: Int) = if (x == 0 || y == 0 || x == side - 1 || y == side - 1) outside else field[(y - 1) * n + x - 1]

    // An edge is named by its first sample and its direction: even across, odd down.
    val next = HashMap<Int, Int>()
    val points = HashMap<Int, Pair<Float, Float>>()
    for (y in 0 until side - 1) for (x in 0 until side - 1) {
        val tl = at(x, y)
        val tr = at(x + 1, y)
        val br = at(x + 1, y + 1)
        val bl = at(x, y + 1)
        val case = (if (tl < 0f) 1 else 0) or (if (tr < 0f) 2 else 0) or (if (br < 0f) 4 else 0) or (if (bl < 0f) 8 else 0)
        if (case == 0 || case == 15) continue
        val top = (y * side + x) * 2
        val left = top + 1
        val bottom = ((y + 1) * side + x) * 2
        val right = (y * side + x + 1) * 2 + 1
        fun cross(edge: Int, a: Float, b: Float, ax: Int, ay: Int, dx: Int, dy: Int) {
            val p = a / (a - b)
            // Sample i sits at the middle of cell i; the ring shifts everything by one.
            points[edge] = (ax - 0.5f + dx * p) to (ay - 0.5f + dy * p)
        }
        if ((tl < 0f) != (tr < 0f)) cross(top, tl, tr, x, y, 1, 0)
        if ((bl < 0f) != (br < 0f)) cross(bottom, bl, br, x, y + 1, 1, 0)
        if ((tl < 0f) != (bl < 0f)) cross(left, tl, bl, x, y, 0, 1)
        if ((tr < 0f) != (br < 0f)) cross(right, tr, br, x + 1, y, 0, 1)
        // Directed so that every crossed edge ends one segment and starts exactly one other.
        when (case) {
            1 -> next[left] = top
            2 -> next[top] = right
            4 -> next[right] = bottom
            8 -> next[bottom] = left
            3 -> next[left] = right
            6 -> next[top] = bottom
            12 -> next[right] = left
            9 -> next[bottom] = top
            14 -> next[top] = left
            13 -> next[right] = top
            11 -> next[bottom] = right
            7 -> next[left] = bottom
            5 -> { next[left] = top; next[right] = bottom }
            10 -> { next[top] = right; next[bottom] = left }
        }
    }

    val loops = mutableListOf<FloatArray>()
    while (next.isNotEmpty()) {
        val start = next.keys.first()
        var edge = start
        val loop = mutableListOf<Float>()
        do {
            val (px, py) = points.getValue(edge)
            loop += px
            loop += py
            edge = next.remove(edge) ?: break
        } while (edge != start)
        loops += loop.toFloatArray()
    }
    return loops
}
