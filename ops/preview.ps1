# Local preview using the existing isolated database.
$ErrorActionPreference='Stop'
Set-Location (Join-Path $PSScriptRoot '../backend')
if(Get-NetTCPConnection -LocalPort 18087 -State Listen -ErrorAction SilentlyContinue){throw 'Port 18087 already in use'}
. ./local-db.ps1
$env:JAVA_HOME='D:/InvestReportTools/jdk21.0.13_1'
$env:TIMELY_MODE='mock'
$init=Join-Path $env:TEMP ("ops-"+[guid]::NewGuid()+".gradle")
try {
    'allprojects { layout.buildDirectory.set(file("build/ops-final")) }' | Set-Content $init -Encoding ascii
    & D:/InvestReportTools/gradle-8.14.3/bin/gradle.bat bootJar -I $init --console=plain
    if($LASTEXITCODE){throw 'Gradle build failed'}
} finally { Remove-Item -LiteralPath $init -ErrorAction SilentlyContinue }
$env:PORT='18087'
$env:SERVER_ADDRESS='127.0.0.1'
$env:DB_URL='jdbc:postgresql://127.0.0.1:55432/invest_ops_preview?currentSchema=invest_live'
$env:REPORT_KEYS=((1..6|ForEach-Object {[guid]::NewGuid().ToString('N')}) -join ',')
 $env:OPS_WRITER=[guid]::NewGuid().ToString('N')
$env:OPS_APPROVER=[guid]::NewGuid().ToString('N')
$env:OPS_SCHEDULER=[guid]::NewGuid().ToString('N')
$folder=New-Item -ItemType Directory -Force build/ops-local
@{Admin=$env:REPORT_KEYS.Split(',')[0]
Writer=$env:OPS_WRITER
Approver=$env:OPS_APPROVER}|ConvertTo-Json|Set-Content build/ops-local/preview-roles.json -Encoding ascii
$env:SPRING_WEB_RESOURCES_STATIC_LOCATIONS='file:./build/ops-local/,file:./src/main/resources/static/,classpath:/static/'

try {
    Write-Host 'http://127.0.0.1:18087/?roles'
    & "$env:JAVA_HOME/bin/java.exe" -jar build/ops-final/libs/invest-report.jar
} finally { Remove-Item -LiteralPath build/ops-local/preview-roles.json -ErrorAction SilentlyContinue }
