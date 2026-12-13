package dev.shaffaaf.lightwidget.net

/** Yeelight LAN JSON-RPC payloads: pure request building and reply parsing. */
object YeelightProtocol {

    const val METHOD_SET_POWER = "set_power"
    const val METHOD_SET_SCENE = "set_scene"
    const val METHOD_GET_PROP = "get_prop"

    const val SMOOTH_MS = 200
    val GET_PROP_FIELDS = listOf("power", "bright", "ct")

    data class Reply(val result: Any?, val error: Any?)

    /** Builds the compact single-line request, e.g. {"id":1,"method":"set_power","params":["on","smooth",200]}. */
    fun buildRequest(id: Int, method: String, params: List<Any>): String {
        val body = params.joinToString(separator = ",", prefix = "[", postfix = "]") { value ->
            when (value) {
                is String -> MiniJson.quote(value)
                is Number, is Boolean -> value.toString()
                else -> MiniJson.quote(value.toString())
            }
        }
        return "{\"id\":$id,\"method\":${MiniJson.quote(method)},\"params\":$body}"
    }

    fun powerRequest(id: Int, on: Boolean): String =
        buildRequest(id, METHOD_SET_POWER, listOf(if (on) "on" else "off", "smooth", SMOOTH_MS))

    fun sceneRequest(id: Int, temp: Int, bright: Int): String =
        buildRequest(id, METHOD_SET_SCENE, listOf("ct", temp, bright))

    fun getPropRequest(id: Int): String =
        buildRequest(id, METHOD_GET_PROP, GET_PROP_FIELDS)

    /**
     * Scans a (possibly partial) received buffer for the first complete reply
     * line whose `id` matches [expectedId]. Incomplete lines are ignored.
     */
    fun parseReplyLines(buffer: String, expectedId: Int): Reply? {
        for (rawLine in buffer.split('\n')) {
            val line = rawLine.trim('\r', ' ', '\t')
            if (line.isEmpty()) continue
            val parsed = try {
                MiniJson.parse(line)
            } catch (_: IllegalArgumentException) {
                continue
            }
            if (parsed !is Map<*, *>) continue
            val id = parsed["id"]
            if (id is Number && id.toInt() == expectedId) {
                return Reply(parsed["result"], parsed["error"])
            }
        }
        return null
    }

    /** Parses a get_prop result array; returns null unless power, bright and ct are usable. */
    fun parseProps(result: Any?): BulbProps? {
        if (result !is List<*> || result.size < 3) return null
        val power = result[0]?.toString()?.lowercase()
        if (power != "on" && power != "off") return null
        val bright = result[1]?.toString()?.toIntOrNull() ?: return null
        val ct = result[2]?.toString()?.toIntOrNull() ?: return null
        val clampedBright = bright.coerceIn(1, 100)
        val clampedCt = ct.coerceIn(1700, 6500)
        val roundedCt = ((clampedCt + 50) / 100) * 100
        return BulbProps(power, clampedBright, roundedCt)
    }

    data class BulbProps(val power: String, val bright: Int, val ct: Int)

    fun errorMessage(error: Any?): String? {
        if (error == null) return null
        if (error is Map<*, *>) {
            val message = error["message"]?.toString()
            if (!message.isNullOrBlank()) return message
            val code = error["code"]?.toString()
            if (!code.isNullOrBlank()) return "Bulb error $code"
        }
        return error.toString().takeIf { it.isNotBlank() }
    }
}
