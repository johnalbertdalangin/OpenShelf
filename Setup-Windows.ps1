[CmdletBinding()]
param([switch]$Run, [switch]$Test)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
if (-not $env:ANDROID_HOME) {
    $sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
    if (Test-Path $sdk) { $env:ANDROID_HOME = $sdk }
}
$jdkCandidates = @($env:JAVA_HOME)
foreach ($folder in @('Microsoft', 'Eclipse Adoptium', 'Java')) {
    $vendorPath = Join-Path $env:ProgramFiles $folder
    if (Test-Path -LiteralPath $vendorPath) {
        $jdkCandidates += Get-ChildItem -LiteralPath $vendorPath -Directory |
            Where-Object { $_.Name -match '^jdk[-_]?(17|21)(\D|$)' } |
            Sort-Object LastWriteTime -Descending |
            Select-Object -ExpandProperty FullName
    }
}
$jdkCandidates += Join-Path $env:ProgramFiles 'Android\Android Studio\jbr'
$jdkHome = $null
$javaVersion = $null
foreach ($candidate in $jdkCandidates) {
    if (-not $candidate) { continue }
    $candidate = $candidate.Trim('"')
    if (-not (Test-Path -LiteralPath "$candidate\bin\java.exe" -PathType Leaf) -or
        -not (Test-Path -LiteralPath "$candidate\bin\javac.exe" -PathType Leaf) -or
        -not (Test-Path -LiteralPath "$candidate\release" -PathType Leaf)) { continue }
    $release = Get-Content -LiteralPath "$candidate\release" -Raw
    if ($release -match '(?m)^JAVA_VERSION="((?:17|21)(?:[.+-][^"]*)?)"') {
        $javaVersion = $Matches[1]
        $jdkHome = (Resolve-Path -LiteralPath $candidate).Path
        break
    }
}
if (-not $jdkHome) {
    throw 'OpenShelf needs JDK 17 or 21. Run: winget install --id Microsoft.OpenJDK.17 --exact. Then rerun this script. For a custom install, set JAVA_HOME to the JDK folder.'
}
$env:JAVA_HOME = $jdkHome
$gradleJvm = "-Dorg.gradle.java.home=$jdkHome"
Write-Host "Using Java $javaVersion from $jdkHome"
if (-not $env:ANDROID_HOME -or -not (Test-Path "$env:ANDROID_HOME\platforms\android-34\android.jar")) {
    throw 'Install Android SDK Platform 34 and set ANDROID_HOME to the SDK folder.'
}
$version = '8.7'
$cache = Join-Path $env:LOCALAPPDATA 'OpenShelf\tools'
$gradle = Join-Path $cache "gradle-$version\bin\gradle.bat"
if (-not (Test-Path $gradle)) {
    New-Item -ItemType Directory -Path $cache -Force | Out-Null
    $url = "https://services.gradle.org/distributions/gradle-$version-bin.zip"
    $stage = Join-Path $env:TEMP ("openshelf-" + [guid]::NewGuid())
    New-Item -ItemType Directory -Path $stage | Out-Null
    try {
        $zip = Join-Path $stage 'gradle.zip'
        Invoke-WebRequest $url -OutFile $zip -UseBasicParsing
        $hash = [string](Invoke-RestMethod "$url.sha256")
        if ((Get-FileHash $zip -Algorithm SHA256).Hash -ne $hash.Trim()) { throw 'Gradle checksum mismatch.' }
        Expand-Archive $zip -DestinationPath $stage
        Move-Item "$stage\gradle-$version" $cache
    } finally { Remove-Item $stage -Recurse -Force }
}
& $gradle $gradleJvm ':app:assembleDebug'
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
if ($Test) {
    & $gradle $gradleJvm ':app:connectedDebugAndroidTest'
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
}
if ($Run) {
    $adb = Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe'
    & $adb install -r 'app\build\outputs\apk\debug\app-debug.apk'
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    & $adb shell am start -n 'openshelf.app/openshelf.MainActivity'
    exit $LASTEXITCODE
}
