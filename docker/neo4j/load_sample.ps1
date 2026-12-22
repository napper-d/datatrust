#
# Load the ETL sample graph CSV export into the compose-managed Neo4j volume.
#
# Data source: ETL project warehouse/graph/output/sample (CSV export of sample.sqlite).
# The 9 files below are the exact set verified by Neo4jSampleIT (94,790 nodes / 141,163 rels).
# Existing data in the target volume is overwritten; the full graph can be re-imported later.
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

$ErrorActionPreference = 'Stop'
if (-not (Test-Path -LiteralPath $CsvDir -PathType Container)) { throw "CSV directory not found: $CsvDir" }
$csvRoot = (Resolve-Path -LiteralPath $CsvDir).Path

$nodes = @('Entity', 'Product', 'Genre', 'Person', 'Reviewer')
$rels = @('BELONGS_TO', 'HAS_GENRE', 'REVIEWED')
foreach ($name in ($nodes + $rels + @('credits'))) {
    $file = Join-Path $csvRoot ($name + '.csv')
    if (-not (Test-Path -LiteralPath $file -PathType Leaf)) { throw "Missing CSV file: $file" }
}

# Prefer the volume actually mounted by the compose container (project prefix datatrust_).
$info = docker inspect $Container 2>$null | ConvertFrom-Json
if ($info) {
    $mount = $info[0].Mounts | Where-Object { $_.Destination -eq '/data' } | Select-Object -First 1
    if ($mount -and $mount.Name) { $Volume = $mount.Name }
}

$running = docker inspect -f '{{.State.Running}}' $Container 2>$null
if ($LASTEXITCODE -eq 0 -and $running -eq 'true') {
    Write-Host "[1/3] Stopping $Container ..."
    docker stop $Container | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "Failed to stop $Container" }
} else {
    Write-Host "[1/3] $Container is not running."
}

$argsList = @(
    'database', 'import', 'full', 'neo4j',
    '--id-type=string',
    '--multiline-fields=true',
    '--legacy-style-quoting=false',
    '--bad-tolerance=0',
    '--threads=4',
    '--max-off-heap-memory=512m',
    '--overwrite-destination=true',
    '--report-file=/tmp/import.report'
)
foreach ($label in $nodes) { $argsList += "--nodes=$label=/sample/$label.csv" }
foreach ($rel in $rels) { $argsList += "--relationships=$rel=/sample/$rel.csv" }
$argsList += '--relationships=/sample/credits.csv'

Write-Host "[2/3] Importing sample graph into volume $Volume ..."
& docker run --rm --entrypoint neo4j-admin `
    -v "${Volume}:/data" `
    -v "${csvRoot}:/sample:ro" `
    $Image @argsList
if ($LASTEXITCODE -ne 0) { throw 'neo4j-admin import failed' }

Write-Host "[3/3] Starting $Container ..."
docker start $Container | Out-Null
if ($LASTEXITCODE -ne 0) { throw "Failed to start $Container" }

$deadline = (Get-Date).AddSeconds(120)
$ready = $false
$previous = $ErrorActionPreference
$ErrorActionPreference = 'Continue'
while ((Get-Date) -lt $deadline) {
    docker exec $Container cypher-shell -u neo4j -p $Password --format plain 'RETURN 1 AS ok' *> $null
    if ($LASTEXITCODE -eq 0) { $ready = $true; break }
    Start-Sleep -Seconds 3
}
$ErrorActionPreference = $previous
if (-not $ready) { throw "Neo4j did not become ready in time. Check: docker logs $Container --tail 50" }

docker exec $Container cypher-shell -u neo4j -p $Password --format plain `
    'MATCH (n) RETURN labels(n)[0] AS label, count(*) AS c ORDER BY label'
if ($LASTEXITCODE -ne 0) { throw 'Neo4j smoke query failed' }
Write-Host 'Done. Sample graph is ready (Product=10228, Entity=5000, ...).'
