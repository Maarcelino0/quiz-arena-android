package pt.ipt.quizarena

import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.Strictness
import java.util.Locale

// Gson ignores unknown fields by default. Only members used by the client are read.
internal val json = GsonBuilder().setStrictness(Strictness.STRICT).create()
internal fun JsonElement?.obj(): JsonObject? = this?.takeIf { it.isJsonObject }?.asJsonObject
internal fun JsonObject.obj(key: String) = get(key).obj()
private fun JsonElement?.string() =
    this?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
internal fun JsonObject.text(key: String) = get(key).string()
internal fun JsonObject.list(key: String) =
    get(key)?.takeIf { it.isJsonArray }?.asJsonArray?.toList().orEmpty()

internal fun JsonObject.int(key: String) = get(key)?.takeIf {
    it.isJsonPrimitive && it.asJsonPrimitive.isNumber
}?.asString?.toIntOrNull()

private fun JsonObject.number(key: String) = get(key)?.takeIf {
    it.isJsonPrimitive && it.asJsonPrimitive.isNumber
}?.asDouble?.takeIf { it.isFinite() }

private fun JsonObject.coordinate(key: String) = number(key)?.takeIf { it in 0.0..1.0 }

internal fun JsonObject.bool(key: String) = get(key)?.takeIf {
    it.isJsonPrimitive && it.asJsonPrimitive.isBoolean
}?.asBoolean

internal fun roomCode(raw: String): String? =
    raw.trim().uppercase(Locale.ROOT).takeIf { it.matches(Regex("[A-Z0-9]{5}")) }

internal data class Level(val id: String, val name: String, val description: String, val rounds: Int?)
internal data class Player(val name: String, val score: Int)
internal data class Option(val id: String, val text: String)
internal data class Circle(val x: Double, val y: Double, val radius: Double)
internal data class Node(val id: String, val circle: Circle)
internal data class Circuit(val nodes: List<Node>, val goal: Circle, val holdMs: Long)
internal data class Round(
    val index: Int,
    val total: Int?,
    val durationMs: Long,
    val type: String,
    val prompt: String,
    val description: String?,
    val options: List<Option>,
    val circuit: Circuit?
)
internal data class Correction(val ids: List<String>, val text: String)

internal fun JsonObject.level(): Level? {
    if (text("status")?.let { it != "published" } == true) return null
    return Level(
        text("id") ?: return null,
        text("name") ?: text("title") ?: return null,
        text("description").orEmpty(),
        int("rounds_count") ?: int("rounds")
    )
}

internal fun JsonObject.players(key: String): List<Player> = list(key).mapNotNull { item ->
    val player = item.obj() ?: return@mapNotNull null
    Player(player.text("name") ?: return@mapNotNull null, player.int("score") ?: return@mapNotNull null)
}

private fun JsonObject.circle(): Circle? {
    return Circle(
        coordinate("x") ?: return null,
        coordinate("y") ?: return null,
        coordinate("radius")?.takeIf { it > 0 } ?: return null
    )
}

private fun JsonObject.circuit(): Circuit? {
    val items = list("energy_points")
    val nodes = items.mapNotNull { item ->
        val node = item.obj() ?: return@mapNotNull null
        Node(node.text("id") ?: return@mapNotNull null, node.circle() ?: return@mapNotNull null)
    }
    if (nodes.size !in 3..4 || nodes.size != items.size || nodes.distinctBy { it.id }.size != nodes.size) {
        return null
    }
    val goal = obj("goal")?.circle() ?: return null
    return Circuit(nodes, goal, (int("hold_ms") ?: 1000).coerceIn(200, 5000).toLong())
}

internal fun JsonObject.round(): Round? {
    val challenge = obj("challenge") ?: return null
    val type = challenge.text("type") ?: return null
    val index = int("round_idx")?.takeIf { it >= 0 } ?: return null
    val seconds = (number("time_s") ?: challenge.number("time_s"))?.takeIf {
        it > 0 && it <= Int.MAX_VALUE.toDouble()
    } ?: return null
    val durationMs = kotlin.math.ceil(seconds * 1000).toLong()
    val options = if (type == "multiple_choice") challenge.list("options").mapNotNull { item ->
        val option = item.obj() ?: return@mapNotNull null
        Option(option.text("id") ?: return@mapNotNull null, option.text("text") ?: return@mapNotNull null)
    } else emptyList()
    return Round(
        index, int("total_rounds")?.takeIf { it > index }, durationMs, type,
        challenge.text("prompt").orEmpty(), challenge.text("description"),
        options, if (type == "energy_circuit") challenge.obj("params")?.circuit() else null
    )
}

internal fun JsonObject.correction(): Correction? {
    val option = obj("correct_option") ?: return null
    val ids = option.list("ids").mapNotNull { it.string() }.ifEmpty { listOfNotNull(option.text("id")) }
    val texts = option.list("texts").mapNotNull { it.string() }.ifEmpty { listOfNotNull(option.text("text")) }
    return Correction(ids, texts.ifEmpty { ids }.joinToString(" · "))
}
