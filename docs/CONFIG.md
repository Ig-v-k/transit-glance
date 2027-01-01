# Конфиг пользователя

Файл `config.json` на телефоне. Редактировать удобнее **компактным текстом** (экран приложения →
«Конфиг текстом»): те же настройки строками, без JSON. Полный JSON тоже доступен ниже на экране.
Любое поле можно опустить: возьмётся значение по умолчанию. Неизвестные поля игнорируются.
Модель: `engine/assembly/UserConfig.kt`, компактный текст: `engine/assembly/CompactConfig.kt`.

## Как это устроено

- **Источники** (`sources`): откуда расписание. `gtfs` — GTFS-архив (SKM), `table` — таблица линий для
  перевозчиков без GTFS (PKS Starogard, `docs/TABLE-FORMAT.md`).
- **Поездки** (`journeys`): «от → до» в конкретном источнике. Остановки любые, их задаёт пользователь.
- **Общие настройки** (`display`, `selector`, `adjusters`, `hints`): действуют во всех профилях.
- **Профили** (`profiles`): что и как показывает виджет. Профиль выбирает свои поездки (из любых источников:
  поезд и автобус на одном виджете) и может переопределить любую общую настройку. У каждого виджета свой
  профиль: выбирается при добавлении виджета или карандашом «Настроить» в меню виджета.

## Компактный текст

```
language ru

source skm gtfs https://mkuran.pl/gtfs/polish_trains.zip agencies=SKMT
source pks table builtin:pks-starogard

journey to-gdynia skm "Gdańsk Główny" > "Gdynia Główna" "→ Gdynia"
journey bus-to-gdansk pks "Pruszcz Gd., Matejki" > "Gdańsk, D.A." "PKS → Gdańsk"
journey bus-to-pruszcz pks "Gdańsk, D.A." > "Pruszcz Gd., Matejki" "PKS → Pruszcz"

# по умолчанию для всех профилей
rows 3
countdown short
ahead 24
select all
live off
shift 0
leave-in to-gdynia=7 bus-to-gdansk=5
gap 30
freshness 2

profile train "Поезд SKM"
  journeys to-gdynia

profile bus "Автобус PKS"
  journeys bus-to-gdansk bus-to-pruszcz
  countdown minimal
  select time 04:00-13:00 bus-to-gdansk; 13:00-04:00 bus-to-pruszcz
  leave-in bus-to-gdansk=5
```

| Строка | Смысл |
|---|---|
| `language ru\|pl\|en` | язык надписей |
| `source <id> gtfs <url> [agencies=A,B] [lines=1,2] [max-age=7] [refresh-before=3] [any-network]` | GTFS-источник; без `any-network` качается только по Wi-Fi |
| `source <id> table <builtin:имя\|https://…> [max-age=7] [wifi-only]` | таблица линий: встроенная (`builtin:pks-starogard`) или по адресу |
| `journey <id> [источник] "от" > "до" ["надпись"]` | поездка; без источника — первый; без надписи — «→ до» |
| `rows N` · `countdown long\|short\|tiny\|minimal\|none` · `ahead H` · `refresh-button on\|off` | сколько рейсов, формат отсчёта, часов вперёд, кнопка «обновить» в углу виджета |
| `select all` · `select time 07:00-13:00 a b days=MONDAY,FRIDAY; 13:00-07:00 c` · `select nearest 2000` | выбор направления; запасной вариант через `\|`: `select nearest 2000 \| time … \| all` |
| `live on\|off [wifi-only] [cache=5] [timeout=6] [agencies=SKMT] [url=…]` | живые опоздания |
| `shift N [journeys=a,b] [07:00-09:00] [off]` | ручная поправка в минутах; можно несколько строк |
| `leave-in a=7 b=3` · `gap 30` · `freshness 2` (+ `off`) | подсказки; нет строки = подсказка выключена |
| `hints none` · `adjusters none` | в профиле: без подсказок / без поправок (вместо общих) |
| `profile <id> ["имя"]` | начало профиля; строки ниже (с отступом или без) относятся к нему |
| `journeys a b` | поездки профиля в этом порядке (так они стоят на виджете); нет строки = все поездки |
| `# …` | комментарий |

Строки `source` и `journey` общие и могут стоять в любом месте текста (например, дописаны в конец кнопкой
«+ поездка»). Правила профиля: строка в профиле заменяет общее значение. `rows`/`countdown`/`ahead` меняют только своё
поле; если в профиле есть хоть одна подсказка, используются только подсказки профиля (то же для
`live`/`shift`). Ошибка показывается с номером строки, и конфиг не сохраняется. Перед сохранением приложение
проверяет, что остановки поездок есть в таблицах: иначе ошибка с похожими именами.

**Какие остановки есть:** кнопка «Остановки таблиц» на экране приложения, нажатие копирует имя в кавычках.
Для GTFS — имя станции как в расписании перевозчика (например, на сайте SKM). Имена сравниваются без регистра,
диакритики и знаков: `"Pruszcz Gd Matejki" > "Gdansk D.A."` тоже работает.

## Поделиться конфигом, перенести на другой телефон

Экран приложения → «Поделиться и перенести»:

- **«Поделиться конфигом (файл)»** — сохранённый конфиг уходит файлом `transit-glance-config.txt` (компактный текст) в
  выбранное приложение. В нём видны твои остановки и время пешком: отправляй тем, кому доверяешь.
- **«Открыть конфиг из файла»** — такой файл или JSON. Проверяется до замены: есть поездки, остановки есть в таблицах,
  адреса только `https` или `builtin:`. Затем окно с поездками и адресами и кнопка «Заменить».
- **«Вернуть прежний конфиг»** — появляется после замены и меняет местами текущий и прежний.

Файл из мессенджера сначала сохранить на телефон. Какой виджет какой профиль показывает, в файл не входит: после замены
проверить виджеты (карандаш «Настроить»). Подробнее: ADR 0008.

## Пример JSON (профиль первого запуска)

```json
{
  "language": "ru",
  "sources": [
    { "type": "gtfs", "id": "skm", "gtfsUrl": "https://mkuran.pl/gtfs/polish_trains.zip", "agencies": ["SKMT"],
      "lines": [], "maxAgeDays": 7, "refreshBeforeExpiryDays": 3, "downloadOnlyOnWifi": true },
    { "type": "table", "id": "pks", "url": "builtin:pks-starogard", "maxAgeDays": 7, "downloadOnlyOnWifi": false }
  ],
  "journeys": [
    { "id": "to-gdynia", "label": "→ Gdynia", "from": "Gdańsk Główny", "to": "Gdynia Główna", "source": "skm" },
    { "id": "to-gdansk",   "label": "→ Gdańsk",   "from": "Gdynia Główna", "to": "Gdańsk Główny", "source": "skm" }
  ],
  "display": { "departuresPerJourney": 3, "lookaheadHours": 24, "countdown": "short" },
  "selector": { "type": "all" },
  "adjusters": [
    { "type": "live", "enabled": false, "url": "https://mkuran.pl/gtfs/polish_trains/updates.json",
      "cacheMinutes": 5, "timeoutSeconds": 6, "onlyOnWifi": true, "agencies": ["SKMT"] },
    { "type": "manual", "enabled": true, "minutes": 0, "journeys": [] }
  ],
  "hints": [
    { "type": "leave-in", "enabled": true, "walkMinutes": { "to-gdynia": 7, "to-gdansk": 3 } },
    { "type": "gap", "enabled": true, "minutes": 30 },
    { "type": "timetable-freshness", "enabled": true, "warnDays": 2 }
  ],
  "profiles": []
}
```

Источник `pks` подключён, но поездок по нему нет: свои «от/до» добавляются строкой `journey`.

## Поля

### `language`
`ru`, `pl`, `en`: язык подсказок и надписей табло.

### `sources`: источники расписания
| Поле | Смысл |
|---|---|
| `type` | `gtfs` или `table` |
| `id` | имя, на которое ссылаются поездки (`journeys[].source`) |
| `gtfsUrl` (gtfs) | GTFS-архив. Можно любой (автобусы ZTM Gdańsk и т. п., см. DATA-SOURCES.md) |
| `agencies` (gtfs) | `agency_id` перевозчиков. `SKMT` = SKM Trójmiasto. `[]` = все |
| `lines` (gtfs) | только эти `route_short_name`. `[]` = все |
| `refreshBeforeExpiryDays` (gtfs) | перекачивать, если до конца действия меньше N дней |
| `url` (table) | `builtin:<имя>` — таблица из приложения (`data/tables/<имя>.json`), или `https://…` |
| `maxAgeDays` | перекачивать, если старше N дней (встроенная таблица не качается) |
| `downloadOnlyOnWifi` | качать только по Wi-Fi |

GTFS-источник без поездок не скачивается. Изменение остановок источника сразу пересобирает его расписание,
изменение одной надписи — нет.
Старое поле `timetable` (один GTFS) читается по-прежнему: если `sources` пуст, это источник с id `gtfs`.

### `journeys`: поездки
`id` (для ссылок из других настроек), `label` (заголовок на виджете), `from`, `to`: имя остановки
(в GTFS ещё и `stop_id`), `source`: id источника (нет = первый источник).
Имя сравнивается без регистра, диакритики и знаков: `Gdansk Glowny` = `Gdańsk Główny`.

### `display`
| Поле | Смысл |
|---|---|
| `departuresPerJourney` | сколько рейсов максимум (маленький виджет покажет меньше, если не помещаются) |
| `lookaheadHours` | на сколько часов вперёд искать рейсы |
| `countdown` | «сколько осталось»: `long` («через 9 мин»), `short` («9 мин», по умолчанию), `tiny` («9 м»), `minimal` («9′»), `none`. Общий формат выбирается и на экране приложения; узкий виджет укорачивает его сам в этом же порядке. При `tiny` и короче узкий виджет пишет и подсказку «7 м» вместо «7 мин.» |
| `refreshButton` | маленькая кнопка «обновить» в правом верхнем углу виджета (по умолчанию `true`); у каждого профиля своя |

### `selector`: какое направление показывать без нажатий
```json
{ "type": "all" }
{ "type": "time-of-day", "rules": [
    { "from": "04:00", "to": "13:00", "journeys": ["to-gdynia"] },
    { "from": "13:00", "to": "04:00", "journeys": ["to-gdansk"], "days": [] }
  ], "fallback": { "type": "all" } }
{ "type": "nearest", "maxDistanceMeters": 2000, "fallback": { "type": "all" } }
```
- `time-of-day`: первое подходящее правило, у которого есть поездки этого профиля (нет такого → `fallback`); окно может переходить через полночь; `days` = `MONDAY`..`SUNDAY`.
- `nearest`: поездки от ближайшей станции не дальше `maxDistanceMeters`; без GPS или далеко → `fallback`.
- `fallback` — любой selector, можно вкладывать (`nearest` → `time-of-day` → `all`).

### `adjusters`: корректировка времени (применяются по порядку, поправки суммируются)
- `live`: живые опоздания. `cacheMinutes` — не чаще раза в N минут (~3 МБ за загрузку, `docs/DATA-SOURCES.md`),
  `onlyOnWifi` — не тратить мобильный трафик: в новом конфиге включено, в `live on` без `wifi-only` — нет (ADR 0010).
  Без сети или без Wi-Fi показывается расписание и подсказка, почему нет опозданий.
  Загрузка не удалась или идёт дольше 40 секунд — повтор не раньше чем через 2 минуты (ADR 0009).
- `manual`: `minutes` (может быть отрицательным), `journeys` (`[]` = все), окно `from`/`to` (`"07:00"`..`"09:00"`).
  Можно несколько записей `manual`, например разные поправки утром и вечером.

### `hints`: подсказки
- `leave-in`: `walkMinutes` по `id` поездки → «Выходи через N мин», рейсы, на которые не успеть, зачёркнуты.
- `gap`: предупреждение, если до следующего рейса ≥ `minutes`.
- `timetable-freshness`: предупреждение за `warnDays` дней до конца расписания.

Любой механизм отключается через `"enabled": false` или удалением записи.

### `profiles`: профили виджетов
```json
{ "id": "bus", "name": "Автобус PKS", "journeys": ["bus-to-gdansk", "bus-to-pruszcz"],
  "display": { "departuresPerJourney": 3, "countdown": "minimal" },
  "selector": { "type": "time-of-day", "rules": [ { "from": "04:00", "to": "13:00", "journeys": ["bus-to-gdansk"] } ] },
  "hints": [ { "type": "leave-in", "walkMinutes": { "bus-to-gdansk": 5 } } ] }
```
`journeys` пусто = все поездки. `display`, `selector`, `adjusters`, `hints` не заданы = общие значения из корня.
Нет профилей = один профиль `default` со всеми поездками. Какой виджет какой профиль показывает, хранится на
телефоне отдельно (`widgets.json`), не в конфиге: id виджетов у каждого телефона свои.
