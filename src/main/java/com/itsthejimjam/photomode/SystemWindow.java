package com.itsthejimjam.photomode;

import java.io.File;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.client.Minecraft;

/**
 * Windows' own window for a folder or a file, in a program of its own ({@link FileWindow}, run with the Java and LWJGL the game runs
 * on). Inside the game it runs other programs' Explorer add-ons there too, and one of them took the whole game down (2026-12-17,
 * fault in SHELL32.dll): outside, the worst is that nothing is picked. (1.0.3 opened it with PowerShell.)
 */
public final class SystemWindow {
	static final boolean HERE = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
	private static volatile boolean open;

	private SystemWindow() {
	}

	/** start: the folder to begin in, or for save the file offered. otherwise: when no window came. All on the game's thread. */
	static void file(boolean save, String title, String label, File start, Consumer<File> got, Runnable otherwise, String... ends) {
		File at = start.getAbsoluteFile().toPath().normalize().toFile();
		String what = label.replaceAll(" *\\(.*\\)$", "");   // the window adds the endings itself
		String all = "*." + String.join(";*.", ends);
		show(Map.of("FW_KIND", save ? "save" : "open", "FW_TITLE", title, "FW_NAME", save ? at.getName() : "", "FW_FOLDER",
				(save ? at.getParentFile() : at).getPath(), "FW_LABEL", what + " (" + all + ")", "FW_FILES", all, "FW_END", ends[0]), got, otherwise);
	}

	static void folder(String title, File start, Consumer<File> got, Runnable otherwise) {
		File at = start.getAbsoluteFile().toPath().normalize().toFile();
		at.mkdirs();
		show(Map.of("FW_KIND", "folder", "FW_FOLDER", at.getPath(), "FW_TITLE", title), got, otherwise);
	}

	private static void show(Map<String, String> told, Consumer<File> got, Runnable otherwise) {
		if (open) {
			return;
		}
		open = true;
		Toast.show("Pick it in the window that opens");
		Thread t = new Thread(() -> {
			String path = null;   // "" = closed without picking
			try {
				path = run(told);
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

	/** {@link FileWindow} with the game's Java; only the mod's jar (for that one class) and LWJGL are given to it. */
	private static List<String> command() throws IOException {
		File java = new File(System.getProperty("java.home"), "bin/javaw.exe");
		if (!java.isFile()) {
			throw new IOException("no " + java);
		}
		List<String> c = new ArrayList<>(List.of(java.getPath(), "-Xmx64m", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1"));
		// where the launcher put LWJGL's Windows files, if it did
		for (String p : List.of("java.library.path", "org.lwjgl.librarypath", "org.lwjgl.system.SharedLibraryExtractPath")) {
			String v = System.getProperty(p);
			if (v != null && !v.isEmpty()) {
				c.add("-D" + p + "=" + v);
			}
		}
		List<String> from = new ArrayList<>();
		from.add(place(FileWindow.class));
		for (String s : System.getProperty("java.class.path", "").split(File.pathSeparator)) {
			String n = new File(s).getName();
			if (n.matches("lwjgl-(\\d|natives-windows).*\\.jar")) {
				from.add(new File(s).getAbsolutePath());
			}
		}
		String lwjgl = place(org.lwjgl.system.JNI.class);
		if (!from.contains(lwjgl)) {
			from.add(lwjgl);
		}
		c.add("-cp");
		c.add(String.join(File.pathSeparator, from));
		c.add(FileWindow.class.getName());
		return c;
	}

	/** The jar (or folder) a class came from. Forge and NeoForge write "union:/E:/mods/a.jar%23123!/", the rest "file:/E:/mods/a.jar". */
	private static String place(Class<?> c) throws IOException {
		String s;
		try {
			s = c.getProtectionDomain().getCodeSource().getLocation().toString();
		} catch (RuntimeException e) {
			throw new IOException("no place for " + c, e);
		}
		s = URLDecoder.decode(s.replace("+", "%2B"), StandardCharsets.UTF_8);
		int end = s.lastIndexOf("!/");
		s = (end < 0 ? s : s.substring(0, end)).replaceFirst("^(jar:|union:|file:)+/*", "");
		File f = new File(s);
		if (!f.exists()) {
			f = new File(s.replaceFirst("#\\d+$", ""));
		}
		if (!f.exists()) {
			throw new IOException(c.getSimpleName() + " is not at " + s);
		}
		return f.getAbsolutePath();
	}

	/** The picked path, "" when the window was closed; throws when there was no window. */
	public static String run(Map<String, String> told) throws IOException, InterruptedException {
		ProcessBuilder b = new ProcessBuilder(command()).directory(new File(System.getProperty("java.io.tmpdir")))
				.redirectError(ProcessBuilder.Redirect.DISCARD);
		b.environment().putAll(told);
		Process p = b.start();   // its input stays open: when the game ends, so does the window
		String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
		int code = p.waitFor();
		p.getOutputStream().close();
		if (code != 0) {
			throw new IOException("exit code " + code);
		}
		return out;
	}
}
