# ============================================================================
# FinTrack - P1 Live MySQL Verification (secure credential prompt)
# ----------------------------------------------------------------------------
# This script NEVER writes the password to disk or prints it.
# It reads FINTRACK_DB_USER / FINTRACK_DB_PASSWORD / FINTRACK_DB_URL from the
# environment when present; otherwise it prompts for the password with masked
# input and passes it only to the child Java process.
# ============================================================================

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $root

if (-not $env:FINTRACK_DB_USER) {
    $env:FINTRACK_DB_USER = "root"
}
if (-not $env:FINTRACK_DB_URL) {
    $env:FINTRACK_DB_URL = "jdbc:mysql://localhost:3306/fintrack_new?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
}

if ([string]::IsNullOrEmpty($env:FINTRACK_DB_PASSWORD)) {
    Write-Host ""
    Write-Host "MySQL password for user '$($env:FINTRACK_DB_USER)' (input is hidden):"
    $secure = Read-Host -AsSecureString
    $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try {
        $env:FINTRACK_DB_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr)
    }
    finally {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr)
    }
}

if ([string]::IsNullOrEmpty($env:FINTRACK_DB_PASSWORD)) {
    Write-Host "ERROR: No password provided. Aborting without touching the database." -ForegroundColor Red
    exit 1
}

$javac = "C:\Program Files\Java\jdk-26.0.2\bin\javac.exe"
$java  = "C:\Program Files\Java\jdk-26.0.2\bin\java.exe"
if (-not (Test-Path $javac)) { $javac = "javac" }
if (-not (Test-Path $java))  { $java  = "java" }

$jar = Join-Path $root "lib\mysql-connector-j-9.7.0.jar"
if (-not (Test-Path $jar)) {
    Write-Host "ERROR: MySQL Connector/J not found at $jar" -ForegroundColor Red
    exit 1
}

Write-Host ""
Write-Host "Compiling all Java sources..."
$sources = Get-ChildItem -Path (Join-Path $root "src") -Recurse -Filter *.java |
    Select-Object -ExpandProperty FullName
& $javac -encoding UTF-8 -cp $jar -d (Join-Path $root "bin") $sources
if ($LASTEXITCODE -ne 0) {
    Write-Host "ERROR: Compilation failed. Live verification was not run." -ForegroundColor Red
    exit $LASTEXITCODE
}
Write-Host "Compilation succeeded."
Write-Host ""
Write-Host "Running P1 live verification against fintrack_new..."
Write-Host "The MySQL password is never displayed."
Write-Host ""

$report    = Join-Path $root "P1_LIVE_REPORT.txt"
$errReport = Join-Path $root "P1_LIVE_REPORT.err.tmp"
$classPath = "$(Join-Path $root 'bin');$jar"

$argString = "-cp `"$classPath`" fintrack.test.P1LiveVerify"
$proc = Start-Process -FilePath $java `
    -ArgumentList $argString `
    -NoNewWindow -Wait -PassThru `
    -RedirectStandardOutput $report `
    -RedirectStandardError $errReport

$rc = $proc.ExitCode

# Merge stderr into the single report, then remove the temporary file.
if (Test-Path $errReport) {
    Add-Content -Path $report -Value (Get-Content $errReport)
    Remove-Item $errReport -ErrorAction SilentlyContinue
}
Get-Content $report | Write-Host

# Remove the secret from this process only; it was never persisted.
Remove-Item Env:FINTRACK_DB_PASSWORD -ErrorAction SilentlyContinue

Write-Host ""
Write-Host "Report saved to: $report"
Write-Host "Exit code: $rc"
exit $rc
