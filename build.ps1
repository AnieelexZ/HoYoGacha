param(
    [ValidateSet("apk", "test", "all")]
    [string]$Task = "all"
)

$ErrorActionPreference = "Stop"
if (-not $env:JAVA_HOME) {
    $env:JAVA_HOME = Join-Path $env:LOCALAPPDATA "Android\jdk-17"
}
if (-not $env:ANDROID_HOME) {
    $env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA "Android\Sdk"
}

switch ($Task) {
    "apk"  { .\gradlew.bat :app:assembleDebug --no-daemon }
    "test" { .\gradlew.bat :app:testDebugUnitTest --no-daemon }
    "all"  { .\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --no-daemon }
}

if ($Task -in @("apk", "all")) {
    $apk = Get-ChildItem "app\build\outputs\apk\debug\app-debug-v*.apk" | Sort-Object LastWriteTime -Descending | Select-Object -First 1
    if ($apk) {
        Write-Host "`nAPK 输出路径: $($apk.FullName)" -ForegroundColor Green
    } else {
        Write-Host "`nAPK 输出路径: $((Resolve-Path 'app\build\outputs\apk\debug\app-debug.apk').Path)" -ForegroundColor Green
    }
}
