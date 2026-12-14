# ADR 0004: CI на GitHub Actions и покрытие через Kover

- Статус: принято
- Дата: 2026-12-14

## Контекст

Репозиторий публикуется на GitHub. Нужна видимая проверка каждого коммита (тесты, Android-сборка, lint),
измеримое покрытие и безопасность, плюс готовый APK для установки без Android Studio.

## Решение

- `.github/workflows/ci.yml`: JVM-тесты (Linux/Windows/macOS × JDK 17/21), покрытие, Android lint + debug APK.
- Покрытие: Gradle-плагин `org.jetbrains.kotlinx.kover` (только сборка, в APK не попадает), сводный отчёт
  `./gradlew koverXmlReport` по JVM-модулям, отправка в Codecov.
- `codeql.yml` (Kotlin + workflows), `scorecard.yml` (OpenSSF), Dependabot раз в месяц.
- `release.yml`: тег `vX.Y.Z` → GitHub Release с APK и заметками из `CHANGELOG.md`.

## Последствия

- Новые *плагины сборки* допустимы без ADR только для CI/качества; *runtime*-зависимости по-прежнему через ADR.
- Покрытие Android-модуля в отчёт не входит (логика там тонкая, `WidgetLayout` покрыт своим тестом).
- Release-APK пока подписан debug-ключом (ADR 0003, docs/ANDROID.md): для своего телефона, не для Google Play.
