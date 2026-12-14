package pt.ipt.quizarena

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CircuitEngineTest {
    private val point = Circle(0.5, 0.5, 0.06)
    private val circuit = Circuit(listOf(Node("e1", point), Node("e2", point), Node("e3", point)), point, 200)
    private val flat = Tilt(0.0, 0.0)

    @Test
    fun activatesNodesInOrderAndWaitsForFinalProgressSlot() {
        val engine = CircuitEngine(circuit)
        assertTrue(engine.step(0, flat, true).active.isEmpty())
        assertTrue(engine.step(199, flat, true).active.isEmpty())
        assertEquals(listOf("e1"), engine.step(200, flat, true).active)
        engine.step(201, flat, true)
        assertEquals(listOf("e1", "e2"), engine.step(401, flat, true).active)
        engine.step(402, flat, true)
        assertEquals(listOf("e1", "e2", "e3"), engine.step(602, flat, true).active)
        engine.step(603, flat, true)
        assertFalse(engine.step(803, flat, false).done)
        assertTrue(engine.step(816, flat, true).done)
    }

    @Test
    fun leavingTheTargetRestartsTheHold() {
        val engine = CircuitEngine(circuit)
        engine.step(0, flat, true)
        engine.step(50, Tilt(7.5, 0.0), true)
        assertEquals(0f, engine.step(100, Tilt(7.5, 0.0), true).hold, 0f)
        assertTrue(engine.step(150, Tilt(-7.5, 0.0), true).active.isEmpty())
        assertTrue(engine.step(349, flat, true).active.isEmpty())
        assertEquals(listOf("e1"), engine.step(350, flat, true).active)
    }

    @Test
    fun resumingTheSensorRequiresAFreshHold() {
        val engine = CircuitEngine(circuit)
        engine.step(0, flat, true)
        engine.step(100, flat, true)
        engine.pause()
        assertTrue(engine.step(500, flat, true).active.isEmpty())
        assertTrue(engine.step(699, flat, true).active.isEmpty())
        assertEquals(listOf("e1"), engine.step(700, flat, true).active)
    }
}
