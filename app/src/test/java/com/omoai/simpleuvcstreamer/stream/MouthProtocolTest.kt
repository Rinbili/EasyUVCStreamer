package com.omoai.simpleuvcstreamer.stream

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class MouthProtocolTest {
    private fun image(size: Int) = ByteArray(size) { it.toByte() }.apply {
        this[0] = -1; this[1] = -40
        this[size - 2] = -1; this[size - 1] = -39
    }

    @Test fun loopbackMatchesV2() {
        val protocol = MouthProtocol()
        val host = InetAddress.getByName("127.0.0.1")
        DatagramSocket(0, host).use { rx ->
            rx.soTimeout = 1500
            DatagramSocket(0, host).use { tx ->
                for ((id, n) in listOf(4, 1400, 1401, 5206, 65535).withIndex()) {
                    val frame = image(n)
                    var written = 0
                    assertTrue(protocol.send(frame) { data, count ->
                        tx.send(DatagramPacket(data, count, host, rx.localPort))
                        val got = DatagramPacket(ByteArray(1500), 1500)
                        rx.receive(got)
                        val b = ByteBuffer.wrap(got.data).order(ByteOrder.LITTLE_ENDIAN)
                        val chunk = minOf(1400, n - written)
                        assertEquals(chunk + 12, got.length)
                        for (expected in listOf(5, chunk + 8, written, n, chunk))
                            assertEquals(expected, b.short.toInt() and 65535)
                        assertEquals(2, b.get().toInt())
                        assertEquals(id, b.get().toInt())
                        assertArrayEquals(frame.copyOfRange(written, written + chunk), got.data.copyOfRange(12, got.length))
                        written += chunk
                    })
                    assertEquals(n, written)
                }
            }
        }
    }

    @Test fun paddingAndWrap() {
        val p = MouthProtocol()
        repeat(258) { id ->
            assertTrue(p.send(image(100) + ByteArray(11)) { data, length ->
                assertEquals(112, length)
                assertEquals(id and 255, data[11].toInt() and 255)
            })
        }
    }

    @Test fun rejectsInvalidFrames() {
        val p = MouthProtocol()
        for (bad in listOf(ByteArray(0), ByteArray(3), image(65536), image(200).copyOf(190))) {
            assertFalse(p.send(bad) { _, _ -> fail("unexpected packet") })
        }
    }

    @Test fun heartbeatAndLocalAddress() {
        assertTrue(MouthProtocol.heartbeat(ByteArray(16), 4))
        assertFalse(MouthProtocol.heartbeat(ByteArray(16), 5))
        assertFalse(MouthProtocol.heartbeat(byteArrayOf(1,0,0,0), 4))
        for (ip in listOf("192.168.1.2", "172.16.20.5", "10.0.0.1"))
            assertEquals(ip, MouthProtocol.localIp(ip)?.hostAddress)
        for (ip in listOf("224.0.0.1", "8.8.8.8", "example.com", "10.0.1.255", "192.168.2.999"))
            assertNull(MouthProtocol.localIp(ip))
    }
}
