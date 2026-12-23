param(
    [switch]$Build,
    [string]$Device,
    [string]$Config
)

$ErrorActionPreference = "Stop"

function Resolve-ToolPath {
    param(
        [string]$CommandName,
        [string[]]$Candidates
    )

    $cmd = Get-Command $CommandName -ErrorAction SilentlyContinue
    if ($cmd) {
        return $cmd.Source
    }

    foreach ($path in $Candidates) {
        if ($path -and (Test-Path $path)) {
            return $path
        }
    }

    return $null
}

$sdkRoots = @(
    $env:ANDROID_HOME,
    $env:ANDROID_SDK_ROOT,
    (Join-Path $env:LOCALAPPDATA "Android\Sdk")
) | Where-Object { $_ } | Select-Object -Unique

$adbPath = Resolve-ToolPath -CommandName "adb" -Candidates (
    $sdkRoots | ForEach-Object { Join-Path $_ "platform-tools\adb.exe" }
)
if (-not $adbPath) {
    Write-Error "Could not find adb.exe. Add Android SDK platform-tools to PATH or set ANDROID_HOME."
    exit 1
}

$dhuPath = Resolve-ToolPath -CommandName "desktop-head-unit.exe" -Candidates (
    $sdkRoots | ForEach-Object { Join-Path $_ "extras\google\auto\desktop-head-unit.exe" }
)
if (-not $dhuPath) {
    Write-Error "Could not find desktop-head-unit.exe. Install 'Android Auto Desktop Head Unit Emulator' in Android Studio SDK Manager."
    exit 1
}

$adbArgs = @()
if ($Device) {
    $adbArgs += @("-s", $Device)
}

function Invoke-Adb {
    param([string[]]$Arguments)
    & $adbPath @adbArgs @Arguments
}

$devicesOutput = & $adbPath devices
$onlineDevices = $devicesOutput | Select-String -Pattern "^\S+\s+device$"
if (-not $onlineDevices) {
    Write-Error "No authorized Android device connected via ADB."
    exit 1
}

if (-not $Device -and $onlineDevices.Count -gt 1) {
    Write-Error "Multiple ADB devices connected. Pass -Device <serial>."
    exit 1
}

if ($Build) {
    Write-Host "Building and installing ViMusic debug APK..." -ForegroundColor Cyan
    & (Join-Path $PSScriptRoot "gradlew.bat") installDebug
    if ($LASTEXITCODE -ne 0) {
        Write-Error "Gradle installDebug failed."
        exit $LASTEXITCODE
    }
}

# Stop any running Desktop Head Unit instance so Android Auto starts a clean session
$existingDhu = Get-Process -Name "desktop-head-unit" -ErrorAction SilentlyContinue
if ($existingDhu) {
    Write-Host "Stopping existing Desktop Head Unit..." -ForegroundColor Yellow
    $existingDhu | Stop-Process -Force
    Start-Sleep -Milliseconds 800
}

# Verify Head Unit Server is running on the phone
$husDump = (Invoke-Adb @("shell", "dumpsys", "activity", "services", "com.google.android.projection.gearhead/.companion.DeveloperHeadUnitNetworkService")) -join "`n"
if ($husDump -notmatch "ServiceRecord") {
    Write-Host "Head Unit Server is not running on the phone." -ForegroundColor Yellow
    Write-Host "Opening Android Auto settings on your phone -> tap the 3-dot menu -> 'Start head unit server'..." -ForegroundColor Yellow
    Invoke-Adb @("shell", "am", "start", "-n", "com.google.android.projection.gearhead/.companion.settings.DefaultSettingsActivity") | Out-Null

    $waited = 0
    $maxWaitSeconds = 60
    while ($waited -lt $maxWaitSeconds) {
        Start-Sleep -Seconds 2
        $waited += 2
        $husDump = (Invoke-Adb @("shell", "dumpsys", "activity", "services", "com.google.android.projection.gearhead/.companion.DeveloperHeadUnitNetworkService")) -join "`n"
        if ($husDump -match "ServiceRecord") {
            Write-Host "Head Unit Server detected!" -ForegroundColor Green
            break
        }
    }

    if ($husDump -notmatch "ServiceRecord") {
        Write-Error "Timed out waiting for Head Unit Server to start on the phone."
        exit 1
    }
}

# Refresh port forwarding
try {
    Invoke-Adb @("forward", "--remove", "tcp:5277") 2>$null | Out-Null
} catch {
}

Write-Host "Forwarding tcp:5277 -> tcp:5277..." -ForegroundColor Cyan
Invoke-Adb @("forward", "tcp:5277", "tcp:5277") | Out-Null
if ($LASTEXITCODE -ne 0) {
    Write-Error "adb forward failed."
    exit $LASTEXITCODE
}

# Quick preflight check for ViMusic MediaBrowserService
$mediaServices = (Invoke-Adb @("shell", "cmd", "package", "query-services", "-a", "android.media.browse.MediaBrowserService")) -join "`n"
if ($mediaServices -notmatch "it\.vfsfitvnm\.vimusic") {
    Write-Warning "ViMusic PlayerMediaBrowserService is currently disabled. Turn on Settings -> Other -> Android Auto inside ViMusic."
}

$dhuArgs = @()
if ($Config) {
    $dhuDir = Split-Path -Parent $dhuPath
    $builtinConfigs = @{
        "atto3"         = Join-Path $PSScriptRoot "dhu-configs\byd-atto-3.ini"
        "byd-atto-3"    = Join-Path $PSScriptRoot "dhu-configs\byd-atto-3.ini"
        "atto3-15"      = Join-Path $PSScriptRoot "dhu-configs\byd-atto-3-15.ini"
        "byd-atto-3-15" = Join-Path $PSScriptRoot "dhu-configs\byd-atto-3-15.ini"
        "default"       = Join-Path $dhuDir "config\default.ini"
        "6in"           = Join-Path $dhuDir "config\default_6in.ini"
        "720p"          = Join-Path $dhuDir "config\default_720p.ini"
        "1080p"         = Join-Path $dhuDir "config\default_1080p.ini"
        "wide"          = Join-Path $dhuDir "config\default_wide.ini"
    }

    $presetKey = $Config.ToLowerInvariant()
    if ($builtinConfigs.ContainsKey($presetKey)) {
        $resolvedConfig = $builtinConfigs[$presetKey]
    } else {
        $resolvedConfig = $Config
    }

    if (-not (Test-Path $resolvedConfig)) {
        Write-Error "DHU config not found: $resolvedConfig. Valid presets: atto3, atto3-15, default, 6in, 720p, 1080p, wide, or a path to an .ini file."
        exit 1
    }

    $dhuArgs += @("-c", (Resolve-Path $resolvedConfig).Path)
    Write-Host "Using DHU config: $resolvedConfig" -ForegroundColor Cyan
}

Write-Host "Launching Desktop Head Unit..." -ForegroundColor Green
& $dhuPath @dhuArgs
