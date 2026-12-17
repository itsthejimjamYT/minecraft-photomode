package com.itsthejimjam.photomode.test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.Takes;
import com.itsthejimjam.photomode.Timeline;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

import org.lwjgl.glfw.GLFW;

/**
 * PM_LOOK=1 (James 2026-12-16: "will the recording and the gameplay look the same?"): everything the game draws an entity
 * from (its render state: place, angles, limb swing, hurt, age ...) is read live at some moments of a recording and again
 * from the stand-ins at the same moments, for one of every kind of entity; pictures from one camera go beside it.
 */
final class LookSteps {
	private LookSteps() {
	}

	private static final float PART = 0.5f;
	private static final Set<String> NOT = Set.of("player", "fishing_bobber", "ender_dragon", "wither", "lightning_bolt", "leash_knot",
			"painting", "marker", "interaction", "block_display", "item_display", "text_display", "tnt", "end_crystal", "ghast", "giant",
			"evoker_fangs", "area_effect_cloud", "mannequin", "fireball", "wither_skull", "dragon_fireball");
	/** Where the camera is for the pictures: x y z yaw pitch. */
	private static final double[] CAM = {0.5, 213.0, -33.0, 0.0, 28.0};

	/** One moment: the sample shown as "new", and what each recorded thing was drawn from. */
	private record Moment(String name, int sample, Map<Integer, Map<String, Object>> states, boolean picture) {
	}

	private static Map<String, Object> read(Minecraft mc, Entity e) {
		//? if >=1.21.2 {
		Object s = extract(mc, e, PART);
		//?} else
		/*Object s = drawnFrom(e);*/
		Map<String, Object> m = new LinkedHashMap<>();
		for (Class<?> c = s.getClass(); c != Object.class; c = c.getSuperclass()) {
			for (Field f : c.getDeclaredFields()) {
				Class<?> t = f.getType();
				// numbers of the entity itself (ids, and phases the game rolls per entity): never the same, nothing to see
				if (Set.of("id", "entityId", "offsetSeed", "bobOffset", "distanceToCameraSq", "flapTime").contains(f.getName())) {
					continue;
				}
				if (Modifier.isStatic(f.getModifiers()) || !(t.isPrimitive() || t.isEnum() || t == String.class
						|| t == net.minecraft.world.phys.Vec3.class)) {
					continue;
				}
				try {
					f.setAccessible(true);
					m.put(f.getName(), f.get(s));
				} catch (ReflectiveOperationException | RuntimeException ex) {
					m.put(f.getName(), "?");
				}
			}
		}
		Entity v = e.getVehicle();
		Entity h = com.itsthejimjam.photomode.McWorld.leashHolder(e);
		m.put("(lead)", h == null ? "-" : EntityType.getKey(h.getType()).getPath());
		m.put("(rides)", v == null ? "-" : EntityType.getKey(v.getType()).getPath());
		return m;
	}

	//? if >=1.21.2 {
	/** The render state the game makes of an entity to draw it at moment part. */
	static Object extract(Minecraft mc, Entity e, float part) {
		//? if >=1.21.9 {
		return mc.getEntityRenderDispatcher().extractEntity(e, part);
		//?} else {
		/*// 1.21.2 .. 1.21.8 make it while drawing: as TakeDrawMixin does then (the take's moment, the gear read)
		com.itsthejimjam.photomode.Studio.reading(e, true);
		try {
			return ((net.minecraft.client.renderer.entity.EntityRenderer) mc.getEntityRenderDispatcher().getRenderer(e))
					.createRenderState(e, Takes.partial(e, part));
		} finally {
			com.itsthejimjam.photomode.Studio.reading(e, false);
		}
		*///?}
	}
	//?}

	//? if <1.21.2 {
	/*/^* Before 1.21.2 there is no render state: the game draws straight from the entity. What it reads from it (as the
	 *  later render states hold it, same names), at the moment it draws it (a take's own moment, as TakeDrawMixin). ^/
	public static final class Drawn {
		double x, y, z;
		float yRot, xRot, bodyRot, headRot, ageInTicks, eyeHeight, boundingBoxWidth, boundingBoxHeight, scale;
		float walkAnimationPos, walkAnimationSpeed, attackTime, swimAmount;
		int deathTime, hurtTime;
		boolean isInvisible, isDiscrete, isCrouching, displayFireAnimation, isInWater, isBaby, isAutoSpinAttack,
				isFullyFrozen, hasRedOverlay, isSleeping;
		net.minecraft.world.entity.Pose pose;
		net.minecraft.core.Direction bedOrientation;
	}

	private static Drawn drawnFrom(Entity e) {
		float p = Takes.partial(e, PART);
		Drawn d = new Drawn();
		d.x = net.minecraft.util.Mth.lerp(p, e.xOld, e.getX());
		d.y = net.minecraft.util.Mth.lerp(p, e.yOld, e.getY());
		d.z = net.minecraft.util.Mth.lerp(p, e.zOld, e.getZ());
		d.yRot = net.minecraft.util.Mth.lerp(p, e.yRotO, e.getYRot());
		d.xRot = net.minecraft.util.Mth.lerp(p, e.xRotO, e.getXRot());
		d.ageInTicks = e.tickCount + p;
		d.eyeHeight = e.getEyeHeight();
		d.boundingBoxWidth = e.getBbWidth();
		d.boundingBoxHeight = e.getBbHeight();
		d.isInvisible = e.isInvisible();
		d.isDiscrete = e.isDiscrete();
		d.isCrouching = e.isCrouching();
		d.displayFireAnimation = e.displayFireAnimation();
		d.isInWater = e.isInWater();
		d.isFullyFrozen = e.isFullyFrozen();
		d.pose = e.getPose();
		if (e instanceof net.minecraft.world.entity.LivingEntity le) {
			d.bodyRot = net.minecraft.util.Mth.rotLerp(p, le.yBodyRotO, le.yBodyRot);
			d.headRot = net.minecraft.util.Mth.wrapDegrees(net.minecraft.util.Mth.rotLerp(p, le.yHeadRotO, le.yHeadRot) - d.bodyRot);
			d.scale = le.getScale();
			//? if >=1.19.4 {
			d.walkAnimationPos = le.walkAnimation.position(p);
			d.walkAnimationSpeed = le.walkAnimation.speed(p);
			//?} else {
			/^d.walkAnimationPos = le.animationPosition - le.animationSpeed * (1.0f - p);   // as 1.19.4's WalkAnimationState
			d.walkAnimationSpeed = net.minecraft.util.Mth.lerp(p, le.animationSpeedOld, le.animationSpeed);
			^///?}
			d.attackTime = le.getAttackAnim(PART);   // TakeSwingMixin moves it to the take's moment itself
			d.swimAmount = le.getSwimAmount(p);
			d.deathTime = le.deathTime;
			d.hurtTime = le.hurtTime;
			d.hasRedOverlay = le.hurtTime > 0 || le.deathTime > 0;
			d.isBaby = le.isBaby();
			d.isAutoSpinAttack = le.isAutoSpinAttack();
			d.isSleeping = le.isSleeping();
			d.bedOrientation = le.getBedOrientation();
		}
		return d;
	}
	*///?}

	//? if <1.19.4 {
	/*private static void look$byPlayer(net.minecraft.server.MinecraftServer sv,
			java.util.function.BiConsumer<net.minecraft.server.level.ServerPlayer, net.minecraft.server.level.ServerLevel> act) {
		var p = sv.getPlayerList().getPlayers().get(0);
		act.accept(p, (net.minecraft.server.level.ServerLevel) com.itsthejimjam.photomode.McWorld.level(p));
	}

	/^* The first entity of a kind or with a tag, as @e[..,limit=1] picks it (@e: arbitrary order, the level's own). ^/
	private static Entity look$first(net.minecraft.server.level.ServerLevel l, String kind, String tag) {
		for (Entity e : l.getAllEntities()) {
			if ((kind == null || EntityType.getKey(e.getType()).getPath().equals(kind)) && (tag == null || e.entityTags().contains(tag))) {
				return e;
			}
		}
		throw new IllegalStateException("no " + kind + " / " + tag);
	}
	*///?}

	private static boolean same(String name, Object a, Object b) {
		if (a instanceof Number x && b instanceof Number y) {
			double d = Math.abs(x.doubleValue() - y.doubleValue());
			String n = name.toLowerCase(Locale.ROOT);
			if (n.contains("rot") || n.contains("yaw") || n.contains("angle")) {
				d %= 360.0;
				d = Math.min(d, 360.0 - d);
			}
			return d <= 0.02;
		}
		if (a instanceof net.minecraft.world.phys.Vec3 x && b instanceof net.minecraft.world.phys.Vec3 y) {
			return x.distanceTo(y) < 0.02;
		}
		return java.util.Objects.equals(a, b);
	}

	private static void picture(ClientGameTestContext context, PhotomodeClientTest t, String name) {
		java.nio.file.Path p = context.takeScreenshot(TestScreenshotOptions.of(name).withDeltaTicks(PART));
		t.copy(p, name + ".png");
	}

	private static Moment moment(ClientGameTestContext context, PhotomodeClientTest t, String tag, String name, boolean picture) {
		Moment m = context.computeOnClient(mc -> {
			Map<Integer, Map<String, Object>> all = new TreeMap<>();
			for (Entity e : mc.level.entitiesForRendering()) {
				int i = Takes.testTrack(e);
				if (i >= 0) {
					all.put(i, read(mc, e));
				}
			}
			return new Moment(name, (int) Math.round(Takes.recordedSeconds() * 20) - 1, all, picture);
		});
		if (picture) {
			picture(context, t, tag + name + "_live");
		}
		return m;
	}

	/** Live against the take at each moment; differences gathered by kind and field. */
	private static void compare(ClientGameTestContext context, PhotomodeClientTest t, String tag, List<Moment> moments, boolean play) {
		Map<String, double[]> diffs = new TreeMap<>();
		Map<String, String> sample = new TreeMap<>();
		Set<String> kinds = new java.util.TreeSet<>(), off = new java.util.TreeSet<>();
		int things = 0, missing = 0;
		StringBuilder gone = new StringBuilder();
		context.runOnClient(mc -> {
			Timeline.head = 0;
			Timeline.playing = false;
		});
		context.waitTicks(2);
		int at = 0;
		for (Moment m : moments) {
			if (play) {   // step by step at the game's own pace, as PLAY at 1x does
				while (at < m.sample - 1) {
					at++;
					double h = (at + PART) / 20.0;
					context.runOnClient(mc -> {
						Timeline.playing = true;
						Timeline.head = h;
						Takes.frame();
					});
					context.waitTick();
				}
			} else {
				context.runOnClient(mc -> {
					Timeline.head = (m.sample - 1 + PART) / 20.0;
					Takes.frame();
					Takes.frame();   // the next one, as the playhead rests
				});
			}
			Map<Integer, Map<String, Object>> now = context.computeOnClient(mc -> {
				Map<Integer, Map<String, Object>> all = new TreeMap<>();
				for (int i : m.states.keySet()) {
					Entity g = Takes.testStandIn(i);
					if (g != null) {
						Map<String, Object> r = read(mc, g);
						r.put("kind", EntityType.getKey(g.getType()).getPath());
						all.put(i, r);
					}
				}
				return all;
			});
			if (m.picture) {
				picture(context, t, tag + m.name + (play ? "_play" : "_jump"));
			}
			for (var en : m.states.entrySet()) {
				things++;
				Map<String, Object> b = now.get(en.getKey());
				if (b == null) {
					missing++;
					gone.append(' ').append(context.<String, RuntimeException>computeOnClient(mc -> Takes.testTrackKind(en.getKey()))).append('@').append(m.name);
					continue;
				}
				String kind = (String) b.get("kind");
				kinds.add(kind);
				for (var f : en.getValue().entrySet()) {
					Object x = f.getValue(), y = b.get(f.getKey());
					if (!same(f.getKey(), x, y)) {
						off.add(kind);
						diffs.computeIfAbsent(f.getKey(), k -> new double[1])[0]++;
						sample.merge(f.getKey(), kind + "@" + m.name + " " + x + " -> " + y, (p, q) -> p.length() > 260 ? p : p + "; " + q);
					}
				}
			}
		}
		context.runOnClient(mc -> Timeline.playing = false);
		t.note(tag + (play ? "played" : "jumped") + ": " + moments.size() + " moments, " + things + " comparisons of " + kinds.size() + " kinds, not there "
				+ missing + (gone.length() > 0 ? " (" + gone.substring(0, Math.min(300, gone.length())) + ")" : "") + ", kinds with a difference " + off);
		diffs.forEach((k, n) -> t.note(tag + (play ? "played" : "jumped") + "   " + k + " x" + (int) n[0] + ": " + sample.get(k)));
	}

	static void run(ClientGameTestContext context, TestServerContext server, PhotomodeClientTest t, String tag) {
		if (context.computeOnClient(mc -> FilterSession.isActive())) {
			context.runOnClient(mc -> {
				com.itsthejimjam.photomode.McWorld.setScreen(null);
				FilterSession.exit();
			});
		}
		for (String c : new String[] {"gamerule spawn_mobs false", "gamerule advance_time false", "gamerule advance_weather false",
				"kill @e[type=!player]", "time set 1000", "gamemode creative @a", "fill -32 199 -30 32 199 34 minecraft:grass_block",
				"fill -32 200 -30 32 206 0 minecraft:air", "fill -32 200 1 32 206 34 minecraft:air", "tp @a 0.5 200 -20.5 0 0"}) {
			server.runCommand(c);
		}
		context.waitTicks(30);
		List<String> kinds = context.computeOnClient(mc -> {
			List<String> l = new ArrayList<>();
			for (EntityType<?> e : BuiltInRegistries.ENTITY_TYPE) {
				String k = EntityType.getKey(e).getPath();
				if (!NOT.contains(k) && !k.endsWith("_boat") && !k.endsWith("_raft")) {
					l.add(k);
				}
			}
			return l;
		});
		// a pen each
		for (int i = 0; i < kinds.size(); i++) {
			int x = -28 + i % 12 * 5, z = -8 + i / 12 * 4;
			server.runCommand(String.format("fill %d 200 %d %d 202 %d minecraft:barrier outline", x - 2, z - 2, x + 2, z + 2));
			server.runCommand(String.format("fill %d 200 %d %d 202 %d minecraft:air", x - 1, z - 1, x + 1, z + 1));
		}
		// riders, a boat with two in it, a cart on a powered track
		server.runCommand("fill -30 199 -17 30 199 -15 minecraft:redstone_block");
		server.runCommand("fill -30 200 -16 30 200 -16 minecraft:powered_rail[shape=east_west]");
		context.waitTicks(20);
		context.runOnClient(mc -> {
			//? if >=26.2 {
			mc.gui.hud.toggle();
			//?} else
			/*mc.options.hideGui = !mc.options.hideGui;*/
			TestOptions.cloudsOff(mc.options);
			Takes.testCam = CAM;
		});

		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_J));
		context.waitTicks(3);
		for (int i = 0; i < kinds.size(); i++) {
			server.runCommand(String.format("summon minecraft:%s %d.5 200 %d.5", kinds.get(i), -28 + i % 12 * 5, -8 + i / 12 * 4));
		}
		server.runCommand("summon minecraft:minecart -25.5 200 -15.5 {Motion:[0.4d,0d,0d],Passengers:[{id:\"minecraft:villager\"}]}");
		server.runCommand("summon minecraft:spider 8.5 200 -22.5 {Passengers:[{id:\"minecraft:skeleton\"}]}");
		server.runCommand("summon minecraft:oak_boat -8.5 200 -22.5 {Passengers:[{id:\"minecraft:pig\"},{id:\"minecraft:chicken\"}]}");
		server.runCommand("summon minecraft:horse 2.5 200 -20.5 {Tame:1b,Tags:[\"mine\"],equipment:{saddle:{id:\"minecraft:saddle\",count:1}}}");
		server.runCommand("summon minecraft:cow -2.5 200 -18.5 {Tags:[\"led\"]}");
		server.runOnServer(sv -> {
			var p = sv.getPlayerList().getPlayers().get(0);
			//? if >=1.21.11 {
			p.level().getAllEntities().forEach(e -> {
				if (e instanceof net.minecraft.world.entity.animal.cow.Cow c && c.entityTags().contains("led")) {
			//?} else if >=1.21.6 {
			/*p.level().getAllEntities().forEach(e -> {
				if (e instanceof net.minecraft.world.entity.animal.Cow c && c.entityTags().contains("led")) {
			*///?} else {
			/*((net.minecraft.server.level.ServerLevel) com.itsthejimjam.photomode.McWorld.level(p)).getAllEntities().forEach(e -> {
				if (e instanceof net.minecraft.world.entity.animal.Cow c && c.entityTags().contains("led")) {
			*///?}
					c.setLeashedTo(p, true);
				}
			});
		});
		List<Moment> ms = new ArrayList<>();
		context.waitTicks(15);
		ms.add(moment(context, t, tag, "start", true));
		context.getInput().holdKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_D));
		context.waitTicks(12);
		ms.add(moment(context, t, tag, "walk", true));
		context.getInput().releaseKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_D));
		context.getInput().holdKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_LEFT_SHIFT));
		context.waitTicks(10);
		ms.add(moment(context, t, tag, "sneak", false));
		context.getInput().releaseKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_LEFT_SHIFT));
		context.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
		context.waitTicks(3);
		ms.add(moment(context, t, tag, "swing", false));
		//? if >=1.19.4 {
		server.runCommand("damage @e[type=cow,limit=1] 2 minecraft:player_attack by @p");
		//?} else
		/*server.runOnServer(sv -> look$byPlayer(sv, (p, l) -> look$first(l, "cow", null).hurt(net.minecraft.world.damagesource.DamageSource.playerAttack(p), 2.0f)));   /^ no damage command before 1.19.4: what it does (DamageCommand: hurt with the source) ^/*/
		server.runCommand("kill @e[type=pig,limit=1,sort=furthest]");
		context.waitTicks(6);
		ms.add(moment(context, t, tag, "hurt", true));
		//? if >=1.19.4 {
		server.runCommand("ride @p mount @e[tag=mine,limit=1]");
		//?} else
		/*server.runOnServer(sv -> look$byPlayer(sv, (p, l) -> p.startRiding(look$first(l, null, "mine"), true)));   /^ no ride command before 1.19.4: what it does (RideCommand: startRiding forced) ^/*/
		context.waitTicks(5);
		context.getInput().holdKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_W));
		context.waitTicks(8);
		ms.add(moment(context, t, tag, "riding", true));
		context.waitTicks(5);
		ms.add(moment(context, t, tag, "riding2", false));
		context.getInput().releaseKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_W));
		//? if >=1.19.4 {
		server.runCommand("ride @p dismount");
		//?} else
		/*server.runOnServer(sv -> look$byPlayer(sv, (p, l) -> p.stopRiding()));*/
		context.waitTicks(10);
		ms.add(moment(context, t, tag, "off", false));
		// far away and back
		server.runCommand("tp @a 600.5 260 0.5");
		context.waitTicks(40);
		ms.add(moment(context, t, tag, "far", false));
		server.runCommand("tp @a 0.5 200 -20.5 0 0");
		context.waitTicks(40);
		ms.add(moment(context, t, tag, "back", true));
		context.waitTicks(40);
		ms.add(moment(context, t, tag, "later", true));
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_J));
		context.waitTicks(10);
		t.note(tag + "leads live: " + ms.stream().map(m -> m.name + " " + m.states.values().stream().map(s -> s.get("(lead)"))
				.filter(l -> !"-".equals(l)).toList()).toList());
		t.note(tag + "recorded " + kinds.size() + " kinds: " + context.computeOnClient(mc -> Takes.describe()));
		boolean ok = context.computeOnClient(mc -> {
			Takes.testKeep = true;
			Takes.testPickLast();
			return Takes.show(Timeline.take());
		});
		t.note(tag + "shown without photo mode: " + ok);
		context.waitTicks(5);
		compare(context, t, tag, ms, false);
		compare(context, t, tag, ms, true);
		// how much two pictures of one and the same moment differ by themselves (shader packs move on)
		picture(context, t, tag + "later_again");
		context.runOnClient(mc -> {
			Takes.testKeep = false;
			Takes.testCam = null;
			//? if >=26.2 {
			mc.gui.hud.toggle();
			//?} else
			/*mc.options.hideGui = !mc.options.hideGui;*/
		});
		context.waitTicks(10);
		t.note(tag + "live again: " + context.computeOnClient(mc -> Takes.describe().replaceAll("events.*flashes\\), ", "")));
	}
}
