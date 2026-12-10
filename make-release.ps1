# Собирает плагин и release-архив (плагин + install.bat + README).
$ErrorActionPreference = "Stop"

$root = $PSScriptRoot
$version = "1.1.2"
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

$pluginZip = Join-Path $root "build\distributions\AICodeExplainer-$version.zip"
if (-not (Test-Path $pluginZip)) {
    Write-Host "Не найден $pluginZip" -ForegroundColor Red
    exit 1
}

$releaseDir = Join-Path $root "build\release"
if (Test-Path $releaseDir) { Remove-Item $releaseDir -Recurse -Force }
Expand-Archive -Path $pluginZip -DestinationPath $releaseDir -Force

$pluginDir = Join-Path $releaseDir "AICodeExplainer"
Copy-Item (Join-Path $root "install.bat") $pluginDir -Force
Copy-Item (Join-Path $root "README.md") $pluginDir -Force

$releaseZip = Join-Path $root "build\distributions\AICodeExplainer-$version-release.zip"
if (Test-Path $releaseZip) { Remove-Item $releaseZip -Force }
Compress-Archive -Path $pluginDir -DestinationPath $releaseZip -Force

Write-Host ""
Write-Host "Готово:" -ForegroundColor Green
Write-Host "  плагин для IDE:  $pluginZip"
Write-Host "  архив для GitHub: $releaseZip"
