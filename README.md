# Quiz Arena para Android

Cliente Android de jogador do Quiz Arena, desenvolvido em Kotlin e Jetpack Compose para o TESP em Tecnologias e Programação de Sistemas de Informação do Instituto Politécnico de Tomar.

## Autor

| Nome | Número de estudante |
| --- | --- |
| Martim Pereira | 28509 |

## Executar

1. Abre esta pasta no Android Studio. O projeto usa o Gradle Wrapper 9.6.0, JDK 25 e a plataforma do SDK Android 37.
2. Aguarda pela sincronização do Gradle. A primeira sincronização precisa de acesso aos repositórios de dependências.
3. Executa a configuração `app` num dispositivo Android. Para verificar o circuito por inclinação, usa um telemóvel com acelerómetro.
4. Introduz uma alcunha e o código de cinco carateres de uma sala existente. Para criar uma sala de teste, escolhe um nível publicado e introduz o código de criação facultado pelo docente, quando exigido.

No Windows, a compilação e os testes unitários também podem ser executados com `.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest`. Em macOS ou Linux, usa `sh gradlew :app:assembleDebug :app:testDebugUnitTest`. O APK de depuração é gerado em `app/build/outputs/apk/debug/app-debug.apk`.

A versão mínima é **Android 6.0 (API 23)**, compatível com as versões escolhidas de Compose e OkHttp. Esta escolha permite utilizar telemóveis mais antigos. Sem acelerómetro, o dispositivo pode entrar na sala e responder a perguntas de escolha múltipla. Nas rondas de circuito, a app apresenta uma indicação sobre o sensor e aguarda pelo desfecho do servidor.

## Funcionalidades

- Entrada numa sala por código e criação de salas de teste a partir dos níveis públicos, com código de criação opcional.
- Lobby com código da sala, lista dinâmica de colegas e comando de arranque para o criador.
- Rondas de escolha múltipla com envio único do identificador da opção, confirmação de receção e correção revelada pelo servidor.
- Circuito por inclinação com coordenadas normalizadas, ativação ordenada dos nós, permanência contínua nas zonas e atualização do progresso limitada a cerca de 12,5 envios por segundo. O cliente envia o fecho uma vez, ao concluir a meta. Ao atingir o limite de tempo, o cliente aguarda o servidor, que atribui os pontos parciais.
- Cronómetro iniciado a partir do tempo recebido em `round_start`, contador de submissões, classificação após a ronda e pódio final. Uma indicação de tipo indisponível permite aguardar pela próxima ronda quando o servidor enviar um desafio desconhecido.
- Mensagens de erro em português, saída voluntária com código WebSocket 1000 e consulta HTTP da classificação após perda de ligação. A recuperação automática faz uma consulta. Se a partida ainda estiver a decorrer, o jogador pode consultar novamente no fim.
- O servidor mantém a autoridade sobre as pontuações. O cliente apresenta os valores recebidos em `circuit_score`, `round_end` e `game_over`, ou em `GET /api/sessions/{code}/results`.

## Arquitetura

| Componente | Responsabilidade |
| --- | --- |
| `ArenaApi` | OkHttp para pedidos REST e ligação WebSocket. Pedidos REST em `Dispatchers.IO` e mensagens recebidas nos callbacks de OkHttp. |
| `Protocol` | Leitura dos dados com Gson. Os campos desconhecidos são ignorados e os eventos desconhecidos são descartados. |
| `GameViewModel` | Estado da partida via `StateFlow`, processamento ordenado dos eventos, cronómetro monotónico e controlo de submissões. |
| `CircuitEngine` | Movimento local da esfera e verificação da ordem e do tempo de permanência. |
| `MainActivity` e `Screens` | Interface Compose em modo vertical, desenho da arena e leitura do acelerómetro enquanto a atividade está em primeiro plano. |

## Permissões e privacidade

- `android.permission.INTERNET` permite aceder à API HTTP e ao WebSocket do Quiz Arena. É a única permissão declarada no manifesto da aplicação. O tráfego sem TLS está permitido para o domínio oficial, conforme os URLs do enunciado.
- O acelerómetro usa a API de sensores integrada no Android. Só são enviados dados de jogo, como as coordenadas normalizadas e os identificadores dos nós ativados. As leituras do acelerómetro são processadas no telemóvel.
- Textos recebidos pela rede são mostrados como texto simples por Compose. O código de criação é introduzido no ecrã e enviado apenas no pedido de criação quando preenchido.

## Validação

Em salas temporárias do servidor oficial, foram confirmados o arranque da partida, a aceitação de respostas de escolha múltipla, a atribuição de pontuação no circuito e a receção do pódio por WebSocket. A submissão do circuito foi verificada com um cliente de teste do protocolo. A inclinação num telemóvel continua por verificar.

O nível Fundamentos inclui uma ronda `true_false`, além dos tipos pedidos no enunciado. A app apresenta a indicação de tipo indisponível e acompanha o resto da partida normalmente. Nas salas de teste terminadas, a consulta HTTP de resultados devolveu HTTP 500. Num dos testes, a consulta do estado da sessão também devolveu uma lista de jogadores vazia. A app informa o jogador quando a recuperação por HTTP falha.

O APK compilou na pasta de entrega. Os oito testes unitários e o Android Lint passaram numa cópia temporária com um caminho ASCII. No caminho de entrega, que contém o caráter «º», o executor Java do Gradle devolveu `ClassNotFoundException` ao tentar carregar as classes de teste. Se encontrares o mesmo erro, executa a tarefa de testes numa cópia do projeto cujo caminho tenha apenas carateres ASCII.

Os testes verificam a leitura dos desafios com campos adicionais, a normalização do código da sala, a correção com várias opções e as regras de permanência contínua e sequência do circuito.

O [histórico de utilização de IA](historico-ia/conversa-01.md) acompanha o projeto.
