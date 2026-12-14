# Источники данных

Проверено 2026-12-14.

## Расписание: GTFS `polish_trains`

- URL: `https://mkuran.pl/gtfs/polish_trains.zip` (~30 МБ zip, ~110 МБ распакованный).
- Автор сборки: Mikołaj Kuranowski ([mkuran.pl/gtfs](https://mkuran.pl/gtfs/)); данные PKP PLK и перевозчиков.
- Покрывает все польские железные дороги, в т. ч. `agency_id = SKMT` (PKP SKM w Trójmieście).
- Окно действия ~30 дней (`feed_info.feed_end_date`), обновляется ежедневно. Отсюда `maxAgeDays = 7`.
- Особенности: только `calendar_dates.txt` (без `calendar.txt`, но импортёр поддерживает оба);
  станции = `location_type=1`, платформы = дочерние `stop_id` вида `7567_RAIL_1_501`.
- Нужные станции: `7567` Gdańsk Przymorze-Uniwersytet, `258458` Gdańsk Śródmieście.
- Официальная страница открытых данных SKM: <https://bip.skm.pkp.pl/otwarte-dane>.

## Живые опоздания: `polish_trains/updates.json`

- URL: `https://mkuran.pl/gtfs/polish_trains/updates.json` (~3.7 МБ, вся Польша). Есть и `updates.pb` (GTFS-RT).
- Формат: `trip_updates[]` → `trip_id`, `start_date`, `agency_id`, `stop_times[]` → `stop_sequence`,
  `arrival`, `departure` (ISO-8601 с зоной), `confirmed`, `platform`.
- `trip_id` и `stop_sequence` совпадают со статическим GTFS: так сопоставляются рейсы.
- Расход трафика: ~3.7 МБ за загрузку, поэтому кэш (`cacheMinutes`) и опция «только Wi-Fi».

## Другие источники на будущее

- ZTM Gdańsk (автобусы, трамваи): GTFS на Transitland `f-ztm~gdansk`, есть и GTFS-RT.
- ZTM Gdynia: Transitland `f-ztm~gdynia`.
