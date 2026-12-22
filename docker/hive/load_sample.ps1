#
# Compatibility wrapper for movie-dw: forwards to scripts/loaders/hive_load.ps1.
#
# Usage (from the DataTrust repository root):
#   powershell -ExecutionPolicy Bypass -File docker/hive/load_sample.ps1 `
#       -ParquetDir 'D:\path\to\sample_dw\movie_dw.db'
#
param(
    [Parameter(Mandatory = $true)][string]$ParquetDir,
    [string]$Container = 'datatrust-spark',
    [string]$JdbcUrl = 'jdbc:hive2://localhost:10000',
    [string]$ContainerRoot = '/tmp/spark-warehouse/movie_dw.db',
    [string]$Sqlite = '',
    [string]$ExportScript = '',
    [string]$ExportPython = '',
    [switch]$ForceExport
)

$ErrorActionPreference = 'Continue'
$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$loader = Join-Path $repoRoot 'scripts\loaders\hive_load.ps1'
$ddl = Join-Path $repoRoot 'packs\movie-dw\bootstrap\hive_ddl.sql'
$tables = 'genre_dim,product,review,entity,entity_product,product_genre,entity_genre,person,person_alias,entity_person'

$arguments = @(
    '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', $loader,
    '-ParquetDir', $ParquetDir,
    '-DdlFile', $ddl,
    '-Container', $Container,
    '-JdbcUrl', $JdbcUrl,
    '-Database', 'movie_dw',
    '-ContainerRoot', $ContainerRoot,
    '-Tables', $tables
)
if ($Sqlite) { $arguments += @('-Sqlite', $Sqlite) }
if ($ExportScript) { $arguments += @('-ExportScript', $ExportScript) }
if ($ExportPython) { $arguments += @('-ExportPython', $ExportPython) }
if ($ForceExport) { $arguments += '-ForceExport' }

& powershell @arguments
exit $LASTEXITCODE
