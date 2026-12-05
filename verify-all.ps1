$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $root

if (-not $env:FINTRACK_DB_USER) { $env:FINTRACK_DB_USER = "root" }
if (-not $env:FINTRACK_DB_URL) { $env:FINTRACK_DB_URL = "jdbc:mysql://localhost:3306/fintrack_new?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC" }

if ([string]::IsNullOrEmpty($env:FINTRACK_DB_PASSWORD)) {
    Write-Host ""
    Write-Host "MySQL password for user '$($env:FINTRACK_DB_USER)' (input is hidden):"
    $secure = Read-Host -AsSecureString
    if (-not $secure -or $secure.Length -eq 0) {
        Write-Host "ERROR: No password provided." -ForegroundColor Red
        exit 1
    }
    $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try {
        $env:FINTRACK_DB_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr)
    } finally {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr)
    }
}

$javac = "C:\Program Files\Java\jdk-26.0.2\bin\javac.exe"
$java  = "C:\Program Files\Java\jdk-26.0.2\bin\java.exe"
if (-not (Test-Path $javac)) { $javac = "javac" }
if (-not (Test-Path $java))  { $java  = "java" }
$jar = Join-Path $root "lib\mysql-connector-j-9.7.0.jar"
$bin = Join-Path $root "bin"

$sources = Get-ChildItem -Path (Join-Path $root "src") -Recurse -Filter *.java | Select-Object -ExpandProperty FullName
& $javac -encoding UTF-8 -cp $jar -d $bin $sources
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

$suites = @(
    'fintrack.test.FinTrackTestSuite',
    'fintrack.test.JdbcPhase2ATestSuite',
    'fintrack.test.MockJdbcVerificationTest',
    'fintrack.test.MockControlledJdbcTest',
    'fintrack.test.JdbcPhase2DTestSuite',
    'fintrack.test.JdbcPhase2ETestSuite',
    'fintrack.test.RegistrationTest',
    'fintrack.test.WebApiTest',
    'fintrack.test.DemoDataSeederTest',
    'fintrack.test.PriorityVerificationLiveTest'
)

try {
    foreach ($s in $suites) {
        Write-Host "--- RUNNING $s ---" -ForegroundColor Cyan
        & $java -cp "$bin;$jar" $s
        if ($LASTEXITCODE -ne 0) {
            Write-Host "FAILED: $s" -ForegroundColor Red
            exit $LASTEXITCODE
        }
    }
    Write-Host ""
    Write-Host "ALL 10 OFFLINE + LIVE SUITES PASSED AND DEMO_LOGIN_CREDENTIALS.md GENERATED!" -ForegroundColor Green
} finally {
    Remove-Item Env:FINTRACK_DB_PASSWORD -ErrorAction SilentlyContinue
}
