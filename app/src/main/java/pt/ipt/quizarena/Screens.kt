package pt.ipt.quizarena

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale

private val Night = Color(0xFF0B1423)
private val Panel = Color(0xFF162438)
private val Mint = Color(0xFF7EE7C6)
private val Ink = Color(0xFFF0F5FF)
private val Muted = Color(0xFFABBBD1)
private val Amber = Color(0xFFFFCB73)
private val Track = Color(0xFF2D435D)
private val Shape = RoundedCornerShape(18.dp)
private val Theme = darkColorScheme(
    primary = Mint, onPrimary = Night, background = Night, onBackground = Ink,
    surface = Panel, onSurface = Ink, onSurfaceVariant = Muted, outline = Color(0xFF64778F)
)

@Composable
internal fun QuizArena(model: GameViewModel, hasSensor: Boolean) {
    val game by model.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var name by rememberSaveable { mutableStateOf("") }
    var room by rememberSaveable { mutableStateOf("") }
    var confirmExit by rememberSaveable { mutableStateOf(false) }

    fun exit() {
        if (game.page in listOf(Page.ROUND, Page.REVIEW, Page.LOBBY, Page.SYNCING)) {
            confirmExit = true
        } else model.leave()
    }

    BackHandler(enabled = game.page != Page.HOME || game.busy) { exit() }
    LaunchedEffect(game.notice) {
        game.notice?.let {
            snackbar.showSnackbar(it)
            model.clearNotice(it)
        }
    }

    MaterialTheme(colorScheme = Theme) {
        Scaffold(
            modifier = Modifier.fillMaxSize().imePadding(),
            snackbarHost = { SnackbarHost(snackbar) },
            containerColor = Night
        ) { insets ->
            Column(Modifier.fillMaxSize().padding(insets).padding(horizontal = 20.dp)) {
                Row(
                    Modifier.fillMaxWidth().height(62.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Quiz Arena", color = Mint, fontWeight = FontWeight.Bold, fontSize = 21.sp)
                    if (game.page !in listOf(Page.HOME, Page.FINAL, Page.DISCONNECTED)) {
                        TextButton(onClick = ::exit) { Text("Sair") }
                    }
                }
                HorizontalDivider(color = Track)
                key(game.page, game.round?.index) {
                    Column(
                        Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
                            .padding(top = 22.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        when (game.page) {
                            Page.HOME -> Home(game, name, { name = it }, room, { room = it }, model)
                            Page.CONNECTING -> Loading("A entrar na sala ${game.code}")
                            Page.LOBBY -> Lobby(game, model::start)
                            Page.SYNCING -> Loading("A aguardar pela próxima ronda")
                            Page.ROUND -> RoundScreen(game, hasSensor, model::answer)
                            Page.REVIEW -> Review(game.recap)
                            Page.FINAL -> {
                                Title("Classificação final")
                                Ranking(game.ranking, game.name, podium = true)
                                game.recap?.let { PreviousRound(it) }
                                Button(onClick = model::leave, modifier = Modifier.fillMaxWidth()) { Text("Voltar ao início") }
                            }
                            Page.DISCONNECTED -> {
                                Title("Sessão indisponível")
                                Body(game.disconnection ?: "A ligação com a sala terminou.")
                                if (game.recoverable) {
                                    OutlinedButton(
                                        onClick = model::recover, enabled = !game.busy,
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text(if (game.busy) "A consultar…" else "Consultar classificação final") }
                                }
                                Button(onClick = model::leave, modifier = Modifier.fillMaxWidth()) { Text("Voltar ao início") }
                            }
                        }
                    }
                }
            }
        }
        if (confirmExit) {
            AlertDialog(
                onDismissRequest = { confirmExit = false },
                title = { Text("Sair da sala?") },
                text = { Text("A tua ligação à partida será terminada.") },
                confirmButton = {
                    TextButton(onClick = {
                        confirmExit = false
                        model.leave()
                    }) { Text("Sair") }
                },
                dismissButton = { TextButton(onClick = { confirmExit = false }) { Text("Continuar a jogar") } }
            )
        }
    }
}

@Composable
private fun Home(
    game: GameState, name: String, onName: (String) -> Unit, code: String, onCode: (String) -> Unit,
    model: GameViewModel
) {
    var createMode by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var creationCode by remember { mutableStateOf("") }

    Title(if (createMode) "Criar sala de teste" else "Entrar numa sala")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ModeButton("Entrar", !createMode, !game.busy, { createMode = false }, Modifier.weight(1f))
        ModeButton("Criar sala", createMode, !game.busy, { createMode = true }, Modifier.weight(1f))
    }
    OutlinedTextField(
        value = name, onValueChange = onName, label = { Text("Nome ou alcunha") },
        singleLine = true, enabled = !game.busy, modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words)
    )
    if (!createMode) {
        OutlinedTextField(
            value = code,
            onValueChange = { input ->
                onCode(input.uppercase(Locale.ROOT).filter { it in 'A'..'Z' || it in '0'..'9' }.take(5))
            },
            label = { Text("Código da sala") }, singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
            modifier = Modifier.fillMaxWidth()
        )
        Button(onClick = { model.join(name, code) }, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
            Text("Entrar na sala")
        }
        return
    }

    Text("Níveis públicos", style = MaterialTheme.typography.titleMedium)
    when {
        game.loadingLevels -> Loading("A carregar níveis…")
        game.levelError != null -> {
            Body(game.levelError)
            OutlinedButton(onClick = model::loadLevels) { Text("Tentar novamente") }
        }
        game.levels.isEmpty() -> {
            Body("Não há níveis publicados disponíveis.")
            OutlinedButton(onClick = model::loadLevels) { Text("Atualizar níveis") }
        }
        else -> {
            game.levels.forEach { level ->
                ModeButton(level.name, selected == level.id, !game.busy, { selected = level.id }, Modifier.fillMaxWidth())
                if (selected == level.id) {
                    if (level.description.isNotBlank()) Body(level.description)
                    level.rounds?.let { Body(if (it == 1) "1 ronda" else "${it} rondas") }
                }
            }
            OutlinedTextField(
                value = creationCode,
                onValueChange = {
                    creationCode = it
                    model.clearCreationCodeError()
                },
                label = { Text("Código de criação") },
                supportingText = {
                    Text(game.creationCodeError ?: "Usa o código do anexo 10 do enunciado.")
                },
                isError = game.creationCodeError != null,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false
                ),
                visualTransformation = PasswordVisualTransformation(), singleLine = true,
                enabled = !game.busy, modifier = Modifier.fillMaxWidth()
            )
            val level = game.levels.firstOrNull { it.id == selected }
            Button(
                onClick = { level?.let { model.create(name, it, creationCode) } },
                enabled = level != null && !game.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)
            ) { Text(if (game.busy) "A criar sala…" else "Criar sala de teste") }
        }
    }
}

@Composable
private fun ModeButton(label: String, selected: Boolean, enabled: Boolean, action: () -> Unit, modifier: Modifier) {
    if (selected) Button(onClick = action, enabled = enabled, modifier = modifier.heightIn(min = 48.dp)) { Text(label) }
    else OutlinedButton(onClick = action, enabled = enabled, modifier = modifier.heightIn(min = 48.dp)) { Text(label) }
}

@Composable
private fun Lobby(game: GameState, start: () -> Unit) {
    Title("Sala de espera")
    Panel {
        Text("Código da sala", color = Muted)
        Text(game.code, color = Mint, fontSize = 40.sp, fontFamily = FontFamily.Monospace, letterSpacing = 6.sp)
        Body("Partilha este código com os colegas para entrarem na sala.")
    }
    Text("Jogadores (${game.players.size})", style = MaterialTheme.typography.titleMedium)
    if (game.players.isEmpty()) Body("A atualizar a lista de jogadores…")
    game.players.forEach { player ->
        Surface(shape = Shape, color = Panel, modifier = Modifier.fillMaxWidth()) {
            Text(
                player.name + if (player.name == game.host) " · Anfitrião" else "",
                Modifier.padding(14.dp), color = if (player.name == game.name) Mint else Ink
            )
        }
    }
    if (game.creator) {
        Button(
            onClick = start, enabled = !game.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)
        ) { Text(if (game.busy) "A iniciar…" else "Começar jogo") }
    } else Body("A aguardar que o anfitrião inicie a partida.")
}

@Composable
private fun RoundScreen(game: GameState, hasSensor: Boolean, onAnswer: (Option) -> Unit) {
    val round = game.round ?: return
    val current = round.index.toLong() + 1
    val label = round.total?.let { "Ronda ${current} de ${it}" } ?: "Ronda ${current}"
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Muted, style = MaterialTheme.typography.titleMedium)
        Text(
            "${game.seconds} s",
            color = if (game.seconds <= 5) Amber else Mint, fontWeight = FontWeight.Bold, fontSize = 24.sp
        )
    }
    LinearProgressIndicator(
        progress = { (game.seconds * 1000f / round.durationMs).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(),
        color = if (game.seconds <= 5) Amber else Mint, trackColor = Track
    )
    Title(round.prompt.ifBlank { "Desafio" })
    when {
        game.submitted -> Panel {
            Text(
                if (game.confirmed || game.points != null) "Submissão confirmada"
                else if (round.type == "energy_circuit") "Circuito concluído" else "Resposta enviada",
                color = Mint, style = MaterialTheme.typography.titleLarge
            )
            Body("A aguardar o fim da ronda.")
            game.points?.let { Text("${it} pontos atribuídos", color = Mint) }
        }
        game.seconds == 0 -> Panel {
            Text("Tempo esgotado", style = MaterialTheme.typography.titleLarge)
            Body("A aguardar a classificação do servidor.")
        }
        round.type == "multiple_choice" && round.options.isNotEmpty() -> round.options.forEach { option ->
            OutlinedButton(
                onClick = { onAnswer(option) }, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
                shape = Shape
            ) { Text(option.text, modifier = Modifier.fillMaxWidth()) }
        }
        round.type == "multiple_choice" -> Body("As opções desta pergunta estão indisponíveis.")
        round.type == "energy_circuit" && round.circuit != null -> {
            round.description?.takeIf { it.isNotBlank() }?.let { Body(it) }
            if (!hasSensor) Body("Este dispositivo não tem acelerómetro. Aguarda pela próxima ronda.")
            CircuitBoard(round.circuit, game.frame)
        }
        round.type == "energy_circuit" -> Body("Os dados deste circuito estão indisponíveis.")
        else -> Body("Tipo não suportado nesta versão.")
    }
    if (game.answered != null && game.totalAnswers != null) {
        Body("${game.answered} de ${game.totalAnswers} jogadores já submeteram.")
    }
    game.recap?.let { PreviousRound(it) }
}

@Composable
private fun CircuitBoard(circuit: Circuit, frame: CircuitFrame) {
    val next = frame.active.size
    val label = if (next < circuit.nodes.size) "Nó ${next + 1} de ${circuit.nodes.size}" else "Meta"
    Text(label, color = Amber, fontWeight = FontWeight.SemiBold)
    Canvas(
        Modifier.fillMaxWidth().aspectRatio(1f).background(Panel, Shape).border(1.dp, Track, Shape)
            .semantics { contentDescription = "Arena do circuito. Inclina o telemóvel. Alvo atual: ${label}." }
    ) {
        fun center(circle: Circle) = Offset((circle.x * size.width).toFloat(), (circle.y * size.height).toFloat())
        for (i in 1..7) {
            val x = size.width * i / 8
            val y = size.height * i / 8
            drawLine(Track.copy(alpha = 0.5f), Offset(x, 0f), Offset(x, size.height))
            drawLine(Track.copy(alpha = 0.5f), Offset(0f, y), Offset(size.width, y))
        }
        val targets = circuit.nodes.map { it.circle } + circuit.goal
        targets.forEachIndexed { index, circle ->
            val color = when {
                index < next -> Mint
                index == next -> Amber
                else -> Muted
            }
            val position = center(circle)
            val radii = Size((2 * circle.radius * size.width).toFloat(), (2 * circle.radius * size.height).toFloat())
            val top = Offset(position.x - radii.width / 2, position.y - radii.height / 2)
            drawOval(color.copy(alpha = if (index == next) 0.25f else 0.12f), top, radii)
            drawOval(color, top, radii, style = Stroke(if (index == next) 2.5.dp.toPx() else 1.dp.toPx()))
            if (index == next && frame.hold > 0) {
                drawArc(color, -90f, frame.hold * 360f, false, top, radii, style = Stroke(5.dp.toPx()))
            }
            if (index == targets.lastIndex) {
                val delta = 5.dp.toPx()
                drawLine(color, position.copy(x = position.x - delta), position.copy(x = position.x + delta), 1.5.dp.toPx())
                drawLine(color, position.copy(y = position.y - delta), position.copy(y = position.y + delta), 1.5.dp.toPx())
            }
        }
        val x = (frame.x * size.width).toFloat()
        val y = (frame.y * size.height).toFloat()
        drawCircle(Night, 8.dp.toPx(), Offset(x, y))
        drawCircle(Ink, 6.dp.toPx(), Offset(x, y))
    }
    LinearProgressIndicator(progress = { frame.hold }, modifier = Modifier.fillMaxWidth(), color = Amber, trackColor = Track)
    Body("${next} de ${circuit.nodes.size} nós ativados")
}

@Composable
private fun Review(recap: Recap?) {
    Title("Resultado da ronda")
    if (recap == null) return
    ResultDetails(recap)
    Text("Classificação", style = MaterialTheme.typography.titleLarge)
    Ranking(recap.ranking, recap.name)
    Body("A aguardar pela próxima ronda.")
}

@Composable
private fun PreviousRound(recap: Recap) {
    var expanded by rememberSaveable(recap.index) { mutableStateOf(false) }
    OutlinedButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
        Text(if (expanded) "Ocultar resultado da ronda ${recap.index + 1}" else "Ver resultado da ronda ${recap.index + 1}")
    }
    if (expanded) {
        ResultDetails(recap)
        Ranking(recap.ranking, recap.name)
    }
}

@Composable
private fun ResultDetails(recap: Recap) {
    Panel {
        when (recap.type) {
            "multiple_choice" -> {
                val correctIds = recap.correction?.ids.orEmpty()
                val label = when {
                    recap.chosen == null -> "Sem resposta"
                    correctIds.isEmpty() -> "Resposta submetida"
                    recap.chosen in correctIds -> "Resposta certa"
                    else -> "Resposta errada"
                }
                Text(label, style = MaterialTheme.typography.titleLarge)
                recap.correction?.text?.takeIf { it.isNotBlank() }?.let { Body("Resposta certa · ${it}") }
            }
            "energy_circuit" -> {
                Text(
                    if (recap.completed) "Circuito concluído" else "Circuito terminado",
                    style = MaterialTheme.typography.titleLarge
                )
                if (recap.points != null) Text("${recap.points} pontos na ronda", color = Mint)
                recap.ranking.firstOrNull { it.name == recap.name }?.let { Body("${it.score} pontos na classificação") }
            }
        }
    }
}

@Composable
private fun Ranking(players: List<Player>, me: String, podium: Boolean = false) {
    if (players.isEmpty()) {
        Body("Ainda não há resultados disponíveis.")
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        players.forEachIndexed { index, player ->
            Surface(
                shape = Shape, color = if (podium && index == 0) Color(0xFF254238) else Panel,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${index + 1}º", fontWeight = FontWeight.Bold, color = if (podium && index < 3) Amber else Mint)
                    Text(player.name, Modifier.weight(1f), color = if (player.name == me) Mint else Ink)
                    Text("${player.score} pts", color = Ink, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun Loading(message: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(modifier = Modifier.height(26.dp).aspectRatio(1f), strokeWidth = 2.dp)
        Body(message)
    }
}

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Panel), shape = Shape
    ) {
        Column(Modifier.padding(17.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
private fun Title(text: String) {
    Text(text, color = Ink, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
}

@Composable
private fun Body(text: String) {
    Text(text, color = Muted, style = MaterialTheme.typography.bodyMedium)
}
