<#
.SYNOPSIS
Builds and verifies the signed release bundle configured in scripts/release.json.
.EXAMPLE
From the project root:
    powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\build-aab.ps1
#>
[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$jdk = 'C:\Program Files\Android\Android Studio\jbr'
$keyStore = Join-Path $root 'signing\citychain.p12'
$properties = Join-Path $root 'signing\keystore.properties'

function Assert-DirectoryName($name) {
    if ($name -isnot [string] -or [string]::IsNullOrWhiteSpace($name) -or
        $name.IndexOfAny([IO.Path]::GetInvalidFileNameChars()) -ge 0 -or
        $name -match '[. ]$|^(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(\.|$)') {
        throw 'Invalid release directory name in scripts/release.json.'
    }
}

$config = Get-Content -LiteralPath (Join-Path $PSScriptRoot 'release.json') -Raw -Encoding UTF8 | ConvertFrom-Json
if ($config.build.type -cne 'release') { throw 'Expected build.type to be release.' }
if ($config.versionName -isnot [string] -or [string]::IsNullOrWhiteSpace($config.versionName)) {
    throw 'Expected a non-empty versionName.'
}
if (($config.versionCode -isnot [int] -and $config.versionCode -isnot [long]) -or
    $config.versionCode -lt 1 -or $config.versionCode -gt 2100000000) {
    throw 'Expected an integer versionCode between 1 and 2100000000.'
}
if ($config.build.outputDirectory -isnot [string]) { throw 'Expected a relative outputDirectory.' }
$outputDir = $root
foreach ($segment in (@($config.build.outputDirectory -split '[/\\]') + @($config.releaseName))) {
    Assert-DirectoryName $segment
    $outputDir = Join-Path $outputDir $segment
    if ((Test-Path -LiteralPath $outputDir) -and
        ((Get-Item -LiteralPath $outputDir -Force).Attributes -band [IO.FileAttributes]::ReparsePoint)) {
        throw 'The output directory must stay inside the project.'
    }
}

$bundleName = "app-v$($config.versionName)-$($config.versionCode).aab"
if ($bundleName.Length -gt 255 -or $bundleName.IndexOfAny([IO.Path]::GetInvalidFileNameChars()) -ge 0) {
    throw 'versionName must produce a valid Windows bundle filename.'
}
$destination = Join-Path $outputDir $bundleName

$oldJava = $env:JAVA_HOME
$oldName = $env:ORG_GRADLE_PROJECT_citychainVersionName
$oldCode = $env:ORG_GRADLE_PROJECT_citychainVersionCode
$oldPassword = $env:CITYCHAIN_SIGNING_PASSWORD
$lock = $null
$temporary = $null
Push-Location -LiteralPath $root
try {
    $env:JAVA_HOME = $jdk
    $env:ORG_GRADLE_PROJECT_citychainVersionName = $config.versionName
    $env:ORG_GRADLE_PROJECT_citychainVersionCode = [string]$config.versionCode
    $buildDir = [IO.Directory]::CreateDirectory((Join-Path $root 'app\build'))
    # All invocations share Gradle's release output, even for different release names.
    $lock = [IO.File]::Open((Join-Path $buildDir.FullName 'build-aab.lock'), 'OpenOrCreate', 'ReadWrite', 'None')
    Write-Host "Building release bundle $($config.versionName) ($($config.versionCode))..."
    & .\gradlew.bat :app:bundleRelease
    if ($LASTEXITCODE -ne 0) { throw 'Release bundle build failed.' }
    $unsigned = Join-Path $buildDir.FullName 'outputs\bundle\release\app-release.aab'
    if (-not [IO.File]::Exists($unsigned)) { throw 'Gradle did not produce the release bundle.' }

    $passwordLine = Select-String -LiteralPath $properties -Encoding UTF8 -Pattern '^\s*storePassword\s*[:=][ \t]*(.*)$' | Select-Object -Last 1
    if (-not $passwordLine -or -not $passwordLine.Matches[0].Groups[1].Value.Length) {
        throw 'Missing storePassword in signing/keystore.properties.'
    }
    $env:CITYCHAIN_SIGNING_PASSWORD = $passwordLine.Matches[0].Groups[1].Value
    $storeArgs = @('-keystore', $keyStore, '-storetype', 'PKCS12', '-storepass:env', 'CITYCHAIN_SIGNING_PASSWORD')
    $entries = & "$jdk\bin\keytool.exe" '-J-Duser.language=en' -list @storeArgs
    if ($LASTEXITCODE -ne 0) { throw 'Cannot read upload keystore.' }
    $aliases = @($entries | ForEach-Object {
        if ($_ -match '^(.+?), .+, PrivateKeyEntry,\s*$') { $Matches[1] }
    })
    if ($aliases.Count -ne 1) { throw 'Expected one private key in the upload keystore.' }

    [void][IO.Directory]::CreateDirectory($outputDir)
    $temporary = Join-Path $outputDir ([IO.Path]::GetRandomFileName())
    $signer = Join-Path $jdk 'bin\jarsigner.exe'
    Write-Host 'Signing and verifying the release bundle...'
    & $signer @storeArgs -signedjar $temporary $unsigned $aliases[0]
    if ($LASTEXITCODE -ne 0) { throw 'Bundle signing failed.' }
    & $signer -verify -strict @storeArgs $temporary $aliases[0]
    if ($LASTEXITCODE -ne 0) { throw 'Bundle signature verification failed.' }
    if ([IO.File]::Exists($destination)) {
        [IO.File]::Replace($temporary, $destination, [System.Management.Automation.Language.NullString]::Value)
    } else {
        [IO.File]::Move($temporary, $destination)
    }
    Write-Host "Verified release bundle: $destination"
} finally {
    $env:CITYCHAIN_SIGNING_PASSWORD = $oldPassword
    $env:JAVA_HOME = $oldJava
    $env:ORG_GRADLE_PROJECT_citychainVersionName = $oldName
    $env:ORG_GRADLE_PROJECT_citychainVersionCode = $oldCode
    if ($lock) { $lock.Dispose() }
    Pop-Location
    if ($temporary -and [IO.File]::Exists($temporary)) { [IO.File]::Delete($temporary) }
}
