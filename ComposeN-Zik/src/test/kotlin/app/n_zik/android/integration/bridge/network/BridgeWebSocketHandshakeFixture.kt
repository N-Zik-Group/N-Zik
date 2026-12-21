package app.n_zik.android.integration.bridge.network

import java.io.InputStream
import java.net.Socket

internal object BridgeWebSocketHandshakeFixture {
    private const val CRLF = "\r\n"

    class RawResponse(val status: Int, val body: String)

    // Keep the socket open so tests can inspect both rejected and accepted upgrades.
    fun rawUpgrade(port: Int, token: String?): Pair<Socket, RawResponse> {
        val socket = Socket("127.0.0.1", port).apply { soTimeout = 5_000 }
        val lines = listOfNotNull(
            "GET /api/v1/ws HTTP/1.1",
            "Host: 127.0.0.1:$port",
            "Connection: Upgrade",
            "Upgrade: websocket",
            "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==",
            "Sec-WebSocket-Version: 13",
            token?.let { "Authorization: Bearer $it" },
        )
        socket.getOutputStream().apply {
            write(lines.joinToString(CRLF, postfix = CRLF + CRLF).toByteArray(Charsets.US_ASCII))
            flush()
        }
        val input = socket.getInputStream()
        val head = readHead(input).split(CRLF)
        val status = head.first().split(' ')[1].toInt()
        val length = head.firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
            ?.substringAfter(':')?.trim()?.toInt()
        val body = if (status != 101 && length != null) String(input.readNBytes(length), Charsets.UTF_8) else ""
        return socket to RawResponse(status, body)
    }

    private fun readHead(input: InputStream): String {
        val head = StringBuilder()
        while (!head.endsWith(CRLF + CRLF)) {
            val byte = input.read()
            check(byte >= 0) { "Connection closed in the response head" }
            head.append(byte.toChar())
        }
        return head.removeSuffix(CRLF + CRLF).toString()
    }
}
