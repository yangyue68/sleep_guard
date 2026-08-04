$ErrorActionPreference = 'Continue'
$env:JAVA_HOME = 'C:\Users\Administrator\.jdks\ms-17.0.18'
$env:ANDROID_HOME = 'C:\Android\Sdk'
New-Item -ItemType Directory -Force 'C:\dev' | Out-Null
robocopy SleepGuard C:\dev\SleepGuard /MIR /XD build .gradle /NFL /NDL /NJH | Out-Null
'sdk.dir=C:\\Android\\Sdk' | Out-File -Encoding ascii C:\dev\SleepGuard\local.properties
& 'C:\gradle\gradle-8.7\bin\gradle.bat' --no-daemon --console=plain -p C:\dev\SleepGuard :app:assembleDebug
Write-Output "=== BUILD_EXIT: $LASTEXITCODE ==="
Copy-Item 'C:\dev\SleepGuard\app\build\outputs\apk\debug\app-debug.apk' '.\app-debug.apk' -Force -ErrorAction SilentlyContinue
Write-Output '=== APK_COPY_DONE ==='