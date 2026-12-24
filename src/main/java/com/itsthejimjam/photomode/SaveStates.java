package com.itsthejimjam.photomode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import net.minecraft.client.Minecraft;

/**
 * The Save Scene tab (the Zelda build's Save State tab, docs/zelda-ui-spec.md 3.6 / 6.11, split in two as James
 * asked on 2026-12-13): a saved SCENE holds the lights, the Studio's characters / items / poses, the backdrop and
 * the effects; a saved CAMERA PLACEMENT holds where the camera is, where it looks, its roll, the lens, the frame
 * shape and the focus point. So a composition can be kept, the scene changed, and the composition gone back to.
 * Both are kept as plain text under {@code photomode/states}, one record after another, and each record
 * belongs to the world (and dimension) it was saved in: only those are listed there.
 */
public final class SaveStates {
	private SaveStates() {
	}

	private static final class Rec {
		String name;
		String world;
		final List<String> lines = new ArrayList<>();
	}

	private static final class Store {
		final String file;
		final String word;       // the first word of a record
		final String auto;       // "Scene" -> "Scene 1"
		final List<Rec> all = new ArrayList<>();
		boolean loaded;
		int picked;

		Store(String file, String word, String auto) {
			this.file = file;
			this.word = word;
			this.auto = auto;
		}

		Path path() {
			return Poses.dir().resolve(file);
		}

		void load() {
			if (loaded) {
				return;
			}
			loaded = true;
			try {
				if (!Files.exists(path())) {
					return;
				}
				Rec cur = null;
				for (String line : SafeFiles.read(path()).split("\\R")) {
					String t = line.trim();
					if (t.startsWith(word + " ")) {
						cur = new Rec();
						cur.name = t.substring(word.length() + 1).trim();
						all.add(cur);
					} else if (cur != null && t.startsWith("world ")) {
						cur.world = t.substring(6);
					} else if (cur != null && !t.isEmpty()) {
						cur.lines.add(t);
					}
				}
			} catch (IOException | RuntimeException e) {
				Photomode.LOGGER.warn("[Photomode] {} not read: {}", file, e.toString());
				SafeFiles.keepBad(path());
			}
		}

		void save() {
			List<String> out = new ArrayList<>();
			for (Rec r : all) {
				out.add(word + " " + r.name);
				out.add("world " + r.world);
				out.addAll(r.lines);
			}
			try {
				SafeFiles.write(path(), out);
			} catch (IOException e) {
				Photomode.LOGGER.warn("[Photomode] {} not saved: {}", file, e.toString());
				Toast.show("Could not write " + file);
			}
		}

		/** The records of the world the player is in. */
		List<Rec> here() {
			load();
			List<Rec> h = new ArrayList<>();
			for (Rec r : all) {
				if (isHere(r.world)) {
					h.add(r);
				}
			}
			picked = Mc.clamp(picked, 0, Math.max(0, h.size() - 1));
			return h;
		}

		Rec add() {
			load();
			int n = 1;
			String w = world();
			while (true) {
				String name = auto + " " + n;
				boolean taken = false;
				for (Rec r : all) {
					taken |= isHere(r.world) && r.name.equals(name);
				}
				if (!taken) {
					break;
				}
				n++;
			}
			Rec r = new Rec();
			r.name = auto + " " + n;
			r.world = w;
			all.add(r);
			picked = here().size() - 1;
			return r;
		}

		Rec sel() {
			List<Rec> h = here();
			return h.isEmpty() ? null : h.get(picked);
		}

		String[] names() {
			List<Rec> h = here();
			if (h.isEmpty()) {
				return new String[] {"none"};
			}
			String[] n = new String[h.size()];
			for (int i = 0; i < n.length; i++) {
				n[i] = h.get(i).name;
			}
			return n;
		}

		void delete() {
			Rec r = sel();
			if (r == null) {
				return;
			}
			all.remove(r);
			save();
			Toast.show(r.name + " deleted");
		}
	}

	private static final Store SCENES = new Store("scenes.txt", "scene", "Scene");
	private static final Store CAMERAS = new Store("cameras.txt", "camera", "Camera");

	/** Was this written in the world the player is in? Up to 1.0.2 a save went by its shown name, not its folder. */
	static boolean isHere(String w) {
		return w.equals(world()) || w.equals(world(false));
	}

	/** The save (its folder: two worlds can have one name) or server, and the dimension in it. */
	static String world() {
		return world(true);
	}

	private static String world(boolean folder) {
		Minecraft mc = Minecraft.getInstance();
		String w = mc.hasSingleplayerServer() && mc.getSingleplayerServer() != null
				? folder ? "folder:" + mc.getSingleplayerServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
						.toAbsolutePath().normalize().getFileName()
				: "save:" + mc.getSingleplayerServer().getWorldData().getLevelName()
				: mc.getCurrentServer() != null ? "server:" + mc.getCurrentServer().ip : "?";
		return w + " | " + (mc.level == null ? "?" : McWorld.dimension(mc.level).toString());
	}

	// ------------------------------------------------------------------ scenes

	public static int sceneCount() {
		return SCENES.here().size();
	}

	public static String[] sceneNames() {
		return SCENES.names();
	}

	public static int scenePicked() {
		SCENES.here();
		return SCENES.picked;
	}

	public static void pickScene(int i) {
		SCENES.picked = Math.floorMod(i, Math.max(1, SCENES.here().size()));
	}

	public static void saveScene() {
		Rec r = SCENES.add();
		Lights.write(r.lines);
		Studio.writeScene(r.lines);
		TimeWeather.write(r.lines);
		Timeline.write(r.lines);
		SCENES.save();
		Toast.show(r.name + " saved");
	}

	public static void loadScene() {
		load(SCENES.sel(), "No saved scene yet: Save Scene first");
	}

	/** Studio's Scene Backup > Load Last. */
	public static void loadLastScene() {
		List<Rec> h = SCENES.here();
		load(h.isEmpty() ? null : h.get(h.size() - 1), "No saved scene yet — click Save first");
	}

	private static void load(Rec r, String none) {
		if (r == null) {
			Toast.show(none);
			return;
		}
		Lights.read(r.lines);
		Studio.readScene(r.lines);
		TimeWeather.read(r.lines);
		Timeline.read(r.lines);
		Toast.show(r.name + " loaded");
	}

	public static void deleteScene() {
		SCENES.delete();
	}

	// ------------------------------------------------------------------ camera placements

	public static int cameraCount() {
		return CAMERAS.here().size();
	}

	public static String[] cameraNames() {
		return CAMERAS.names();
	}

	public static int cameraPicked() {
		CAMERAS.here();
		return CAMERAS.picked;
	}

	public static void pickCamera(int i) {
		CAMERAS.picked = Math.floorMod(i, Math.max(1, CAMERAS.here().size()));
	}

	public static void saveCamera() {
		View.update();
		if (!View.ok) {
			Toast.show("The camera's place is not known yet");
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		var cam = Mc.camera();
		boolean fl = FreeCam.floating();
		Rec r = CAMERAS.add();
		r.lines.add(String.format(Locale.ROOT, "pose %.4f %.4f %.4f %.3f %.3f %.3f", fl ? FreeCam.x() : McWorld.camPos(cam).x,
				fl ? FreeCam.y() : McWorld.camPos(cam).y, fl ? FreeCam.z() : McWorld.camPos(cam).z, fl ? FreeCam.yaw() : McWorld.camYaw(cam),
				fl ? FreeCam.pitch() : McWorld.camPitch(cam), fl ? FreeCam.roll() : 0.0f));
		r.lines.add("lens " + FilterSession.focalIndex() + " " + Framing.getAspectIndex());
		r.lines.add(String.format(Locale.ROOT, "focus %.4f %.4f", FilterSession.getFocusU(), FilterSession.getFocusV()));
		r.lines.add(String.format(Locale.ROOT, "tiltshift %.1f %.0f %.1f %.1f", Lens.tiltDeg(), Lens.dirDeg(), Lens.shiftXMm(),
				Lens.shiftYMm()));
		CAMERAS.save();
		Toast.show(r.name + " saved");
	}

	public static void loadCamera() {
		Rec r = CAMERAS.sel();
		if (r == null) {
			Toast.show("No camera placement yet: Save Camera Placement first");
			return;
		}
		Lens.reset();   // a placement saved before the tilt-shift lens had a straight one
		for (String line : r.lines) {
			String[] f = line.split(" +");
			try {
				switch (f[0]) {
					case "pose" -> FreeCam.goTo(Double.parseDouble(f[1]), Double.parseDouble(f[2]), Double.parseDouble(f[3]),
							Float.parseFloat(f[4]), Float.parseFloat(f[5]), Float.parseFloat(f[6]));
					case "lens" -> {
						FilterSession.setFocalIndex(Integer.parseInt(f[1]));
						Framing.setAspectIndex(Integer.parseInt(f[2]));
					}
					case "focus" -> FilterSession.setFocus(Float.parseFloat(f[1]), Float.parseFloat(f[2]));
					case "tiltshift" -> Lens.set(Float.parseFloat(f[1]), Float.parseFloat(f[2]), Float.parseFloat(f[3]),
							Float.parseFloat(f[4]));
					default -> {
					}
				}
			} catch (RuntimeException e) {
				Photomode.LOGGER.warn("[Photomode] camera placement: line not read: {}", line);
			}
		}
		Toast.show(r.name + " loaded");
	}

	public static void deleteCamera() {
		CAMERAS.delete();
	}
}
