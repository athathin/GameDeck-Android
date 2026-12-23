package com.athathin.gamedeck.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import kotlinx.serialization.Serializable
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException

/** GameDeck on the PC said this device isn't (or is no longer) paired. */
class NotPairedException : IOException("Not paired")

/** GameDeck answered with an error of its own (its message is meant for the user). */
class PcException(message: String) : IOException(message)

/** None of the PC's addresses answered, and it couldn't be found on the network. */
class UnreachableException : IOException("The PC can't be reached")

val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

private val JSON_TYPE = "application/json".toMediaType()

/**
 * Talks to GameDeck on the PC over the encrypted connection (pinned certificate). Tries the address that worked last, then asks
 * the network "where is GameDeck?" (the PC's address can change), then tries the PC's other known addresses. [onHostChanged] is told
 * when another address was found, so it is tried first next time.
 */
class GameDeckApi(
    private val pc: SavedPc,
    private val onHostChanged: (List<String>) -> Unit = {},
) {
    private var hosts = pc.hosts

    /** Pinned TLS and the device's key on every request (also used for the covers). */
    val http: OkHttpClient = PinnedTrustManager.client(pc.fingerprint).newBuilder()
        .addInterceptor(Interceptor { chain ->
            chain.proceed(chain.request().newBuilder()
                .header("Authorization", "Bearer ${pc.token}")
                .header("X-GameDeck-Origin", AppSettings.installId)   // (its own sessions are never told back to it)
                .build())
        })
        .build()

    /** The address of a game's cover (Coil loads it with [http]). */
    fun coverUrl(id: String) = "https://${hosts.first()}:${pc.port}/api/games/$id/cover"

    /** A cover for one of the phone's games, looked up by the PC with its own keys (404 when it finds none). */
    fun coverLookupUrl(name: String, packageName: String) =
        "https://${hosts.first()}:${pc.port}/api/cover-lookup?name=${java.net.URLEncoder.encode(name, "UTF-8")}&package=$packageName"

    /** Tells this PC's files apart from another's in a cache. */
    val cacheKey: String get() = Integer.toHexString(pc.fingerprint.hashCode())

    /** The address of one of the PC's screenshots, small for the grid or screen sized. */
    fun screenshotUrl(id: String, thumbnail: Boolean) =
        "https://${hosts.first()}:${pc.port}/api/screenshots/$id" + if (thumbnail) "/thumb" else ""

    /**
     * A picture from the PC (a cover), or null when it has none. Throws when the PC can't be reached (so that isn't taken for
     * "no cover"). Blocking: call off the main thread.
     */
    fun download(url: String): ByteArray? =
        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (r.isSuccessful) r.body?.bytes()?.takeIf { it.isNotEmpty() } else null
        }

    suspend fun library(): List<Game> = get<Library>("/api/library").games

    /** The pictures of the PC's Media tab, newest first (a GameDeck without this answers "Not found"). */
    suspend fun screenshots(): List<Screenshot> = get<Screenshots>("/api/screenshots").shots
    suspend fun game(id: String): GameDetails = get("/api/games/$id")
    suspend fun nowPlaying(): NowPlaying = get("/api/now-playing")

    /** The PC's week starting [monday] ("2026-11-23") and the week before, for the weekly recap. */
    suspend fun week(monday: String): WeekAnswer = get("/api/week?monday=$monday")
    /** The PC's stats; [days] of play time per day (more than the chart's 14, for the streak across both). */
    suspend fun stats(days: Int = 400): Stats = get("/api/stats?days=$days")
    /** Changes a game's favorite, rating, status or notes; answers with its page as it is now. */
    suspend fun edit(id: String, change: GameEdit): GameDetails = post("/api/games/$id/edit", json.encodeToString(change))

    suspend fun launch(id: String): String = post<LaunchAnswer>("/api/games/$id/launch", "{}").result ?: "failed"
    suspend fun unpair() { post<ErrorAnswer>("/api/unpair", "{}") }

    /** Where the PC can be woken (GameDeck 1.8+; an older one answers "Not found"). */
    suspend fun wakeTargets(): List<WakeTarget> = get<WakeAnswer>("/api/wake").targets

    /** Asks the running game to close ([force]: ends it, unsaved progress lost). "closing", or "none" when no game runs. */
    suspend fun closeGame(force: Boolean): String = post<ResultAnswer>("/api/now-playing/close", """{"force":$force}""").result ?: "none"

    /** Sleep ("sleep") or shutdown ("shutdown") after the PC's countdown, which someone at the PC can cancel. */
    suspend fun power(action: String): ResultAnswer = post("/api/power", """{"action":"$action"}""")

    /**
     * Sends sessions played on this phone to the PC (a few dozen at a time: the PC takes 16 KB per request), so its stats count
     * them too. The PC skips the ones it already has. Returns how many were new there.
     */
    suspend fun sendSessions(sessions: List<SyncSession>): Int =
        post<SessionsAnswer>("/api/sessions", json.encodeToString(SessionsUpload(sessions))).added

    private suspend inline fun <reified T> get(path: String): T = json.decodeFromString(call(path, null))
    private suspend inline fun <reified T> post(path: String, body: String): T = json.decodeFromString(call(path, body))

    private suspend fun call(path: String, body: String?): String = withContext(Dispatchers.IO) {
        val first = hosts.first()   // (another call may find the PC meanwhile and change it)
        try {
            send(first, path, body)
        } catch (e: IOException) {
            if (e is NotPairedException || e is PcException) throw e

            // the address that worked last doesn't answer: the network is asked first (an old address of a network that's gone
            // takes seconds to give up on), then the others
            val found = discover(pc.port, pc.name, pc.fingerprint)
            if (found != null && found != first) return@withContext send(found, path, body).also { remember(found) }
            for (other in hosts.filter { it != first }) {
                runCatching { return@withContext send(other, path, body).also { remember(other) } }
                    .onFailure { if (it is NotPairedException || it is PcException) throw it }
            }
            throw UnreachableException()
        }
    }

    private fun remember(host: String) {
        hosts = (listOf(host) + hosts.filter { it != host }).take(MAX_HOSTS)
        onHostChanged(hosts)
    }

    private fun send(host: String, path: String, body: String?): String {
        val request = Request.Builder().url("https://$host:${pc.port}$path")
            .apply { if (body != null) post(body.toRequestBody(JSON_TYPE)) }
            .build()

        http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (response.code == 401) throw NotPairedException()
            if (!response.isSuccessful) {
                val message = runCatching { json.decodeFromString<ErrorAnswer>(text).error }.getOrNull()
                throw PcException(message ?: "GameDeck on the PC answered with an error (${response.code}).")
            }
            return text
        }
    }

    companion object {
        /**
         * Pairs with the PC from the QR code: connects to the first of its addresses that answers (pinned to the QR code's
         * certificate) and hands over the one-time secret. Returns the PC to save.
         */
        suspend fun pair(link: PairingLink, deviceName: String): SavedPc = withContext(Dispatchers.IO) {
            val client = PinnedTrustManager.client(link.fingerprint)
            var lastError: IOException = UnreachableException()

            for (host in link.hosts) {
                try {
                    val body = json.encodeToString(PairRequest(deviceName, link.secret)).toRequestBody(JSON_TYPE)
                    val request = Request.Builder().url("https://$host:${link.port}/api/pair-qr").post(body).build()

                    client.newCall(request).execute().use { response ->
                        val text = response.body?.string().orEmpty()
                        if (!response.isSuccessful) {
                            val message = runCatching { json.decodeFromString<ErrorAnswer>(text).error }.getOrNull()
                            throw PcException(message ?: "Pairing didn't work (${response.code}).")
                        }
                        val answer = json.decodeFromString<PairAnswer>(text)
                        val name = answer.pc.ifEmpty { link.pc }
                        return@withContext SavedPc(name, listOf(host) + link.hosts.filter { it != host }, link.port, link.fingerprint, answer.token)
                    }
                } catch (e: PcException) {
                    throw e   // the PC answered: no point trying its other addresses
                } catch (e: IOException) {
                    lastError = e
                }
            }
            throw if (lastError is UnreachableException) lastError else UnreachableException()
        }

        /**
         * "Where is GameDeck?": a broadcast on the home network; the paired PC answers with its info. It is known by its
         * certificate's [fingerprint] (two PCs can have the same name); a GameDeck too old to say it, by its name [pcName]. The
         * address is only a hint: the connection is still checked against the pinned certificate.
         */
        fun discover(port: Int, pcName: String, fingerprint: String, timeoutMs: Int = 1500): String? = try {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = timeoutMs
                val message = "GameDeck-Discover-1".toByteArray()
                for (to in broadcasts()) runCatching { socket.send(DatagramPacket(message, message.size, to, port)) }

                val buffer = ByteArray(1024)
                val deadline = System.currentTimeMillis() + timeoutMs
                var found: String? = null
                while (found == null && System.currentTimeMillis() < deadline) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    socket.receive(packet)
                    val info = runCatching { json.decodeFromString<PcInfo>(String(packet.data, 0, packet.length)) }.getOrNull()
                    if (info?.app != "GameDeck") continue
                    val same = info.fingerprint?.let { it == fingerprint } ?: info.pc.equals(pcName, ignoreCase = true)
                    if (same) found = packet.address.hostAddress
                }
                found
            }
        } catch (e: SocketTimeoutException) {
            null
        } catch (e: IOException) {
            null
        }

        /**
         * Where to ask: the broadcast address of every local network the phone is on. 255.255.255.255 alone isn't enough: with the
         * phone's own hotspot on, Android sends it out over mobile data, and the PC on the hotspot never hears it.
         */
        private fun broadcasts(): List<InetAddress> {
            val local = runCatching {
                NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
                    .flatMap { nic -> nic.interfaceAddresses.mapNotNull { it.broadcast } }
            }.getOrDefault(emptyList())
            return (local + InetAddress.getByName("255.255.255.255")).distinct()
        }

        /** Addresses kept for the PC: a hotspot gives it a new one each time, old ones mustn't pile up. */
        private const val MAX_HOSTS = 4
    }
}

@Serializable
private data class PairRequest(val device: String, val secret: String)
