package pt.ipt.quizarena

internal data class Tilt(val x: Double, val y: Double)

internal data class CircuitFrame(
    val x: Double = 0.5,
    val y: Double = 0.5,
    val active: List<String> = emptyList(),
    val hold: Float = 0f,
    val done: Boolean = false
)

internal class CircuitEngine(private val circuit: Circuit) {
    var frame = CircuitFrame()
        private set
    private var lastTime: Long? = null
    private var enteredAt: Long? = null

    fun pause() {
        lastTime = null
        enteredAt = null
        frame = frame.copy(hold = 0f)
    }

    fun step(now: Long, tilt: Tilt, mayComplete: Boolean): CircuitFrame {
        if (frame.done) return frame
        val dt = (now - (lastTime ?: now)).coerceIn(0L, 50L) / 1000.0
        lastTime = now
        val x = (frame.x + movement(tilt.x) * dt).coerceIn(0.0, 1.0)
        val y = (frame.y + movement(tilt.y) * dt).coerceIn(0.0, 1.0)
        val node = circuit.nodes.getOrNull(frame.active.size)
        val target = node?.circle ?: circuit.goal
        val dx = x - target.x
        val dy = y - target.y
        if (dx * dx + dy * dy > target.radius * target.radius) {
            enteredAt = null
            frame = frame.copy(x = x, y = y, hold = 0f)
            return frame
        }

        val start = enteredAt ?: now.also { enteredAt = it }
        val hold = ((now - start).toFloat() / circuit.holdMs).coerceIn(0f, 1f)
        frame = when {
            hold < 1f -> frame.copy(x = x, y = y, hold = hold)
            node != null -> {
                enteredAt = null
                frame.copy(x = x, y = y, active = frame.active + node.id, hold = 0f)
            }
            else -> frame.copy(x = x, y = y, hold = hold, done = mayComplete)
        }
        return frame
    }

    private fun movement(axis: Double): Double = when {
        axis > 0.3 -> (axis - 0.3).coerceAtMost(7.0) * 0.10
        axis < -0.3 -> (axis + 0.3).coerceAtLeast(-7.0) * 0.10
        else -> 0.0
    }
}
