@echo off
setlocal
rem Optional overrides. Leave blank for automatic discovery.
set "AUDIOSAAS_EMULATOR_PATH="
set "AUDIOSAAS_ADB_PATH="
set "AUDIOSAAS_SDK_ROOT="
set "AUDIOSAAS_AVD_NAME="
set "AUDIOSAAS_DEVICE_SERIAL="
set "AUDIOSAAS_PACKAGE_NAME="
set "AUDIOSAAS_APK_ASSET="
set "AUDIOSAAS_REPOSITORY="
set "AUDIOSAAS_GITHUB_TOKEN="

set "AUDIOSAAS_LAUNCHER=%~f0"
set "AUDIOSAAS_MODE=%~1"
if not "%~2"=="" goto usage
if "%~1"=="" goto run
if /i "%~1"=="-SelfTest" goto run
if /i "%~1"=="-CheckOnly" goto run
:usage
echo Usage: "%~nx0" [-SelfTest ^| -CheckOnly]
exit /b 1
:run
powershell.exe -NoProfile -ExecutionPolicy Bypass -Command "$ErrorActionPreference='Stop'; $text=[IO.File]::ReadAllText($env:AUDIOSAAS_LAUNCHER); $marker='# AUDIO_SAAS_POWERSHELL_PAYLOAD'; $options=@{}; if($env:AUDIOSAAS_MODE -eq '-SelfTest'){$options.SelfTest=$true}; if($env:AUDIOSAAS_MODE -eq '-CheckOnly'){$options.CheckOnly=$true}; & ([scriptblock]::Create($text.Substring($text.LastIndexOf($marker)+$marker.Length))) @options"
set "launcherExitCode=%errorlevel%"
if not "%launcherExitCode%"=="0" (
    echo.
    echo Audio SaaS could not start. See the error above.
    pause
)
exit /b %launcherExitCode%

# AUDIO_SAAS_POWERSHELL_PAYLOAD
param([switch]$CheckOnly, [switch]$SelfTest)

# Optional overrides. Blank means automatic discovery.
$EmulatorPath = $env:AUDIOSAAS_EMULATOR_PATH
$AdbPath = $env:AUDIOSAAS_ADB_PATH
$SdkRoot = $env:AUDIOSAAS_SDK_ROOT
$AvdName = $env:AUDIOSAAS_AVD_NAME
$DeviceSerial = $env:AUDIOSAAS_DEVICE_SERIAL
$PackageName = $env:AUDIOSAAS_PACKAGE_NAME
$ApkAsset = $env:AUDIOSAAS_APK_ASSET
$Repository = $env:AUDIOSAAS_REPOSITORY
$GitHubToken = $env:AUDIOSAAS_GITHUB_TOKEN

$ErrorActionPreference = "Stop"
$BootTimeoutSeconds = 300

function Compare-AppVersion([string]$Left, [string]$Right) {
    $pattern = '^v?(\d+)\.(\d+)\.(\d+)$'
    if ($Left -notmatch $pattern) { throw "Unsupported version '$Left'; expected major.minor.patch." }
    if ($Right -notmatch $pattern) { throw "Unsupported version '$Right'; expected major.minor.patch." }
    return ([version]($Left -replace '^v', '')).CompareTo([version]($Right -replace '^v', ''))
}

function Test-AppInstalled([string[]]$PackageList, [string]$Target) {
    $lines = [regex]::Split(($PackageList -join [Environment]::NewLine), '\r?\n')
    return @($lines | ForEach-Object { $_.Trim() }) -contains "package:$Target"
}

function Read-AppVersion([string[]]$PackageDump) {
    $match = [regex]::Match(($PackageDump -join [Environment]::NewLine), '(?m)^\s*versionName=(\S+)\s*$')
    if (!$match.Success -or $match.Groups[1].Value -eq "null") {
        throw "Package is installed, but adb did not return a readable versionName. Refusing to reinstall blindly."
    }
    return $match.Groups[1].Value
}

if ($SelfTest) {
    foreach ($case in @(
        @("v0.0.2", "0.0.1", 1), @("v0.0.2", "0.0.2", 0),
        @("v0.0.2", "0.0.3", -1), @("1.10.0", "1.9.9", 1)
    )) {
        if ((Compare-AppVersion $case[0] $case[1]) -ne $case[2]) { throw "Version comparison failed." }
    }
    if (!(Test-AppInstalled @("package:dev.alnoer.audiosaas") "dev.alnoer.audiosaas")) { throw "Installed package test failed." }
    if (Test-AppInstalled @("package:dev.alnoer.audiosaas.debug") "dev.alnoer.audiosaas") { throw "Debug package confused with release." }
    foreach ($dump in @(
        @("Packages:", "    versionName=0.0.2", "User 0: installed=true"),
        @(("Packages:" + [Environment]::NewLine + "    versionName=0.0.2" + [Environment]::NewLine + "User 0: installed=true"))
    )) {
        if ((Read-AppVersion $dump) -ne "0.0.2") { throw "Version parsing test failed." }
    }
    $rejected = $false
    try { Read-AppVersion @("Package query not ready") | Out-Null } catch { $rejected = $true }
    if (!$rejected) { throw "Unreadable installed version was accepted." }
    Write-Host "Version and installed-package self-tests passed."
    exit 0
}

function Find-Tool([string]$Explicit, [string]$Name, [string]$RelativePath, [string[]]$Roots) {
    if ($Explicit) {
        if (!(Test-Path -LiteralPath $Explicit -PathType Leaf)) { throw "Tool does not exist: $Explicit" }
        return (Resolve-Path -LiteralPath $Explicit).Path
    }
    foreach ($root in $Roots) {
        if ($root -and (Test-Path -LiteralPath (Join-Path $root $RelativePath) -PathType Leaf)) {
            return (Resolve-Path -LiteralPath (Join-Path $root $RelativePath)).Path
        }
    }
    $found = Get-Command $Name -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($found) { return $found.Source }
    throw "Cannot find $Name. Set its path at the top of this script or install it with Android Studio SDK Manager."
}

function Invoke-Adb([string[]]$Arguments) {
    # Windows PowerShell otherwise treats native stderr during adb startup as terminating.
    $ErrorActionPreference = "Continue"
    $output = & $AdbPath @Arguments 2>&1
    if ($LASTEXITCODE -ne 0) { throw "adb $($Arguments -join ' ') failed: $($output -join [Environment]::NewLine)" }
    return $output
}

function Get-AdbProbe([string[]]$Arguments) {
    $ErrorActionPreference = "SilentlyContinue"
    $output = & $AdbPath @Arguments 2>$null
    if ($LASTEXITCODE -eq 0) { return $output }
}

function Get-EmulatorSerials {
    $lines = Invoke-Adb @("devices")
    @($lines | ForEach-Object {
        if ("$_" -match '^(emulator-\d+)\s+(device|offline)\s*$') { $Matches[1] }
    })
}

$launcherLock = $null
$lockHeld = $false
try {
    if (!$Repository) { $Repository = "Stock-Inc/audio-saas-mobile" }
    if (!$PackageName) { $PackageName = "dev.alnoer.audiosaas" }
    if (!$ApkAsset) { $ApkAsset = "app-release.apk" }
    if (!$GitHubToken) { $GitHubToken = $env:GITHUB_TOKEN }
    if ($PackageName -notmatch '^[a-zA-Z][a-zA-Z0-9_.]+$') { throw "Invalid package name." }

    $roots = @($SdkRoot, $env:ANDROID_SDK_ROOT, $env:ANDROID_HOME)
    $properties = Join-Path ([IO.Path]::GetDirectoryName([IO.Path]::GetDirectoryName($env:AUDIOSAAS_LAUNCHER))) "local.properties"
    if (Test-Path -LiteralPath $properties) {
        $line = Get-Content -LiteralPath $properties | Where-Object { $_ -match '^sdk\.dir=' } | Select-Object -First 1
        if ($line) { $roots += (($line -replace '^sdk\.dir=', '') -replace '\\:', ':' -replace '\\\\', '\') }
    }
    if ($env:LOCALAPPDATA) { $roots += Join-Path $env:LOCALAPPDATA "Android\Sdk" }
    $EmulatorPath = Find-Tool $EmulatorPath "emulator.exe" "emulator\emulator.exe" $roots
    $AdbPath = Find-Tool $AdbPath "adb.exe" "platform-tools\adb.exe" $roots

    $headers = @{ Accept = "application/vnd.github+json"; "User-Agent" = "AudioSaaS-Launcher" }
    if ($GitHubToken) { $headers.Authorization = "Bearer $GitHubToken" }
    [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12

    if ($CheckOnly) {
        $release = Invoke-RestMethod "https://api.github.com/repos/$Repository/releases/latest" -Headers $headers -TimeoutSec 30
        Write-Host "emulator: $EmulatorPath"
        Write-Host "adb: $AdbPath"
        Write-Host "package: $PackageName; latest: $($release.tag_name)"
        $assets = @($release.assets | Where-Object name -eq $ApkAsset)
        if ($assets.Count -ne 1) { throw "Release must contain exactly one '$ApkAsset'." }
        Compare-AppVersion $release.tag_name "0.0.0" | Out-Null
        Write-Host "Configuration and GitHub release checked; no emulator or app changed."
        exit 0
    }

    $launcherLock = New-Object System.Threading.Mutex($false, "Local\AudioSaaSEmulatorLauncher")
    try { $lockHeld = $launcherLock.WaitOne(0) } catch [System.Threading.AbandonedMutexException] { $lockHeld = $true }
    if (!$lockHeld) { throw "Another Audio SaaS launcher is already running. Wait for it instead of starting a second emulator." }
    Invoke-Adb @("start-server") | Out-Null
    $serials = @(Get-EmulatorSerials)
    if ($DeviceSerial -and $DeviceSerial -notmatch '^emulator-(\d+)$') { throw "DeviceSerial must name an emulator, not a physical device." }
    if (!$DeviceSerial -and $AvdName) {
        foreach ($serial in $serials) {
            $name = @(Get-AdbProbe @("-s", $serial, "emu", "avd", "name"))
            if (@($name)[0] -eq $AvdName) { $DeviceSerial = $serial; break }
        }
    } elseif (!$DeviceSerial) {
        if ($serials.Count -gt 1) { throw "Multiple emulators are running. Set DeviceSerial or AvdName." }
        if ($serials.Count -eq 1) { $DeviceSerial = $serials[0] }
    }
    $launched = $false
    $emulatorProcess = $null
    if (!$DeviceSerial -or $DeviceSerial -notin $serials) {
        $hostEmulators = @(Get-CimInstance Win32_Process | Where-Object {
            $_.Name -eq "emulator.exe" -or $_.Name -like "qemu-system*"
        })
        if ($hostEmulators.Count -gt 0 -or $serials.Count -gt 0) {
            throw "An emulator is already running or still starting, but the requested device cannot be identified. Wait for it, or close the unresponsive emulator normally before retrying. No second instance was started."
        }
        $avds = @(& $EmulatorPath -list-avds | Where-Object { $_.Trim() } | Sort-Object)
        if ($LASTEXITCODE -ne 0) { throw "Cannot list Android virtual devices." }
        if (!$AvdName) { $AvdName = $avds | Select-Object -First 1 }
        if (!$AvdName -or $AvdName -notin $avds) { throw "No matching AVD. Create one in Android Studio Device Manager or set AvdName." }
        if ($AvdName -notmatch '^[a-zA-Z0-9_.-]+$') { throw "Unsupported AVD name." }
        if (!$DeviceSerial) {
            foreach ($candidate in 5554..5682) {
                if ($candidate % 2 -eq 0 -and "emulator-$candidate" -notin $serials) {
                    $DeviceSerial = "emulator-$candidate"; break
                }
            }
        }
        $port = [int]($DeviceSerial -replace '^emulator-', '')
        if ($port -lt 5554 -or $port -gt 5682 -or $port % 2) { throw "Choose an even emulator port between 5554 and 5682." }
        Write-Host "Starting $AvdName ($DeviceSerial)..."
        $emulatorProcess = Start-Process -FilePath $EmulatorPath -ArgumentList @("-avd", $AvdName, "-port", "$port", "-no-snapshot") -PassThru
        $launched = $true
    }
    $deadline = (Get-Date).AddSeconds($BootTimeoutSeconds)
    Write-Host "Checking GitHub while the emulator starts..."
    $release = Invoke-RestMethod "https://api.github.com/repos/$Repository/releases/latest" -Headers $headers -TimeoutSec 30
    Compare-AppVersion $release.tag_name "0.0.0" | Out-Null
    $assets = @($release.assets | Where-Object name -eq $ApkAsset)
    if ($assets.Count -ne 1) { throw "Release must contain exactly one '$ApkAsset'." }
    $asset = $assets[0]

    # Wait for package scanning to finish before deciding that an app is absent.
    do {
        if ((Get-Date) -ge $deadline) { throw "Timed out waiting for Package Manager on $DeviceSerial." }
        if ($launched -and $emulatorProcess.HasExited) { throw "Emulator exited before boot completed." }
        $packages = Get-AdbProbe @("-s", $DeviceSerial, "shell", "pm", "path", "android")
        $boot = Get-AdbProbe @("-s", $DeviceSerial, "shell", "getprop", "sys.boot_completed")
        if ("$boot".Trim() -eq "1" -and "$packages" -match 'package:') { break }
        Start-Sleep -Seconds 2
    } while ($true)

    Write-Host "Device: $DeviceSerial; package: $PackageName"
    $packageList = Invoke-Adb @("-s", $DeviceSerial, "shell", "pm", "list", "packages", "--user", "0")
    if (!(Test-AppInstalled $packageList "android")) { throw "Package Manager did not return a valid package list. Refusing to assume the app is absent." }
    $installedVersion = $null
    if (Test-AppInstalled $packageList $PackageName) {
        $installedVersion = Read-AppVersion (Invoke-Adb @("-s", $DeviceSerial, "shell", "dumpsys", "package", $PackageName))
    } elseif ($PackageName -eq "dev.alnoer.audiosaas" -and (Test-AppInstalled $packageList "dev.alnoer.audiosaas.debug")) {
        Write-Host "The Android Studio debug app is installed, but the GitHub release package is not."
    }
    $update = !$installedVersion -or (Compare-AppVersion $release.tag_name $installedVersion) -gt 0
    Write-Host "Installed: $(if ($installedVersion) { $installedVersion } else { 'not installed' }); GitHub: $($release.tag_name)"
    $downloadDirectory = $null
    try {
        if ($update) {
            $downloadDirectory = Join-Path ([IO.Path]::GetTempPath()) ("audiosaas-" + [guid]::NewGuid().ToString("N"))
            New-Item -ItemType Directory -Path $downloadDirectory | Out-Null
            $apk = Join-Path $downloadDirectory "app-release.apk"
            if ($asset.browser_download_url -notlike "https://github.com/$Repository/releases/download/*") { throw "Unexpected APK download URL." }
            # Do not forward the API token to an asset redirect.
            Invoke-WebRequest $asset.browser_download_url -OutFile $apk -UseBasicParsing -TimeoutSec 180
            if ($asset.digest -and $asset.digest -match '^sha256:(.+)$') {
                if ((Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash.ToLowerInvariant() -ne $Matches[1].ToLowerInvariant()) {
                    throw "Downloaded APK checksum does not match GitHub."
                }
            }
        }
        do {
            if ((Get-Date) -ge $deadline) { throw "Timed out waiting for Android boot on $DeviceSerial." }
            $boot = Get-AdbProbe @("-s", $DeviceSerial, "shell", "getprop", "sys.boot_completed")
            if ("$boot".Trim() -eq "1") { break }
            Start-Sleep -Seconds 2
        } while ($true)
        if ($update) {
            # No -d or uninstall: Android rejects downgrades/signature conflicts and preserves data.
            Invoke-Adb @("-s", $DeviceSerial, "install", "-r", $apk) | Out-Host
        }
    } finally {
        if ($downloadDirectory) { Remove-Item -LiteralPath $downloadDirectory -Recurse -Force }
    }
    foreach ($port in @(9090, 8081)) {
        Invoke-Adb @("-s", $DeviceSerial, "reverse", "tcp:$port", "tcp:$port") | Out-Null
    }
    $component = Invoke-Adb @("-s", $DeviceSerial, "shell", "cmd", "package", "resolve-activity", "--brief", "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER", $PackageName) |
        Where-Object { "$_" -match '^[a-zA-Z0-9_.]+/[a-zA-Z0-9_.$]+$' } | Select-Object -Last 1
    if (!$component) { throw "No launcher activity found for $PackageName." }
    Invoke-Adb @("-s", $DeviceSerial, "shell", "am", "start", "-W", "-n", "$component") | Out-Host
    Write-Host "Audio SaaS is running on $DeviceSerial; ports 9090 and 8081 are reversed."
} catch {
    [Console]::Error.WriteLine("Error: " + $_.Exception.Message)
    exit 1
} finally {
    if ($lockHeld) { $launcherLock.ReleaseMutex() }
    if ($launcherLock) { $launcherLock.Dispose() }
}
