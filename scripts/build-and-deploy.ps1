<#
.SYNOPSIS
Builds, signs, verifies, and installs the CityChain release APK.
.DESCRIPTION
Connect one USB phone, enable USB debugging, and authorize this computer.
An emulator may remain running. Compatible updates preserve application data.
Signing uses signing/citychain.p12 and storePassword from signing/keystore.properties.
.EXAMPLE
From the project root, run:
    .\scripts\build-and-deploy.ps1
#>
[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$previousJava = $env:JAVA_HOME
$previousPath = $env:Path

function Assert-File([string]$path) {
    if (-not (Test-Path -LiteralPath $path -PathType Leaf)) {
        throw "Required file not found: $path"
    }
}

Push-Location -LiteralPath $root
try {
    $env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
    $java = Join-Path $env:JAVA_HOME 'bin\java.exe'
    Assert-File $java
    $env:Path = "$env:JAVA_HOME\bin;$previousPath"

    $sdk = $env:ANDROID_HOME
    if (Test-Path -LiteralPath 'local.properties') {
        $sdkLine = Select-String -LiteralPath 'local.properties' -Pattern '^\s*sdk\.dir\s*=\s*(.+)$' | Select-Object -Last 1
        if ($sdkLine) {
            $sdk = $sdkLine.Matches[0].Groups[1].Value.Replace('\:', ':').Replace('\\', '\')
        }
    }
    if (-not $sdk) { $sdk = "$env:LOCALAPPDATA\Android\Sdk" }
    $signerJar = Join-Path $sdk 'build-tools\36.0.0\lib\apksigner.jar'
    $signerArgs = @('--enable-native-access=ALL-UNNAMED', '-jar', $signerJar)
    $adb = Join-Path $sdk 'platform-tools\adb.exe'
    $keystore = 'signing\citychain.p12'
    $properties = 'signing\keystore.properties'
    foreach ($path in '.\gradlew.bat', $signerJar, $adb, $keystore, $properties) {
        Assert-File $path
    }

    Write-Host 'Building the release APK...'
    & .\gradlew.bat :app:assembleRelease
    if ($LASTEXITCODE -ne 0) { throw 'Release build failed.' }
    $outputDir = 'app\build\outputs\apk\release'
    $unsigned = Join-Path $outputDir 'app-release-unsigned.apk'
    $signed = Join-Path $outputDir 'app-release.apk'
    Assert-File $unsigned

    Write-Host 'Signing the release APK...'
    $passwordLine = Select-String -LiteralPath $properties -Encoding UTF8 -Pattern '^\s*storePassword\s*[:=][ \t]*(.*)$' | Select-Object -Last 1
    if (-not $passwordLine -or -not $passwordLine.Matches[0].Groups[1].Length) {
        throw 'Missing storePassword in signing/keystore.properties.'
    }
    $previousPassword = $env:CITYCHAIN_SIGNING_PASSWORD
    try {
        $env:CITYCHAIN_SIGNING_PASSWORD = $passwordLine.Matches[0].Groups[1].Value
        & $java @signerArgs sign --ks $keystore --ks-type PKCS12 --ks-pass env:CITYCHAIN_SIGNING_PASSWORD --key-pass env:CITYCHAIN_SIGNING_PASSWORD --out $signed $unsigned
        if ($LASTEXITCODE -ne 0) { throw 'APK signing failed.' }
    } finally {
        $env:CITYCHAIN_SIGNING_PASSWORD = $previousPassword
    }

    Write-Host 'Verifying the APK signature...'
    & $java @signerArgs verify $signed
    if ($LASTEXITCODE -ne 0) { throw 'APK signature verification failed.' }
    Write-Host "Verified APK: $(Join-Path $root $signed)"

    Write-Host 'Installing on the USB phone...'
    & $adb -d install -r $signed
    if ($LASTEXITCODE -ne 0) { throw 'USB installation failed. See the ADB diagnostic above.' }
    Write-Host 'Release APK installed successfully.'
} catch {
    [Console]::Error.WriteLine($_.Exception.Message)
    exit 1
} finally {
    $env:JAVA_HOME = $previousJava
    $env:Path = $previousPath
    Pop-Location
}
