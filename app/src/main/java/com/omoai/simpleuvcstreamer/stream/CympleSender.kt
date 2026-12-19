package com.omoai.simpleuvcstreamer.stream

import android.content.Context
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.os.SystemClock
import com.omoai.simpleuvcstreamer.uvc.FrameTap
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import kotlin.concurrent.thread

/** Owned by CaptureService. No socket I/O or JPEG work on the USB or UI threads. */
internal class CympleSender(private val context: Context) {
    @Volatile private var worker: Thread? = null
    @Volatile var status = "未开启"
        private set
    private var target: String? = null

    // Called only on the service main thread.
    fun update(address: String?, streaming: Boolean) {
        val next = address?.takeIf { streaming }
        if (next == target && worker?.isAlive == true) return
        val old = worker
        worker = null
        old?.interrupt()
        target = next
        if (old != null || next != null) FrameTap.sendEnabled(next != null)
        status = when {
            address == null -> "未开启"
            !streaming -> "等待通道 1 开始采集"
            else -> "正在启动"
        }
        if (next != null) {
            worker = thread(start = false, name = "CympleMouth") { runWorker(next) }
            worker?.start()
        }
    }

    private fun active() = worker === Thread.currentThread()
    private fun report(text: String) { if (active()) status = text }

    private fun runWorker(address: String) {
        val protocol = MouthProtocol()
        try {
            while (active()) {
                try {
                    DatagramSocket().use { output ->
                        if (address.isEmpty()) discover(output, protocol)
                        else pump(output, protocol, requireNotNull(MouthProtocol.localIp(address)), null)
                    }
                } catch (e: Exception) {
                    if (!active() || e is InterruptedException) return
                    report("网络异常，正在重试 · " + e.javaClass.simpleName)
                    Thread.sleep(1500)
                }
            }
        } catch (_: InterruptedException) {
            // Service stopped or output settings changed.
        }
    }

    private fun discover(output: DatagramSocket, protocol: MouthProtocol) {
        val wifi = requireNotNull(context.applicationContext.getSystemService(WifiManager::class.java))
        val lock = wifi.createMulticastLock("CympleMouth")
        lock.acquire()
        try {
            val cm = requireNotNull(context.getSystemService(ConnectivityManager::class.java))
            val iface = cm.getLinkProperties(cm.activeNetwork)?.interfaceName
                ?.let { NetworkInterface.getByName(it) } ?: error("No LAN")
            MulticastSocket(null).use { input ->
                input.reuseAddress = true
                input.bind(InetSocketAddress(23302))
                input.joinGroup(InetSocketAddress("239.255.0.100", 23302), iface)
                pump(output, protocol, null, input)
            }
        } finally {
            lock.release()
        }
    }

    private fun pump(output: DatagramSocket, protocol: MouthProtocol, fixed: InetAddress?, input: MulticastSocket?) {
        val heartbeat = DatagramPacket(ByteArray(16), 16)
        val packet = DatagramPacket(ByteArray(0), 0)
        packet.port = MouthProtocol.PORT
        var peer = fixed
        var lastBeat = SystemClock.elapsedRealtime()
        var lastReport = lastBeat
        var sent = 0
        var skipped = 0
        if (fixed == null) report("等待局域网内的 Cymple 心跳")
        while (active()) {
            if (input != null) {
                input.soTimeout = if (peer == null) 250 else 4
                heartbeat.length = heartbeat.data.size
                try {
                    input.receive(heartbeat)
                    val source = heartbeat.address
                    if ((peer == null || peer == source) && source.isSiteLocalAddress &&
                        heartbeat.port == MouthProtocol.PORT &&
                        MouthProtocol.heartbeat(heartbeat.data, heartbeat.length)) {
                        peer = source
                        lastBeat = SystemClock.elapsedRealtime()
                    }
                } catch (_: SocketTimeoutException) {
                    // While streaming, periodically poll the latest JPEG between heartbeats.
                }
                // Rejoin on network changes and stop sending to stale peers.
                if (SystemClock.elapsedRealtime() - lastBeat >= 5000) return
            } else {
                Thread.sleep(4)
            }
            val destination = peer ?: continue
            packet.address = destination
            if (!active()) break
            val jpeg = FrameTap.takeForMouth()
            if (jpeg != null) {
                if (protocol.send(jpeg) { bytes, size ->
                    if (active()) {
                        packet.setData(bytes, 0, size)
                        output.send(packet)
                    }
                }) sent++ else skipped++
            }
            val now = SystemClock.elapsedRealtime()
            if (now - lastReport >= 1000) {
                val fps = sent * 1000L / (now - lastReport)
                val note = when {
                    skipped > 0 -> " · 跳过 $skipped 帧，请降低分辨率或检查 JPEG"
                    sent == 0 -> " · 等待图像"
                    else -> ""
                }
                report("发送至 " + destination.hostAddress + " · $fps FPS" + note)
                sent = 0
                skipped = 0
                lastReport = now
            }
        }
    }
}
