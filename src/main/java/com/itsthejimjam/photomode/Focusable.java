package com.itsthejimjam.photomode;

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

	/** Where to focus for it now (world), or null when it is gone. */
	static double[] placeOf(Object o) {
		if (o instanceof Takes.Track t) {
			return Takes.eyes(t);
		}
		if (o instanceof Entity e) {
			var self = Minecraft.getInstance().player;
			if (e != self && self != null && e.getUUID().equals(self.getUUID())) {
				e = self;   // you, after a respawn
			}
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
			if (!(e instanceof LivingEntity) || Takes.hides(e)) {
				continue;
			}
			var o = e.getBoundingBox().clip(from, to);
			if (o.isPresent() && Math.abs(o.get().distanceTo(from) - hit[3]) < 1e-3) {
				return Takes.standIn(e) ? Takes.of(e) : e.getId() > 0 ? e : null;
			}
		}
		return null;
	}

	/** Test hook: the first character of that name, in the take shown or live. */
	static Object testNamed(String name) {
		if (Takes.shown()) {
			for (Takes.Track t : Takes.living()) {
				if (nameOf(t).equals(name)) {
					return t;
				}
			}
			return null;
		}
		for (Entity e : Minecraft.getInstance().level.entitiesForRendering()) {
			if (e instanceof LivingEntity && nameOf(e).equals(name)) {
				return e;
			}
		}
		return null;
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
