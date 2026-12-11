# NutriTrack database setup for Windows (PowerShell).
# Creates the "nutritrack" database, the tables and indexes, and loads the food data.
# Run from the project folder:
#     powershell -ExecutionPolicy Bypass -File database\setup.ps1
# If psql is not on your PATH, give its location:
#     powershell -ExecutionPolicy Bypass -File database\setup.ps1 -PsqlPath "C:\Program Files\PostgreSQL\18\bin\psql.exe"

param(
    [string]$PsqlPath = "",
    [string]$DbUser = "postgres"
)

$ErrorActionPreference = "Stop"

if ($PsqlPath -eq "") {
    $cmd = Get-Command psql -ErrorAction SilentlyContinue
    if ($cmd) {
        $PsqlPath = $cmd.Source
    } else {
        $found = Get-ChildItem "C:\Program Files\PostgreSQL\*\bin\psql.exe" -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($found) { $PsqlPath = $found.FullName }
    }
}
if ($PsqlPath -eq "" -or -not (Test-Path $PsqlPath)) {
    Write-Host "Could not find psql.exe. Run again with -PsqlPath ""<path to psql.exe>""" -ForegroundColor Red
    exit 1
}
Write-Host "Using $PsqlPath"

# Ask for the password once; psql reads it from PGPASSWORD for this window only
$secure = Read-Host "PostgreSQL password for user '$DbUser'" -AsSecureString
$env:PGPASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure))
$env:PGCLIENTENCODING = "UTF8"

try {
    $exists = & $PsqlPath -U $DbUser -h localhost -d postgres -tAc "SELECT 1 FROM pg_database WHERE datname = 'nutritrack'"
    if ($LASTEXITCODE -ne 0) { throw "Could not connect to PostgreSQL. Check the password and that the server is running." }
    if ($exists -eq "1") {
        Write-Host "Database 'nutritrack' already exists."
    } else {
        & $PsqlPath -U $DbUser -h localhost -d postgres -v ON_ERROR_STOP=1 -f database\create_database.sql
        if ($LASTEXITCODE -ne 0) { throw "Creating the database failed." }
    }

    foreach ($file in @("schema.sql", "indexes.sql", "food_data.sql", "food_aliases.sql", "food_servings.sql")) {
        Write-Host "Running $file ..."
        & $PsqlPath -U $DbUser -h localhost -d nutritrack -q -v ON_ERROR_STOP=1 -f "database\$file"
        if ($LASTEXITCODE -ne 0) { throw "$file failed." }
    }

    $count = & $PsqlPath -U $DbUser -h localhost -d nutritrack -tAc "SELECT COUNT(*) FROM foods"
    Write-Host "Done. Foods in database: $count" -ForegroundColor Green
} catch {
    Write-Host $_ -ForegroundColor Red
    exit 1
} finally {
    Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue
}
