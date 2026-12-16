package com.itsthejimjam.photomode;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Anything focus can stay on: a Studio character or item, a live creature or player of the game, or a character of the
 * gameplay take shown. Focus Follows Target and the Replay timeline's focus keys hold it as a plain Object.
 */
final class Focusable {
	private Focusable() {
	}

	record Choice(String label, Object actor, String name) {
	}

	/** How far the "Focus on" list looks, in blocks, and how many it names (this mod's own limits). */
	private static final double REACH = 64.0;
	private static final int MOST = 14;

	/** Where to focus for it now (world), or null when it is gone. */
	static double[] placeOf(Object o) {
		if (o instanceof Takes.Track t) {
			return Takes.eyes(t);
		}
		if (o instanceof Entity e) {
			if (e.isRemoved() || Takes.hides(e) || e.level() != Minecraft.getInstance().level) {
				return null;
			}
			Vec3 p = e.getEyePosition(Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(
					!e.level().tickRateManager().isEntityFrozen(e)));
			return new double[] {p.x, p.y, p.z};
		}
		return o == null ? null : Studio.centreOf(o);
	}

	static String nameOf(Object o) {
		return o instanceof Takes.Track t ? t.name() : o instanceof Entity e ? e.getName().getString() : Studio.nameOf(o);
	}

	/** Your own character's head as it stands in the picture: in the take shown, moved by the Studio, or live. */
	static double[] ownHead() {
		Takes.Track t = Takes.self();
		if (t != null) {
			return Takes.eyes(t);
		}
		double[] s = Studio.ownHead();
		var p = Minecraft.getInstance().player;
		return s != null ? s : p == null ? null : new double[] {p.getX(), p.getEyeY(), p.getZ()};
	}

	/** What the + mark is on: a Studio character, a live creature or one of the take; null = none of them. */
	static Object atMark() {
		Object a = Studio.actorAtFocus();   // also updates View
		Minecraft mc = Minecraft.getInstance();
		if (a != null || !View.ok || mc.level == null) {
			return a;
		}
		float sx = FilterSession.getFocusU() * Ui.w(), sy = (1.0f - FilterSession.getFocusV()) * Ui.h();
		double[] hit = View.hit(sx, sy, 250.0);
		if (hit == null) {
			return null;
		}
		double[] d = View.ray(sx, sy);
		double len = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
		Vec3 from = new Vec3(View.px, View.py, View.pz);
		Vec3 to = from.add(d[0] / len * 250.0, d[1] / len * 250.0, d[2] / len * 250.0);
		for (Entity e : mc.level.entitiesForRendering()) {
			if (!(e instanceof LivingEntity) || Takes.hides(e) || e == mc.player) {
				continue;
			}
			var o = e.getBoundingBox().clip(from, to);
			if (o.isPresent() && Math.abs(o.get().distanceTo(from) - hit[3]) < 1e-3) {
				return Takes.standIn(e) ? Takes.of(e) : e.getId() > 0 ? e : null;
			}
		}
		return null;
	}

	/** The characters the "Focus on" list names besides the point and you: the Studio's first, then the nearest. */
	static List<Choice> choices() {
		Minecraft mc = Minecraft.getInstance();
		List<Choice> out = new ArrayList<>();
		for (int i = 0; i < Studio.count() && out.size() < MOST; i++) {
			Object a = Studio.byIndex(i);
			if (!Studio.isOwn(a)) {
				out.add(new Choice(Studio.nameOf(a) + " (Studio)", a, Studio.nameOf(a)));
			}
		}
		List<Object> near = new ArrayList<>();
		if (Takes.shown()) {
			for (Takes.Track t : Takes.living()) {
				if (!t.self) {
					near.add(t);
				}
			}
		} else if (mc.level != null) {
			for (Entity e : mc.level.entitiesForRendering()) {
				if (e instanceof LivingEntity && e != mc.player && e.getId() > 0 && !e.isSpectator() && !e.isInvisible()) {
					near.add(e);
				}
			}
		}
		record At(Object o, double d) {
		}
		List<At> l = new ArrayList<>();
		for (Object o : near) {
			double d = distance(placeOf(o));
			if (d <= REACH) {
				l.add(new At(o, d));
			}
		}
		l.sort((a, b) -> Double.compare(a.d(), b.d()));
		for (At a : l) {
			if (out.size() >= MOST) {
				break;
			}
			out.add(new Choice(String.format(Locale.ROOT, "%s (%.0f m)", nameOf(a.o()), a.d()), a.o(), nameOf(a.o())));
		}
		return out;
	}

	private static double distance(double[] p) {
		var cam = Minecraft.getInstance().gameRenderer.mainCamera();
		return p == null || cam == null ? Double.MAX_VALUE : cam.position().distanceTo(new Vec3(p[0], p[1], p[2]));
	}

	// ---- in a timeline's text: a kind and an id

	static String token(Object o) {
		return o instanceof Takes.Track t ? "take:" + t.index : o instanceof Entity e ? "live:" + e.getUUID() : "0";
	}

	static Object byToken(String s) {
		if (s.startsWith("take:")) {
			return Takes.byIndex(Integer.parseInt(s.substring(5)));
		}
		var level = Minecraft.getInstance().level;
		if (s.startsWith("live:") && level != null) {
			UUID id = UUID.fromString(s.substring(5));
			for (Entity e : level.entitiesForRendering()) {
				if (e.getUUID().equals(id)) {
					return e;
				}
			}
		}
		return null;
	}
}
