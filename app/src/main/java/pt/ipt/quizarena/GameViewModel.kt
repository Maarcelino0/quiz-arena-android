package pt.ipt.quizarena

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.WebSocket

internal enum class Page { HOME, CONNECTING, LOBBY, SYNCING, ROUND, REVIEW, FINAL, DISCONNECTED }

internal data class Recap(
    val index: Int,
    val type: String,
    val name: String,
    val chosen: String?,
    val completed: Boolean,
    val correction: Correction?,
    val points: Int?,
    val ranking: List<Player>
)

internal data class GameState(
    val page: Page = Page.HOME,
    val name: String = "",
    val code: String = "",
    val creator: Boolean = false,
    val busy: Boolean = false,
    val loadingLevels: Boolean = false,
    val levels: List<Level> = emptyList(),
    val levelError: String? = null,
    val creationCodeError: String? = null,
    val notice: String? = null,
    val players: List<Player> = emptyList(),
    val host: String? = null,
    val round: Round? = null,
    val seconds: Int = 0,
    val chosen: String? = null,
    val submitted: Boolean = false,
    val confirmed: Boolean = false,
    val answered: Int? = null,
    val totalAnswers: Int? = null,
    val points: Int? = null,
    val frame: CircuitFrame = CircuitFrame(),
    val recap: Recap? = null,
    val ranking: List<Player> = emptyList(),
    val disconnection: String? = null,
    val recoverable: Boolean = false
)

internal class GameViewModel : ViewModel() {
    private val api = ArenaApi()
    private val mutable = MutableStateFlow(GameState())
    val state = mutable.asStateFlow()

    private val incoming = Channel<Pair<Long, SocketEvent>>(Channel.UNLIMITED)
    private var connection = 0L
    private var socket: WebSocket? = null
    private var work: Job? = null
    private var joinTimeout: Job? = null
    private var timer: Job? = null
    private var startedAt = 0L
    private var deadline = 0L
    private var engine: CircuitEngine? = null
    private var tilt: Tilt? = null

    init {
        viewModelScope.launch {
            for ((id, event) in incoming) {
                if (id != connection) continue
                when (event) {
                    is SocketEvent.Message -> receive(event)
                    is SocketEvent.Closed -> closed(event.code)
                }
            }
        }
        loadLevels()
    }

    fun clearNotice(message: String) {
        mutable.update { if (it.notice == message) it.copy(notice = null) else it }
    }

    fun loadLevels() {
        if (state.value.loadingLevels) return
        mutable.update { it.copy(loadingLevels = true, levelError = null) }
        viewModelScope.launch {
            serverCall(onFailure = { message ->
                mutable.update { it.copy(loadingLevels = false, levelError = message) }
            }) {
                val levels = api.levels()
                mutable.update { it.copy(loadingLevels = false, levels = levels) }
            }
        }
    }

    fun join(name: String, rawCode: String) {
        if (state.value.busy || state.value.page != Page.HOME) return
        val code = roomCode(rawCode)
        when {
            name.isBlank() -> notice("Introduz o teu nome ou alcunha.")
            code == null -> notice("Introduz um código de sala com 5 carateres alfanuméricos.")
            else -> connect(code, name.trim(), false)
        }
    }

    fun clearCreationCodeError() {
        mutable.update { if (it.creationCodeError == null) it else it.copy(creationCodeError = null) }
    }

    fun create(name: String, level: Level, code: String) {
        if (state.value.busy || state.value.page != Page.HOME) return
        if (name.isBlank()) {
            notice("Introduz o teu nome ou alcunha.")
            return
        }
        val id = connection
        val creationCode = code.trim()
        mutable.update { it.copy(busy = true, creationCodeError = null) }
        work = viewModelScope.launch {
            serverCall(onFailure = { message ->
                if (id == connection) mutable.update { it.copy(busy = false, notice = message) }
            }) {
                val room = try {
                    api.create(level.id, creationCode)
                } catch (failure: HttpFailure) {
                    if (failure.status != 403) throw failure
                    val message = if (creationCode.isEmpty()) {
                        "Introduz o código de criação indicado no anexo 10 do enunciado."
                    } else {
                        "Código de criação inválido. Confirma o código no anexo 10 do enunciado."
                    }
                    if (id == connection) {
                        mutable.update { it.copy(busy = false, creationCodeError = message) }
                    }
                    return@serverCall
                }
                if (id == connection) connect(room, name.trim(), true)
            }
        }
    }

    private fun connect(code: String, name: String, creator: Boolean) {
        val id = ++connection
        mutable.update { it.copy(page = Page.CONNECTING, name = name, code = code, creator = creator, busy = false) }
        socket = api.connect(code, name) { event -> incoming.trySend(id to event) }
        joinTimeout = viewModelScope.launch {
            delay(12_000)
            if (id == connection && state.value.page == Page.CONNECTING) {
                disconnect("O servidor não confirmou a entrada na sala.", recover = false)
            }
        }
    }

    fun start() {
        val current = state.value
        if (!current.creator || current.page != Page.LOBBY || current.busy) return
        val id = connection
        mutable.update { it.copy(busy = true) }
        work = viewModelScope.launch {
            serverCall(onFailure = { message ->
                if (id == connection) mutable.update { it.copy(busy = false, notice = message) }
            }) {
                api.start(current.code)
                if (id == connection && state.value.page == Page.LOBBY) {
                    mutable.update { it.copy(page = Page.SYNCING, busy = false) }
                }
            }
        }
    }

    fun answer(option: Option) {
        val current = state.value
        if (current.page != Page.ROUND || current.round?.type != "multiple_choice" ||
            current.submitted || current.round.options.none { it.id == option.id } ||
            SystemClock.elapsedRealtime() >= deadline
        ) return

        mutable.update { it.copy(chosen = option.id, submitted = true) }
        if (!api.send(socket, "answer", mapOf("answer" to option.id))) closed(null)
    }

    fun updateTilt(sample: Tilt?) {
        if (sample == null && tilt != null) engine?.pause()
        tilt = sample
    }

    fun leave() {
        stopConnection()
        mutable.update {
            GameState(levels = it.levels, loadingLevels = it.loadingLevels, levelError = it.levelError)
        }
    }

    fun recover() {
        val current = state.value
        if (current.page != Page.DISCONNECTED || !current.recoverable || current.busy) return
        val id = connection
        mutable.update { it.copy(busy = true) }
        work = viewModelScope.launch {
            serverCall(onFailure = { message ->
                if (id == connection) mutable.update { it.copy(busy = false, notice = message) }
            }) {
                val status = api.status(current.code).text("status")
                if (status == "finished") {
                    val results = api.results(current.code)
                    if (id == connection) finish(results)
                } else if (id == connection) {
                    mutable.update {
                        it.copy(busy = false, notice = "A partida ainda está a decorrer. Podes consultar novamente no fim.")
                    }
                }
            }
        }
    }

    private fun receive(event: SocketEvent.Message) {
        val (type, data, receivedAt) = event
        val current = state.value
        if (current.page == Page.FINAL && type != "game_over") return
        when (type) {
            "state" -> {
                joinTimeout?.cancel()
                if (data.text("status") == "finished") {
                    disconnect("A sessão já terminou.", recover = true)
                    recover()
                    return
                }
                val next = when {
                    current.page !in listOf(Page.CONNECTING, Page.LOBBY, Page.SYNCING) -> current.page
                    data.text("status") in listOf("active", "running") -> Page.SYNCING
                    else -> Page.LOBBY
                }
                mutable.update {
                    it.copy(page = next, players = data.players("players"), host = data.text("host"))
                }
            }
            "lobby" -> mutable.update { it.copy(players = data.players("players"), host = data.text("host") ?: it.host) }
            "player_left" -> data.text("name")?.let { name ->
                mutable.update { it.copy(players = it.players.filterNot { player -> player.name == name }) }
            }
            "round_start" -> data.round()?.let { round ->
                if (round.index > (current.round?.index ?: -1)) startRound(round, receivedAt)
            }
            "answer_ack" -> if (current.page == Page.ROUND && current.submitted &&
                data.int("round") == current.round?.index && data.bool("accepted") == true
            ) mutable.update { it.copy(confirmed = true) }
            "answer_count" -> if (current.page == Page.ROUND && current.round != null &&
                (!data.has("round_idx") || data.int("round_idx") == current.round.index)
            ) mutable.update {
                it.copy(answered = data.int("answered"), totalAnswers = data.int("total"))
            }
            "circuit_score" -> if (current.round?.type == "energy_circuit" &&
                data.int("round_idx") == current.round.index
            ) mutable.update {
                val points = data.int("points")
                it.copy(points = points, recap = it.recap?.let { recap ->
                    if (recap.index == current.round.index) recap.copy(points = points) else recap
                })
            }
            "round_end" -> if (current.page == Page.ROUND && current.round != null &&
                data.int("round_idx") == current.round.index
            ) {
                timer?.cancel()
                engine = null
                mutable.update {
                    it.copy(page = Page.REVIEW, recap = Recap(
                        current.round.index, current.round.type, it.name, it.chosen,
                        it.frame.done, data.correction(), it.points, data.players("scores")
                    ))
                }
            }
            "game_over" -> finish(data)
            "error" -> handleError(data.text("msg").orEmpty())
        }
    }

    private fun startRound(round: Round, receivedAt: Long) {
        joinTimeout?.cancel()
        timer?.cancel()
        engine = round.circuit?.let(::CircuitEngine)
        startedAt = receivedAt
        deadline = receivedAt + round.durationMs
        mutable.update {
            it.copy(
                page = Page.ROUND, busy = false, round = round, seconds = ((round.durationMs + 999) / 1000).toInt(),
                chosen = null, submitted = false, confirmed = false, answered = null,
                totalAnswers = null, points = null, frame = CircuitFrame()
            )
        }
        timer = viewModelScope.launch {
            var nextProgress = receivedAt
            while (state.value.page == Page.ROUND) {
                val now = SystemClock.elapsedRealtime()
                val remaining = (deadline - now).coerceAtLeast(0)
                val seconds = ((remaining + 999) / 1000).toInt()
                mutable.update { if (it.seconds == seconds) it else it.copy(seconds = seconds) }
                if (remaining == 0L) break

                val circuit = engine
                if (circuit != null && !state.value.submitted) {
                    val due = now >= nextProgress
                    val frame = tilt?.let { circuit.step(now, it, due) } ?: circuit.frame
                    mutable.update { if (it.frame == frame) it else it.copy(frame = frame) }
                    if (due) {
                        nextProgress = now + 80L
                        if (!progress(round.index, frame)) {
                            closed(null)
                            break
                        }
                        if (frame.done && !complete(round.index, frame, now)) {
                            closed(null)
                            break
                        }
                    }
                }
                delay(
                    if (circuit != null && !state.value.submitted) {
                        (nextProgress - SystemClock.elapsedRealtime()).coerceIn(1L, 16L)
                    } else 75L
                )
            }
        }
    }

    private fun progress(index: Int, frame: CircuitFrame) =
        api.send(socket, "progress", mapOf(
            "round_idx" to index, "x" to frame.x, "y" to frame.y, "active" to frame.active, "done" to frame.done
        ))

    private fun complete(index: Int, frame: CircuitFrame, now: Long): Boolean {
        mutable.update { it.copy(submitted = true) }
        return api.send(socket, "circuit_result", mapOf(
            "round_idx" to index, "activated" to frame.active.size, "completed" to true,
            "elapsed_ms" to now - startedAt, "x" to frame.x, "y" to frame.y, "ts" to System.currentTimeMillis()
        ))
    }

    private fun finish(data: JsonObject) {
        timer?.cancel()
        engine = null
        mutable.update { it.copy(page = Page.FINAL, busy = false, ranking = data.players("scores")) }
    }

    private fun handleError(message: String) {
        val translated = when (message.lowercase()) {
            "room full" -> "A sala está cheia."
            "room not found" -> "Sala inexistente."
            "session expired", "room expired" -> "Sessão expirada."
            "game finished", "session finished", "room finished" -> "A sessão já terminou."
            "already answered" -> "Já submeteste uma resposta nesta ronda."
            "invalid option" -> "A opção escolhida é inválida."
            "round expired" -> "O tempo da ronda terminou."
            "answer required" -> "É preciso selecionar uma opção."
            else -> "O servidor recusou a ação." + if (message.isBlank()) "" else " (${message})"
        }
        if (state.value.page == Page.CONNECTING) {
            joinTimeout?.cancel()
            mutable.update { it.copy(page = Page.DISCONNECTED, disconnection = translated, recoverable = false) }
        } else notice(translated)
    }

    private fun closed(code: Int?) {
        val current = state.value
        if (current.page == Page.FINAL || current.page == Page.DISCONNECTED) return
        val message = when (code) {
            4004, 404 -> "Sala inexistente."
            410 -> "Sessão expirada."
            else -> "A ligação à sala foi interrompida."
        }
        val recoverable = code !in listOf(4004, 404, 410) &&
            current.page != Page.CONNECTING && current.page != Page.LOBBY
        disconnect(message, recoverable)
        if (recoverable) recover()
    }

    private fun disconnect(message: String, recover: Boolean) {
        stopConnection()
        mutable.update {
            it.copy(page = Page.DISCONNECTED, notice = null, disconnection = message, busy = false,
                recoverable = recover)
        }
    }

    private fun stopConnection() {
        connection++
        work?.cancel()
        joinTimeout?.cancel()
        timer?.cancel()
        socket?.close(1000, null)
        socket = null
        engine = null
    }

    private fun notice(message: String) = mutable.update { it.copy(notice = message) }

    private suspend fun serverCall(onFailure: (String) -> Unit, block: suspend () -> Unit) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            onFailure(failure.userMessage())
        }
    }

    override fun onCleared() {
        stopConnection()
        incoming.close()
        api.close()
    }
}
