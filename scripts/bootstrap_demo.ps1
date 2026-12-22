#
# One-command local demo bootstrap for DataTrust.
#
# Starts the compose-managed infrastructure and loads the SAME sample data
# (20261202-sample) into all three target engines:
#   - PostgreSQL : movie_dw_sample  (from ETL data/sample.sqlite)
#   - Neo4j      : compose volume   (from ETL warehouse/graph/output/sample CSV)
#   - Spark/Hive : datatrust-spark  (from ETL sample parquet, exported on demand)
#
# Requirements:
#   - Docker Desktop running, `docker compose` available
#   - Python 3 on PATH (stdlib only for scripts/load_sample_pg.py)
#   - ETL repository checkout with data/sample.sqlite and graph sample CSV
#     (pyarrow is only needed when the sample parquet has to be exported;
#      the ETL .venv is used automatically when present)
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

function Invoke-Checked {
    param([string]$Label, [scriptblock]$Command)
    Write-Host "==> $Label"
    & $Command
    if ($LASTEXITCODE -ne 0) { throw "$Label failed (exit $LASTEXITCODE)" }
}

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

if (-not $SkipPostgres) {
    Push-Location $repoRoot
    try {
        Invoke-Checked -Label 'Loading PostgreSQL movie_dw_sample from sample.sqlite' -Command {
            & $Python -X utf8 -B 'scripts/load_sample_pg.py' --sqlite $SampleSqlite
        }
    } finally {
        Pop-Location
    }
}

if (-not $SkipNeo4j) {
    $graphCsv = Join-Path $EtlRepo 'warehouse\graph\output\sample'
    Invoke-Checked -Label 'Loading Neo4j sample graph from ETL CSV export' -Command {
        & powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $repoRoot 'docker\neo4j\load_sample.ps1') -CsvDir $graphCsv
    }
}

if (-not $SkipSpark) {
    Write-Host ''
    Write-Host '==> Starting Spark Thrift Server (profile hive)'
    docker compose -f $composeFile --profile hive up -d spark
    if ($LASTEXITCODE -ne 0) { throw 'docker compose --profile hive up spark failed' }
    if (-not (Wait-Healthy -Name 'datatrust-spark' -TimeoutSeconds 240)) { throw 'datatrust-spark is not healthy' }

    # Export into DataTrust's own gitignored tmp/ so the ETL checkout stays untouched.
    $parquetDir = Join-Path $repoRoot 'tmp\sample_dw\movie_dw.db'
    $needExport = $ForceExportParquet -or -not (Test-Path -LiteralPath (Join-Path $parquetDir 'review'))
    if ($needExport) {
        $etlExport = Join-Path $EtlRepo 'warehouse\distributed\load\export_parquet.py'
        if (-not (Test-Path -LiteralPath $etlExport -PathType Leaf)) { throw "ETL export script not found: $etlExport" }
        $etlPython = Join-Path $EtlRepo '.venv\Scripts\python.exe'
        if (-not (Test-Path -LiteralPath $etlPython -PathType Leaf)) { $etlPython = $Python }
        Write-Host "==> Exporting sample parquet from sample.sqlite (pyarrow, $etlPython)"
        # export_parquet.py prints paths relative to the ETL repo root, so it must
        # write under the ETL checkout; export to a temp dir there and move the
        # result into DataTrust's tmp/ immediately (ETL repo is left as found).
        $etlTempRoot = Join-Path $EtlRepo 'warehouse\distributed\data\_datatrust_export_tmp'
        $etlTempOut = Join-Path $etlTempRoot 'movie_dw.db'
        if (Test-Path -LiteralPath $etlTempRoot) { Remove-Item -LiteralPath $etlTempRoot -Recurse -Force }
        Push-Location $EtlRepo
        try {
            & $etlPython -X utf8 -B $etlExport --source $SampleSqlite --output $etlTempOut
            if ($LASTEXITCODE -ne 0) { throw 'sample parquet export failed' }
        } finally {
            Pop-Location
        }
        if (-not (Test-Path -LiteralPath (Join-Path $etlTempOut 'review'))) { throw 'sample parquet export produced no review/ data' }
        $parquetParent = Split-Path -Parent $parquetDir
        New-Item -ItemType Directory -Force -Path $parquetParent | Out-Null
        if (Test-Path -LiteralPath $parquetDir) { Remove-Item -LiteralPath $parquetDir -Recurse -Force }
        Move-Item -LiteralPath $etlTempOut -Destination $parquetDir
        Remove-Item -LiteralPath $etlTempRoot -Recurse -Force
        Write-Host "==> Sample parquet ready at $parquetDir"
    } else {
        Write-Host "==> Reusing existing sample parquet: $parquetDir"
    }

    Invoke-Checked -Label 'Loading Spark/Hive movie_dw tables from sample parquet' -Command {
        & powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $repoRoot 'docker\hive\load_sample.ps1') -ParquetDir $parquetDir
    }
}

Write-Host ''
Write-Host 'Bootstrap finished. Start the app with:'
Write-Host '  mvn -f backend/pom.xml spring-boot:run'
Write-Host '  cd frontend; npm run dev'
