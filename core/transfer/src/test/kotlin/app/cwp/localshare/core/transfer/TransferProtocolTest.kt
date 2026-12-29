package app.cwp.localshare.core.transfer

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

class TransferProtocolTest {

    @Test
    fun `frame codec roundtrips text and binary chunk payloads`() {
        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)
        FrameCodec.writeTextFrame(dos, FrameType.HELLO_REQ, "{\"deviceId\":\"d1\"}")
        val chunk = ByteArray(1024) { (it % 127).toByte() }
        FrameCodec.writeFrame(dos, FrameType.FILE_CHUNK, chunk)

        val dis = DataInputStream(ByteArrayInputStream(baos.toByteArray()))
        val (t1, p1) = FrameCodec.readFrame(dis)
        assertEquals(FrameType.HELLO_REQ, t1)
        assertEquals("{\"deviceId\":\"d1\"}", p1.decodeToString())

        val (t2, p2) = FrameCodec.readFrame(dis)
        assertEquals(FrameType.FILE_CHUNK, t2)
        assertArrayEquals(chunk, p2)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `frame codec rejects oversized malicious frame length`() {
        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)
        dos.writeByte(FrameType.HELLO_REQ.toInt())
        dos.writeInt(500 * 1024 * 1024) // 500 MB control frame attack
        dos.flush()

        val dis = DataInputStream(ByteArrayInputStream(baos.toByteArray()))
        FrameCodec.readFrame(dis)
    }
}
