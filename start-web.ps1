# ============================================================================
#  FinTrack Web launcher
#  - prompts for the MySQL password with a masked input (never echoed)
#  - validates the credentials against MySQL BEFORE starting the server,
#    so a typo shows a clear message instead of a broken registration form
#  - keeps the secret only in this process environment
#  - compiles the Java sources and starts the web server
# ============================================================================
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $root

$javaHome = "C:\Program Files\Java\jdk-26.0.2"
$java = Join-Path $javaHome "bin\java.exe"
$javac = Join-Path $javaHome "bin\javac.exe"
if (-not (Test-Path $java)) {
    $javaCmd = Get-Command java -ErrorAction SilentlyContinue
    $javacCmd = Get-Command javac -ErrorAction SilentlyContinue
    if (-not $javaCmd -or -not $javacCmd) {
        Write-Host "Java was not found. Install JDK 26 or update the path in start-web.ps1." -ForegroundColor Red
        exit 1
    }
    $java = $javaCmd.Source
    $javac = $javacCmd.Source
}

if (-not $env:FINTRACK_DB_USER -or $env:FINTRACK_DB_USER.Trim() -eq "") {
    $env:FINTRACK_DB_USER = "root"
}
if (-not $env:FINTRACK_DB_URL -or $env:FINTRACK_DB_URL.Trim() -eq "") {
    $env:FINTRACK_DB_URL = "jdbc:mysql://localhost:3306/fintrack_new?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
}
if (-not $env:FINTRACK_WEB_PORT) {
    $env:FINTRACK_WEB_PORT = "8080"
}
if (-not $env:FINTRACK_WEB_HOST -or $env:FINTRACK_WEB_HOST.Trim() -eq "") {
    $env:FINTRACK_WEB_HOST = "127.0.0.1"
}

# Fail early with a readable message instead of a BindException stack trace.
$listening = Get-NetTCPConnection -LocalPort ([int]$env:FINTRACK_WEB_PORT) -State Listen -ErrorAction SilentlyContinue
if ($listening) {
    Write-Host ""
    Write-Host "Port $($env:FINTRACK_WEB_PORT) is already in use." -ForegroundColor Red
    Write-Host "Stop the other FinTrack instance, or set a different port, e.g.:" -ForegroundColor Yellow
    Write-Host '  $env:FINTRACK_WEB_PORT = "8081"; .\start-web.ps1'
    Write-Host ""
    exit 1
}

$lib = Join-Path $root "lib\mysql-connector-j-9.7.0.jar"
$bin = Join-Path $root "bin"

Write-Host ""
Write-Host "Compiling FinTrack..." -ForegroundColor Cyan
$tmp = Join-Path $env:TEMP "fintrack-web-sources.txt"
Get-ChildItem -Path (Join-Path $root "src") -Recurse -Filter *.java |
    ForEach-Object { '"' + ($_.FullName -replace '\\', '/') + '"' } |
    Set-Content -Encoding ascii $tmp
& $javac -encoding UTF-8 -cp $lib -d $bin "@$tmp"
if ($LASTEXITCODE -ne 0) {
    Write-Host "Compilation failed. Fix the errors above and try again." -ForegroundColor Red
    exit 1
}
Write-Host "Compilation succeeded." -ForegroundColor Green
Write-Host ""

# ----------------------------------------------------------------------------
# Credentials: obtain (masked) and validate before serving any traffic.
# ----------------------------------------------------------------------------
$externalPassword = -not [string]::IsNullOrEmpty($env:FINTRACK_DB_PASSWORD)

for ($attempt = 1; $attempt -le 3; $attempt++) {
    if ([string]::IsNullOrEmpty($env:FINTRACK_DB_PASSWORD)) {
        Write-Host "FinTrack needs your MySQL password to reach the fintrack_new database."
        Write-Host "User: $($env:FINTRACK_DB_USER)    Host: localhost:3306"
        Write-Host "The password is hidden while you type and is never written to disk."
        Write-Host ""
        $secure = Read-Host "MySQL password" -AsSecureString
        if (-not $secure -or $secure.Length -eq 0) {
            Write-Host "No password entered. FinTrack never uses an empty password." -ForegroundColor Red
            exit 1
        }
        $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
        try {
            $env:FINTRACK_DB_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr)
        }
        finally {
            [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr)
        }
    }

    Write-Host "Checking the database connection..."
    & $java -cp "$bin;$lib" fintrack.util.DbCheck
    if ($LASTEXITCODE -eq 0) {
        Write-Host "Database connection verified." -ForegroundColor Green
        Write-Host ""
        break
    }

    Write-Host ""
    Write-Host "Could not connect to fintrack_new with those credentials." -ForegroundColor Red
    Write-Host "Nothing was changed in the database." -ForegroundColor Yellow
    Write-Host ""
    if ($externalPassword) {
        Write-Host "FINTRACK_DB_PASSWORD was supplied by the environment; correct it and rerun." -ForegroundColor Red
        Remove-Item Env:FINTRACK_DB_PASSWORD -ErrorAction SilentlyContinue
        exit 1
    }
    Remove-Item Env:FINTRACK_DB_PASSWORD -ErrorAction SilentlyContinue
    if ($attempt -eq 3) {
        Write-Host "Three failed attempts. Stopping. Check the MySQL80 service and the password." -ForegroundColor Red
        exit 1
    }
    Write-Host "Please try again ($attempt of 3 failed)." -ForegroundColor Yellow
    Write-Host ""
}

$browseHost = if ($env:FINTRACK_WEB_HOST -eq "0.0.0.0") { "127.0.0.1" } else { $env:FINTRACK_WEB_HOST }
$url = "http://${browseHost}:$($env:FINTRACK_WEB_PORT)"
Start-Process powershell -WindowStyle Hidden -ArgumentList @(
    "-NoProfile", "-Command", "Start-Sleep -Seconds 4; Start-Process '$url'"
) | Out-Null
Write-Host "Starting FinTrack at $url  (browser opens in a few seconds)" -ForegroundColor Green
Write-Host "Press Ctrl+C to stop the server."
Write-Host ""

try {
    & $java -cp "$bin;$lib" fintrack.web.WebServer
}
finally {
    Remove-Item Env:FINTRACK_DB_PASSWORD -ErrorAction SilentlyContinue
}
