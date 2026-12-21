# Подпись релиза: постоянный ключ

Почему: ADR 0007. Коротко — APK, подписанный другим ключом, Android не ставит поверх установленного
(`INSTALL_FAILED_UPDATE_INCOMPATIBLE`, в Obtainium `failedConflicts`). Все релизы подписываются одним ключом.

| Что | Где |
|---|---|
| Keystore (секрет) | у владельца вне репозитория, по умолчанию `%USERPROFILE%\.transit-glance\transit-glance-release.jks` |
| Пароль (секрет) | менеджер паролей владельца |
| Секреты CI | `TG_RELEASE_KEYSTORE_BASE64` (keystore в base64), `TG_RELEASE_STORE_PASSWORD` |
| Отпечаток (не секрет) | `ui/android/release-certificate.sha256`, проверяет `tools/release-signing/check-apk-certificate.sh` |
| Alias ключа | `transit-glance` (пароль ключа = пароль keystore, PKCS12) |

## Один раз: создать ключ (👤 владелец)

Нужны JDK 17+ (или jbr из Android Studio) и `gh auth login`. В корне клона, на свежем `main`:

```powershell
./tools/release-signing/New-ReleaseKey.ps1
```

Скрипт спросит пароль дважды, создаст keystore (существующий не перезаписывает), запишет отпечаток в
`ui/android/release-certificate.sha256` и поставит оба секрета в `Ig-v-k/transit-glance`.

1. Сохранить keystore и пароль в менеджере паролей (и копию вне компьютера). **Потеря = переустановка у всех.**
2. Закоммитить отпечаток: `git commit -am "build: отпечаток ключа релиза" && git push`.
3. Выпустить версию из `ui/android/build.gradle.kts` (`versionName`): `git tag v0.5.2 && git push origin v0.5.2`.
4. Workflow `release` должен быть зелёным, шаг «check APK certificate»: «Подпись APK совпадает с ключом релиза».

Без секретов или с другим ключом workflow падает, и Release не создаётся.

## Один раз: перейти на телефоне

Старые версии (до 0.5.2) подписаны случайными debug-ключами, поверх них новая не встанет.

1. В приложении «Конфиг текстом» → скопировать весь текст (сохранить в заметки).
2. Удалить Transit Glance (виджеты с экрана пропадут).
3. Obtainium → приложение → установить 0.5.2 (или APK из Releases вручную).
4. Вставить конфиг обратно, добавить виджеты, при желании снова «Обновлять каждую минуту» (ADR 0006).

Дальше обновления ставятся поверх, конфиг сохраняется.

## Локальная сборка с ключом релиза

```powershell
$env:TG_RELEASE_KEYSTORE = "$HOME\.transit-glance\transit-glance-release.jks"
$env:TG_RELEASE_STORE_PASSWORD = "<пароль>"
.\gradlew.bat :ui:android:assembleRelease
```

Без `TG_RELEASE_KEYSTORE` release подписывается debug-ключом этого компьютера: на свой телефон поставить можно,
поверх версии из Releases — нет. Для проверок на телефоне есть debug-сборка `transitglance.android.dev`.

## Если ключ утёк или потерян

Создать новый (`-KeystorePath` на новый файл), обновить секреты и отпечаток, выпустить версию и предупредить
в CHANGELOG: всем пользователям снова один раз удалить и поставить приложение.
