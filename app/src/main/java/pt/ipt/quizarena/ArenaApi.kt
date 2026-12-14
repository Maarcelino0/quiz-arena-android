package pt.ipt.quizarena

import android.os.SystemClock
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.IOException
import java.util.concurrent.TimeUnit

internal sealed interface SocketEvent {
    data class Message(val type: String, val data: JsonObject, val receivedAt: Long) : SocketEvent
    data class Closed(val code: Int?) : SocketEvent
}

internal class ArenaApi {
    private val base = "http://quiz-arena.pmonteiro.ovh".toHttpUrl()
    private val contentType = "application/json".toMediaType()
    private val client = OkHttpClient.Builder()
        .callTimeout(12, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    suspend fun levels(): List<Level> {
        val result = request("levels")
        if (!result.isJsonArray) throw IOException("O servidor devolveu uma lista de níveis inválida.")
        return result.asJsonArray.mapNotNull { it.obj()?.level() }
    }

    suspend fun create(level: String, code: String): String =
        request("sessions", buildMap {
            put("level_id", level)
            if (code.isNotBlank()) put("code", code)
        }).obj()?.text("code")?.let(::roomCode)
            ?: throw IOException("O servidor devolveu um código de sala inválido.")

    suspend fun start(code: String) { request("sessions/$code/start", emptyMap()) }

    suspend fun status(code: String): JsonObject = session("sessions/$code")

    suspend fun results(code: String): JsonObject = session("sessions/$code/results")

    private suspend fun session(path: String) =
        request(path).obj() ?: throw IOException("O servidor devolveu dados de sessão inválidos.")

    private suspend fun request(path: String, payload: Map<String, String>? = null): JsonElement =
        withContext(Dispatchers.IO) {
            val url = base.newBuilder().addPathSegment("api").addPathSegments(path).build()
            val request = Request.Builder().url(url).header("Content-Type", contentType.toString())
                .apply { if (payload != null) post(json.toJson(payload).toRequestBody(contentType)) }
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw HttpFailure(response.code, path == "sessions")
                json.fromJson(response.body?.string().orEmpty(), JsonElement::class.java)
                    ?: throw IOException("O servidor devolveu uma resposta vazia.")
            }
        }

    fun connect(code: String, name: String, onEvent: (SocketEvent) -> Unit): WebSocket {
        val url = base.newBuilder().addPathSegments("ws/player").addQueryParameter("code", code).build()
        return client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                send(webSocket, "join", mapOf("name" to name))
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val receivedAt = SystemClock.elapsedRealtime()
                val envelope = runCatching { json.fromJson(text, JsonElement::class.java).obj() }.getOrNull()
                    ?: return
                val type = envelope.text("t") ?: return
                val data = envelope.obj("d") ?: return
                onEvent(SocketEvent.Message(type, data, receivedAt))
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                onEvent(SocketEvent.Closed(code))
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                onEvent(SocketEvent.Closed(response?.code))
            }
        })
    }

    fun send(socket: WebSocket?, type: String, data: Map<String, Any>): Boolean =
        socket?.send(json.toJson(mapOf("t" to type, "d" to data))) == true

    fun close() {
        client.dispatcher.cancelAll()
        client.connectionPool.evictAll()
    }
}

internal class HttpFailure(val status: Int, val creating: Boolean) : IOException()

internal fun Throwable.userMessage(): String = when {
    this is HttpFailure -> when (status) {
        400, 422 -> "O servidor recusou os dados do pedido."
        401, 403 -> if (creating) "Código de criação inválido." else "Operação não autorizada."
        404 -> "Sala ou recurso inexistente."
        409 -> "A operação não está disponível no estado atual da sala."
        410 -> "Sessão expirada."
        429 -> "Foram feitos demasiados pedidos. Tenta novamente mais tarde."
        else -> "O servidor devolveu um erro (HTTP ${status})."
    }
    this is java.net.UnknownHostException -> "Não foi possível encontrar o servidor. Verifica a ligação à Internet."
    this is java.net.SocketTimeoutException -> "O servidor demorou demasiado a responder."
    else -> "Não foi possível concluir o pedido ao servidor."
}
