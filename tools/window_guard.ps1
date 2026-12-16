# Runs beside a test (tools/bgtest.sh): a test game that shows a window on the screen is ended at once.
# Only java programs started from E:\Claude\Minecraft are looked at, never a game James plays.
param([string]$Flag, [string]$Out)
Add-Type @"
using System;using System.Text;using System.Collections.Generic;using System.Runtime.InteropServices;
public class G{delegate bool P(IntPtr h,IntPtr l);[DllImport("user32.dll")]static extern bool EnumWindows(P p,IntPtr l);
[DllImport("user32.dll")]static extern uint GetWindowThreadProcessId(IntPtr h,out uint p);[DllImport("user32.dll")]static extern bool IsWindowVisible(IntPtr h);
[DllImport("user32.dll",CharSet=CharSet.Unicode)]static extern int GetWindowText(IntPtr h,StringBuilder s,int n);
[StructLayout(LayoutKind.Sequential)]public struct R{public int l,t,r,b;}[DllImport("user32.dll")]static extern bool GetWindowRect(IntPtr h,out R r);
public static Dictionary<uint,string> Seen(){var o=new Dictionary<uint,string>();EnumWindows((h,l)=>{if(IsWindowVisible(h)){uint p;GetWindowThreadProcessId(h,out p);R r;GetWindowRect(h,out r);
if(r.r>-10000&&r.b>-10000&&r.r-r.l>1&&r.b-r.t>1){var s=new StringBuilder(200);GetWindowText(h,s,200);o[p]=s+" at "+r.l+","+r.t+" "+(r.r-r.l)+"x"+(r.b-r.t);}}return true;},IntPtr.Zero);return o;}}
"@
$known = @{}
while (Test-Path $Flag) {
  foreach ($e in [G]::Seen().GetEnumerator()) {
    $id = [int]$e.Key
    if (-not $known.ContainsKey($id)) {
      $c = Get-CimInstance Win32_Process -Filter "ProcessId=$id" -ErrorAction SilentlyContinue
      $known[$id] = [bool]($c -and $c.Name -like 'java*' -and $c.CommandLine -match 'Claude[\\/]+Minecraft')
    }
    if ($known[$id]) {
      Add-Content $Out "VISIBLE WINDOW, game ended: $($e.Value) (process $id)"
      Stop-Process -Id $id -Force -ErrorAction SilentlyContinue; $known.Remove($id)
    }
  }
  Start-Sleep -Milliseconds 300
}
