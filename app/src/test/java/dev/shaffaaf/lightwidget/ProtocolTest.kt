package dev.shaffaaf.lightwidget

import dev.shaffaaf.lightwidget.net.YeelightProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolTest {

    @Test
    fun powerOnRequestMatchesBulbProtocol() {
        assertEquals(
            "{\"id\":1,\"method\":\"set_power\",\"params\":[\"on\",\"smooth\",200]}",
            YeelightProtocol.powerRequest(1, true)
        )
    }

    @Test
    fun powerOffRequestMatchesBulbProtocol() {
        assertEquals(
            "{\"id\":2,\"method\":\"set_power\",\"params\":[\"off\",\"smooth\",200]}",
            YeelightProtocol.powerRequest(2, false)
        )
    }

    @Test
    fun sceneRequestCarriesTempAndBrightness() {
        assertEquals(
            "{\"id\":3,\"method\":\"set_scene\",\"params\":[\"ct\",3200,60]}",
            YeelightProtocol.sceneRequest(3, 3200, 60)
        )
    }

    @Test
    fun getPropRequestListsFieldsInOrder() {
        assertEquals(
            "{\"id\":4,\"method\":\"get_prop\",\"params\":[\"power\",\"bright\",\"ct\"]}",
            YeelightProtocol.getPropRequest(4)
        )
    }

    @Test
    fun parsesSingleReplyLine() {
        val reply = YeelightProtocol.parseReplyLines("{\"id\":7,\"result\":[\"ok\"]}\r\n", 7)
        assertNotNull(reply)
        assertEquals(listOf("ok"), reply!!.result)
        assertNull(reply.error)
    }

    @Test
    fun ignoresFragmentedTrailingLine() {
        val buffer = "{\"id\":7,\"result\":[\"ok\"]}\r\n{\"id\":8,\"res"
        assertNotNull(YeelightProtocol.parseReplyLines(buffer, 7))
        assertNull(YeelightProtocol.parseReplyLines(buffer, 8))
    }

    @Test
    fun partialReplyParsesOnlyOnceComplete() {
        val full = "{\"id\":9,\"result\":[\"done\"]}\r\n"
        val fragment = full.substring(0, full.length / 2)
        assertNull(YeelightProtocol.parseReplyLines(fragment, 9))
        assertNotNull(YeelightProtocol.parseReplyLines(fragment + full.substring(full.length / 2), 9))
    }

    @Test
    fun skipsOtherIdsAndMalformedLines() {
        val buffer = buildString {
            append("{\"id\":2,\"result\":[\"ok\"]}\r\n")
            append("not json at all\r\n")
            append("{\"id\":3,\"result\":[\"hello\"]}\r\n")
        }
        val reply = YeelightProtocol.parseReplyLines(buffer, 3)
        assertNotNull(reply)
        assertEquals(listOf("hello"), reply!!.result)
    }

    @Test
    fun parsesErrorReply() {
        val reply = YeelightProtocol.parseReplyLines(
            "{\"id\":5,\"error\":{\"code\":-1,\"message\":\"unsupported method\"}}\r\n",
            5
        )
        assertNotNull(reply)
        assertEquals("unsupported method", YeelightProtocol.errorMessage(reply!!.error))
    }

    @Test
    fun parsesGetPropArrayIntoProps() {
        val props = YeelightProtocol.parseProps(listOf("on", "60", "3200"))
        assertNotNull(props)
        assertEquals("on", props!!.power)
        assertEquals(60, props.bright)
        assertEquals(3200, props.ct)
    }

    @Test
    fun parsesOffStateAndClampsPropValues() {
        val props = YeelightProtocol.parseProps(listOf("off", "140", "6600"))
        assertNotNull(props)
        assertEquals("off", props!!.power)
        assertEquals(100, props.bright)
        assertEquals(6500, props.ct)
    }

    @Test
    fun rejectsMalformedGetPropResult() {
        assertNull(YeelightProtocol.parseProps(listOf("maybe", "60", "3200")))
        assertNull(YeelightProtocol.parseProps(listOf("on", "60")))
        assertNull(YeelightProtocol.parseProps("not-a-list"))
    }

    @Test
    fun quotesSpecialCharactersInRequests() {
        val request = YeelightProtocol.buildRequest(1, "set_name", listOf("A \"quote\"\n"))
        assertTrue(request.contains("A \\\"quote\\\"\\n"))
    }
}
