# pdf-timetable: таблица линий из PDF перевозчика

Инструмент разработчика (в приложение не входит): PDF-расписания вида «остановки × рейсы» →
`data/tables/<имя>.json` в формате `docs/TABLE-FORMAT.md`. Сделан для PKS Starogard Gdański (ADR 0005).

## Как работает

1. `extract.py` читает слова PDF с координатами (pdfplumber). Колонка рейса = метка над ней
   (`U`, `Um`, `Ubm`, `UNR`, `RV`…), время относится к ближайшей метке по x. Буквы после `U`/`R`/`V` — пометки
   из легенды (`m`, `a`, `b`, `NR`), тип дней — из заголовка таблицы (`DNI POWSZEDNIE`, `SOBOTY`, `NIEDZIEL…`).
2. `build_table.py` приводит имена остановок к одному написанию и добавляет шапку из `*.meta.json`
   (перевозчик, типы дней, расшифровка пометок из легенды PDF).

## Обновление PKS Starogard

```bash
python -m venv .venv && .venv/Scripts/pip install pdfplumber        # один раз
# PDF: страница линии https://pks-starogard.pl/rozklad/linia-400/ → ссылка на rozklad_400.pdf
.venv/Scripts/python -I extract.py 400.pdf=400 401.pdf=401 402.pdf=402 430s.pdf=430S 443.pdf=443 445.pdf=445 447.pdf=447 > draft.json
.venv/Scripts/python -I build_table.py draft.json pks-starogard.meta.json > ../../data/tables/pks-starogard.json
```

Предупреждения `extract.py` (stderr) — время далеко от колонки или два времени в одной колонке — смотреть глазами
по PDF. После сборки: `gradlew :mechanisms:source-table:test` (тест на настоящем файле) и выборочная сверка с PDF.
Сейчас в файле линии 400, 401, 402, 430S, 443, 445, 447. Если в легенде появилась
новая пометка, добавь её в `pks-starogard.meta.json` (иначе загрузка таблицы упадёт с понятной ошибкой).
