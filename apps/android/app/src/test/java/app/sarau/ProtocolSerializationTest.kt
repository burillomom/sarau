package app.sarau

import app.sarau.model.ClientCommand
import app.sarau.model.ClientMessage
import app.sarau.model.DeviceDirective
import app.sarau.model.ServerMessage
import app.sarau.model.Track
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolSerializationTest {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    @Test
    fun clientCommandUsesActionDiscriminator() {
        val track = Track(
            id = "t1",
            title = "Travessia",
            artist = "Milton Nascimento",
            album = "Travessia",
            durationMs = 210_000,
        )
        val msg: ClientMessage = ClientMessage.Command(
            ClientCommand.SetQueueAndPlay(
                tracks = listOf(track),
                startIndex = 0,
                targetDeviceId = "phone-1",
            )
        )
        val encoded = json.encodeToString(ClientMessage.serializer(), msg)
        val root = json.parseToJsonElement(encoded).jsonObject
        assertEquals("command", root["type"]?.jsonPrimitive?.content)
        val cmdObj = root["command"]!!.jsonObject
        assertEquals("set_queue_and_play", cmdObj["action"]?.jsonPrimitive?.content)

        val handoff: ClientMessage = ClientMessage.Command(
            ClientCommand.Handoff(targetDeviceId = "pc-1")
        )
        val handoffObj = json.parseToJsonElement(
            json.encodeToString(ClientMessage.serializer(), handoff)
        ).jsonObject["command"]!!.jsonObject
        assertEquals("handoff", handoffObj["action"]?.jsonPrimitive?.content)
    }

    @Test
    fun activateDirectiveDeserializesWithActionDiscriminator() {
        val raw = """
            {
              "type": "directive",
              "directive": {
                "action": "activate",
                "track": {
                  "id": "t42",
                  "title": "Cais",
                  "artist": "Milton Nascimento",
                  "album": "Clube da Esquina",
                  "duration_ms": 165000,
                  "starred": false
                },
                "position_ms": 12500,
                "playing": true,
                "volume": 80
              }
            }
        """.trimIndent()

        val msg = json.decodeFromString(ServerMessage.serializer(), raw)
        assertTrue(msg is ServerMessage.Directive)
        val directive = (msg as ServerMessage.Directive).directive
        assertTrue(directive is DeviceDirective.Activate)
        val activate = directive as DeviceDirective.Activate
        assertEquals("t42", activate.track.id)
        assertEquals(12_500L, activate.positionMs)
        assertTrue(activate.playing)
        assertEquals(80, activate.volume)
    }
}
