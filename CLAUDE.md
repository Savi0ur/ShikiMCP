# ShikiMCP

MCP-сервер для Shikimori anime API. Kotlin + Ktor + MCP Kotlin SDK.

## Стек

- **Язык**: Kotlin 2.1, JDK 21
- **Сервер**: Ktor (Netty) на порту 3000
- **Транспорт**: Streamable HTTP (`POST /mcp`)
- **MCP SDK**: `io.modelcontextprotocol:kotlin-sdk:0.9.0`
- **Сериализация**: kotlinx-serialization

## Структура

```
src/main/kotlin/moe/shikimori/mcp/
├── Main.kt                 # Точка входа, Ktor-сервер + MCP транспорт
├── ShikimoriClient.kt      # HTTP-клиент к Shikimori API (с rate limiting)
├── RateLimiter.kt           # Sliding window rate limiter
├── tools/
│   ├── AnimeTools.kt        # search_anime, get_anime
│   ├── CharacterTools.kt    # search_characters, get_character
│   └── TrackerTools.kt      # tracker_add, tracker_remove, tracker_list, tracker_history, tracker_summary, tracker_set_interval
└── tracker/
    ├── TrackerModels.kt     # Data-классы для трекера
    ├── TrackerStore.kt      # JSON-персистенция (data/tracker.json)
    └── AnimeTrackerScheduler.kt  # Фоновый планировщик на корутинах
```

## Команды

- **Сборка**: `gradlew.bat build`
- **Запуск**: `start.bat` или `gradlew.bat run`
- **JDK fix**: `gradlew.bat` уже содержит `JAVA_TOOL_OPTIONS=-Djdk.net.unixdomain.tmpdir=C:\tmp`

## Важно

- SDK требует `install(ContentNegotiation) { json(McpJson) }` в Ktor для корректной сериализации JSON-RPC ответов
- SDK транзитивно тянет Ktor 3.2.3 (в build.gradle.kts указан 3.1.1, но Gradle разрешает в 3.2.3)
- `sessionIdGenerator` установлен в `null` (stateless режим)

http://localhost:3000/mcp
https://wine-piconite20485.my-vm.work/mcp
