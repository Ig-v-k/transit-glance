# Как добавить механизм или UI

## Новый механизм (например, подсказка «последний поезд сегодня»)

1. Определи порт ядра, который он реализует (`docs/ARCHITECTURE.md`, таблица портов).
   Нет подходящего: новый порт в `engine/core/Ports.kt` + ADR.
2. Код: либо новый класс в существующем модуле того же порта (`mechanisms/hints/...`),
   либо новый модуль `mechanisms/<имя>/` с `build.gradle.kts` (зависимость только `:engine:core`)
   и `include` в `settings.gradle.kts`.
3. Тест рядом, в `src/test/kotlin` того же модуля.
4. Конфиг: подкласс в `engine/assembly/UserConfig.kt` (`@SerialName("<type>")`, поле `enabled`,
   безопасные значения по умолчанию).
5. Сборка: ветка `when` в `Assembler` (компилятор сам подскажет, если забыть).
6. Тексты (если есть код подсказки): `ui/text/Messages.kt`, все языки.
7. Документация: `docs/CONFIG.md`, `CHANGELOG.md`, `docs/ROADMAP.md`, `docs/JOURNAL.md`.

## Новый источник данных (например, автобусы ZTM Gdańsk)

Если это GTFS, кода не нужно: ещё одна запись `sources[type=gtfs]` (`gtfsUrl`, `agencies`, `lines`) и поездки с её `id`.
Если перевозчик публикует только таблицы — `sources[type=table]` (`docs/TABLE-FORMAT.md`), кода тоже не нужно.
Если формат другой: новый модуль, реализующий `TimetableSource`, подкласс `SourceConfig` и ветки в `Assembler`.

Несколько источников на одном виджете (поезд + автобус) уже работают: `CompositeTimetableSource`, профили.

## Новый UI (консоль, десктоп, Wear OS…)

1. Модуль `ui/<имя>/`, зависимости: `:engine:assembly`, `:ui:text`.
2. Платформенные адаптеры: `HttpGet`, `LocationProvider`, состояние сети → `Environment`.
3. `Assembler(config, environment).engine().glance()` → `BoardFormatter(language).format(board)` → показать.
4. Логику в UI не писать. Если нужна новая информация, она добавляется в ядро/механизм.
