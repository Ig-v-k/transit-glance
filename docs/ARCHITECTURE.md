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
 mechanisms/   source-gtfs  adjust-live  adjust-manual  select-journey  hints
        └───────────┴─────▲─────┴──────────────┴───────────┘
                  ┌───────┴────────┐
                  │engine/assembly │  UserConfig (JSON) -> собранный GlanceEngine
                  └───────▲────────┘
          ┌───────────────┼──────────────────┐
     ui/text (Board -> строки, языки)      (будущие: ui/console, ui/desktop, ...)
          ▲
     ui/android (виджет + экран настроек)
```

Правила (проверяются ревью, см. AGENTS.md):

1. `core` ни от чего не зависит.
2. Механизм зависит только от `core` (и при необходимости от `kotlinx-serialization`).
3. Механизмы не знают друг о друге.
4. `assembly` — единственное место, где механизмы собираются по конфигу.
5. UI зависит от `assembly` и `ui/text`, но не от механизмов.

## Порты ядра (`engine/core/Ports.kt`)

| Порт | Вопрос, на который отвечает | Реализации |
|---|---|---|
| `TimetableSource` | какие плановые отправления в интервале | `CompactTimetableSource` (source-gtfs) |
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

## Данные на устройстве

| Файл | Что | Кто пишет |
|---|---|---|
| `config.json` | конфиг пользователя (`UserConfig`) | экран настроек |
| `data/timetable.json` | компактное расписание (~350 КБ) только для поездок пользователя | `TimetableUpdater` |
| `data/live-cache.json` | последние живые данные (только нужные перевозчики) | `LiveDelayAdjuster` |

Полный GTFS (~30 МБ zip) скачивается во временный файл, потоково импортируется и удаляется.

## Android (`ui/android`)

- `GlanceWidgetProvider`: виджет. Обновление раз в минуту через `AlarmManager.RTC` (не будит телефон,
  срабатывает, когда экран включён). Работа в фоне через `goAsync()` + однопоточный executor.
- `TimetableUpdateJob`: `JobScheduler`, раз в ~12 ч при подходящей сети; качает, только если расписание устарело.
- `MainActivity`: табло + быстрые настройки + редактор полного JSON-конфига.
- `AndroidPlatform`: адаптеры Android -> порты (`HttpGet`, `LocationProvider`, состояние сети) и хранение конфига.

Внешних зависимостей Android (AndroidX, Compose, WorkManager) нет намеренно: ADR 0003.
