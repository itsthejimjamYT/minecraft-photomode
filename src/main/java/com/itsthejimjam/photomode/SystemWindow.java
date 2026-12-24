package com.itsthejimjam.photomode;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.client.Minecraft;

/**
 * Windows' own file and folder windows, in a program of their own. Inside the game they run other programs' Explorer add-ons there
 * too, and one of them took the whole game down (2026-12-17, fault in SHELL32.dll): outside, the worst is that nothing is picked.
 * macOS and Linux do it so anyway (tinyfd starts osascript / zenity).
 */
final class SystemWindow {
	static final boolean HERE = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
	private static volatile boolean open;

	/** ~ stands for a double quote (they do not survive a Windows command line). */
	private static final String FOLDER = """
			$ErrorActionPreference = 'Stop'
			[Console]::OutputEncoding = New-Object System.Text.UTF8Encoding $false
			Add-Type -AssemblyName System.Windows.Forms
			Add-Type -TypeDefinition ('
			using System; using System.Runtime.InteropServices;
			public static class PmFolder {
			[ComImport, Guid(~DC1C5A9C-E88A-4DDE-A5A1-60F82A20AEF7~)] class Dialog { }
			[ComImport, Guid(~43826D1E-E718-42EE-BC55-A1E261C37BFE~), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)] interface Item {
			void BindToHandler(); void GetParent(); void GetDisplayName(uint kind, [MarshalAs(UnmanagedType.LPWStr)] out string name); }
			[ComImport, Guid(~42F85136-DB7E-439C-85F1-E4075D135FC8~), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)] interface FileDialog {
			[PreserveSig] int Show(IntPtr owner); void SetFileTypes(); void SetFileTypeIndex(); void GetFileTypeIndex(); void Advise(); void Unadvise();
			void SetOptions(uint o); void GetOptions(out uint o); void SetDefaultFolder(Item i); void SetFolder(Item i); void GetFolder(out Item i);
			void GetCurrentSelection(); void SetFileName(); void GetFileName(); void SetTitle([MarshalAs(UnmanagedType.LPWStr)] string t);
			void SetOkButtonLabel(); void SetFileNameLabel(); void GetResult(out Item i); }
			[DllImport(~shell32.dll~, CharSet = CharSet.Unicode, PreserveSig = false)] static extern void SHCreateItemFromParsingName(string path, IntPtr none, ref Guid id, [MarshalAs(UnmanagedType.Interface)] out Item item);
			public static string Pick(IntPtr owner, string start, string title) {
			FileDialog d = (FileDialog) new Dialog(); uint o; d.GetOptions(out o); d.SetOptions(o | 0x20 | 0x40); d.SetTitle(title);
			try { Guid id = typeof(Item).GUID; Item at; SHCreateItemFromParsingName(start, IntPtr.Zero, ref id, out at); d.SetFolder(at); } catch (Exception) { }
			int r = d.Show(owner); if (r == unchecked((int) 0x800704C7)) return ~~; if (r != 0) Marshal.ThrowExceptionForHR(r);
			Item got; d.GetResult(out got); string path; got.GetDisplayName(0x80058000, out path); return path; } }
			'.Replace('~', [string][char]34))
			$top = New-Object System.Windows.Forms.Form
			$top.TopMost = $true; $top.ShowInTaskbar = $false; $top.FormBorderStyle = 'None'; $top.Opacity = 0; $top.StartPosition = 'CenterScreen'
			$top.Size = New-Object System.Drawing.Size 1, 1
			$top.Show(); $top.Activate()
			[Console]::Write([PmFolder]::Pick($top.Handle, $env:PM_FOLDER, $env:PM_TITLE))
			""";

	private static final String FILE = """
			$ErrorActionPreference = 'Stop'
			[Console]::OutputEncoding = New-Object System.Text.UTF8Encoding $false
			Add-Type -AssemblyName System.Windows.Forms
			[System.Windows.Forms.Application]::EnableVisualStyles()
			$top = New-Object System.Windows.Forms.Form
			$top.TopMost = $true; $top.ShowInTaskbar = $false; $top.FormBorderStyle = 'None'; $top.Opacity = 0; $top.StartPosition = 'CenterScreen'
			$top.Size = New-Object System.Drawing.Size 1, 1
			$d = New-Object ('System.Windows.Forms.' + $env:PM_KIND + 'FileDialog')
			$d.Title = $env:PM_TITLE; $d.Filter = $env:PM_FILTER; $d.InitialDirectory = $env:PM_FOLDER; $d.FileName = $env:PM_NAME
			$top.Show(); $top.Activate()
			if ($d.ShowDialog($top) -eq 'OK') { [Console]::Write($d.FileName) }
			""";

	private SystemWindow() {
	}

	/** start: the folder to begin in, or for save the file offered. otherwise: when no window came. All on the game's thread. */
	static void file(boolean save, String title, String label, File start, Consumer<File> got, Runnable otherwise, String... ends) {
		File at = start.getAbsoluteFile().toPath().normalize().toFile();
		String what = label.replaceAll(" *\\(.*\\)$", "");   // the window adds the endings itself
		String all = "*." + String.join(";*.", ends);
		show(FILE, Map.of("PM_KIND", save ? "Save" : "Open", "PM_TITLE", title, "PM_NAME", save ? at.getName() : "",
				"PM_FOLDER", (save ? at.getParentFile() : at).getPath(), "PM_FILTER", what + " (" + all + ")|" + all), got, otherwise);
	}

	static void folder(String title, File start, Consumer<File> got, Runnable otherwise) {
		File at = start.getAbsoluteFile().toPath().normalize().toFile();
		at.mkdirs();
		show(FOLDER, Map.of("PM_FOLDER", at.getPath(), "PM_TITLE", title), got, otherwise);
	}

	private static void show(String script, Map<String, String> told, Consumer<File> got, Runnable otherwise) {
		if (open) {
			return;
		}
		open = true;
		Toast.show("Pick it in the window that opens");
		Thread t = new Thread(() -> {
			String path = null;   // "" = closed without picking
			try {
				path = run(script, told);
			} catch (IOException | RuntimeException e) {
				Photomode.LOGGER.warn("[Photomode] the system's file window did not open", e);
			} catch (InterruptedException e) {
				path = "";
			}
			String answer = path;
			Minecraft.getInstance().execute(() -> {
				open = false;
				if (answer == null) {
					otherwise.run();
				} else if (!answer.isEmpty()) {
					got.accept(new File(answer));
				}
			});
		}, "Photomode file window");
		t.setDaemon(true);
		t.start();
	}

	private static String run(String script, Map<String, String> told) throws IOException, InterruptedException {
		ProcessBuilder b = new ProcessBuilder("powershell.exe", "-NoLogo", "-NoProfile", "-NonInteractive", "-STA", "-Command",
				script.replace("\r", "")).redirectError(ProcessBuilder.Redirect.DISCARD);
		b.environment().putAll(told);
		Process p = b.start();
		p.getOutputStream().close();
		String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
		int code = p.waitFor();
		if (code != 0) {
			throw new IOException("exit code " + code);
		}
		return out;
	}
}
