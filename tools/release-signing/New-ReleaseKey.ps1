<#
.SYNOPSIS
    Создаёт постоянный ключ подписи релиза transit-glance (ADR 0007, docs/RELEASE-SIGNING.md).

.DESCRIPTION
    Один раз на всё время жизни приложения: ключ сменить нельзя без переустановки у всех пользователей.
    1. keytool создаёт keystore PKCS12 (RSA 4096, 100 лет) вне репозитория; существующий не перезаписывается.
    2. SHA-256 сертификата записывается в ui/android/release-certificate.sha256 (его проверяет release-workflow).
    3. Через gh ставятся секреты TG_RELEASE_KEYSTORE_BASE64 и TG_RELEASE_STORE_PASSWORD (без -SkipSecrets).
    Пароль вводится в скрипт и в чат/коммиты не попадает. Keystore и пароль сохрани в менеджере паролей.
    -GeneratePassword: случайный пароль в файл <keystore>.password.txt (без ввода с клавиатуры).
    -SkipSecrets: вместо gh пишет <keystore>.base64.txt — вставить в секреты на сайте GitHub, затем удалить.

.EXAMPLE
    ./tools/release-signing/New-ReleaseKey.ps1
.EXAMPLE
    ./tools/release-signing/New-ReleaseKey.ps1 -SkipSecrets -KeystorePath D:\keys\tg.jks
.EXAMPLE
    ./tools/release-signing/New-ReleaseKey.ps1 -GeneratePassword -SkipSecrets   # без gh: секреты через сайт
#>
[CmdletBinding()]
param(
    [string]$KeystorePath = (Join-Path $HOME '.transit-glance\transit-glance-release.jks'),
    [string]$KeyAlias = 'transit-glance',
    [string]$Repository = 'Ig-v-k/transit-glance',
    [string]$CertificateFile = (Join-Path $PSScriptRoot '..\..\ui\android\release-certificate.sha256'),
    # Для автоматизации и проверки скрипта; без него пароль спрашивается дважды.
    [securestring]$Password,
    [switch]$GeneratePassword,
    [switch]$SkipSecrets
)
$ErrorActionPreference = 'Stop'

function Find-Keytool {
    $candidates = @()
    if ($env:JAVA_HOME) { $candidates += Join-Path $env:JAVA_HOME 'bin\keytool.exe' }
    $candidates += Join-Path $env:LOCALAPPDATA 'Programs\Android Studio\jbr\bin\keytool.exe'
    $candidates += Join-Path $env:ProgramFiles 'Android\Android Studio\jbr\bin\keytool.exe'
    foreach ($candidate in $candidates) { if (Test-Path $candidate) { return $candidate } }
    $command = Get-Command keytool -ErrorAction SilentlyContinue
    if ($command) { return $command.Source }
    throw 'keytool не найден: задай JAVA_HOME (JDK 17+ или jbr из Android Studio).'
}

function ConvertTo-PlainText([securestring]$secure) {
    [Runtime.InteropServices.Marshal]::PtrToStringBSTR([Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure))
}

function Read-Password {
    while ($true) {
        $first = Read-Host 'Пароль keystore (от 8 символов)' -AsSecureString
        $second = Read-Host 'Повтори пароль' -AsSecureString
        $firstText = ConvertTo-PlainText $first
        $secondText = ConvertTo-PlainText $second
        if ($firstText -ne $secondText) { Write-Warning 'Пароли не совпадают.'; continue }
        if ($firstText.Length -lt 8) { Write-Warning 'Короче 8 символов.'; continue }
        return $firstText
    }
}

function New-RandomPassword {
    # 32 символа [A-Za-z0-9]: удобно копировать в форму секрета, ~190 бит.
    $alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789'
    $bytes = New-Object byte[] 32
    $generator = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $generator.GetBytes($bytes) } finally { $generator.Dispose() }
    -join ($bytes | ForEach-Object { $alphabet[$_ % $alphabet.Length] })
}

$utf8 = New-Object Text.UTF8Encoding $false
$passwordFile = "$KeystorePath.password.txt"
$base64File = "$KeystorePath.base64.txt"

if (Test-Path $KeystorePath) {
    throw "Keystore уже есть: $KeystorePath. Новый ключ сломает обновления; удали файл вручную, только если он не использовался."
}
$keytool = Find-Keytool
if (-not $SkipSecrets -and -not (Get-Command gh -ErrorAction SilentlyContinue)) {
    throw 'gh (GitHub CLI) не найден: установи и выполни gh auth login, или запусти с -SkipSecrets.'
}

if ($GeneratePassword) {
    $passwordText = New-RandomPassword
} elseif ($Password) {
    $passwordText = ConvertTo-PlainText $Password
    if ($passwordText.Length -lt 8) { throw 'Пароль короче 8 символов.' }
} else {
    $passwordText = Read-Password
}
New-Item -ItemType Directory -Force -Path (Split-Path $KeystorePath) | Out-Null
if ($GeneratePassword) {
    [IO.File]::WriteAllText($passwordFile, $passwordText, $utf8)
    Write-Host "Пароль записан в $passwordFile (на экран не выводится)"
}
$env:TG_KEYTOOL_PASSWORD = $passwordText
try {
    & $keytool -genkeypair -keystore $KeystorePath -storetype PKCS12 -alias $KeyAlias -keyalg RSA -keysize 4096 `
        -validity 36500 -dname 'CN=Transit Glance' -storepass:env TG_KEYTOOL_PASSWORD -keypass:env TG_KEYTOOL_PASSWORD
    if ($LASTEXITCODE -ne 0) { throw "keytool -genkeypair завершился с кодом $LASTEXITCODE" }
    $listing = & $keytool -list -v -keystore $KeystorePath -alias $KeyAlias -storepass:env TG_KEYTOOL_PASSWORD
    if ($LASTEXITCODE -ne 0) { throw "keytool -list завершился с кодом $LASTEXITCODE" }
} finally {
    Remove-Item Env:TG_KEYTOOL_PASSWORD -ErrorAction SilentlyContinue
}

$fingerprintPattern = '^\s*SHA256:\s*([0-9A-Fa-f:]+)'
$fingerprintLine = $listing | Where-Object { $_ -match $fingerprintPattern } | Select-Object -First 1
if (-not ($fingerprintLine -match $fingerprintPattern)) { throw 'Не найден SHA256 в выводе keytool -list -v.' }
$fingerprint = ($Matches[1] -replace ':', '').ToLowerInvariant()

$header = @(Get-Content $CertificateFile -Encoding UTF8 | Where-Object { $_ -match '^\s*#' })
[IO.File]::WriteAllText((Resolve-Path $CertificateFile), (($header + $fingerprint) -join "`n") + "`n", $utf8)
Write-Host "Отпечаток записан в $CertificateFile : $fingerprint"

if (-not $SkipSecrets) {
    [Convert]::ToBase64String([IO.File]::ReadAllBytes($KeystorePath)) | gh secret set TG_RELEASE_KEYSTORE_BASE64 -R $Repository
    if ($LASTEXITCODE -ne 0) { throw 'gh secret set TG_RELEASE_KEYSTORE_BASE64 не удался' }
    gh secret set TG_RELEASE_STORE_PASSWORD -R $Repository --body $passwordText
    if ($LASTEXITCODE -ne 0) { throw 'gh secret set TG_RELEASE_STORE_PASSWORD не удался' }
    Write-Host "Секреты TG_RELEASE_KEYSTORE_BASE64 и TG_RELEASE_STORE_PASSWORD записаны в $Repository"
} else {
    [IO.File]::WriteAllText($base64File, [Convert]::ToBase64String([IO.File]::ReadAllBytes($KeystorePath)), $utf8)
    Write-Host "Секреты не поставлены (-SkipSecrets). На сайте: $Repository -> Settings -> Secrets and variables -> Actions:"
    Write-Host "  TG_RELEASE_KEYSTORE_BASE64 = содержимое $base64File"
    $passwordSource = if ($GeneratePassword) { "содержимое $passwordFile" } else { 'твой пароль' }
    Write-Host "  TG_RELEASE_STORE_PASSWORD  = $passwordSource"
    Write-Host 'Потом удали текстовые файлы (keystore и пароль уже в менеджере паролей).'
}

Write-Host ''
Write-Host "ВАЖНО: сохрани $KeystorePath и пароль в менеджере паролей. Потеряешь ключ - снова переустановка у всех."
Write-Host 'Дальше: закоммить ui/android/release-certificate.sha256, push, затем тег релиза (docs/RELEASE-SIGNING.md).'
