param(
    [Parameter(Mandatory = $true)][ValidateSet('Directory', 'File')][string]$Mode,
    [string]$Title = '',
    [string]$InitialDir = '',
    [string]$Filter = '',
    [Parameter(Mandatory = $true)][string]$OutFile
)

# Native Windows dialog helper for DataTrust.
# Writes "SELECTED\n<path>" or "CANCELLED" to OutFile as UTF-8, so the backend never
# depends on console code pages for non-ASCII paths.

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Windows.Forms
Add-Type -AssemblyName System.Drawing

$owner = New-Object System.Windows.Forms.Form
$owner.TopMost = $true
$owner.StartPosition = 'CenterScreen'
$owner.FormBorderStyle = 'None'
$owner.ShowInTaskbar = $false
$owner.Size = New-Object System.Drawing.Size(1, 1)
$owner.Opacity = 0

$result = 'CANCELLED'
try {
    $owner.Show()
    $owner.Activate()
    if ($Mode -eq 'Directory') {
        $dialog = New-Object System.Windows.Forms.FolderBrowserDialog
        if ($Title) { $dialog.Description = $Title }
        $dialog.ShowNewFolderButton = $true
        if ($InitialDir -and (Test-Path -LiteralPath $InitialDir -PathType Container)) { $dialog.SelectedPath = $InitialDir }
        if ($dialog.ShowDialog($owner) -eq [System.Windows.Forms.DialogResult]::OK) {
            $result = "SELECTED`n" + $dialog.SelectedPath
        }
    } else {
        $dialog = New-Object System.Windows.Forms.OpenFileDialog
        if ($Title) { $dialog.Title = $Title }
        if ($InitialDir -and (Test-Path -LiteralPath $InitialDir -PathType Container)) { $dialog.InitialDirectory = $InitialDir }
        if ($Filter) { $dialog.Filter = $Filter } else { $dialog.Filter = 'All files (*.*)|*.*' }
        $dialog.CheckFileExists = $true
        if ($dialog.ShowDialog($owner) -eq [System.Windows.Forms.DialogResult]::OK) {
            $result = "SELECTED`n" + $dialog.FileName
        }
    }
} finally {
    $owner.Close()
    [IO.File]::WriteAllText($OutFile, $result, [Text.UTF8Encoding]::new($false))
}
