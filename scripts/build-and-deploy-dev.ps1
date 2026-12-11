<#
.SYNOPSIS
Build and install a separate CityChain.dev APK on one authorized USB device.
.EXAMPLE
    .\scripts\build-and-deploy-dev.ps1
#>
[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
$previousJava = $env:JAVA_HOME
$previousPath = $env:Path
$expectedId = 'com.cosmicpickle.citychain.dev'
$tempRoot = [IO.Path]::GetFullPath([IO.Path]::GetTempPath())
$work = Join-Path $tempRoot ('citychain-dev-' + [guid]::NewGuid().ToString('N'))

Push-Location -LiteralPath (Split-Path -Parent $PSScriptRoot)
try {
    $env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
    $env:Path = "$env:JAVA_HOME\bin;$previousPath"
    $sdk = $env:ANDROID_HOME
    if (Test-Path -LiteralPath 'local.properties') {
        $sdkLine = Select-String -LiteralPath 'local.properties' -Pattern '^\s*sdk\.dir\s*=\s*(.+)$' | Select-Object -Last 1
        if ($sdkLine) {
            $sdk = $sdkLine.Matches[0].Groups[1].Value.Replace('\:', ':').Replace('\\', '\')
        }
    }
    if (-not $sdk) { $sdk = "$env:LOCALAPPDATA\Android\Sdk" }
    $aapt = Join-Path $sdk 'build-tools\36.0.0\aapt2.exe'
    $adb = Join-Path $sdk 'platform-tools\adb.exe'
    foreach ($tool in "$env:JAVA_HOME\bin\java.exe", '.\gradlew.bat', $aapt, $adb) {
        if (-not (Test-Path -LiteralPath $tool -PathType Leaf)) { throw "Required tool not found: $tool" }
    }

    $res = Join-Path $work 'res'
    foreach ($locale in 'values', 'values-ru', 'values-uk') {
        $source = [xml](Get-Content -Raw -Encoding UTF8 -LiteralPath "app/src/main/res/$locale/strings.xml")
        $name = $source.SelectSingleNode('/resources/string[@name="app_name"]')
        if (-not $name) { throw "Missing application label in $locale." }
        $label = [Security.SecurityElement]::Escape($name.InnerText + '.dev')
        $dir = [IO.Directory]::CreateDirectory((Join-Path $res $locale))
        [IO.File]::WriteAllText((Join-Path $dir.FullName 'app_name.xml'), "<resources><string name=""app_name"">$label</string></resources>")
    }
    $init = Join-Path $work 'dev.init.gradle'
    @'
gradle.beforeProject { project ->
    if (project.path == ':app') {
        project.pluginManager.withPlugin('com.android.application') {
            project.androidComponents.finalizeDsl { android ->
                def dev = android.buildTypes.create('dev')
                dev.initWith(android.buildTypes.release)
                dev.applicationIdSuffix = '.dev'
                dev.signingConfig = android.signingConfigs.debug
                dev.matchingFallbacks.add('release')
                android.sourceSets.getByName('dev').res.srcDir(project.property('citychainDevResources'))
            }
        }
    }
}
'@ | Set-Content -LiteralPath $init -Encoding ASCII

    Write-Host 'Building the development APK...'
    & .\gradlew.bat --init-script $init "-PcitychainDevResources=$res" :app:assembleDev
    if ($LASTEXITCODE -ne 0) { throw 'Development build failed.' }
    $apk = (Resolve-Path -LiteralPath 'app/build/outputs/apk/dev/app-dev.apk').Path
    $package = & $aapt dump packagename $apk
    if ($LASTEXITCODE -ne 0 -or "$package".Trim() -cne $expectedId) { throw "Could not verify the APK as $expectedId." }

    $serial = & $adb -d get-serialno
    if ($LASTEXITCODE -ne 0 -or -not $serial -or $serial -eq 'unknown') { throw 'Connect one authorized physical USB device.' }
    Write-Host "Installing $expectedId on $serial..."
    & $adb -s $serial install -r $apk
    if ($LASTEXITCODE -ne 0) { throw 'Development APK installation failed. See the ADB diagnostic above.' }
    Write-Host "Installed $expectedId from $apk"
} catch {
    [Console]::Error.WriteLine($_.Exception.Message)
    exit 1
} finally {
    $env:JAVA_HOME = $previousJava
    $env:Path = $previousPath
    Pop-Location
    if (Test-Path -LiteralPath $work) {
        $resolved = (Resolve-Path -LiteralPath $work).Path
        if ($resolved -ne $work -or [IO.Path]::GetDirectoryName($resolved) -ne $tempRoot.TrimEnd('\')) {
            throw 'Unexpected temporary directory.'
        }
        Remove-Item -Recurse -Force -LiteralPath $resolved
    }
}
