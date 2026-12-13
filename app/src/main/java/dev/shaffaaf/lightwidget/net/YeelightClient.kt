package dev.shaffaaf.lightwidget.net

import java.io.IOException
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicInteger

/**
 * One-command-per-connection Yeelight client. The firmware needs the socket to
 * settle for 1.5 s after connect before the payload is written; afterwards the
 * reply is read for up to 1 s and the socket is closed promptly.
 */
object YeelightClient {

    const val CONNECT_TIMEOUT_MS = 5_000
    const val SETTLE_MS = 1_500L
    const val READ_TIMEOUT_MS = 1_000
    private const val MAX_REPLY_BYTES = 8_192

    private val nextId = AtomicInteger(1)

    sealed class Outcome {
        data class Success(val result: Any?) : Outcome()
        data class Failure(val message: String) : Outcome()
    }

    fun command(host: String, port: Int, method: String, params: List<Any>): Outcome =
        send(host, port, method, params)

    fun getProps(host: String, port: Int): Outcome =
        send(host, port, YeelightProtocol.METHOD_GET_PROP, YeelightProtocol.GET_PROP_FIELDS)

    fun nextRequestId(): Int = nextId.getAndUpdate { if (it >= 1_000_000) 1 else it + 1 }

    private fun send(host: String, port: Int, method: String, params: List<Any>): Outcome {
        val requestId = nextRequestId()
        val payload = YeelightProtocol.buildRequest(requestId, method, params) + "\r\n"
        var socket: Socket? = null
        try {
            socket = Socket()
            socket.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
            try {
                Thread.sleep(SETTLE_MS)
            } catch (interrupted: InterruptedException) {
                Thread.currentThread().interrupt()
                return Outcome.Failure("Interrupted")
            }
            socket.getOutputStream().apply {
                write(payload.toByteArray(Charsets.UTF_8))
                flush()
            }
            socket.soTimeout = READ_TIMEOUT_MS
            val input = socket.getInputStream()
            val chunk = ByteArray(2048)
            val buffer = StringBuilder()
            try {
                while (buffer.length < MAX_REPLY_BYTES) {
                    val read = input.read(chunk)
                    if (read < 0) break
                    buffer.append(String(chunk, 0, read, Charsets.UTF_8))
                    val reply = YeelightProtocol.parseReplyLines(buffer.toString(), requestId)
                    if (reply != null) return toOutcome(reply)
                }
            } catch (_: SocketTimeoutException) {
                // Read window elapsed without a reply; fall through.
            }
            val reply = YeelightProtocol.parseReplyLines(buffer.toString(), requestId)
            return reply?.let(::toOutcome) ?: Outcome.Failure("No reply from bulb")
        } catch (_: SocketTimeoutException) {
            return Outcome.Failure("Unreachable — tap refresh")
        } catch (_: ConnectException) {
            return Outcome.Failure("Unreachable — tap refresh")
        } catch (_: UnknownHostException) {
            return Outcome.Failure("Host not found — check IP")
        } catch (_: IOException) {
            return Outcome.Failure("Network error — tap refresh")
        } catch (_: IllegalArgumentException) {
            return Outcome.Failure("Invalid address — check settings")
        } finally {
            try {
                socket?.close()
            } catch (_: IOException) {
                // Closing is best-effort.
            }
        }
    }

    private fun toOutcome(reply: YeelightProtocol.Reply): Outcome {
        val error = YeelightProtocol.errorMessage(reply.error)
        return if (error != null) Outcome.Failure(error) else Outcome.Success(reply.result)
    }
}
