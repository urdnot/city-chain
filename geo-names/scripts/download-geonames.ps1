#Requires -Version 5.1
$ErrorActionPreference = 'Stop'

Add-Type -AssemblyName System.IO.Compression.FileSystem

$configPath = Join-Path $PSScriptRoot 'sources.json'
$outputDir = Split-Path $PSScriptRoot -Parent
$config = Get-Content -LiteralPath $configPath -Raw -Encoding UTF8 | ConvertFrom-Json

foreach ($file in $config.files) {
    $destination = Join-Path $outputDir $file.fileName
    Write-Host "Downloading $($file.fileName)..."

    if ($file.type -eq 'text') {
        Invoke-WebRequest -Uri $file.url -UseBasicParsing -OutFile $destination
    }
    elseif ($file.type -eq 'zip') {
        $tempZip = Join-Path ([IO.Path]::GetTempPath()) ([guid]::NewGuid().ToString() + '.zip')
        try {
            Invoke-WebRequest -Uri $file.url -UseBasicParsing -OutFile $tempZip
            $archive = [IO.Compression.ZipFile]::OpenRead($tempZip)
            try {
                $entry = $archive.GetEntry($file.archiveEntry)
                if ($null -eq $entry) {
                    throw "Entry '$($file.archiveEntry)' not found in archive."
                }
                [IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $destination, $true)
            }
            finally {
                $archive.Dispose()
            }
        }
        finally {
            Remove-Item -LiteralPath $tempZip -Force -ErrorAction SilentlyContinue
        }
    }
    else {
        throw "Unsupported file type: $($file.type)"
    }

    Write-Host "Saved: $destination"
}

Write-Host 'All files downloaded successfully.'
