# Builds Cella for Windows: a folder that runs without installing, and an installer. See docs/desktop/INSTALLER.md.
# Run it on Windows with JDK 21, after: .\mvnw.cmd clean verify
#   .\release\build-windows.ps1 -Version 0.9.1
param(
    [Parameter(Mandatory)] [ValidatePattern('^\d{1,3}\.\d{1,3}\.\d{1,5}$')] [string] $Version,
    [switch] $PortableOnly      # skips the installer, which also needs WiX 3
)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot
$out = Join-Path $root 'desktop\target\release'
$jar = Join-Path $root 'desktop\target\innova-desktop-0.1.0-SNAPSHOT.jar'
if (-not (Test-Path $jar)) { throw "Build Cella first: .\mvnw.cmd clean verify" }
if (Test-Path $out) { Remove-Item $out -Recurse -Force }
$app = New-Item -ItemType Directory -Force (Join-Path $out 'input')
Copy-Item $jar (Join-Path $app 'cella.jar')

$jpackage = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\jpackage.exe' } else { 'jpackage' }
function Invoke-JPackage([string[]] $Arguments) {
    & $jpackage @Arguments
    if ($LASTEXITCODE -ne 0) { throw "jpackage failed ($LASTEXITCODE)" }
}

# jdk.localedata: French dates and amounts. Nothing refers to it by name, so jpackage would leave it out.
# jdk.accessibility: screen readers. jdk.charsets: old Windows text files. jdk.crypto.mscapi: random numbers and keys.
$modules = 'java.se,jdk.localedata,jdk.charsets,jdk.accessibility,jdk.unsupported,jdk.zipfs,jdk.crypto.mscapi'
Invoke-JPackage @('--type', 'app-image', '--name', 'Cella', '--app-version', $Version, '--vendor', 'SJI Innova',
    '--description', 'Cella', '--icon', (Join-Path $PSScriptRoot 'cella.ico'),
    '--input', $app, '--main-jar', 'cella.jar', '--add-modules', $modules, '--dest', $out)
Compress-Archive -Path (Join-Path $out 'Cella') -DestinationPath (Join-Path $out "Cella-$Version-portable.zip")

if (-not $PortableOnly) {
    # The upgrade code must never change: with it, a newer installer replaces the older Cella.
    Invoke-JPackage @('--type', 'exe', '--name', 'Cella', '--app-version', $Version, '--vendor', 'SJI Innova',
        '--description', 'Cella', '--icon', (Join-Path $PSScriptRoot 'cella.ico'),
        '--app-image', (Join-Path $out 'Cella'), '--dest', $out, '--win-per-user-install', '--win-menu',
        '--win-shortcut', '--win-upgrade-uuid', '6f0d3a52-2c0b-4a0e-9d52-6b7c1f3e8a41')
    Move-Item (Join-Path $out "Cella-$Version.exe") (Join-Path $out "Cella-$Version-installer.exe")
}
Get-ChildItem $out -File | Select-Object Name, @{ n = 'MB'; e = { [math]::Round($_.Length / 1MB, 1) } } | Format-Table | Out-String | Write-Host
