package pt.ipt.quizarena

import com.google.gson.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProtocolTest {
    @Test
    fun readsMultipleChoiceWithUnknownFieldsAndLiteralMarkup() {
        val data = parse("""
            {
              "round_idx": 0, "total_rounds": 2, "time_s": 30, "extension": {"new": true},
              "challenge": {"type": "multiple_choice", "prompt": "<b>Pergunta</b>",
                "options": [{"id": "opt_2", "text": "Opção", "unknown": 1}], "params": {"ignored": true}}
            }
        """)
        val round = requireNotNull(data.round())
        assertEquals("<b>Pergunta</b>", round.prompt)
        assertEquals(listOf(Option("opt_2", "Opção")), round.options)
        assertNull(round.circuit)
    }

    @Test
    fun readsNullDescriptionAndUsesDefaultHold() {
        val data = parse("""
            {
              "round_idx": 1, "time_s": 45.25,
              "challenge": {
                "type": "energy_circuit", "description": null,
                "params": {
                  "energy_points": [{"id": "a", "x": 0.2, "y": 0.2, "radius": 0.1},
                    {"id": "b", "x": 0.5, "y": 0.5, "radius": 0.1},
                    {"id": "c", "x": 0.8, "y": 0.8, "radius": 0.1}],
                  "goal": {"x": 0.9, "y": 0.9, "radius": 0.1}
                }
              }
            }
        """)
        val round = requireNotNull(data.round())
        assertEquals(45_250L, round.durationMs)
        assertNull(round.description)
        val circuit = requireNotNull(round.circuit)
        assertEquals(1000L, circuit.holdMs)
        assertEquals(listOf("a", "b", "c"), circuit.nodes.map { it.id })
    }

    @Test
    fun normalizesRoomCodesAndRequiresExactlyFiveAsciiCharacters() {
        assertEquals("ABC12", roomCode(" abc12 "))
        assertNull(roomCode("ABC1"))
        assertNull(roomCode("12-AB"))
    }

    @Test
    fun acceptsMultipleAuthoritativeCorrectOptions() {
        val data = parse("""{"correct_option":{"ids":["A","C"],"texts":["Uma","Outra"],"extra":1}}""")
        assertEquals(Correction(listOf("A", "C"), "Uma · Outra"), data.correction())
    }

    @Test
    fun acceptsDocumentedAndLiveLevelSummaries() {
        val documented = parse("""{"id":"a","name":"Nome","rounds_count":2}""")
        val live = parse("""{"id":"b","title":"Título","rounds":3,"status":"published"}""")
        assertEquals(Level("a", "Nome", "", 2), documented.level())
        assertEquals(Level("b", "Título", "", 3), live.level())
        assertNull(parse("""{"id":"c","title":"Rascunho","status":"draft"}""").level())
    }

    private fun parse(payload: String): JsonObject = json.fromJson(payload, JsonObject::class.java)
}
