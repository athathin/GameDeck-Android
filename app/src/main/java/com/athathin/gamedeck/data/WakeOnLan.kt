package com.athathin.gamedeck.data

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/**
 * Wake-on-LAN: the "magic packet" that turns on a sleeping (or, with the right settings, a turned-off) PC: six bytes of FF, then
 * the network card's hardware address sixteen times, broadcast on the home network. The PC must allow it (its network card's
 * "Wake on Magic Packet"; for a PC that is turned off, also its BIOS); a PC on Wi-Fi rarely wakes this way.
 */
object WakeOnLan {
    /** The packet for a hardware address written as 12 hex digits, with or without ":" or "-". Null when it isn't one. */
    fun magicPacket(mac: String): ByteArray? {
        val hex = mac.filter { it.isLetterOrDigit() }
        if (hex.length != 12 || !hex.all { it in '0'..'9' || it.lowercaseChar() in 'a'..'f' }) return null
        val address = ByteArray(6) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        return ByteArray(6) { 0xFF.toByte() } + ByteArray(16 * 6) { address[it % 6] }
    }

    /**
     * Sends the packet for every card of the PC, to its network's broadcast address and to everyone (255.255.255.255), on the
     * two usual ports, a few times (it is a single UDP packet: one can get lost). Blocking: call off the main thread.
     * Returns false when there is nothing to send (no address known) or the phone couldn't send at all.
     */
    fun send(targets: List<WakeTarget>): Boolean {
        val packets = targets.mapNotNull { t -> magicPacket(t.mac)?.let { it to t.broadcast } }
        if (packets.isEmpty()) return false

        val destinations = (packets.mapNotNull { it.second } + "255.255.255.255").distinct()
            .mapNotNull { runCatching { InetAddress.getByName(it) }.getOrNull() }

        var sent = false
        runCatching {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                repeat(3) {
                    for ((packet, _) in packets) for (to in destinations) for (port in intArrayOf(9, 7)) {
                        if (runCatching { socket.send(DatagramPacket(packet, packet.size, to, port)) }.isSuccess) sent = true
                    }
                    Thread.sleep(150)
                }
            }
        }
        return sent
    }
}
