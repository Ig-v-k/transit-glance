# Источники данных

Проверено 2026-12-14.

## Расписание: GTFS `polish_trains`

- URL: `https://mkuran.pl/gtfs/polish_trains.zip` (~30 МБ zip, ~110 МБ распакованный).
- Автор сборки: Mikołaj Kuranowski ([mkuran.pl/gtfs](https://mkuran.pl/gtfs/)); данные PKP PLK и перевозчиков.
- Покрывает все польские железные дороги, в т. ч. `agency_id = SKMT` (PKP SKM w Trójmieście).
- Окно действия ~30 дней (`feed_info.feed_end_date`), обновляется ежедневно. Отсюда `maxAgeDays = 7`.
- Особенности: только `calendar_dates.txt` (без `calendar.txt`, но импортёр поддерживает оба);
  станции = `location_type=1`, платформы = дочерние `stop_id` вида `<станция>_RAIL_1_501`.
- `pickup_type` / `drop_off_type` заполнены: ~20 тысяч остановок без посадки, такие рейсы не показываем.
- Два рейса SKM в одну минуту — не дубль: S1 и RE31/R3 с разных платформ (проверено 2027-01-01, И-23).
- Станция в конфиге задаётся именем (`stop_name`) или `stop_id`.
- Официальная страница открытых данных SKM: <https://bip.skm.pkp.pl/otwarte-dane>.

## Живые опоздания: `polish_trains/updates.json`

- URL: `https://mkuran.pl/gtfs/polish_trains/updates.json` (вся Польша). Есть и `updates.pb` (GTFS-RT).
- Размер 2027-01-01: JSON 2,85 МБ по сети и 32,6 МБ после распаковки; `updates.pb` — 6,16 МБ, сервер его не сжимает (ADR 0010).
- Мерить так, как качает телефон, то есть со сжатием: `curl -s -H "Accept-Encoding: gzip" -o /dev/null -w "%{size_download}" <URL>`.
- Формат: `trip_updates[]` → `trip_id`, `start_date`, `agency_id`, `stop_times[]` → `stop_sequence`,
  `arrival`, `departure` (ISO-8601 с зоной), `confirmed`, `platform`.
- `trip_id` и `stop_sequence` совпадают со статическим GTFS: так сопоставляются рейсы.
- Расход трафика: весь файл за каждую загрузку, поэтому кэш (`cacheMinutes`) и опция «только Wi-Fi».

## Автобусы PKS Starogard Gdański (проверено 2026-12-16)

- GTFS нет: ни у перевозчика, ни в Transitous (`feeds/pl.json`), ни на mkuran.pl, ни на dane.gov.pl.
- Расписания: PDF по линиям, ссылки со страницы <https://pks-starogard.pl/rozklady-jazdy-starogard-gd/>
  (страница линии `https://pks-starogard.pl/rozklad/linia-400/` встраивает `.../Pliki/Rozkłady/rozklad_400.pdf`).
- В таблице линии 400, 401, 402, 430S, 443, 445, 447 (все до Gdańsk, D.A.); другие добавляются тем же инструментом.
- В приложении: таблица `data/tables/pks-starogard.json` (`builtin:pks-starogard`), формат `docs/TABLE-FORMAT.md`,
  извлечение `tools/pdf-timetable/`. Действует с 01.01.2026, дата окончания в PDF не указана.

## Другие источники на будущее

- ZTM Gdańsk (автобусы, трамваи): GTFS на Transitland `f-ztm~gdansk`, есть и GTFS-RT.
- ZTM Gdynia: Transitland `f-ztm~gdynia`.
