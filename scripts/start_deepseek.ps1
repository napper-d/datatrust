# Windows local launcher. The API key never appears in the Java command line.
param(
    [string]$Model = 'deepseek-flash',
    [string]$Jar = (Join-Path $PSScriptRoot '../backend/target/datatrust-backend-0.1.0-SNAPSHOT.jar'),
    [string]$KeyFile = (Join-Path $env:LOCALAPPDATA 'DataTrust-DeepSeek.key')
)

$ErrorActionPreference = 'Stop'
if (-not (Test-Path -LiteralPath $Jar -PathType Leaf)) { throw 'Build the backend JAR first.' }
if (-not (Test-Path -LiteralPath $KeyFile -PathType Leaf)) { throw 'Missing DataTrust-DeepSeek.key. See docs/agent-local.md.' }
$secret = Get-Content -LiteralPath $KeyFile -Raw | ForEach-Object { ConvertTo-SecureString -String $_.Trim() }
if ($secret.Length -eq 0) { throw 'Empty DeepSeek credential.' }

$start = New-Object System.Diagnostics.ProcessStartInfo
$start.FileName = (Get-Command java.exe).Source
$start.WorkingDirectory = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$start.UseShellExecute = $false
$start.Arguments = '-jar "' + (Resolve-Path -LiteralPath $Jar).Path + '" --server.address=127.0.0.1'
$start.EnvironmentVariables['DATATRUST_AGENT_ENDPOINT'] = 'https://api.deepseek.com/chat/completions'
$start.EnvironmentVariables['DATATRUST_AGENT_MODEL'] = $Model
try {
    $start.EnvironmentVariables['DATATRUST_AGENT_KEY'] = [System.Net.NetworkCredential]::new('', $secret).Password.Trim()
    $process = [System.Diagnostics.Process]::Start($start)
} finally {
    $start.EnvironmentVariables.Remove('DATATRUST_AGENT_KEY')
    $secret.Dispose()
}
Write-Host "DataTrust backend PID $($process.Id) with $Model"
$process.WaitForExit()
exit $process.ExitCode
