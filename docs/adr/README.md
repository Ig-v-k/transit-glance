# Архитектурные решения (ADR)

Решение, которое неочевидно или дорого отменить: контекст, что решили, что отвергли, последствия.
Новое — следующий номер и строка здесь (проверяет `:quality:project-rules`). Принятое не переписывают: новое решение
ссылается на старое.

| ADR | О чём |
|---|---|
| [0001](0001-ports-and-mechanisms.md) | порты ядра и независимые механизмы |
| [0002](0002-offline-compact-timetable.md) | офлайн-расписание: из GTFS только поездки пользователя |
| [0003](0003-android-without-extra-libraries.md) | Android без AndroidX, Compose и WorkManager |
| [0004](0004-ci-and-coverage.md) | CI, покрытие, релизы APK |
| [0005](0005-table-source-for-operators-without-gtfs.md) | таблица линий для перевозчиков без GTFS |
| [0006](0006-widget-updates-and-android-standby.md) | ежеминутное обновление виджета и ограничения фона |
| [0007](0007-permanent-release-signing-key.md) | постоянный ключ подписи релиза |
| [0008](0008-sharing-config-as-file.md) | конфиг передаётся файлом с компактным текстом |
