# ADR 0003: Android без AndroidX/Compose/WorkManager

- Статус: принято
- Дата: 2026-12-14

## Контекст

Нужен очень простой виджет. Glance/Compose и WorkManager удобны, но добавляют десятки зависимостей,
увеличивают APK и время сборки.

## Решение

Только фреймворк Android: `AppWidgetProvider` + `RemoteViews`, `AlarmManager.RTC` для ежеминутного
обновления, `JobScheduler` для фонового скачивания, обычная `Activity` с UI из кода.
Единственная библиотека — `kotlinx-serialization-json` (уже в движке).

## Последствия

- APK ~1.2 МБ (debug), сборка быстрая.
- Экран настроек простой, без Material-дизайна. Если понадобится красивый UI — отдельный модуль UI, ADR.
