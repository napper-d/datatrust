param(
    [Parameter(Mandatory = $true)][ValidateSet('Directory', 'File')][string]$Mode,
    [string]$Title = '',
    [string]$InitialDir = '',
    [string]$Filter = '',
    [Parameter(Mandatory = $true)][string]$OutFile
)

# Native Windows dialog helper for DataTrust.
# Directory mode uses the modern Explorer-style IFileOpenDialog (FOS_PICKFOLDERS);
# File mode uses WinForms OpenFileDialog. The result is written to OutFile as UTF-8:
# "SELECTED\n<path>" or "CANCELLED", so the backend never depends on console code pages.
#
# Windows PowerShell 5.1 is DPI-unaware: on scaled displays (125% / 150% / 200%) Windows
# would bitmap-stretch the dialog and make it blurry. Declaring per-monitor-v2 DPI
# awareness before any window is created keeps the dialog crisp.

$ErrorActionPreference = 'Stop'

$folderPickerSource = @'
using System;
using System.Runtime.InteropServices;

namespace DataTrustNative
{
    public static class DpiAwareness
    {
        [DllImport("user32.dll", SetLastError = true)]
        private static extern bool SetProcessDpiAwarenessContext(IntPtr value);

        [DllImport("shcore.dll")]
        private static extern int SetProcessDpiAwareness(int value);

        [DllImport("user32.dll", SetLastError = true)]
        private static extern bool SetProcessDPIAware();

        public static string Enable()
        {
            // DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2 = -4 (Windows 10 1703+)
            try
            {
                if (SetProcessDpiAwarenessContext(new IntPtr(-4))) return "per-monitor-v2";
            }
            catch (EntryPointNotFoundException) { }
            catch (DllNotFoundException) { }
            try
            {
                if (SetProcessDpiAwareness(2) == 0) return "per-monitor"; // PROCESS_PER_MONITOR_DPI_AWARE
            }
            catch (EntryPointNotFoundException) { }
            catch (DllNotFoundException) { }
            try
            {
                if (SetProcessDPIAware()) return "system";
            }
            catch (EntryPointNotFoundException) { }
            catch (DllNotFoundException) { }
            return "none";
        }
    }

    [ComImport]
    [Guid("DC1C5A9C-E88A-4dde-A5A1-60F82A20AEF7")]
    internal class FileOpenDialog
    {
    }

    [ComImport]
    [Guid("43826D1E-E718-42EE-BC55-A1E261C37BFE")]
    [InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    internal interface IShellItem
    {
        void BindToHandler(IntPtr pbc, ref Guid bhid, ref Guid riid, out IntPtr ppv);
        void GetParent(out IShellItem ppsi);
        void GetDisplayName(uint sigdnName, [MarshalAs(UnmanagedType.LPWStr)] out string ppszName);
        void GetAttributes(uint sfgaoMask, out uint psfgaoAttribs);
        void Compare(IShellItem psi, uint hint, out int piOrder);
    }

    [ComImport]
    [Guid("d57c7288-d4ad-4768-be02-9d969532d960")]
    [InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    internal interface IFileOpenDialog
    {
        [PreserveSig]
        int Show(IntPtr parent);
        void SetFileTypes(uint cFileTypes, IntPtr rgFilterSpec);
        void SetFileTypeIndex(uint iFileType);
        void GetFileTypeIndex(out uint piFileType);
        void Advise(IntPtr pfde, out uint pdwCookie);
        void Unadvise(uint dwCookie);
        void SetOptions(uint fos);
        void GetOptions(out uint pfos);
        void SetDefaultFolder(IShellItem psi);
        void SetFolder(IShellItem psi);
        void GetFolder(out IShellItem ppsi);
        void GetCurrentSelection(out IShellItem ppsi);
        void SetFileName([MarshalAs(UnmanagedType.LPWStr)] string pszName);
        void GetFileName([MarshalAs(UnmanagedType.LPWStr)] out string pszName);
        void SetTitle([MarshalAs(UnmanagedType.LPWStr)] string pszTitle);
        void SetOkButtonLabel([MarshalAs(UnmanagedType.LPWStr)] string pszText);
        void SetFileNameLabel([MarshalAs(UnmanagedType.LPWStr)] string pszLabel);
        void GetResult(out IShellItem ppsi);
        void AddPlace(IShellItem psi, int alignment);
        void SetDefaultExtension([MarshalAs(UnmanagedType.LPWStr)] string pszDefaultExtension);
        void Close(int hr);
        void SetClientGuid(ref Guid guid);
        void ClearClientData();
        void SetFilter(IntPtr pFilter);
        void GetResults(out IntPtr ppenum);
        void GetSelectedItems(out IntPtr ppsai);
    }

    public static class FolderPicker
    {
        private const uint FOS_NOCHANGEDIR = 0x00000008;
        private const uint FOS_PICKFOLDERS = 0x00000020;
        private const uint FOS_FORCEFILESYSTEM = 0x00000040;
        private const uint FOS_PATHMUSTEXIST = 0x00000800;
        private const uint SIGDN_FILESYSPATH = 0x80058000;

        [DllImport("shell32.dll", CharSet = CharSet.Unicode, PreserveSig = true)]
        private static extern int SHCreateItemFromParsingName(
            string pszPath,
            IntPtr pbc,
            ref Guid riid,
            [MarshalAs(UnmanagedType.Interface)] out IShellItem ppv);

        public static string Pick(string title, string initialDir, IntPtr owner)
        {
            IFileOpenDialog dialog = (IFileOpenDialog)new FileOpenDialog();
            try
            {
                uint options;
                dialog.GetOptions(out options);
                dialog.SetOptions(options | FOS_PICKFOLDERS | FOS_FORCEFILESYSTEM | FOS_PATHMUSTEXIST | FOS_NOCHANGEDIR);
                if (!string.IsNullOrEmpty(title))
                {
                    dialog.SetTitle(title);
                }
                if (!string.IsNullOrEmpty(initialDir))
                {
                    Guid riid = typeof(IShellItem).GUID;
                    IShellItem folder;
                    if (SHCreateItemFromParsingName(initialDir, IntPtr.Zero, ref riid, out folder) == 0 && folder != null)
                    {
                        try
                        {
                            dialog.SetFolder(folder);
                        }
                        finally
                        {
                            Marshal.ReleaseComObject(folder);
                        }
                    }
                }
                int hr = dialog.Show(owner);
                if (hr != 0)
                {
                    return null;
                }
                IShellItem result;
                dialog.GetResult(out result);
                if (result == null)
                {
                    return null;
                }
                try
                {
                    string path;
                    result.GetDisplayName(SIGDN_FILESYSPATH, out path);
                    return path;
                }
                finally
                {
                    Marshal.ReleaseComObject(result);
                }
            }
            finally
            {
                Marshal.ReleaseComObject(dialog);
            }
        }
    }
}
'@

# Declare DPI awareness and compile the interop types before any window exists.
Add-Type -TypeDefinition $folderPickerSource -Language CSharp
[DataTrustNative.DpiAwareness]::Enable() | Out-Null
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
        $selected = [DataTrustNative.FolderPicker]::Pick($Title, $InitialDir, $owner.Handle)
        if ($selected) {
            $result = "SELECTED`n" + $selected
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
