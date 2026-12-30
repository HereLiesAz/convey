package compose.conveyance.dev

import java.io.File
import java.io.Writer
import java.math.RoundingMode
import java.util.Properties
import kotlin.math.roundToInt

/** How the wall is painted, and what a square metre of it costs. */
enum class Finish(val label: String, val rate: Int) { Brush("Brush", 95), Spray("Spray", 70), Both("Both", 120) }

/** One wall, in metres. */
data class Wall(val id: String, val name: String = "", val width: Float = 4f, val height: Float = 3f) {
    val area: Float get() = width * height
}

/** A mural being quoted. */
data class Commission(val client: String = "", val walls: List<Wall> = emptyList(), val finish: Finish = Finish.Brush) {
    val area: Float get() = walls.fold(0f) { sum, wall -> sum + wall.area }
    val price: Int get() = (area * finish.rate).roundToInt()

    /** The area as it is priced: "10.5", and "30" where it is whole. */
    val areaText: String get() = area.toBigDecimal().setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
}

/** What the commission screen needs from the world. Everything here may block and may throw. */
interface CommissionStore {
    fun draft(): Commission
    fun save(draft: Commission)

    /** Sends the proposal and returns the reference to take it back by. */
    fun send(proposal: Commission): String
    fun recall(reference: String)
    fun sent(): Int
}

/** Keeps the draft in [directory] and "sends" by writing the proposal into its outbox, where a mailer would look. */
class FileCommissionStore(private val directory: File) : CommissionStore {
    private val draftFile = File(directory, "draft.properties")
    val outbox = File(directory, "outbox")

    override fun draft(): Commission = synchronized(Disk) {
        if (!draftFile.exists()) return Commission()
        val saved = Properties()
        try {
            draftFile.reader().use { saved.load(it) }
        } catch (e: IllegalArgumentException) {
            // The next save replaces it, so what cannot be read is kept beside it.
            draftFile.copyTo(File(directory, "draft.unread"), overwrite = true)
            throw e
        }
        fun text(key: String) = saved.getProperty(key).orEmpty()
        val walls = text("walls").split(",").filter { it.isNotEmpty() }.map { id ->
            Wall(id, text("$id.name"), text("$id.width").toFloatOrNull() ?: 4f, text("$id.height").toFloatOrNull() ?: 3f)
        }
        return Commission(text("client"), walls, Finish.entries.firstOrNull { it.name == text("finish") } ?: Finish.Brush)
    }

    override fun save(draft: Commission): Unit = synchronized(Disk) {
        directory.mkdirs()
        val saved = Properties()
        saved["client"] = draft.client
        saved["finish"] = draft.finish.name
        saved["walls"] = draft.walls.joinToString(",") { it.id }
        draft.walls.forEach {
            saved["${it.id}.name"] = it.name
            saved["${it.id}.width"] = it.width.toString()
            saved["${it.id}.height"] = it.height.toString()
        }
        put(draftFile) { saved.store(it, null) }
    }

    override fun send(proposal: Commission): String = synchronized(Disk) {
        check(outbox.isDirectory || outbox.mkdirs()) { "The outbox cannot be written" }
        val reference = "proposal-${(outbox.list()?.mapNotNull { it.removeSurrounding("proposal-", ".txt").toIntOrNull() }?.maxOrNull() ?: 0) + 1}"
        val walls = proposal.walls.joinToString("\n") { "${it.name.ifBlank { "Wall" }}: ${it.width} x ${it.height} m" }
        put(File(outbox, "$reference.txt")) {
            it.write("To: ${proposal.client}\n$walls\n${proposal.finish.label}\nTotal: $${proposal.price}\n")
        }
        reference
    }

    override fun recall(reference: String): Unit = synchronized(Disk) {
        check(File(outbox, "$reference.txt").delete()) { "It has already gone" }
    }

    override fun sent(): Int = outbox.list()?.size ?: 0

    /** Writes [file] beside itself and moves it into place, so being stopped halfway leaves nothing half-written there. */
    private fun put(file: File, write: (Writer) -> Unit) {
        val next = File(directory, "${file.name}.next")
        next.writer().use(write)
        // Not every system renames over a file that is there.
        if (!next.renameTo(file)) {
            next.copyTo(file, overwrite = true)
            next.delete()
        }
    }

    /** One at a time across every store, so a screen that is opened again reads what the last one was still writing. */
    private companion object Disk
}
