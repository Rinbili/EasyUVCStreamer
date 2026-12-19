package com.omoai.simpleuvcstreamer.stream

import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder

// MSG_WLAN_IMAGE_V2_S, matching Project_Cymple esp32cam.cpp::sendByWireless.
internal class MouthProtocol {
    private val buffer = ByteBuffer.allocate(1412).order(ByteOrder.LITTLE_ENDIAN)
    private var index = 0

    // The receiver must consume each datagram synchronously. The backing array is reused.
    fun send(jpeg: ByteArray, emit: (ByteArray, Int) -> Unit): Boolean {
        var n = jpeg.size
        if (n < 4 || jpeg[0] != 0xff.toByte() || jpeg[1] != 0xd8.toByte()) return false
        // Some UVC devices pad the end of the frame.
        while (n > 3 && (jpeg[n-2] != 0xff.toByte() || jpeg[n-1] != 0xd9.toByte())) n--
        if (n !in 4..65535) return false
        val frame = (index++).toByte()
        for (offset in 0 until n step 1400) {
            val size = minOf(n - offset, 1400)
            buffer.clear()
            buffer.putShort(5).putShort((size + 8).toShort())
                .putShort(offset.toShort()).putShort(n.toShort()).putShort(size.toShort())
                .put(2).put(frame).put(jpeg, offset, size)
            emit(buffer.array(), size + 12)
        }
        return true
    }

    companion object {
        const val PORT = 23303
        fun heartbeat(data: ByteArray, size: Int) = size == 4 && data.size >= 4 &&
            data[0].toInt() == 0 && data[1].toInt() == 0 &&
            data[2].toInt() == 0 && data[3].toInt() == 0

        // Numeric private IPv4 only. Never resolve hostnames supplied in the UI.
        fun localIp(text: String): InetAddress? {
            val parts = text.split('.')
            if (parts.size != 4) return null
            val bytes = ByteArray(4)
            for ((i, part) in parts.withIndex()) {
                val v = part.toIntOrNull() ?: return null
                if (v !in 0..255 || v.toString() != part) return null
                bytes[i] = v.toByte()
            }
            return InetAddress.getByAddress(bytes).takeIf { it.isSiteLocalAddress && (bytes[3].toInt() and 255) != 255 }
        }
    }
}
