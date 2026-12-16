# Формат таблицы линий (`source-table`)

Для перевозчиков без GTFS: расписание переписывается из бумажного/PDF вида «остановки × рейсы».
Модель: `mechanisms/source-table/StopTable.kt`. Пример: `data/tables/pks-starogard.json`.

```json
{
  "format": 1,
  "operator": "PKS Starogard Gdański S.A.",
  "source": "https://pks-starogard.pl/rozklady-jazdy-starogard-gd/",
  "checkedAt": "2026-12-16",
  "timeZone": "Europe/Warsaw",
  "validFrom": "2026-01-01",
  "validUntil": null,
  "holidays": "PL",
  "dayTypes": {
    "weekdays":  { "days": ["MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY"], "onHolidays": false },
    "saturdays": { "days": ["SATURDAY"], "onHolidays": false },
    "sundays":   { "days": ["SUNDAY"], "onHolidays": true }
  },
  "notes": {
    "m":  { "text": "nie kursuje w Wigilię i Sylwestra", "skip": ["12-24", "12-31"] },
    "NR": { "text": "kursuje dodatkowo w Nowy Rok", "add": ["01-01"] }
  },
  "patterns": [
    { "line": "400", "dayType": "weekdays",
      "stops": ["Starogard Gd., \"Polpharma\"", "Pruszcz Gd., Matejki", "Gdańsk, D.A."],
      "trips": [
        { "times": "4:45 5:26 6:18" },
        { "notes": ["m"], "times": "21:21 - 22:10" }
      ] }
  ]
}
```

## Правила

| Поле | Смысл |
|---|---|
| `dayTypes` | код типа дней → дни недели и `onHolidays` (ходит ли в праздник, в любой день недели) |
| `holidays` | `PL` — ustawowo wolne (с 2025 и 24.12), `none` — без праздников |
| `notes` | пометки из легенды: `skip` — не ходит, `add` — ходит дополнительно. Даты: `MM-dd`, `yyyy-MM-dd`, `easter`, `easter+1` |
| `patterns[].stops` | остановки по порядку, как строки таблицы |
| `patterns[].trips[].times` | колонка рейса: время на каждой остановке через пробел, `-` = не останавливается; после полуночи `24:10` |
| `validFrom`/`validUntil` | вне периода рейсов нет; `validUntil` включает подсказку `timetable-freshness` |

Порядок проверки даты: `add` пометки → `skip` пометки → праздник (`onHolidays`) → день недели.

Рейс подходит поездке пользователя, если останавливается на «от», а **после** неё на «до».
Имена сравниваются без регистра, диакритики и знаков (`StopNames` в ядре): «Gdańska/ D.A.» = «Gdańska D.A.».

Файл проверяется при загрузке: число времён = числу остановок, известные `dayType` и пометки.

## Откуда берутся данные

`tools/pdf-timetable/` — извлечение из PDF перевозчика (README там же). Встроенные таблицы лежат в
`data/tables/` и попадают в APK как assets; в конфиге это `builtin:<имя файла без .json>`.
Таблица может лежать и по адресу `https://...`: тогда приложение скачивает её и обновляет раз в `maxAgeDays`.
