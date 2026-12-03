package compose.conveyance.hotswap

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Exercises the client against a scripted fake "server" (piped streams, not a real ART process).
 * What this can show: that the client's packets match the JDWP specification's layout and command
 * numbers, which the tests assert against literal values from the spec rather than against
 * anything the client itself produced, and that it parses replies for the ID sizes the VM
 * reports. What it cannot show: that ART accepts and applies a real RedefineClasses request; see
 * the module README.
 */
class JdwpClientTest {
    private class FakeJdwpServer {
        // Two independent pipes, one per direction: the client reads [clientInput] (fed by
        // [serverWritesToClient]) and writes [clientOutput] (drained by [serverReadsClient]).
        private val clientToServer = PipedOutputStream()
        private val serverToClient = PipedOutputStream()

        val clientOutput: PipedOutputStream = clientToServer
        val clientInput = PipedInputStream(serverToClient)

        private val serverReadsClient = DataInputStream(PipedInputStream(clientToServer))
        private val serverWritesToClient = DataOutputStream(serverToClient)

        fun readClientHandshake(): ByteArray = ByteArray(14).also { serverReadsClient.readFully(it) }

        fun readClientPacket(): ByteArray {
            val length = serverReadsClient.readInt()
            val rest = ByteArray(length - 4)
            serverReadsClient.readFully(rest)
            return ByteBuffer.allocate(length).putInt(length).put(rest).array()
        }

        fun writeHandshake(text: String = "JDWP-Handshake") {
            serverWritesToClient.write(text.toByteArray(Charsets.US_ASCII))
            serverWritesToClient.flush()
        }

        fun writeReply(id: Int, data: ByteArray, errorCode: Int = 0) {
            serverWritesToClient.writeInt(11 + data.size)
            serverWritesToClient.writeInt(id)
            serverWritesToClient.writeByte(0x80)
            serverWritesToClient.writeShort(errorCode)
            serverWritesToClient.write(data)
            serverWritesToClient.flush()
        }

        fun writeRaw(block: (DataOutputStream) -> Unit) {
            block(serverWritesToClient)
            serverWritesToClient.flush()
        }

        /** An event the VM pushes on its own: a command packet (flag bit clear) with its own id. */
        fun writeEvent(id: Int, commandSet: Int, command: Int, data: ByteArray) {
            serverWritesToClient.writeInt(11 + data.size)
            serverWritesToClient.writeInt(id)
            serverWritesToClient.writeByte(0)
            serverWritesToClient.writeByte(commandSet)
            serverWritesToClient.writeByte(command)
            serverWritesToClient.write(data)
            serverWritesToClient.flush()
        }

        /** Handshake, then the IDSizes exchange; returns after replying with [sizes]. */
        fun acceptAndAnswerIdSizes(sizes: IntArray = intArrayOf(4, 8, 8, 8, 8)) {
            assertContentEquals("JDWP-Handshake".toByteArray(Charsets.US_ASCII), readClientHandshake())
            writeHandshake()
            val request = readClientPacket()
            assertCommand(request, commandSet = 1, command = 7, dataSize = 0)
            val reply = ByteBuffer.allocate(20).also { b -> sizes.forEach { size -> b.putInt(size) } }.array()
            writeReply(idOf(request), reply)
        }
    }

    /** Runs [script] on a thread; [finish] fails the test if the script did not complete cleanly. */
    private class ScriptedServer(script: (FakeJdwpServer) -> Unit) {
        val fake = FakeJdwpServer()
        private val failure = AtomicReference<Throwable?>()
        private val thread = Thread {
            try {
                script(fake)
            } catch (t: Throwable) {
                failure.set(t)
            }
        }.apply { isDaemon = true; start() }

        fun finish() {
            thread.join(2000)
            assertFalse(thread.isAlive, "the scripted server was still waiting: the client sent fewer packets than expected")
            failure.get()?.let { throw AssertionError("the scripted server's assertions failed: ${it.message}", it) }
        }
    }

    private companion object {
        fun idOf(packet: ByteArray): Int = ByteBuffer.wrap(packet, 4, 4).int

        /**
         * The JDWP command-packet header from the specification: length (4 bytes, header
         * included), id (4), flags (1, zero for a command), command set (1), command (1).
         */
        fun assertCommand(packet: ByteArray, commandSet: Int, command: Int, dataSize: Int) {
            assertEquals(11 + dataSize, ByteBuffer.wrap(packet, 0, 4).int, "length field")
            assertEquals(0, packet[8].toInt(), "flags: a command packet has the reply bit clear")
            assertEquals(commandSet, packet[9].toInt(), "command set")
            assertEquals(command, packet[10].toInt(), "command")
            assertEquals(11 + dataSize, packet.size)
        }

        fun sizesReply(vararg sizes: Int): IntArray = sizes
    }

    @Test
    fun `handshake is the ASCII text the specification names and IDSizes is read field by field`() {
        // Five distinct sizes, so a client that read them in the wrong order, or assumed all
        // were 8, produces a different tuple.
        val server = ScriptedServer { it.acceptAndAnswerIdSizes(sizesReply(4, 8, 2, 6, 3)) }

        val client = JdwpClient.connect(server.fake.clientInput, server.fake.clientOutput)
        val sizes = client.negotiatedIdSizes
        client.close()
        server.finish()

        assertEquals(JdwpClient.IdSizes(fieldIdSize = 4, methodIdSize = 8, objectIdSize = 2, referenceTypeIdSize = 6, frameIdSize = 3), sizes)
    }

    @Test
    fun `a handshake reply that is not the JDWP text is refused`() {
        val server = ScriptedServer {
            it.readClientHandshake()
            it.writeHandshake("JDWP-Hxndshake")
        }

        val error = assertFailsWith<IllegalStateException> {
            JdwpClient.connect(server.fake.clientInput, server.fake.clientOutput)
        }
        server.finish()

        assertTrue("Unexpected JDWP handshake reply" in error.message.orEmpty())
    }

    @Test
    fun `classBySignature returns null when the VM reports zero matches`() {
        val signature = "Lcompose/conveyance/devapp/MainActivity;"
        val server = ScriptedServer {
            it.acceptAndAnswerIdSizes()
            val request = it.readClientPacket()
            // ClassesBySignature is command 2 of the VirtualMachine set (1); its data is the
            // signature as a JDWP string: a 4-byte length, then the UTF-8 bytes.
            assertCommand(request, commandSet = 1, command = 2, dataSize = 4 + signature.length)
            assertEquals(signature.length, ByteBuffer.wrap(request, 11, 4).int)
            assertContentEquals(signature.toByteArray(Charsets.UTF_8), request.copyOfRange(15, request.size))
            it.writeReply(idOf(request), ByteBuffer.allocate(4).putInt(0).array())
        }

        val client = JdwpClient.connect(server.fake.clientInput, server.fake.clientOutput)
        val result = client.classBySignature(signature)
        client.close()
        server.finish()

        assertNull(result)
    }

    @Test
    fun `classBySignature parses a single match with 8-byte reference type ids`() {
        val refTypeId = byteArrayOf(0, 0, 0, 0, 0, 0, 0, 42)
        val server = ScriptedServer {
            it.acceptAndAnswerIdSizes(sizesReply(4, 8, 8, 8, 8))
            val request = it.readClientPacket()
            val reply = ByteBuffer.allocate(4 + 1 + 8 + 4)
                .putInt(1) // classCount
                .put(1) // refTypeTag = CLASS
                .put(refTypeId)
                .putInt(2) // status
                .array()
            it.writeReply(idOf(request), reply)
        }

        val client = JdwpClient.connect(server.fake.clientInput, server.fake.clientOutput)
        val result = assertNotNull(client.classBySignature("Lcompose/conveyance/devapp/MainActivity;"))
        client.close()
        server.finish()

        assertEquals(1, result.tag.toInt())
        assertContentEquals(refTypeId, result.id)
        assertEquals(2, result.status)
    }

    @Test
    fun `classBySignature reads exactly the reference type id width the VM reported`() {
        val refTypeId = byteArrayOf(9, 8, 7, 6)
        val server = ScriptedServer {
            it.acceptAndAnswerIdSizes(sizesReply(4, 4, 4, 4, 4))
            val request = it.readClientPacket()
            val reply = ByteBuffer.allocate(4 + 1 + 4 + 4)
                .putInt(1)
                .put(1)
                .put(refTypeId)
                .putInt(7) // status; read from the wrong offset it would not be 7
                .array()
            it.writeReply(idOf(request), reply)
        }

        val client = JdwpClient.connect(server.fake.clientInput, server.fake.clientOutput)
        val result = assertNotNull(client.classBySignature("Lfoo/Bar;"))
        client.close()
        server.finish()

        assertContentEquals(refTypeId, result.id)
        assertEquals(7, result.status)
    }

    @Test
    fun `redefineClass sends command 18 of the VirtualMachine set with count, id and dex bytes`() {
        val refTypeId = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        val dexBytes = byteArrayOf(0x64, 0x65, 0x78, 0x0a) // "dex\n" magic, stand-in payload
        val captured = AtomicReference<ByteArray>()

        val server = ScriptedServer {
            it.acceptAndAnswerIdSizes()
            val request = it.readClientPacket()
            captured.set(request)
            it.writeReply(idOf(request), ByteArray(0))
        }

        val client = JdwpClient.connect(server.fake.clientInput, server.fake.clientOutput)
        client.redefineClass(JdwpClient.ReferenceType(tag = 1, id = refTypeId, status = 2), dexBytes)
        client.close()
        server.finish()

        val packet = requireNotNull(captured.get())
        assertCommand(packet, commandSet = 1, command = 18, dataSize = 4 + 8 + 4 + dexBytes.size)
        val body = ByteBuffer.wrap(packet, 11, packet.size - 11)
        assertEquals(1, body.int, "classCount")
        assertContentEquals(refTypeId, ByteArray(8).also { body.get(it) })
        assertEquals(dexBytes.size, body.int, "classfile length")
        assertContentEquals(dexBytes, ByteArray(dexBytes.size).also { body.get(it) })
    }

    @Test
    fun `an event pushed before the reply is skipped and the reply for our id is returned`() {
        val server = ScriptedServer {
            it.acceptAndAnswerIdSizes()
            val request = it.readClientPacket()
            // Event.Composite (set 64, command 100) from the VM, then a stale reply for another
            // id, then the reply the client is waiting for.
            it.writeEvent(id = 77, commandSet = 64, command = 100, data = byteArrayOf(1, 2, 3))
            it.writeReply(id = idOf(request) + 1000, data = ByteBuffer.allocate(4).putInt(5).array())
            it.writeReply(idOf(request), ByteBuffer.allocate(4).putInt(0).array())
        }

        val client = JdwpClient.connect(server.fake.clientInput, server.fake.clientOutput)
        val result = client.classBySignature("Lfoo/Bar;")
        client.close()
        server.finish()

        assertNull(result, "the zero-match reply is the one addressed to us")
    }

    @Test
    fun `a JDWP error code in a reply fails the command and names the code`() {
        val notImplemented = 99
        val server = ScriptedServer {
            it.acceptAndAnswerIdSizes()
            val request = it.readClientPacket()
            it.writeReply(idOf(request), ByteArray(0), errorCode = notImplemented)
        }

        val client = JdwpClient.connect(server.fake.clientInput, server.fake.clientOutput)
        val error = assertFailsWith<IllegalStateException> {
            client.redefineClass(JdwpClient.ReferenceType(1, ByteArray(8), 2), byteArrayOf(1))
        }
        client.close()
        server.finish()

        assertTrue("error code $notImplemented" in error.message.orEmpty(), error.message)
    }

    @Test
    fun `a packet shorter than its own header is rejected instead of allocating a negative buffer`() {
        val server = ScriptedServer {
            it.acceptAndAnswerIdSizes()
            val request = it.readClientPacket()
            // length 5 is below the 11-byte header; 11 bytes are written so the client's header
            // read completes and the length check, not an EOF, is what fires.
            it.writeRaw { out ->
                out.writeInt(5)
                out.writeInt(idOf(request))
                out.writeByte(0x80)
                out.writeShort(0)
            }
        }

        val client = JdwpClient.connect(server.fake.clientInput, server.fake.clientOutput)
        val error = assertFailsWith<IllegalStateException> { client.classBySignature("Lfoo/Bar;") }
        client.close()
        server.finish()

        assertTrue("Malformed JDWP packet" in error.message.orEmpty(), error.message)
    }
}
