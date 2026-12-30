$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
. ./local-db.ps1
$envFile = Join-Path $PSScriptRoot '../.env'
if (Test-Path -LiteralPath $envFile) {
    foreach ($line in Get-Content -LiteralPath $envFile -Encoding UTF8) {
        if ($line -match '^\s*(TIMELY_API_KEY|TIMELY_MODEL|TIMELY_MODE)\s*=\s*(.+?)\s*$') {
            [Environment]::SetEnvironmentVariable($Matches[1], $Matches[2].Trim('"', "'"), 'Process')
        }
    }
}
if (Test-Path D:/InvestReportTools/jdk21.0.13_1) { $env:JAVA_HOME='D:/InvestReportTools/jdk21.0.13_1' }
$gradle='D:/InvestReportTools/gradle-8.14.3/bin/gradle.bat'
if (!(Test-Path $gradle)) { $gradle='./gradlew.bat' }
& $gradle bootRun
exit $LASTEXITCODE
