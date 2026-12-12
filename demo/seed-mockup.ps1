param(
    [string]$Project = 'phucvuban-qa',
    [string]$EnvFile = '.env.example',
    [switch]$VerifyOnly
)

$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)
$OutputEncoding = [Console]::OutputEncoding
$root = Split-Path -Parent $PSScriptRoot
$configPath = Join-Path $root $EnvFile
$configuration = Get-Content -Raw -Encoding UTF8 -LiteralPath $configPath
if ($configuration -notmatch '(?m)^\s*DEMO_ENABLED\s*=\s*true\s*$') {
    throw 'DEMO_ENABLED=true is required in the chosen env file.'
}

Push-Location -LiteralPath $root
try {
    $sqlPath = if ($VerifyOnly) { 'verify-mockup.sql' } else { 'mockup-data.sql' }
    Get-Content -Raw -Encoding UTF8 -LiteralPath (Join-Path $PSScriptRoot $sqlPath) |
        docker compose -p $Project --env-file $configPath exec -T -e PGCLIENTENCODING=UTF8 db psql -X -v ON_ERROR_STOP=1 -U phucvuban -d phucvuban
    if ($LASTEXITCODE -ne 0) { throw "PostgreSQL returned exit code $LASTEXITCODE." }
} finally {
    Pop-Location
}
