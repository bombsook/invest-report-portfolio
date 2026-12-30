$ErrorActionPreference='Stop'
$pg='D:\InvestReportTools\pg17\bin'
$root=Join-Path $env:LOCALAPPDATA 'InvestReport'
$data=Join-Path $root 'postgres17'
$key=Join-Path $root 'pg-password'
New-Item -ItemType Directory -Force -Path $root | Out-Null
if (!(Test-Path $key)) {
    if (Test-Path "$data\PG_VERSION") {throw 'Missing local DB password'}
    $rng=[System.Security.Cryptography.RandomNumberGenerator]::Create()
    $bytes=New-Object byte[] 32
    $rng.GetBytes($bytes)
    [IO.File]::WriteAllText($key,[Convert]::ToBase64String($bytes))
}
if (!(Test-Path "$data\PG_VERSION")) {
    & "$pg\initdb.exe" -D $data -U invest -A scram-sha-256 "--pwfile=$key" --locale=C -E UTF8
    if ($LASTEXITCODE) {throw 'initdb failed'}
}
& "$pg\pg_ctl.exe" status -D $data | Out-Null
if ($LASTEXITCODE -ne 0) {
    & "$pg\pg_ctl.exe" start -D $data -l "$root\postgres.log" -o "-h 127.0.0.1 -p 55432" -w
    if ($LASTEXITCODE) {throw 'PostgreSQL failed to start'}
}
$env:DB_PASSWORD=[IO.File]::ReadAllText($key)
$env:DB_USER='invest'
$codes=Join-Path $root 'access.txt'
if (!(Test-Path $codes)) {
    $lines=foreach ($name in 'ADMIN','A','B','C') {
        "$name " + [guid]::NewGuid().ToString('N')
    }
    [IO.File]::WriteAllLines($codes,[string[]]$lines)
}
$existingCodes = @(Get-Content -LiteralPath $codes)
if ($existingCodes.Count -eq 4) {
    $extra = foreach ($label in 'D','E') { "$label " + [guid]::NewGuid().ToString('N') }
    [IO.File]::AppendAllLines($codes,[string[]]$extra)
}
$env:REPORT_KEYS=((Get-Content $codes | ForEach-Object {($_ -split ' ')[1]}) -join ',')
$env:DB_URL='jdbc:postgresql://127.0.0.1:55432/postgres?currentSchema=invest_live'

$staffFile=Join-Path $root 'staff-access.txt'
if (!(Test-Path -LiteralPath $staffFile)) {
    $staffLines=foreach ($label in 'WRITER','APPROVER') { "$label " + [guid]::NewGuid().ToString('N') }
    [IO.File]::WriteAllLines($staffFile,[string[]]$staffLines)
}
$staff=Get-Content -LiteralPath $staffFile
$env:OPS_WRITER=$staff[0].Split(' ')[1]
$env:OPS_APPROVER=$staff[1].Split(' ')[1]
