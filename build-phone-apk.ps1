[CmdletBinding()]
param(
    [string]$AndroidSdk,
    [string]$ToolDirectory = (Join-Path $PSScriptRoot '.android-tooling'),
    [switch]$Offline,
    [switch]$Release,
    [string]$ReleaseKeystore,
    [string]$ReleaseKeyAlias
)

$ErrorActionPreference = 'Stop'
$project = $PSScriptRoot
$toolRoot = [IO.Path]::GetFullPath($ToolDirectory)
$gradleVersion = '8.9'
$gradleSha256 = 'd725d707bfabd4dfdc958c624003b3c80accc03f7037b5122c4b1d0ef15cecab'
$sdkVersion = '35'
$buildTools = '35.0.0'

if (-not $AndroidSdk) {
    $sdkCandidates = @((Join-Path $toolRoot 'Sdk'), 'H:\Android\Sdk', $env:ANDROID_HOME, $env:ANDROID_SDK_ROOT)
    $AndroidSdk = $sdkCandidates | Where-Object {
        $_ -and (Test-Path -LiteralPath $_ -PathType Container)
    } | Select-Object -First 1
}
if (-not $AndroidSdk) {
    throw 'Android SDK not found. Install Android SDK Platform 35 and Build-Tools 35.0.0, then run with -AndroidSdk H:\Android\Sdk.'
}

$sdkRoot = (Resolve-Path -LiteralPath $AndroidSdk).ProviderPath
$env:ANDROID_HOME = $sdkRoot
$env:ANDROID_SDK_ROOT = $sdkRoot
$env:ANDROID_USER_HOME = Join-Path $toolRoot 'android-user'
$env:GRADLE_USER_HOME = Join-Path $toolRoot 'gradle-cache'
New-Item -ItemType Directory -Path $env:ANDROID_USER_HOME -Force | Out-Null
$androidJar = Join-Path $sdkRoot "platforms\android-$sdkVersion\android.jar"
$signer = Join-Path $sdkRoot "build-tools\$buildTools\apksigner.bat"
if (-not ((Test-Path -LiteralPath $androidJar -PathType Leaf) -and
          (Test-Path -LiteralPath $signer -PathType Leaf))) {
    if ([IO.Path]::GetPathRoot($sdkRoot) -ieq 'C:\') {
        throw 'Install missing Android SDK packages on H: and pass that SDK location to -AndroidSdk.'
    }
    $cli = Join-Path $sdkRoot 'cmdline-tools\latest\bin\android.exe'
    $manager = Join-Path $sdkRoot 'cmdline-tools\latest\bin\sdkmanager.bat'
    if (Test-Path -LiteralPath $cli -PathType Leaf) {
        & $cli "--sdk=$sdkRoot" sdk install "platforms/android-$sdkVersion" "build-tools/$buildTools"
    } elseif (Test-Path -LiteralPath $manager -PathType Leaf) {
        & $manager "--sdk_root=$sdkRoot" "platforms;android-$sdkVersion" "build-tools;$buildTools"
    } else {
        throw "The SDK at $sdkRoot needs Android SDK Platform 35 and Build-Tools 35.0.0. Install them with Android Studio SDK Manager."
    }
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath $androidJar -PathType Leaf) -or
        -not (Test-Path -LiteralPath $signer -PathType Leaf)) {
        throw 'Could not install Android SDK packages. Review the download and license prompts before retrying.'
    }
}

$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\java.exe' }
        else { (Get-Command java.exe -ErrorAction Stop).Source }
if (-not (Test-Path -LiteralPath $java -PathType Leaf)) { throw 'Set JAVA_HOME to an installed JDK 17 or 21.' }
$env:JAVA_HOME = Split-Path (Split-Path $java -Parent) -Parent

$gradle = Join-Path $toolRoot "gradle-$gradleVersion\bin\gradle.bat"
if (-not (Test-Path -LiteralPath $gradle -PathType Leaf)) {
    New-Item -ItemType Directory -Path $toolRoot -Force | Out-Null
    $archive = Join-Path $toolRoot "gradle-$gradleVersion-bin.zip"
    if (-not (Test-Path -LiteralPath $archive -PathType Leaf)) {
        $partial = "$archive.partial"
        & curl.exe --fail --location --retry 2 --connect-timeout 15 --output $partial "https://services.gradle.org/distributions/gradle-$gradleVersion-bin.zip"
        if ($LASTEXITCODE -ne 0) { throw 'Gradle download failed.' }
        Move-Item -LiteralPath $partial -Destination $archive
    }
    if ((Get-FileHash -LiteralPath $archive -Algorithm SHA256).Hash -ine $gradleSha256) {
        throw "Gradle checksum mismatch. Replace the cached archive at $archive with the official distribution."
    }
    Expand-Archive -LiteralPath $archive -DestinationPath $toolRoot -Force
}

$version = [regex]::Match([IO.File]::ReadAllText((Join-Path $project 'app\build.gradle.kts')),
    '(?m)^\s*versionName\s*=\s*"([0-9]+\.[0-9]+\.[0-9]+(?:[-.][A-Za-z0-9.-]+)?)"').Groups[1].Value
if (-not $version) { throw 'Could not read the app version from app/build.gradle.kts.' }

$variant = if ($Release) { 'release' } else { 'debug' }
if ($Release -and (-not $ReleaseKeystore -or -not $ReleaseKeyAlias -or
        -not $env:BUCANG_STORE_PASSWORD -or -not $env:BUCANG_KEY_PASSWORD)) {
    throw 'Release requires -ReleaseKeystore, -ReleaseKeyAlias, BUCANG_STORE_PASSWORD and BUCANG_KEY_PASSWORD.'
}
$tasks = @(':app:testDebugUnitTest', $(if ($Release) { ':app:assembleRelease' } else { ':app:assembleDebug' }))
if ($Offline) { $tasks = @('--offline') + $tasks }
& $gradle -p $project --console=plain @tasks
if ($LASTEXITCODE -ne 0) { throw 'Android build failed. See the Gradle output above.' }

$output = Join-Path $project 'app\build\outputs\phone'
New-Item -ItemType Directory -Path $output -Force | Out-Null
$destination = Join-Path $output "bucang-$version-$variant.apk"
$staged = "$destination.partial"
try {
    if ($Release) {
        $apk = Join-Path $project 'app\build\outputs\apk\release\app-release-unsigned.apk'
        $keystore = (Resolve-Path -LiteralPath $ReleaseKeystore).ProviderPath
        & $signer sign --ks $keystore --ks-key-alias $ReleaseKeyAlias --ks-pass 'env:BUCANG_STORE_PASSWORD' `
            --key-pass 'env:BUCANG_KEY_PASSWORD' --v4-signing-enabled false --out $staged $apk
        if ($LASTEXITCODE -ne 0) { throw 'APK signing failed.' }
    } else {
        $apk = Join-Path $project 'app\build\outputs\apk\debug\app-debug.apk'
        Copy-Item -LiteralPath $apk -Destination $staged -Force
    }
    & $signer verify $staged
    if ($LASTEXITCODE -ne 0) { throw 'APK signature verification failed.' }
    Move-Item -LiteralPath $staged -Destination $destination -Force
} finally {
    if (Test-Path -LiteralPath $staged) { Remove-Item -LiteralPath $staged }
}
Write-Host "APK: $destination"
Get-FileHash -LiteralPath $destination -Algorithm SHA256
