# Checks an installer the way a shop would use it, on a computer that has no Java for Cella to find.
# It installs, upgrades nothing, starts Cella, and uninstalls. Use it only where Cella is not already installed.
param([Parameter(Mandatory)] [string] $Installer)
$ErrorActionPreference = 'Stop'
$data = Join-Path $env:APPDATA 'Cella'
$exe = Join-Path $env:LOCALAPPDATA 'Cella\Cella.exe'
if ((Test-Path $data) -or (Test-Path $exe)) { throw 'Cella is already used on this computer: this check would touch it' }

# Hide every Java, so only the one inside Cella can answer.
$env:JAVA_HOME = $null
Get-ChildItem env:JAVA_HOME* | ForEach-Object { Remove-Item "env:$($_.Name)" }
$env:PATH = "$env:SystemRoot\System32;$env:SystemRoot;$env:SystemRoot\System32\WindowsPowerShell\v1.0"
if (Get-Command java -ErrorAction SilentlyContinue) { throw 'Java can still be found' }

function Invoke-Program([string] $File, [string[]] $Arguments, [int] $Seconds = 180) {
    $process = Start-Process $File -ArgumentList $Arguments -PassThru
    $null = $process.Handle     # without it, Windows forgets the exit code
    if (-not $process.WaitForExit($Seconds * 1000)) { $process.Kill(); throw "$File did not finish" }
    if ($process.ExitCode -ne 0) { throw "$File ended with $($process.ExitCode)" }
}
function Start-Shop {
    $cella = Start-Process $exe -PassThru
    $limit = (Get-Date).AddSeconds(60)
    do { Start-Sleep -Milliseconds 500; $window = Get-Process Cella -ErrorAction SilentlyContinue | Where-Object MainWindowTitle }
    until (($window -and (Test-Path "$data\*.db")) -or (Get-Date) -gt $limit)
    if (-not $window) { throw 'The window did not open' }
    if (-not (Test-Path "$data\*.db")) { throw "No shop was created in $data" }
    Write-Host "Window: $($window.MainWindowTitle)"
    Start-Sleep 3
    $window | ForEach-Object { $null = $_.CloseMainWindow() }
    if (-not $cella.WaitForExit(20000)) { throw 'Cella did not close' }
}

Invoke-Program $Installer @('/quiet', '/norestart')
if (-not (Test-Path $exe)) { throw "Not installed in $exe" }
$shortcut = Join-Path ([Environment]::GetFolderPath('Desktop')) 'Cella.lnk'
if (-not (Test-Path $shortcut)) { throw 'No shortcut on the desktop' }
Write-Host 'OK  installed, with a shortcut'

Invoke-Program $exe @('--smoke-test')
Write-Host 'OK  starts with its own Java, in French'

Start-Shop
$shop = Get-ChildItem $data -Filter *.db | Select-Object -First 1
Start-Shop
Write-Host 'OK  opens, closes and opens the same shop again'

$product = Get-ItemProperty HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\*, HKLM:\Software\Microsoft\Windows\CurrentVersion\Uninstall\* -ErrorAction SilentlyContinue |
    Where-Object { $_.PSObject.Properties['DisplayName'] -and $_.DisplayName -eq 'Cella' }
if (@($product).Count -ne 1) { throw "Expected one Cella in the list of programs, found $(@($product).Count)" }
Invoke-Program "$env:SystemRoot\System32\msiexec.exe" @('/x', $product.PSChildName, '/quiet', '/norestart')
if (Test-Path $exe) { throw 'Cella is still there after uninstalling' }
if (-not (Test-Path $shop.FullName)) { throw "Uninstalling removed the shop's data" }
Write-Host "OK  uninstalled, and the shop's data is still in $data"
