# Разработка

## Требования

- JDK 17+ (подойдёт JBR из Android Studio: `%LOCALAPPDATA%\Programs\Android Studio\jbr`).
- Android SDK (platform 35) — только для модуля `ui:android`.
- Gradle не нужен: `gradlew` / `gradlew.bat` скачает 8.11.1.

## Команды

| Что | Команда |
|---|---|
| Все тесты | `gradlew test` |
| Тесты одного модуля | `gradlew :mechanisms:hints:test` |
| APK (debug) | `gradlew :ui:android:assembleDebug` |
| Android lint | `gradlew :ui:android:lintDebug` |
| Покрытие (JVM-модули) | `gradlew koverXmlReport koverLog`, HTML: `gradlew koverHtmlReport` → `build/reports/kover/html` |
| Релиз APK на GitHub | версия в `ui/android/build.gradle.kts` + `CHANGELOG.md`, затем `git tag vX.Y.Z` и `git push origin vX.Y.Z` |

После отправки тега workflow соберёт release APK, создаст GitHub Release и приложит APK к нему.
Тег должен совпадать с `versionName` без начальной `v` (например, `versionName = "0.4.0"` → `v0.4.0`).

## Дымовой тест на реальных данных

```bash
curl -o /tmp/pt.zip https://mkuran.pl/gtfs/polish_trains.zip
TG_REAL_GTFS=/tmp/pt.zip TG_REAL_LIVE=1 ./gradlew :engine:assembly:test --tests '*RealFeedSmokeTest*' --rerun-tasks -i
```

Печатает ближайшие отправления обеих поездок по умолчанию и подсказки; падает, если хотя бы у одной
поездки нет рейсов. Без `TG_REAL_GTFS` тест ничего не делает (чтобы `gradlew test` работал офлайн).

## Эмулятор (проверка виджета без телефона)

```bash
emulator -avd <имя> -no-window -no-audio
adb install -r ui/android/build/outputs/apk/debug/android-debug.apk
adb shell am start -n transitglance.android/.MainActivity
adb shell uiautomator dump /sdcard/ui.xml && adb shell cat /sdcard/ui.xml   # текст на экране
```

В Git Bash перед `adb shell ... /sdcard/...` нужно `export MSYS_NO_PATHCONV=1`.

Скриншоты (`adb exec-out screencap -p > s.png`) пустые при `-no-window`: для визуальной проверки
запускать эмулятор с окном. Изменить размер виджета: долгое нажатие
`adb shell input touchscreen swipe X Y X Y 2000`, затем тянуть маркер рамки `swipe` с длительностью 1500.

**Перед выпуском APK** с изменениями виджета: проверить 2×1, 4×1 и 4×2 на эмуляторе (скриншоты + лог
`adb logcat -s TransitGlance`). Требование владельца.

## Тесты: где и какие

Каждый модуль тестирует себя сам, без сети и без Android: время задаётся `Clock.fixed`,
сеть — фейковым `HttpGet`, GTFS — маленьким zip, собранным в тесте.
