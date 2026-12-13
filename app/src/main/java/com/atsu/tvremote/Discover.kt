package com.atsu.tvremote

import android.content.Context
import android.net.wifi.WifiManager
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

/**
 * Finds LG TVs on the home Wi-Fi by themselves (SSDP): we ask "is there an LG TV here?"
 * and TVs that are on answer with their address.
 */
object Discover {
    private val SEARCHES = listOf("urn:lge-com:service:webos-second-screen:1", "urn:dial-multiscreen-org:service:dial:1")

    fun findTvs(context: Context, waitMs: Long = 3000): List<String> {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val lock = wifi.createMulticastLock("tv-remote-find").apply { setReferenceCounted(false); acquire() }
        val found = sortedSetOf<String>()
        try {
            DatagramSocket().use { sock ->
                sock.soTimeout = 500
                val group = InetAddress.getByName("239.255.255.250")
                repeat(2) {
                    for (st in SEARCHES) {
                        val msg = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: $st\r\n\r\n".toByteArray()
                        sock.send(DatagramPacket(msg, msg.size, group, 1900))
                    }
                }
                val end = System.currentTimeMillis() + waitMs
                val buf = ByteArray(4096)
                while (System.currentTimeMillis() < end) {
                    val packet = DatagramPacket(buf, buf.size)
                    try { sock.receive(packet) } catch (e: SocketTimeoutException) { continue }
                    val text = String(packet.data, 0, packet.length)
                    if (text.contains("lge-com") || text.contains("webos", ignoreCase = true)) {
                        packet.address.hostAddress?.let { found.add(it) }
                    }
                }
            }
        } finally {
            lock.release()
        }
        return found.toList()
    }
}
