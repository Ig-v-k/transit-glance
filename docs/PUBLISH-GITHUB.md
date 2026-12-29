# Публикация на GitHub: план для Copilot и владельца

> **Выполнено:** репозиторий опубликован, релизы выходят по тегу. Остались по желанию шаги 7 (скриншот) и 8 (защита ветки).
> Как выпускать новую версию: `docs/DEVELOPMENT.md`, «Команды»; ключ подписи: `docs/RELEASE-SIGNING.md`.

Ветка `docs/github-polish` (бандл `transit-glance-github-polish.bundle`) уже содержит CI, бейджи, LICENSE.
Этот файл — пошаговый план на машине владельца. **Copilot** выполняет шаги с пометкой 🤖, **владелец** — 👤
(вход в аккаунты, токены, решения). Copilot не выполняет шаги 👤 сам и не просит прислать токен в чат.

Репозиторий: `Ig-v-k/transit-glance`, ветка по умолчанию `main`. Если имя другое — 🤖 заменить
`Ig-v-k/transit-glance` во всех ссылках `README.md` перед push.

## 0. Подготовка

- 👤 Установлены `git`, `gh` (GitHub CLI), JDK 17+; выполнен `gh auth login` (браузер).
- 👤 Положить бандл рядом с клоном, сказать Copilot путь к нему.

## 1. Забрать изменения из бандла

🤖 В каталоге проекта (или `git clone <бандл> transit-glance`, если клона нет):

```bash
git bundle verify <путь>/transit-glance-github-polish.bundle
git fetch <путь>/transit-glance-github-polish.bundle 'refs/heads/*:refs/remotes/bundle/*'
git switch main
git merge --ff-only bundle/docs/github-polish
./gradlew test koverXmlReport        # должно быть зелёным
```

Если `--ff-only` не проходит (на `main` есть свои коммиты) — 🤖 остановиться и спросить владельца.

## 2. Создать репозиторий и опубликовать

🤖 Если репозитория на GitHub ещё нет:

```bash
gh repo create Ig-v-k/transit-glance --public --source . --remote origin --push \
  --description "Glanceable Android home-screen widget for the next train or bus: offline GTFS timetable, optional live delays, modular Kotlin engine"
```

Если есть: `git remote add origin https://github.com/Ig-v-k/transit-glance.git` (если нет remote),
затем `git push -u origin main`. 👤 подтверждает push (публичный репозиторий — это публикация).

## 3. Описание, topics, настройки

🤖

```bash
gh repo edit Ig-v-k/transit-glance \
  --description "Glanceable Android home-screen widget for the next train or bus: offline GTFS timetable, optional live delays, modular Kotlin engine" \
  --add-topic android,kotlin,widget,homescreen-widget,gtfs,gtfs-realtime,public-transport,transit,timetable,offline-first,gdansk,trojmiasto,skm \
  --enable-issues --enable-wiki=false --enable-projects=false \
  --delete-branch-on-merge
```

## 4. Codecov (бейдж покрытия)

- 👤 Войти на https://codecov.io через GitHub, включить репозиторий `transit-glance`, скопировать
  upload-токен (Settings → General).
- 👤 Сохранить токен как секрет (Copilot его не видит): `gh secret set CODECOV_TOKEN -R Ig-v-k/transit-glance`
  и вставить токен в приглашение.
- 🤖 Перезапустить CI: `gh workflow run ci.yml -R Ig-v-k/transit-glance`.

## 5. Проверить workflows

🤖 `gh run list -R Ig-v-k/transit-glance --limit 10`, дождаться `ci`, `codeql`, `scorecard`
(`gh run watch <id>`). Упавший — `gh run view <id> --log-failed`, исправить, коммит `build: ...`,
push. Чего проверить нельзя без владельца — описать ему.

Известные места риска: `lintDebug` на CI (новые предупреждения как ошибки), CodeQL `build-mode: manual`
(команда `./gradlew assemble`), Windows-раннер (`./gradlew` в bash).

## 6. Первый релиз APK

- 👤 Решить: выпускать `v0.3.0` (версия уже в `ui/android/build.gradle.kts` и `CHANGELOG.md`).
- 🤖 `git tag v0.3.0 && git push origin v0.3.0`, затем `gh run watch` для `release`;
  проверить, что в Releases есть `transit-glance-v0.3.0.apk` и заметки.
  После этого оживут бейджи Release и APK downloads.

## 7. Скриншот виджета в README

- 👤 Сделать скриншот виджета с телефона (или эмулятора с окном, размеры 4×1 и 4×2).
- 🤖 Сохранить как `docs/widget.png` (до ~300 КБ), вставить в README под слоганом вместо или над ASCII-схемой:
  `![Виджет на главном экране](docs/widget.png)`; коммит `docs: скриншот виджета`, push.

## 8. Защита ветки (по желанию, плюс к Scorecard)

👤 Settings → Branches → Add rule для `main`: require status checks (`test`, `android`), без force push.
Или 🤖 через `gh api` по просьбе владельца.

## 9. Итог

🤖 Проверить README на GitHub: все бейджи рисуются (Hits-of-Code и строки кода появляются через несколько
минут после первого push). Дописать запись в `docs/JOURNAL.md` (что опубликовано, ссылка на первый релиз),
обновить `docs/ROADMAP.md`, коммит `docs: публикация на GitHub`, push.
👤 Принять результат.
