# Конфиг пользователя

Файл `config.json` (на телефоне: экран приложения → «Полный конфиг»). Любое поле можно опустить:
возьмётся значение по умолчанию. Неизвестные поля игнорируются. Модель: `engine/assembly/UserConfig.kt`.

## Пример (профиль по умолчанию)

```json
{
  "language": "ru",
  "timetable": {
    "gtfsUrl": "https://mkuran.pl/gtfs/polish_trains.zip",
    "agencies": ["SKMT"],
    "lines": [],
    "maxAgeDays": 7,
    "refreshBeforeExpiryDays": 3,
    "downloadOnlyOnWifi": true
  },
  "journeys": [
    { "id": "to-center", "label": "→ Śródmieście", "from": "Gdańsk Przymorze-Uniwersytet", "to": "Gdańsk Śródmieście" },
    { "id": "to-home",   "label": "→ Przymorze",   "from": "Gdańsk Śródmieście", "to": "Gdańsk Przymorze-Uniwersytet" }
  ],
  "display": { "departuresPerJourney": 3, "lookaheadHours": 24, "countdown": "short" },
  "selector": { "type": "all" },
  "adjusters": [
    { "type": "live", "enabled": false, "url": "https://mkuran.pl/gtfs/polish_trains/updates.json",
      "cacheMinutes": 5, "timeoutSeconds": 6, "onlyOnWifi": false, "agencies": ["SKMT"] },
    { "type": "manual", "enabled": true, "minutes": 0, "journeys": [], "from": null, "to": null }
  ],
  "hints": [
    { "type": "leave-in", "enabled": true, "walkMinutes": { "to-center": 7, "to-home": 3 } },
    { "type": "gap", "enabled": true, "minutes": 30 },
    { "type": "timetable-freshness", "enabled": true, "warnDays": 2 }
  ]
}
```

## Поля

### `language`
`ru`, `pl`, `en`: язык подсказок и надписей табло.

### `timetable`: офлайн-расписание
| Поле | Смысл |
|---|---|
| `gtfsUrl` | GTFS-архив. Можно любой (автобусы ZTM Gdańsk и т. п., см. DATA-SOURCES.md) |
| `agencies` | `agency_id` перевозчиков. `SKMT` = SKM Trójmiasto. `[]` = все |
| `lines` | только эти `route_short_name`. `[]` = все |
| `maxAgeDays` | перекачивать, если расписанию больше N дней |
| `refreshBeforeExpiryDays` | перекачивать, если до конца действия меньше N дней |
| `downloadOnlyOnWifi` | качать архив (~30 МБ) только по Wi-Fi |

Изменение `timetable` или `journeys` в JSON-редакторе сразу запускает перекачку.

### `journeys`: поездки
`id` (для ссылок из других настроек), `label` (заголовок на виджете), `from`, `to`: имя остановки или `stop_id`.
Имя сравнивается без регистра, диакритики и знаков: `Gdansk Przymorze Uniwersytet` = `Gdańsk Przymorze-Uniwersytet`.

### `display`
| Поле | Смысл |
|---|---|
| `departuresPerJourney` | сколько рейсов максимум (маленький виджет покажет меньше, если не помещаются) |
| `lookaheadHours` | на сколько часов вперёд искать рейсы |
| `countdown` | «сколько осталось»: `long` («через 9 мин»), `short` («9 мин», по умолчанию), `minimal` («9′»), `none` |

### `selector`: какое направление показывать без нажатий
```json
{ "type": "all" }
{ "type": "time-of-day", "rules": [
    { "from": "04:00", "to": "13:00", "journeys": ["to-center"] },
    { "from": "13:00", "to": "04:00", "journeys": ["to-home"], "days": [] }
  ], "fallback": { "type": "all" } }
{ "type": "nearest", "maxDistanceMeters": 2000, "fallback": { "type": "all" } }
```
- `time-of-day`: первое подходящее правило; окно может переходить через полночь; `days` = `MONDAY`..`SUNDAY`.
- `nearest`: поездки от ближайшей станции не дальше `maxDistanceMeters`; без GPS или далеко → `fallback`.
- `fallback` — любой selector, можно вкладывать (`nearest` → `time-of-day` → `all`).

### `adjusters`: корректировка времени (применяются по порядку, поправки суммируются)
- `live`: живые опоздания. `cacheMinutes` — не чаще раза в N минут (фид ~4 МБ),
  `onlyOnWifi` — не тратить мобильный трафик. Без сети показывается расписание и подсказка «без сети».
- `manual`: `minutes` (может быть отрицательным), `journeys` (`[]` = все), окно `from`/`to` (`"07:00"`..`"09:00"`).
  Можно несколько записей `manual`, например разные поправки утром и вечером.

### `hints`: подсказки
- `leave-in`: `walkMinutes` по `id` поездки → «Выходи через N мин», рейсы, на которые не успеть, зачёркнуты.
- `gap`: предупреждение, если до следующего рейса ≥ `minutes`.
- `timetable-freshness`: предупреждение за `warnDays` дней до конца расписания.

Любой механизм отключается через `"enabled": false` или удалением записи.
