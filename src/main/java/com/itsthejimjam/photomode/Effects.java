package com.itsthejimjam.photomode;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;

/**
 * Studio > Add Effects (docs/zelda-ui-spec.md 6.6). The Zelda build draws its eight effects in its film shader;
 * here each kind is a spot that gives off the game's own particles (smoke, flame, sparks ...), so they look like
 * Minecraft. Kinds, the most at once (12), starting sizes and the 60 % strength are the spec's; which particle
 * stands for which kind and how many a tick are this mod's choice (ESTIMATE). PATTERN and TINT are left out:
 * the game's particles have neither. Particles only come while time runs.
 */
public final class Effects {
	private Effects() {
	}

	public static final int MAX = 12;
	private static final String[] KINDS = {"Smoke", "Explosion", "Sparks", "Fire", "Dust Cloud", "Embers", "Magic Glow",
			"Steam"};
	/** Spec: starting size in metres per kind. */
	private static final float[] START_SIZE = {2.0f, 2.5f, 1.0f, 0.6f, 3.0f, 1.2f, 0.5f, 1.0f};

	static final class Fx {
		int kind;
		double x, y, z;
		float strength = 60.0f;
		float size = 1.0f;
	}

	private static final List<Fx> LIST = new ArrayList<>();
	private static final Random RNG = new Random();
	private static int editing = -1;

	public static int count() {
		return LIST.size();
	}

	static void clear() {
		LIST.clear();
		editing = -1;
	}

	private static ParticleOptions particle(int kind) {
		return switch (kind) {
			case 0 -> ParticleTypes.CAMPFIRE_COSY_SMOKE;
			case 1 -> ParticleTypes.EXPLOSION;
			case 2 -> ParticleTypes.ELECTRIC_SPARK;
			case 3 -> ParticleTypes.FLAME;
			case 4 -> ParticleTypes.POOF;
			case 5 -> ParticleTypes.LAVA;
			case 6 -> ParticleTypes.END_ROD;
			default -> ParticleTypes.CLOUD;
		};
	}

	public static boolean add(int kind) {
		if (LIST.size() >= MAX) {
			Toast.show("12 effects is the most");
			return false;
		}
		Fx f = new Fx();
		f.kind = kind;
		f.size = START_SIZE[kind];
		toFocus(f);
		LIST.add(f);
		editing = LIST.size() - 1;
		return true;
	}

	private static void toFocus(Fx f) {
		double[] s = Studio.focusPoint();
		f.x = s[0];
		f.y = s[1];
		f.z = s[2];
	}

	private static String developed = "";

	private static String sig() {
		List<String> s = new ArrayList<>();
		write(s);
		return String.join(";", s);
	}

	/**
	 * Every client tick while photo mode is up. With time running each effect gives off particles. With time
	 * frozen the game moves no particles at all, so a new or changed effect is "developed" in one go: the
	 * particles are cleared and three seconds of them are run, then they stand still like everything else.
	 */
	static void tick(Minecraft mc) {
		if (mc.level == null || mc.isPaused()) {
			return;
		}
		if (FreeCam.worldFrozen()) {
			String now = sig();
			if (!now.equals(developed)) {
				developed = now;
				mc.particleEngine.clearParticles();
				for (int i = 0; i < 60 && !LIST.isEmpty(); i++) {
					emit(mc);
					mc.particleEngine.tick();
				}
			}
			return;
		}
		developed = sig();
		emit(mc);
	}

	private static void emit(Minecraft mc) {
		for (Fx f : LIST) {
			// ESTIMATE: at 100 % four particles a tick (an explosion puff is big: a fifth of that)
			float rate = f.strength / 100.0f * (f.kind == 1 ? 0.8f : 4.0f);
			int n = (int) rate + (RNG.nextFloat() < rate - (int) rate ? 1 : 0);
			double r = f.size * 0.5;
			for (int i = 0; i < n; i++) {
				double px = f.x + (RNG.nextDouble() * 2 - 1) * r;
				double pz = f.z + (RNG.nextDouble() * 2 - 1) * r;
				double py = f.y + RNG.nextDouble() * r * 0.5;
				double up = f.kind == 0 || f.kind == 7 ? 0.05 : (f.kind == 3 || f.kind == 6 ? 0.02 : 0.0);
				double spread = f.kind == 2 || f.kind == 4 ? 0.08 : 0.01;
				mc.level.addParticle(particle(f.kind), true, true, px, py, pz, (RNG.nextDouble() * 2 - 1) * spread, up,
						(RNG.nextDouble() * 2 - 1) * spread);
			}
		}
	}

	private static String sizeText(float m) {
		return m < 1.0f ? String.format(Locale.ROOT, "%.0f cm", m * 100.0f) : String.format(Locale.ROOT, "%.1f m", m);
	}

	static void rows(List<SideWindow.Row> r) {
		if (editing >= LIST.size()) {
			editing = -1;
		}
		if (editing >= 0) {
			Fx f = LIST.get(editing);
			r.add(SideWindow.button("Effects List", "Back", () -> editing = -1));
			r.add(SideWindow.choice("KIND", KINDS[f.kind], d -> f.kind = Math.floorMod(f.kind + d, KINDS.length))
					.options(KINDS, f.kind, i -> f.kind = i));
			r.add(SideWindow.slider(SideWindow.SLIDER, "STRENGTH", SideWindow.fmt("%.0f%%", f.strength), f.strength / 100.0f,
					0.6f, t -> f.strength = t * 100.0f));
			// spec: 0.05 .. 30 m on a log scale, reset 1.0 m
			double lo = Math.log(0.05), hi = Math.log(30.0);
			r.add(SideWindow.slider(SideWindow.SLIDER, "SIZE", sizeText(f.size), (float) ((Math.log(f.size) - lo) / (hi - lo)),
					(float) ((0.0 - lo) / (hi - lo)), t -> f.size = (float) Math.exp(lo + (hi - lo) * t)));
			r.add(SideWindow.button("Move Effect", "To Focus", () -> toFocus(f)));
			r.add(SideWindow.button("Copy Effect", "Duplicate", () -> {
				if (LIST.size() < MAX) {
					Fx c = new Fx();
					c.kind = f.kind;
					c.x = f.x + 0.5;
					c.y = f.y;
					c.z = f.z;
					c.strength = f.strength;
					c.size = f.size;
					LIST.add(c);
					editing = LIST.size() - 1;
				}
			}));
			int idx = editing;
			r.add(SideWindow.button("Remove Effect", "Remove", () -> {
				LIST.remove(idx);
				editing = -1;
			}));
			return;
		}
		for (int i = 0; i < LIST.size(); i++) {
			int idx = i;
			r.add(SideWindow.button((i + 1) + ": " + KINDS[LIST.get(i).kind], "Edit", () -> editing = idx)
					.second("Remove", () -> LIST.remove(idx)));
		}
		if (!LIST.isEmpty()) {
			r.add(SideWindow.button("Clear All Effects", "Clear", Effects::clear));
		}
		boolean full = LIST.size() >= MAX;
		for (int k = 0; k < KINDS.length; k++) {
			int kind = k;
			r.add(SideWindow.button(KINDS[k], "+ Add", () -> add(kind)).enabled(!full));
		}
	}

	// ------------------------------------------------------------------ saved scenes

	static void write(List<String> out) {
		for (Fx f : LIST) {
			out.add(String.format(Locale.ROOT, "fx %d %.4f %.4f %.4f %.2f %.3f", f.kind, f.x, f.y, f.z, f.strength, f.size));
		}
	}

	static void read(String[] t) {
		if (LIST.size() >= MAX || t.length < 7) {
			return;
		}
		Fx f = new Fx();
		f.kind = Mth.clamp(Integer.parseInt(t[1]), 0, KINDS.length - 1);
		f.x = Double.parseDouble(t[2]);
		f.y = Double.parseDouble(t[3]);
		f.z = Double.parseDouble(t[4]);
		f.strength = Float.parseFloat(t[5]);
		f.size = Float.parseFloat(t[6]);
		LIST.add(f);
	}
}
