#
# Generic Neo4j loader for DataTrust.
#
# Imports CSV files into the compose-managed Neo4j volume with `neo4j-admin database import full`.
# Node / relationship files are either given explicitly (Nodes / Rels, comma separated base names)
# or auto-detected from the CSV header (:ID => node file, :START_ID + :END_ID => relationship file).
#
# Usage:
#   powershell -ExecutionPolicy Bypass -File scripts/loaders/neo4j_load.ps1 -CsvDir <dir>
#   powershell -ExecutionPolicy Bypass -File scripts/loaders/neo4j_load.ps1 -CsvDir <dir> `
#       -Nodes 'Entity,Product' -Rels 'BELONGS_TO,HAS_GENRE'
#
param(
    [Parameter(Mandatory = $true)][string]$CsvDir,
    [string]$Container = 'datatrust-neo4j',
    [string]$Volume = 'datatrust_neo4jdata',
    [string]$Image = 'neo4j:5.26-community',
    [string]$Password = 'datatrust123',
    [string]$Nodes = '',
    [string]$Rels = '',
    [string]$IdType = 'string'
)

$ErrorActionPreference = 'Stop'
if (-not (Test-Path -LiteralPath $CsvDir -PathType Container)) { throw "CSV directory not found: $CsvDir" }
$csvRoot = (Resolve-Path -LiteralPath $CsvDir).Path

function Split-List([string]$text) {
    if (-not $text) { return @() }
    return @($text -split ',' | ForEach-Object { $_.Trim() } | Where-Object { $_ })
}

function Get-Header([string]$path) {
    return [IO.File]::ReadLines($path) | Select-Object -First 1
}

$nodeList = Split-List $Nodes
$relList = Split-List $Rels
if ($nodeList.Count -eq 0 -and $relList.Count -eq 0) {
    foreach ($file in (Get-ChildItem -LiteralPath $csvRoot -File -Filter '*.csv' | Sort-Object Name)) {
        $header = Get-Header $file.FullName
        if ($header -match ':START_ID' -and $header -match ':END_ID') {
            $relList += $file.BaseName
        } elseif ($header -match ':ID') {
            $nodeList += $file.BaseName
        }
    }
}
if ($nodeList.Count -eq 0 -and $relList.Count -eq 0) { throw "No CSV files found in $csvRoot" }
foreach ($name in ($nodeList + $relList)) {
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
    "--id-type=$IdType",
    '--multiline-fields=true',
    '--legacy-style-quoting=false',
    '--bad-tolerance=0',
    '--threads=4',
    '--max-off-heap-memory=512m',
    '--overwrite-destination=true',
    '--report-file=/tmp/import.report'
)
foreach ($label in $nodeList) { $argsList += "--nodes=$label=/sample/$label.csv" }
foreach ($rel in $relList) {
    $header = Get-Header (Join-Path $csvRoot ($rel + '.csv'))
    if ($header -match ':TYPE') {
        # The file carries its own :TYPE column; do not pass a type name.
        $argsList += "--relationships=/sample/$rel.csv"
    } else {
        $argsList += "--relationships=$rel=/sample/$rel.csv"
    }
}

Write-Host "[2/3] Importing graph into volume $Volume ($($nodeList.Count) node files, $($relList.Count) relationship files) ..."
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
Write-Host "Done. Graph loaded ($($nodeList.Count) node files, $($relList.Count) relationship files)."
exit 0
