#
# Generic Spark/Hive loader for DataTrust.
#
# Copies a parquet directory into the compose-managed Spark container, generates
# Hive DDL (__DATA_ROOT__ / __DATABASE__ replaced) plus explicit ADD PARTITION
# statements discovered from the parquet layout, and runs it through beeline.
#
# Optionally exports the parquet directory from a SQLite file first, using an
# external export script (used by packs/movie-dw/bootstrap.yaml).
#
# Usage:
#   powershell -ExecutionPolicy Bypass -File scripts/loaders/hive_load.ps1 `
#       -ParquetDir <dir> -DdlFile <sql> -Tables 'genre_dim,product,review'
#
param(
    [Parameter(Mandatory = $true)][string]$ParquetDir,
    [Parameter(Mandatory = $true)][string]$DdlFile,
    [string]$Container = 'datatrust-spark',
    [string]$JdbcUrl = 'jdbc:hive2://localhost:10000',
    [string]$Database = 'movie_dw',
    [string]$ContainerRoot = '/tmp/spark-warehouse/movie_dw.db',
    [string]$Tables = '',
    [string]$Sqlite = '',
    [string]$ExportScript = '',
    [string]$ExportPython = '',
    [switch]$LocalExport,
    [switch]$ForceExport
)

$ErrorActionPreference = 'Continue'
if (-not (Test-Path -LiteralPath $DdlFile -PathType Leaf)) { throw "DDL file not found: $DdlFile" }

function Invoke-Checked {
    param([string]$Label, [scriptblock]$Command)
    & $Command
    if ($LASTEXITCODE -ne 0) { throw "$Label failed (exit $LASTEXITCODE)" }
}

# ---------------------------------------------------------------------------
# Optional parquet export from SQLite (only when the parquet dir is missing).
# ---------------------------------------------------------------------------
if ($Sqlite -and $ExportScript -and ($ForceExport -or -not (Test-Path -LiteralPath (Join-Path $ParquetDir 'review') -PathType Container))) {
    if (-not (Test-Path -LiteralPath $Sqlite -PathType Leaf)) { throw "SQLite file not found: $Sqlite" }
    if (-not (Test-Path -LiteralPath $ExportScript -PathType Leaf)) { throw "Export script not found: $ExportScript" }
    if (-not $ExportPython) { $ExportPython = 'python' }
    $parquetParent = Split-Path -Parent $ParquetDir
    New-Item -ItemType Directory -Force -Path $parquetParent -ErrorAction Stop | Out-Null
    $stage = Join-Path $parquetParent ('.export-' + [guid]::NewGuid())
    $work = $parquetParent
    $out = $stage
    if (-not $LocalExport) {
        # Upstream exporter requires its output under the ETL checkout.
        $work = Split-Path -Parent (Split-Path -Parent (Split-Path -Parent (Split-Path -Parent $ExportScript)))
        $out = Join-Path $work ('warehouse\distributed\data\_datatrust_' + [guid]::NewGuid() + '\movie_dw.db')
    }
    Write-Host "[export] Exporting sample parquet from $Sqlite (python: $ExportPython)"
    Push-Location $work -ErrorAction Stop
    try {
        & $ExportPython -X utf8 -B $ExportScript --source $Sqlite --output $out
        if ($LASTEXITCODE -ne 0) { throw 'parquet export failed' }
    } finally {
        Pop-Location
    }
    if (-not (Test-Path -LiteralPath (Join-Path $out 'review') -PathType Container)) { throw 'parquet export produced no review/ data' }
    if (-not $LocalExport) {
        Copy-Item -LiteralPath $out -Destination $stage -Recurse -ErrorAction Stop
        $scratch = Split-Path -Parent $out
        if ((Resolve-Path -LiteralPath $scratch).Path.StartsWith((Join-Path $work 'warehouse\distributed\data\_datatrust_'))) {
            Remove-Item -LiteralPath $scratch -Recurse -Force -ErrorAction Stop
        }
    }
    if (Test-Path -LiteralPath $ParquetDir) {
        $backup = "$stage.previous"
        Rename-Item -LiteralPath $ParquetDir -NewName (Split-Path -Leaf $backup) -ErrorAction Stop
        Write-Host "[export] Previous directory saved at $backup"
    }
    Rename-Item -LiteralPath $stage -NewName (Split-Path -Leaf $ParquetDir) -ErrorAction Stop
    Write-Host "[export] Parquet ready at $ParquetDir"
}

if (-not (Test-Path -LiteralPath $ParquetDir -PathType Container)) { throw "Parquet directory not found: $ParquetDir" }

$state = docker inspect -f '{{.State.Running}}' $Container 2>$null
if ($LASTEXITCODE -ne 0 -or $state -ne 'true') { throw "Container $Container is not running. Start it first (docker compose -f docker/docker-compose.yml --profile hive up -d spark)" }

if ($Tables) {
    $tableList = @($Tables -split ',' | ForEach-Object { $_.Trim() } | Where-Object { $_ })
} else {
    $tableList = @(Get-ChildItem -LiteralPath $ParquetDir -Directory | Where-Object {
        (Get-ChildItem -LiteralPath $_.FullName -Recurse -File -Filter '*.parquet' | Select-Object -First 1) -ne $null
    } | Select-Object -ExpandProperty Name | Sort-Object)
}
if ($tableList.Count -eq 0) { throw "No tables found in $ParquetDir" }
foreach ($t in $tableList) {
    if (-not (Test-Path -LiteralPath (Join-Path $ParquetDir $t) -PathType Container)) { throw "ParquetDir is missing table directory: $t" }
}

Write-Host "[1/4] Copying parquet into $Container`:$ContainerRoot ..."
docker exec -u root $Container sh -lc "rm -rf '$ContainerRoot' && mkdir -p /tmp/spark-warehouse"
if ($LASTEXITCODE -ne 0) { throw 'Failed to prepare container directory' }
docker cp (Join-Path $ParquetDir '.') "${Container}:$ContainerRoot"
if ($LASTEXITCODE -ne 0) { throw 'docker cp parquet failed' }
# docker cp writes as root; Spark Thrift Server runs as spark(185) and must be able to clean up on rerun.
docker exec -u root $Container chown -R spark:spark /tmp/spark-warehouse
if ($LASTEXITCODE -ne 0) { throw 'Failed to fix container ownership' }

Write-Host '[2/4] Generating Hive DDL (replace __DATA_ROOT__, add explicit ADD PARTITION) ...'
$sql = [IO.File]::ReadAllText($DdlFile, [Text.Encoding]::UTF8)
$sql = $sql.Replace('__DATA_ROOT__', "file://$ContainerRoot").Replace('__DATABASE__', $Database)

$builder = [System.Text.StringBuilder]::new()
[void]$builder.AppendLine("CREATE DATABASE IF NOT EXISTS $Database;")
foreach ($t in $tableList) { [void]$builder.AppendLine("DROP TABLE IF EXISTS $Database.$t;") }
[void]$builder.AppendLine($sql)

# Discover partitions from col=value directory segments below each table directory.
$partitionCount = 0
foreach ($t in $tableList) {
    $tableDir = Join-Path $ParquetDir $t
    $seen = [System.Collections.Generic.HashSet[string]]::new()
    foreach ($file in Get-ChildItem -LiteralPath $tableDir -Recurse -File -Filter '*.parquet') {
        $relDir = $file.DirectoryName.Substring($tableDir.Length).TrimStart('\', '/')
        if (-not $relDir) { continue }
        $specs = @()
        foreach ($part in ($relDir -split '[\\/]')) {
            if ($part -match '^([A-Za-z_][A-Za-z0-9_]*)=(.+)$') { $specs += "$($Matches[1])='$($Matches[2])'" }
        }
        if ($specs.Count -gt 0) {
            $spec = $specs -join ', '
            if ($seen.Add($spec)) {
                [void]$builder.AppendLine("ALTER TABLE $Database.$t ADD PARTITION ($spec);")
                $partitionCount++
            }
        }
    }
}
foreach ($t in $tableList) {
    [void]$builder.AppendLine("SELECT '$t' AS table_name, count(*) AS row_count FROM $Database.$t;")
}

$localSql = Join-Path $env:TEMP ("datatrust_load_" + [Guid]::NewGuid().ToString('N') + '.sql')
[IO.File]::WriteAllText($localSql, $builder.ToString(), [Text.UTF8Encoding]::new($false))
docker cp $localSql "${Container}:/tmp/datatrust_load.sql"
if ($LASTEXITCODE -ne 0) { Remove-Item -LiteralPath $localSql -ErrorAction SilentlyContinue; throw 'Failed to copy load SQL' }

Write-Host "[3/4] Running DDL + $partitionCount ADD PARTITION statements through beeline ..."
docker exec $Container /opt/spark/bin/beeline -u $JdbcUrl -f /tmp/datatrust_load.sql
if ($LASTEXITCODE -ne 0) { Remove-Item -LiteralPath $localSql -ErrorAction SilentlyContinue; throw 'beeline load failed (check that Spark is healthy and the parquet path is readable)' }
Remove-Item -LiteralPath $localSql -ErrorAction SilentlyContinue

Write-Host "[4/4] Done: $($tableList.Count) tables, $partitionCount partitions, row counts printed by beeline above."
Write-Host 'Keep both sparkdata and sparkcatalog volumes when recreating the Compose service.'
exit 0
