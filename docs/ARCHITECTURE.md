# Архитектура

## Идея

Движок (ядро) — это механизм без UI: «какие поездки показать, какие рейсы ближайшие, какие подсказки».
Всё изменяемое (откуда данные, как корректировать время, как выбирать направление, какие подсказки)
вынесено в отдельные **механизмы** за **портами** (интерфейсами) ядра. UI только показывает результат.
Стиль: порты и адаптеры (hexagonal), ADR 0001.

## Модули и зависимости

```
                  ┌───────────────┐
                  │  engine/core  │  модель + порты + GlanceEngine. Без зависимостей.
                  └───────▲───────┘
        ┌───────────┬─────┴─────┬──────────────┬───────────┐
 mechanisms/   source-gtfs  source-table  adjust-live  adjust-manual  select-journey  hints
        └───────────┴─────▲─────┴──────────────┴───────────┘
                  ┌───────┴────────┐
                  │engine/assembly │  UserConfig (JSON / компактный текст) -> GlanceEngine профиля
                  └───────▲────────┘
          ┌───────────────┼──────────────────┐
     ui/text (Board -> строки, языки)      (будущие: ui/console, ui/desktop, ...)
          ▲
     ui/android (виджет + экран настроек)
```

Правила (проверяет `:quality:project-rules`, см. AGENTS.md):

1. `core` ни от чего не зависит.
2. Механизм зависит только от `core` (и при необходимости от `kotlinx-serialization`).
3. Механизмы не знают друг о друге.
4. `assembly` — единственное место, где механизмы собираются по конфигу.
5. UI зависит от `assembly` и `ui/text`, но не от механизмов.

## Порты ядра (`engine/core/Ports.kt`)

| Порт | Вопрос, на который отвечает | Реализации |
|---|---|---|
| `TimetableSource` | какие плановые отправления в интервале | `CompactTimetableSource` (source-gtfs), `TableTimetableSource` (source-table, ADR 0005) |
| `DepartureAdjuster` | как поправить время (цепочка) | `LiveDelayAdjuster` (adjust-live), `ManualOffsetAdjuster` (adjust-manual) |
| `JourneySelector` | какие поездки показать сейчас | `AllJourneysSelector`, `TimeOfDaySelector`, `NearestOriginSelector` |
| `HintProvider` | какие подсказки дать по табло | `LeaveInHint`, `GapHint`, `TimetableFreshnessHint` |
| `LocationProvider` | где пользователь | Android: последнее известное местоположение |
| `HttpGet` | как скачать URL | Android: `HttpURLConnection`; тесты: фейки |

## Поток одного «взгляда»

```
GlanceEngine.glance()
  1. context = (now, location)
  2. journeys = selector.select(timetable.journeys(), context)
  3. для каждой поездки:
       departures = timetable.departures(now - lookbehind, now + lookahead)
       departures = adjuster1 -> adjuster2 -> ...   (каждый добавляет Adjustment)
       оставить ожидаемые >= now, отсортировать, взять N
  4. board = Board(journeys, problems, timetableStatus)
  5. hints = все HintProvider по board
```

`lookbehind` нужен, чтобы поезд, который по плану уже ушёл, но опаздывает, остался на табло.

## Источники и профили

- `UserConfig.sources`: несколько источников (GTFS, таблица линий). Поездка ссылается на источник по id.
- `UserConfig.profiles`: профиль = поездки + переопределения `display`/`selector`/`adjusters`/`hints`.
  `Assembler.engine(profileId)` собирает движок профиля: только нужные источники, объединённые
  `CompositeTimetableSource` (assembly) — так поезд и автобус оказываются на одном табло. Ядро не менялось.
- `CompactConfig` (assembly): компактный текст <-> `UserConfig` без потерь (тест на пример из CONFIG.md).
- Какой профиль у какого виджета — состояние устройства (`widgets.json` в `AndroidPlatform`), не конфиг.

## Данные на устройстве

| Файл | Что | Кто пишет |
|---|---|---|
| `config.json` | конфиг пользователя (`UserConfig`) | `ConfigStore` (assembly) |
| `config.previous.json` | конфиг до замены файлом («Вернуть прежний конфиг») | `ConfigStore` |
| `config.broken.json` | конфиг, который не удалось прочитать; показывается один раз и становится `config.broken.shown.json` | `ConfigStore` |
| `widgets.json` | id виджета -> id профиля | `WidgetConfigActivity` |
| `data/timetable-<id>.json` | компактное расписание GTFS-источника (~350 КБ) только для поездок пользователя (до v0.4: `timetable.json`, переименовывается сам) | `TimetableUpdater` |
| `data/table-<id>.json` | таблица линий, скачанная по `https://` (встроенные `builtin:` читаются из assets) | `StopTableStore` |
| `data/live/<ключ>.json` | последние живые данные (только нужные перевозчики), свой файл на адрес и перевозчиков; рядом `.failed` — время последней неудачи | `LiveDelayAdjuster` |

Полный GTFS (~30 МБ zip) скачивается во временный файл, потоково импортируется и удаляется. Обновляет источники кто-то один:
экран и фоновая задача ждут друг друга (`Assembler.updateSources`).

Каждый файл пишется рядом и заменяется одним шагом: виджет и экран читают их из разных потоков. В резервную копию Android не
входят `data/work/` и `data/live/`.

## Android (`ui/android`)

- `GlanceWidgetProvider`: виджет. Обновление раз в минуту через `AlarmManager.RTC` (не будит телефон,
  срабатывает, когда экран включён). Работа в фоне через `goAsync()` + однопоточный executor.
- `TimetableUpdateJob`: `JobScheduler`, раз в ~12 ч при подходящей сети; качает, только если расписание устарело.
- `MainActivity`: табло всех профилей + быстрые настройки + компактный текст + полный JSON + список остановок таблиц.
- `ShareSection`: «поделиться рейсом» (`DepartureShareFormatter`, ui/text), «поделиться конфигом» и «открыть»
  (`SharedConfig`, assembly). `ConfigFileProvider` отдаёт копию конфига выбранному приложению (ADR 0008).
- `WidgetConfigActivity`: выбор профиля для виджета (при добавлении и «Настроить»).
- `AndroidPlatform`: адаптеры Android -> порты (`HttpGet`, `LocationProvider`, состояние сети) и хранение конфига.

Внешних зависимостей Android (AndroidX, Compose, WorkManager) нет намеренно: ADR 0003.
