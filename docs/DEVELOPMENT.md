# Разработка

## Требования

- JDK 17+ (подойдёт JBR из Android Studio: `%LOCALAPPDATA%\Programs\Android Studio\jbr`).
- Android SDK (platform 35) — только для модуля `ui:android`.
- Gradle не нужен: `gradlew` / `gradlew.bat` скачает нужную версию (`gradle/wrapper/gradle-wrapper.properties`).

## Команды

| Что | Команда |
|---|---|
| Все тесты | `gradlew test` |
| Тесты одного модуля | `gradlew :mechanisms:hints:test` |
| APK (debug) | `gradlew :ui:android:assembleDebug` |
| Правила проекта и документации | `gradlew :quality:project-rules:test` |
| Android lint | `gradlew :ui:android:lintDebug` |
| Покрытие (JVM-модули) | `gradlew koverXmlReport koverLog`, HTML: `gradlew koverHtmlReport` → `build/reports/kover/html` |
| Релиз APK на GitHub | После попадания изменений в `main`: проверить совпадение версии в `ui/android/build.gradle.kts` и `CHANGELOG.md`, затем отрепетировать (Actions → release → Run workflow: соберёт и проверит подпись, но не выпустит), создать и отправить тег `vX.Y.Z` (`git tag vX.Y.Z`; `git push origin vX.Y.Z`). Workflow `release` соберёт APK и создаст GitHub Release. |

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
adb shell am start -n transitglance.android.dev/transitglance.android.MainActivity
adb shell uiautomator dump /sdcard/ui.xml && adb shell cat /sdcard/ui.xml   # текст на экране
```

Debug-сборка — отдельное приложение `transitglance.android.dev` («Transit Glance dev»): ставится на свой телефон
рядом с рабочей версией (у той другая подпись), не трогая её конфиг и виджеты. Release остаётся `transitglance.android`.

В Git Bash перед `adb shell ... /sdcard/...` нужно `export MSYS_NO_PATHCONV=1`.

Скриншоты (`adb exec-out screencap -p > s.png`) пустые при `-no-window`: для визуальной проверки
запускать эмулятор с окном. Изменить размер виджета: долгое нажатие
`adb shell input touchscreen swipe X Y X Y 2000`, затем тянуть маркер рамки `swipe` с длительностью 1500.

**Перед выпуском APK** с изменениями виджета: проверить 2×1, 4×1 и 4×2 на эмуляторе (скриншоты + лог
`adb logcat -s TransitGlance`). Требование владельца.

## Тесты: где и какие

Каждый модуль тестирует себя сам, без сети и без Android: время задаётся `Clock.fixed`,
сеть — фейковым `HttpGet`, GTFS — маленьким zip, собранным в тесте.
