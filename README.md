# Transit Glance

[![ci](https://github.com/Ig-v-k/transit-glance/actions/workflows/ci.yml/badge.svg)](https://github.com/Ig-v-k/transit-glance/actions/workflows/ci.yml)
[![codecov](https://codecov.io/gh/Ig-v-k/transit-glance/branch/main/graph/badge.svg)](https://codecov.io/gh/Ig-v-k/transit-glance)
[![CodeQL](https://github.com/Ig-v-k/transit-glance/actions/workflows/codeql.yml/badge.svg)](https://github.com/Ig-v-k/transit-glance/actions/workflows/codeql.yml)
[![OpenSSF Scorecard](https://api.scorecard.dev/projects/github.com/Ig-v-k/transit-glance/badge)](https://scorecard.dev/viewer/?uri=github.com/Ig-v-k/transit-glance)
[![Hits-of-Code](https://hitsofcode.com/github/Ig-v-k/transit-glance?branch=main)](https://hitsofcode.com/github/Ig-v-k/transit-glance/view?branch=main)
[![Lines of code](https://img.shields.io/endpoint?url=https://ghloc.vercel.app/api/Ig-v-k/transit-glance/badge&label=lines%20of%20code)](https://ghloc.vercel.app/Ig-v-k/transit-glance?branch=main)

[![Release](https://img.shields.io/github/v/release/Ig-v-k/transit-glance?sort=semver)](https://github.com/Ig-v-k/transit-glance/releases/latest)
[![APK downloads](https://img.shields.io/github/downloads/Ig-v-k/transit-glance/total?label=APK%20downloads)](https://github.com/Ig-v-k/transit-glance/releases)
[![Kotlin 2.5](https://img.shields.io/badge/kotlin-2.5-7f52ff?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Android 8.0+](https://img.shields.io/badge/android-8.0%2B%20(API%2026)-3ddc84?logo=android&logoColor=white)](docs/ANDROID.md)
[![JDK 17 | 21](https://img.shields.io/badge/jdk-17%20%7C%2021-informational?logo=openjdk)](https://github.com/Ig-v-k/transit-glance/actions/workflows/ci.yml)
[![Runtime dependencies: 1](https://img.shields.io/badge/runtime%20dependencies-1-brightgreen)](docs/adr/0003-android-without-extra-libraries.md)
[![Offline first](https://img.shields.io/badge/offline-first-blue)](docs/adr/0002-offline-compact-timetable.md)
[![Last commit](https://img.shields.io/github/last-commit/Ig-v-k/transit-glance/main)](https://github.com/Ig-v-k/transit-glance/commits/main)
[![License: MIT](https://img.shields.io/badge/license-MIT-green.svg)](LICENSE)

*A glanceable Android home-screen widget for the next train or bus: offline GTFS timetable, optional live delays,
modular Kotlin engine.*

Посмотрел на телефон и сразу видишь, когда ближайший поезд (автобус, трамвай). Нажимать ничего не нужно.

Первый профиль: **N1 ⇄ N2**. Встроено расписание автобусов **PKS Starogard Gdański**. Код ни от SKM,
ни от PKS не зависит: остановки «от → до», перевозчик и источник данных задаются в конфиге, у каждого виджета
свой профиль.

```
┌──────────────────────────────────────────────┐
│ → N1          → N2                           │
│ Выходи через 4 мин     Выходи через 1 мин    │
│ 12:19     через 11 мин 12:20 +2 через 12 мин │
│ 12:29     через 21 мин 12:30    через 22 мин │
│ 12:39     через 31 мин 12:40    через 32 мин │
│ обновлено 12:08                              │
└──────────────────────────────────────────────┘
```

## Что умеет

| Механизм | Что делает | Настройка |
|---|---|---|
| Офлайн-расписание (GTFS) | работает без интернета; само обновляется раз в неделю, по умолчанию только по Wi-Fi | `sources[type=gtfs]` |
| Таблица линий | перевозчики без GTFS (PKS Starogard): расписание из PDF, встроено в приложение | `sources[type=table]` |
| Профили виджетов | у каждого виджета свои поездки и настройки; поезд и автобус на одном виджете | `profiles` |
| Выбор направления | оба / по времени суток / по GPS (ближайшая станция) | `selector` |
| Живые опоздания | подгружает опоздания из интернета (выключено по умолчанию) | `adjusters[type=live]` |
| Ручная поправка | «+2 минуты ко всем» или только в часы пик | `adjusters[type=manual]` |
| Подсказки | «выходи через N мин», «не успеть», «дальше перерыв 40 мин», «расписание кончается» | `hints` |
| Поделиться | рейс — строкой в мессенджер; весь конфиг — файлом, другой человек открывает его у себя | экран приложения |

Все механизмы независимы: каждый включается, выключается и настраивается отдельно (`docs/CONFIG.md`).
На телефоне всё настраивается компактным текстом: `journey bus-to-gdansk pks "Pruszcz Gd., Matejki" > "Gdańsk, D.A."`.

## Быстрый старт

- Собрать APK и поставить на телефон: [docs/ANDROID.md](docs/ANDROID.md)
- Разработка, тесты, сборка: [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md)

## Документация

| Документ | Для чего |
|---|---|
| [AGENTS.md](AGENTS.md) | правила работы для AI-агентов (и людей): с чего начать, что обновлять |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | модули, порты, правила зависимостей |
| [docs/CONFIG.md](docs/CONFIG.md) | все настройки пользователя |
| [docs/HOWTO-new-mechanism.md](docs/HOWTO-new-mechanism.md) | как добавить механизм или UI |
| [docs/DATA-SOURCES.md](docs/DATA-SOURCES.md) | откуда данные, лицензии, форматы |
| [docs/TABLE-FORMAT.md](docs/TABLE-FORMAT.md) | формат таблицы линий (перевозчики без GTFS) |
| [docs/adr/](docs/adr/README.md) | архитектурные решения и их причины |
| [docs/ROADMAP.md](docs/ROADMAP.md) | контроль разработки: что сделано, в работе, дальше |
| [docs/IDEAS.md](docs/IDEAS.md) | идеи и фичи: категории, статус, решение владельца |
| [docs/JOURNAL.md](docs/JOURNAL.md) | журнал сессий разработки |
| [CHANGELOG.md](CHANGELOG.md) | изменения по версиям |
| [docs/adr/0004](docs/adr/0004-ci-and-coverage.md) | CI, покрытие, релизы APK |
| [docs/PUBLISH-GITHUB.md](docs/PUBLISH-GITHUB.md) | публикация на GitHub: шаги для агента и владельца |
| [docs/RELEASE-SIGNING.md](docs/RELEASE-SIGNING.md) | постоянный ключ подписи APK (ADR 0007) |

Данные: расписание © PKP SKM w Trójmieście / PKP PLK, GTFS собирает Mikołaj Kuranowski
([mkuran.pl/gtfs](https://mkuran.pl/gtfs/)); автобусы — по расписаниям PKS Starogard Gdański S.A.
([pks-starogard.pl](https://pks-starogard.pl/rozklady-jazdy-starogard-gd/)). Подробнее: `docs/DATA-SOURCES.md`.

## Лицензия

[MIT](LICENSE). Готовый APK: [Releases](https://github.com/Ig-v-k/transit-glance/releases/latest) (собирается из тега `vX.Y.Z`).
