# Escape hatch example: any PowerShell script (keep ASCII or save with UTF-8 BOM).
param([string]$DataDir = $env:DATA_DIR)
Write-Host "custom bootstrap step; DATA_DIR=$DataDir"
