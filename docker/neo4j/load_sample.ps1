#
# Compatibility wrapper for movie-dw: forwards to scripts/loaders/neo4j_load.ps1.
#
# Load the ETL sample graph CSV export into the compose-managed Neo4j volume.
# The 9 files below are the exact set verified by Neo4jSampleIT (94,790 nodes / 141,163 rels).
#
# Usage (from the DataTrust repository root):
#   docker compose -f docker/docker-compose.yml up -d neo4j
#   powershell -ExecutionPolicy Bypass -File docker/neo4j/load_sample.ps1 `
#       -CsvDir 'D:\path\to\amazon-movie-warehouse\warehouse\graph\output\sample'
#
param(
    [Parameter(Mandatory = $true)][string]$CsvDir,
    [string]$Container = 'datatrust-neo4j',
    [string]$Volume = 'datatrust_neo4jdata',
    [string]$Image = 'neo4j:5.26-community',
    [string]$Password = 'datatrust123'
)

$ErrorActionPreference = 'Continue'
$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$loader = Join-Path $repoRoot 'scripts\loaders\neo4j_load.ps1'

& powershell -NoProfile -ExecutionPolicy Bypass -File $loader `
    -CsvDir $CsvDir `
    -Container $Container `
    -Volume $Volume `
    -Image $Image `
    -Password $Password `
    -Nodes 'Entity,Product,Genre,Person,Reviewer' `
    -Rels 'BELONGS_TO,HAS_GENRE,REVIEWED,credits'
exit $LASTEXITCODE
