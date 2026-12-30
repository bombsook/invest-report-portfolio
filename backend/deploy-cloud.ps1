param(
 [Parameter(Mandatory)][string]$Project,
 [Parameter(Mandatory)][string]$Region,
 [Parameter(Mandatory)][string]$Instance,
 [Parameter(Mandatory)][string]$ServiceAccount,
 [Parameter(Mandatory)][string]$PasswordSecret,
 [Parameter(Mandatory)][string]$ReportKeysSecret
)
# Requires a dedicated Cloud SQL PostgreSQL database investreport, user invest,
# schema creation rights, Cloud SQL Client and Secret Accessor on this secret.
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
if (!(Test-Path build/libs/invest-report.jar)) { throw 'Run gradlew.bat bootJar first' }
$url="jdbc:postgresql:///investreport?currentSchema=invest_live&cloudSqlInstance=${Project}:${Region}:$Instance&socketFactory=com.google.cloud.sql.postgres.SocketFactory&cloudSqlRefreshStrategy=lazy"
gcloud run deploy invest-report --source . --project $Project --region $Region --service-account $ServiceAccount --no-allow-unauthenticated --set-env-vars "DB_USER=invest,DB_URL=$url" --set-secrets "DB_PASSWORD=${PasswordSecret}:latest,REPORT_KEYS=${ReportKeysSecret}:latest" --max-instances 1
exit $LASTEXITCODE
