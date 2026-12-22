#
# One-command pack bootstrap wrapper (PowerShell 5.1 compatible).
#
# Reads packs/<Pack>/bootstrap.yaml through scripts/run_bootstrap.py and runs its
# steps (pg / hive / neo4j / script). Containers are NOT started here; use
# scripts/bootstrap_demo.ps1 for compose up + load, or start compose manually.
#
# Usage (from the DataTrust repository root):
#   powershell -ExecutionPolicy Bypass -File scripts/bootstrap_pack.ps1 `
#       -Pack movie-dw -DataDir 'D:\path\to\amazon-movie-warehouse' `
#       -EtlRepo 'D:\path\to\amazon-movie-warehouse'
#
param(
    [string]$Pack = 'movie-dw',
    [string]$DataDir = '',
    [string]$EtlRepo = '',
    [string]$Steps = '',
    [string[]]$Var = @(),
    [switch]$Force,
    [switch]$DryRun,
    [string]$Python = 'python'
)

$ErrorActionPreference = 'Continue'
$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$runner = Join-Path $repoRoot 'scripts\run_bootstrap.py'
if (-not (Test-Path -LiteralPath $runner -PathType Leaf)) { throw "runner not found: $runner" }

$arguments = @('-X', 'utf8', '-B', $runner, '--pack', $Pack)
if ($DataDir) { $arguments += @('--data-dir', $DataDir) }
if ($EtlRepo) { $arguments += @('--etl-repo', $EtlRepo) }
if ($Steps) { $arguments += @('--steps', $Steps) }
foreach ($item in $Var) { $arguments += @('--var', $item) }
if ($Force) { $arguments += '--force' }
if ($DryRun) { $arguments += '--dry-run' }

& $Python @arguments
exit $LASTEXITCODE
