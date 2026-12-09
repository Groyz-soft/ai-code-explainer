# Собирает плагин и кладёт zip в build\distributions
$ErrorActionPreference = "Stop"

$gradle = Join-Path $env:LOCALAPPDATA "gradle-dist\gradle-9.1.0\bin\gradle.bat"
$jbr = "C:\Program Files\JetBrains\PyCharm Community Edition 2025.2.6.1\jbr"

if (-not (Test-Path $gradle)) {
    Write-Host "Не найден Gradle: $gradle" -ForegroundColor Red
    Write-Host "Скачайте gradle-9.1.0-bin.zip в $env:LOCALAPPDATA\gradle-dist и распакуйте." -ForegroundColor Yellow
    exit 1
}

$env:JAVA_HOME = $jbr
& $gradle buildPlugin --console=plain
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

Write-Host ""
Write-Host "Готово. Архив для установки:" -ForegroundColor Green
Get-ChildItem (Join-Path $PSScriptRoot "build\distributions") -Filter *.zip |
    Select-Object -ExpandProperty FullName
