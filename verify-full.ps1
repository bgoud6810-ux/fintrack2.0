$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $root

if (-not $env:FINTRACK_DB_USER) { $env:FINTRACK_DB_USER = "root" }
if (-not $env:FINTRACK_DB_URL) { $env:FINTRACK_DB_URL = "jdbc:mysql://localhost:3306/fintrack_new?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC" }

if ([string]::IsNullOrEmpty($env:FINTRACK_DB_PASSWORD)) {
    Write-Host ""
    Write-Host "MySQL password for user '$($env:FINTRACK_DB_USER)' (input is hidden):"
    $secure = Read-Host -AsSecureString
    $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try {
        $env:FINTRACK_DB_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr)
    } finally {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr)
    }
}
if ([string]::IsNullOrEmpty($env:FINTRACK_DB_PASSWORD)) {
    Write-Host "ERROR: No password provided." -ForegroundColor Red
    exit 1
}

$javac = "C:\Program Files\Java\jdk-26.0.2\bin\javac.exe"
$java  = "C:\Program Files\Java\jdk-26.0.2\bin\java.exe"
if (-not (Test-Path $javac)) { $javac = "javac" }
if (-not (Test-Path $java))  { $java  = "java" }
$jar = Join-Path $root "lib\mysql-connector-j-9.7.0.jar"

$sources = Get-ChildItem -Path (Join-Path $root "src") -Recurse -Filter *.java | Select-Object -ExpandProperty FullName
& $javac -encoding UTF-8 -cp $jar -d (Join-Path $root "bin") $sources
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

$report = Join-Path $root "FULL_BANKING_LIVE_REPORT.txt"
$errTmp = Join-Path $root "FULL_BANKING_LIVE_REPORT.err.tmp"
$proc = Start-Process -FilePath $java -ArgumentList "-cp `"$(Join-Path $root 'bin');$jar`" fintrack.test.FullBankingLiveTest" -NoNewWindow -Wait -PassThru -RedirectStandardOutput $report -RedirectStandardError $errTmp
$rc = $proc.ExitCode
if (Test-Path $errTmp) {
    Add-Content -Path $report -Value (Get-Content $errTmp)
    Remove-Item $errTmp -ErrorAction SilentlyContinue
}
Get-Content $report | Write-Host
Remove-Item Env:FINTRACK_DB_PASSWORD -ErrorAction SilentlyContinue
exit $rc
