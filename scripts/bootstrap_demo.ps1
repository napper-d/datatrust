#
# One-command local demo bootstrap for DataTrust (compose + pack bootstrap.yaml).
#
# Starts the compose-managed infrastructure and loads the SAME sample data
# (20261202-sample) into all three target engines through packs/movie-dw/bootstrap.yaml:
#   - PostgreSQL : movie_dw_sample  (from ETL data/sample.sqlite)
#   - Neo4j      : compose volume   (from ETL warehouse/graph/output/sample CSV)
#   - Spark/Hive : datatrust-spark  (sample parquet exported on demand)
#
# Requirements:
#   - Docker Desktop running, `docker compose` available
#   - Python 3 on PATH (stdlib only)
#   - ETL repository checkout with data/sample.sqlite and graph sample CSV
#     (pyarrow is only needed when the sample parquet has to be exported;
#      ETL exporter uses its .venv if present, bundled fallback uses -Python)
#
# Usage (from the DataTrust repository root):
#   powershell -ExecutionPolicy Bypass -File scripts/bootstrap_demo.ps1 `
#       -EtlRepo 'D:\path\to\amazon-movie-warehouse'
#
# Options:
#   -SkipPostgres / -SkipNeo4j / -SkipSpark   skip one target
#   -ForceExportParquet                       re-export sample parquet even if present
#
param(
    [Parameter(Mandatory = $true)][string]$EtlRepo,
    [string]$SampleSqlite = '',
    [string]$Python = 'python',
    [switch]$SkipPostgres,
    [switch]$SkipNeo4j,
    [switch]$SkipSpark,
    [switch]$ForceExportParquet
)

$ErrorActionPreference = 'Stop'
$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$composeFile = Join-Path $repoRoot 'docker\docker-compose.yml'
if (-not (Test-Path -LiteralPath $composeFile)) { throw "compose file not found: $composeFile" }
if (-not (Test-Path -LiteralPath $EtlRepo -PathType Container)) { throw "ETL repo not found: $EtlRepo" }
$EtlRepo = (Resolve-Path -LiteralPath $EtlRepo).Path
if (-not $SampleSqlite) { $SampleSqlite = Join-Path $EtlRepo 'data\sample.sqlite' }
if (-not (Test-Path -LiteralPath $SampleSqlite -PathType Leaf)) { throw "sample.sqlite not found: $SampleSqlite" }

# Native commands (docker, python, powershell) write progress/errors to stderr; with
# Windows PowerShell 5.1 + ErrorActionPreference=Stop that can become a false failure.
# Use Continue and check $LASTEXITCODE explicitly after every native call.
$ErrorActionPreference = 'Continue'

function Wait-Healthy {
    param([string]$Name, [int]$TimeoutSeconds = 180)
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        $status = docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' $Name 2>$null
        if ($status -eq 'healthy') { return $true }
        Start-Sleep -Seconds 3
    }
    return $false
}

Write-Host "DataTrust repo : $repoRoot"
Write-Host "ETL repo       : $EtlRepo"
Write-Host "sample.sqlite  : $SampleSqlite"

Write-Host ''
Write-Host '==> Starting compose infrastructure (postgres, neo4j, activemq)'
docker compose -f $composeFile up -d postgres neo4j activemq
if ($LASTEXITCODE -ne 0) { throw 'docker compose up failed' }
if (-not (Wait-Healthy -Name 'datatrust-postgres' -TimeoutSeconds 120)) { throw 'datatrust-postgres is not healthy' }
if (-not (Wait-Healthy -Name 'datatrust-neo4j' -TimeoutSeconds 120)) { throw 'datatrust-neo4j is not healthy' }

if (-not $SkipSpark) {
    Write-Host ''
    Write-Host '==> Starting Spark Thrift Server (profile hive)'
    docker compose -f $composeFile --profile hive up -d spark
    if ($LASTEXITCODE -ne 0) { throw 'docker compose --profile hive up spark failed' }
    if (-not (Wait-Healthy -Name 'datatrust-spark' -TimeoutSeconds 240)) { throw 'datatrust-spark is not healthy' }
}

$steps = @()
if (-not $SkipPostgres) { $steps += 'postgres' }
if (-not $SkipNeo4j) { $steps += 'neo4j' }
if (-not $SkipSpark) { $steps += 'hive' }
if ($steps.Count -eq 0) {
    Write-Host 'All targets skipped; nothing to load.'
    exit 0
}

$arguments = @(
    '-NoProfile', '-ExecutionPolicy', 'Bypass',
    '-File', (Join-Path $repoRoot 'scripts\bootstrap_pack.ps1'),
    '-Pack', 'movie-dw',
    '-DataDir', $EtlRepo,
    '-EtlRepo', $EtlRepo,
    '-Steps', ($steps -join ','),
    '-Var', "sampleSqlite=$SampleSqlite",
    '-Python', $Python
)
if ($ForceExportParquet) { $arguments += '-Force' }

Write-Host ''
Write-Host "==> Loading sample data via packs/movie-dw/bootstrap.yaml ($($steps -join ', '))"
& powershell @arguments
if ($LASTEXITCODE -ne 0) { throw "bootstrap_pack failed (exit $LASTEXITCODE)" }

Write-Host ''
Write-Host 'Bootstrap finished. Start the app with:'
Write-Host '  mvn -f backend/pom.xml spring-boot:run'
Write-Host '  cd frontend; npm run dev'
