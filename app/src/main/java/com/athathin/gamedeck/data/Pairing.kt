package com.athathin.gamedeck.data

import java.net.URLDecoder

/**
 * What the QR code shown by GameDeck on the PC holds (Settings › Remote › Pair the app):
 * gamedeck://pair?v=1&pc=MY-PC&hosts=192.168.1.20,10.0.0.5&port=47820&fp=<certificate SHA-256, base64url>&s=<one-time secret>
 */
data class PairingLink(
    val pc: String,
    val hosts: List<String>,
    val port: Int,
    val fingerprint: String,
    val secret: String,
) {
    companion object {
        /** The link's parts, or null when it isn't a GameDeck pairing link. */
        fun parse(text: String?): PairingLink? {
            val link = text?.trim() ?: return null
            if (!link.startsWith("gamedeck://pair?", ignoreCase = true)) return null

            val query = link.substringAfter('?').split('&').mapNotNull { part ->
                val eq = part.indexOf('=')
                if (eq <= 0) null else part.substring(0, eq) to URLDecoder.decode(part.substring(eq + 1), "UTF-8")
            }.toMap()

            if (query["v"] != "1") return null
            val hosts = query["hosts"]?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            val port = query["port"]?.toIntOrNull() ?: return null
            val fingerprint = query["fp"]?.takeIf { it.length in 40..50 } ?: return null
            val secret = query["s"]?.takeIf { it.isNotEmpty() } ?: return null
            if (hosts.isEmpty() || port !in 1..65535) return null

            return PairingLink(query["pc"].orEmpty().ifEmpty { "PC" }, hosts, port, fingerprint, secret)
        }
    }
}
