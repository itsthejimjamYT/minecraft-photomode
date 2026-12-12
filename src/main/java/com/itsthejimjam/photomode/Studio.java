package com.itsthejimjam.photomode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import com.itsthejimjam.photomode.mixin.ModelPartAccessor;
import com.mojang.authlib.GameProfile;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The Studio tab (docs/zelda-ui-spec.md 6.6 - 6.9), with Minecraft's own characters:
 * copies of yourself and of any mob, placed by the focus point, dragged in the picture,
 * and posed joint by joint (the joints are the parts of the game's own model). The
 * characters exist only on this client and only while photo mode is up.
 */
public final class Studio {
	private Studio() {
	}

	public static final int MAX = 32;

	public static final class Actor {
		String name;
		EntityType<?> type;        // null = a copy of yourself
		LivingEntity entity;       // null while not in the world
		public double x, y, z;
		public float yaw;
		float spawnYaw;
		double ox, oy, oz;         // where it was when its page opened (slider ranges)
		boolean lookHead;
		/** The player's own character: never spawned or removed; moved and turned only in the picture. */
		boolean real;
		double lpx, lpy, lpz;      // real: where the player itself stood at the last tick
		float lyaw;
		/** part name -> rotate x, y, z (degrees), move x, y, z (blocks). */
		final Map<String, float[]> joints = new LinkedHashMap<>();
		List<String> jointNames;   // from the game's model, the first time it is drawn
		ModelPart mainRoot;
		final Map<String, double[]> jointPos = new LinkedHashMap<>();   // world place of each joint, last frame

		Object[] state() {
			Map<String, float[]> j = new LinkedHashMap<>();
			joints.forEach((k, v) -> j.put(k, v.clone()));
			// the player's own character is kept as its offset from where the player stands
			return real ? new Object[] {x - lpx, y - lpy, z - lpz, yaw - lyaw, lookHead, j}
					: new Object[] {x, y, z, yaw, lookHead, j};
		}

		@SuppressWarnings("unchecked")
		void restore(Object[] s) {
			x = (double) s[0] + (real ? lpx : 0);
			y = (double) s[1] + (real ? lpy : 0);
			z = (double) s[2] + (real ? lpz : 0);
			yaw = (float) s[3] + (real ? lyaw : 0);
			lookHead = (boolean) s[4];
			joints.clear();
			((Map<String, float[]>) s[5]).forEach((k, v) -> joints.put(k, v.clone()));
		}
	}

	/** A copy of the player: own skin and skin layers, its own identity in the world. */
	private static final class SelfCopy extends RemotePlayer {
		SelfCopy(ClientLevel level, GameProfile profile) {
			super(level, profile);
		}

		@Override
		public PlayerSkin getSkin() {
			var p = Minecraft.getInstance().player;
			return p != null ? p.getSkin() : super.getSkin();
		}

		@Override
		public boolean isModelPartShown(PlayerModelPart part) {
			var p = Minecraft.getInstance().player;
			return p == null || p.isModelPartShown(part);
		}
	}

	private static final List<Actor> LIST = new ArrayList<>();
	private static final Map<Object, Actor> TAGS = Collections.synchronizedMap(new WeakHashMap<>());
	private static int selected = -1;
	private static boolean page;          // the character page (else the list page)
	private static boolean editJoints;
	private static boolean hideHandles;
	private static int joint = -1;
	private static int tool = 1;          // 0 Move, 1 Rotate
	private static ClientLevel world;
	private static int nextId = -7_100_000;
	private static long clearArmed;

	public static int count() {
		return LIST.size();
	}

	/** Where your own character's head is in the picture (with the Studio's move), or null. */
	public static double[] ownHead() {
		var p = Minecraft.getInstance().player;
		if (p == null) {
			return null;
		}
		for (Actor a : LIST) {
			if (a.real) {
				return new double[] {a.x, a.y + p.getEyeHeight(), a.z};
			}
		}
		return null;
	}

	public static Actor get(int i) {
		return LIST.get(i);
	}

	public static Actor sel() {
		return selected >= 0 && selected < LIST.size() ? LIST.get(selected) : null;
	}

	public static boolean pageOpen() {
		return page && sel() != null;
	}

	public static boolean editingJoints() {
		return pageOpen() && editJoints;
	}

	public static int jointCount() {
		Actor a = sel();
		return a == null || a.jointNames == null ? 0 : a.jointNames.size();
	}

	// ------------------------------------------------------------------ the catalog: the game's own living things

	private record Entry(String name, EntityType<?> type, int category) {
	}

	private static final String[] CATEGORIES = {"Main Characters", "NPCs", "Monsters", "Animals"};
	private static final String[] JUMPS = {"All", "A - D", "E - H", "I - L", "M - P", "Q - T", "U - Z"};
	private static List<Entry> catalog;
	private static int category;
	private static int jump;

	private static List<Entry> catalog() {
		if (catalog == null) {
			List<Entry> c = new ArrayList<>();
			for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) {
				if (EntityType.getKey(t).getPath().equals("player") || !DefaultAttributes.hasSupplier(t)) {
					continue;   // only living things have a posable model
				}
				MobCategory mc = t.getCategory();
				int cat = mc == MobCategory.MONSTER ? 2 : (mc == MobCategory.MISC ? 1 : 3);
				c.add(new Entry(t.getDescription().getString(), t, cat));
			}
			c.sort(Comparator.comparing(Entry::name));
			catalog = c;
		}
		return catalog;
	}

	// ------------------------------------------------------------------ undo (50 steps; a whole drag is one)

	private record Snap(List<Actor> actors, List<Object[]> states) {
	}

	private static final List<Snap> UNDO = new ArrayList<>();
	private static final List<Snap> REDO = new ArrayList<>();
	private static Snap committed = snap();
	private static String committedSig = "";

	private static Snap snap() {
		List<Object[]> s = new ArrayList<>();
		for (Actor a : LIST) {
			s.add(a.state());
		}
		return new Snap(new ArrayList<>(LIST), s);
	}

	private static String sig() {
		StringBuilder b = new StringBuilder();
		for (Actor a : LIST) {
			Object[] st = a.state();
			b.append(System.identityHashCode(a)).append(',').append(st[0]).append(',').append(st[1]).append(',')
					.append(st[2]).append(',').append(st[3]).append(',').append(a.lookHead);
			a.joints.forEach((k, v) -> b.append(k).append(java.util.Arrays.toString(v)));
			b.append('|');
		}
		return b.toString();
	}

	public static void commit() {
		String s = sig();
		if (s.equals(committedSig)) {
			return;
		}
		UNDO.add(committed);
		if (UNDO.size() > 50) {
			UNDO.remove(0);
		}
		REDO.clear();
		committed = snap();
		committedSig = s;
	}

	public static void undo(boolean redo) {
		commit();
		List<Snap> from = redo ? REDO : UNDO;
		if (from.isEmpty()) {
			Toast.show(redo ? "Nothing to redo" : "Nothing to undo");
			return;
		}
		(redo ? UNDO : REDO).add(snap());
		Snap s = from.remove(from.size() - 1);
		for (Actor a : LIST) {
			if (!s.actors.contains(a)) {
				despawn(a);
			}
		}
		LIST.clear();
		LIST.addAll(s.actors);
		for (int i = 0; i < LIST.size(); i++) {
			LIST.get(i).restore(s.states.get(i));
		}
		selected = Math.min(selected, LIST.size() - 1);
		if (sel() == null) {
			page = false;
		}
		committed = snap();
		committedSig = sig();
		Toast.show(redo ? "Redo" : "Undo");
	}

	// ------------------------------------------------------------------ adding, removing

	/** Spec 6.7: by the focus-point subject, 1.8 - 5 from the camera, to the side, on the ground, facing the camera. */
	public static boolean add(EntityType<?> type, String name) {
		if (LIST.size() >= MAX) {
			Toast.show("32 characters is the most");
			return false;
		}
		Minecraft mc = Minecraft.getInstance();
		View.update();
		if (!View.ok || mc.level == null) {
			return false;
		}
		Ui.measure();
		float sx = FilterSession.getFocusU() * Ui.w();
		float sy = (1.0f - FilterSession.getFocusV()) * Ui.h();
		double[] hit = View.hit(sx, sy, 60.0);
		double dist = Mth.clamp(hit != null ? hit[3] : 3.0, 1.8, 5.0);
		double[] d = View.ray(sx, sy);
		double dl = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
		// Zelda: 0.9 + 0.4 a character; Minecraft's characters are up to a block wide, so a block each (this mod's choice)
		double side = 0.9 + 1.0 * LIST.size();
		double rl = Math.max(1e-6, Math.sqrt(View.rx * View.rx + View.rz * View.rz));
		Actor a = new Actor();
		a.type = type;
		a.name = name;
		a.x = View.px + d[0] / dl * dist + View.rx / rl * side;
		a.z = View.pz + d[2] / dl * dist + View.rz / rl * side;
		// the ground under it: the game's own blocks, looked for from above the camera and the
		// focus point down to 3 below the focus point (spec: 3 m down .. 0.5 m up of the subject)
		double subY = View.py + d[1] / dl * dist;
		double top = Math.max(subY, View.py) + 0.5;
		BlockHitResult ground = mc.level.clip(new ClipContext(new Vec3(a.x, top, a.z), new Vec3(a.x, subY - 3.0, a.z),
				ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
		a.y = ground.getType() == HitResult.Type.BLOCK ? ground.getLocation().y : mc.player.getY();
		a.yaw = (float) Math.toDegrees(Math.atan2(-(View.px - a.x), View.pz - a.z));
		a.spawnYaw = a.yaw;
		LIST.add(a);
		selected = LIST.size() - 1;
		openPage();
		commit();
		Toast.show(name + " added: drag to move, Shift: turn, Ctrl: height");
		return true;
	}

	/** By the game's own id ("zombie", "cow"). */
	public static boolean addById(String path) {
		for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) {
			if (EntityType.getKey(t).getPath().equals(path) && DefaultAttributes.hasSupplier(t)) {
				return add(t, t.getDescription().getString());
			}
		}
		return false;
	}

	public static boolean addSelf() {
		var p = Minecraft.getInstance().player;
		return p != null && add(null, p.getName().getString());
	}

	private static void openPage() {
		Actor a = sel();
		if (a != null) {
			page = true;
			a.ox = a.x;
			a.oy = a.y;
			a.oz = a.z;
			joint = -1;
		}
	}

	public static void remove(int i) {
		if (i < 0 || i >= LIST.size()) {
			return;
		}
		if (LIST.get(i).real) {
			resetActor(LIST.get(i));
			commit();
			return;
		}
		despawn(LIST.remove(i));
		selected = Math.min(selected, LIST.size() - 1);
		page = false;
		commit();
	}

	private static void resetActor(Actor a) {
		a.joints.clear();
		a.lookHead = false;
		a.yaw = a.real ? a.lyaw : a.spawnYaw;
		if (a.real) {
			a.x = a.lpx;
			a.y = a.lpy;
			a.z = a.lpz;
		}
	}

	/** What sig() gives when the player's own character is untouched and nothing else is in the scene. */
	private static String restSig() {
		if (LIST.size() != 1 || !LIST.get(0).real) {
			return "";
		}
		Actor a = LIST.get(0);
		return a.joints.isEmpty() && !a.lookHead && a.x == a.lpx && a.y == a.lpy && a.z == a.lpz && a.yaw == a.lyaw
				? sig() : "";
	}

	public static void clear() {
		for (Actor a : LIST) {
			despawn(a);
		}
		LIST.removeIf(a -> !a.real);
		if (!LIST.isEmpty()) {
			resetActor(LIST.get(0));
		}
		selected = -1;
		page = false;
		commit();
		Toast.show("Scene cleared");
	}

	/** A new world: the scene and its history go (the old world's characters went with it). */
	public static void forget() {
		for (Actor a : LIST) {
			a.entity = null;
		}
		LIST.clear();
		selected = -1;
		page = false;
		editJoints = false;
		UNDO.clear();
		REDO.clear();
		committed = snap();
		committedSig = "";
	}

	/** Photo mode closed: the placed characters go (as in the Zelda build). */
	public static void onClose() {
		for (Actor a : LIST) {
			despawn(a);
		}
		forget();
	}

	private static void despawn(Actor a) {
		if (!a.real && a.entity != null && world != null) {
			world.removeEntity(a.entity.getId(), Entity.RemovalReason.DISCARDED);
		}
		a.entity = null;
		a.jointNames = null;
		a.mainRoot = null;
		a.jointPos.clear();
	}

	private static void spawn(Actor a, Minecraft mc) {
		try {
			LivingEntity e;
			if (a.type == null) {
				e = new SelfCopy(mc.level, mc.player.getGameProfile());
				e.setUUID(UUID.randomUUID());
				for (EquipmentSlot s : EquipmentSlot.values()) {
					e.setItemSlot(s, mc.player.getItemBySlot(s).copy());
				}
			} else if (a.type.create(mc.level, EntitySpawnReason.COMMAND) instanceof LivingEntity le) {
				e = le;
			} else {
				return;
			}
			e.setId(nextId--);
			e.setNoGravity(true);
			e.noPhysics = true;
			e.setSilent(true);
			if (e instanceof Mob m) {
				m.setNoAi(true);
			}
			e.snapTo(a.x, a.y, a.z, a.yaw, 0.0f);
			a.entity = e;
			place(a);
			mc.level.addEntity(e);
		} catch (RuntimeException ex) {
			Photomode.LOGGER.warn("studio: could not add {}", a.name, ex);
			a.entity = null;
		}
	}

	/** Look at Camera: Head. {head turn from the body, pitch}. The head turns as far as the game lets a head turn
	 *  (ESTIMATE: 75 degrees sideways, 60 up / down; Zelda's limits were not found). */
	private static float[] headTo(Actor a, float eyeHeight) {
		double dx = View.px - a.x, dy = View.py - (a.y + eyeHeight), dz = View.pz - a.z;
		float want = (float) Math.toDegrees(Math.atan2(-dx, dz));
		return new float[] {Mth.clamp(Mth.wrapDegrees(want - a.yaw), -75.0f, 75.0f),
				Mth.clamp((float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))), -60.0f, 60.0f)};
	}

	private static void place(Actor a) {
		LivingEntity e = a.entity;
		float headYaw = a.yaw;
		float pitch = 0.0f;
		if (a.lookHead && View.ok) {
			float[] h = headTo(a, e.getEyeHeight());
			headYaw = a.yaw + h[0];
			pitch = h[1];
		}
		e.snapTo(a.x, a.y, a.z, a.yaw, pitch);
		e.setDeltaMovement(Vec3.ZERO);
		e.yBodyRot = a.yaw;
		e.yBodyRotO = a.yaw;
		e.yHeadRot = headYaw;
		e.yHeadRotO = headYaw;
		e.setOldPosAndRot();
	}

	/** Every client tick: the characters are in the world only while photo mode is up. */
	public static void tick(Minecraft mc) {
		if (mc.level != world) {
			forget();
			world = mc.level;
		}
		if (mc.level == null || mc.player == null) {
			return;
		}
		boolean up = FilterSession.isActive();
		if (up) {
			// the player's own character is always the first in the scene
			Actor me = LIST.isEmpty() || !LIST.get(0).real ? null : LIST.get(0);
			var p = mc.player;
			if (me == null) {
				me = new Actor();
				me.real = true;
				me.name = p.getName().getString();
				me.x = me.lpx = p.getX();
				me.y = me.lpy = p.getY();
				me.z = me.lpz = p.getZ();
				me.yaw = me.lyaw = me.spawnYaw = p.yBodyRot;
				LIST.add(0, me);
				if (selected >= 0) {
					selected++;
				}
				committed = snap();
				committedSig = sig();
			}
			// it stays where the menu put it, relative to where the player itself is
			double ox = me.x - me.lpx, oy = me.y - me.lpy, oz = me.z - me.lpz;
			float oyaw = me.yaw - me.lyaw;
			me.lpx = p.getX();
			me.lpy = p.getY();
			me.lpz = p.getZ();
			me.lyaw = p.yBodyRot;
			me.x = me.lpx + ox;
			me.y = me.lpy + oy;
			me.z = me.lpz + oz;
			me.yaw = me.lyaw + oyaw;
			me.entity = p;
		}
		for (Actor a : LIST) {
			if (a.real) {
				continue;
			}
			if (up && a.entity == null) {
				spawn(a, mc);
			} else if (!up && a.entity != null) {
				despawn(a);
			}
			if (a.entity != null) {
				place(a);
			}
		}
	}

	// ------------------------------------------------------------------ the game's model: joints

	private static final String[] SKIP = {"hat", "jacket", "sleeve", "pants", "cloak", "ear", "armor", "saddle"};

	private static String label(String part) {
		return switch (part) {
			case "head" -> "Head";
			case "body" -> "Body";
			case "left_arm" -> "Left shoulder";
			case "right_arm" -> "Right shoulder";
			case "left_leg" -> "Left hip";
			case "right_leg" -> "Right hip";
			default -> {
				String s = part.replace('_', ' ');
				yield s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
			}
		};
	}

	/** From the entity renderer, when it fills in a living thing's render state. */
	public static void tag(Entity entity, Object state) {
		Actor found = null;
		if (!LIST.isEmpty() && LIST.get(0).real && entity == LIST.get(0).entity && FilterSession.isActive()) {
			// the player's own character: moved, turned and its head aimed only in what is drawn
			found = LIST.get(0);
			if (state instanceof LivingEntityRenderState ls) {
				ls.x += found.x - found.lpx;
				ls.y += found.y - found.lpy;
				ls.z += found.z - found.lpz;
				ls.bodyRot += found.yaw - found.lyaw;
				if (found.lookHead && View.ok) {
					float[] h = headTo(found, ls.eyeHeight);
					ls.yRot = h[0];
					ls.xRot = h[1];
				}
			}
		} else if (entity.getId() <= -7_000_000) {
			for (Actor a : LIST) {
				if (a.entity == entity) {
					found = a;
				}
			}
		}
		if (found != null) {
			TAGS.put(state, found);
			if (state instanceof LivingEntityRenderState ls) {
				ls.nameTag = null;   // no name over a placed character
			}
		} else if (!TAGS.isEmpty()) {
			TAGS.remove(state);
		}
	}

	private static void collect(ModelPart part, List<String> out) {
		for (Map.Entry<String, ModelPart> c : ((ModelPartAccessor) (Object) part).photomode$children().entrySet()) {
			String n = c.getKey();
			boolean skip = false;
			for (String s : SKIP) {
				skip |= n.contains(s);
			}
			if (!skip && out.size() < 40 && !out.contains(n)) {
				out.add(n);
			}
			collect(c.getValue(), out);
		}
	}

	private static void walk(Actor a, ModelPart part, Matrix4f m, boolean main) {
		for (Map.Entry<String, ModelPart> c : ((ModelPartAccessor) (Object) part).photomode$children().entrySet()) {
			ModelPart p = c.getValue();
			float[] j = a.joints.get(c.getKey());
			if (j != null) {
				p.xRot += (float) Math.toRadians(j[0]);
				p.yRot += (float) Math.toRadians(j[1]);
				p.zRot += (float) Math.toRadians(j[2]);
				p.x += j[3] * 16.0f;
				p.y += j[4] * 16.0f;
				p.z += j[5] * 16.0f;
			}
			Matrix4f pm = main ? new Matrix4f(m).translate(p.x / 16.0f, p.y / 16.0f, p.z / 16.0f)
					.rotateZYX(p.zRot, p.yRot, p.xRot) : m;
			if (main && a.jointNames.contains(c.getKey())) {
				Vector3f o = pm.transformPosition(new Vector3f());
				a.jointPos.put(c.getKey(), new double[] {View.px + o.x, View.py + o.y, View.pz + o.z});
			}
			walk(a, p, pm, main);
		}
	}

	/** Right after the game set a model up for drawing: add this character's joint edits. */
	public static void applyPose(Model<?> model, Object state) {
		Actor a = TAGS.get(state);
		if (a == null || a.entity == null) {
			return;
		}
		ModelPart root = model.root();
		if (a.jointNames == null) {
			List<String> names = new ArrayList<>();
			collect(root, names);
			a.jointNames = names;
			a.mainRoot = root;
		}
		boolean main = root == a.mainRoot && state instanceof LivingEntityRenderState;
		Matrix4f m = null;
		if (main) {
			// the game's own chain for a living thing: place, body turn, size, model flip, model offset
			LivingEntityRenderState s = (LivingEntityRenderState) state;
			m = new Matrix4f().translate((float) (s.x - View.px), (float) (s.y - View.py), (float) (s.z - View.pz))
					.rotateY((float) Math.toRadians(180.0f - s.bodyRot)).scale(s.scale).scale(-1.0f, -1.0f, 1.0f)
					.translate(0.0f, -1.501f, 0.0f);
		}
		walk(a, root, m, main);
	}

	// ------------------------------------------------------------------ the STUDIO window's rows

	public static String title() {
		return pageOpen() ? sel().name.toUpperCase(Locale.ROOT) : "STUDIO";
	}

	public static List<SideWindow.Row> rows() {
		return pageOpen() ? pageRows() : listRows();
	}

	private static List<SideWindow.Row> listRows() {
		List<SideWindow.Row> r = new ArrayList<>();
		r.add(SideWindow.heading("Scene (" + LIST.size() + "/" + MAX + ")"));
		for (int i = 0; i < LIST.size(); i++) {
			int idx = i;
			SideWindow.Row row = SideWindow.button(LIST.get(i).name, "Edit", () -> {
				selected = idx;
				openPage();
			});
			r.add(LIST.get(i).real ? row : row.second("Remove", () -> remove(idx)));
		}
		if (LIST.size() > (LIST.isEmpty() || !LIST.get(0).real ? 0 : 1) || !sig().equals(restSig())) {
			boolean armed = System.currentTimeMillis() < clearArmed;
			r.add(SideWindow.button("Clear Scene", armed ? "Confirm Clear?" : "Clear", () -> {
				if (System.currentTimeMillis() < clearArmed) {
					clearArmed = 0;
					clear();
				} else {
					clearArmed = System.currentTimeMillis() + 3500L;
					Toast.show("Click Clear Scene again within 3s to confirm");
				}
			}));
		}
		r.add(SideWindow.heading("Add Character"));
		r.add(SideWindow.choice("Category", CATEGORIES[category],
				d -> category = Math.floorMod(category + d, CATEGORIES.length)).options(CATEGORIES, category,
						i -> category = i));
		boolean full = LIST.size() >= MAX;
		if (category == 0) {
			var p = Minecraft.getInstance().player;
			r.add(SideWindow.button(p == null ? "You" : p.getName().getString(), "+ Add", Studio::addSelf)
					.enabled(!full));
		} else {
			r.add(SideWindow.choice("Quick Jump", JUMPS[jump], d -> jump = Math.floorMod(jump + d, JUMPS.length))
					.options(JUMPS, jump, i -> jump = i));
			for (Entry e : catalog()) {
				if (e.category != category) {
					continue;
				}
				if (jump > 0) {
					char c = Character.toUpperCase(e.name.isEmpty() ? 'A' : e.name.charAt(0));
					int g = c < 'E' ? 1 : c < 'I' ? 2 : c < 'M' ? 3 : c < 'Q' ? 4 : c < 'U' ? 5 : 6;
					if (g != jump) {
						continue;
					}
				}
				r.add(SideWindow.button(e.name, "+ Add", () -> add(e.type, e.name)).enabled(!full));
			}
		}
		return r;
	}

	private static SideWindow.Row axis(String label, double value, double origin, double half,
			java.util.function.DoubleConsumer set) {
		return SideWindow.slider(SideWindow.SLIDER, label, SideWindow.fmt("%.2f m", value),
				(float) Mth.clamp((value - origin + half) / (2.0 * half), 0.0, 1.0), 0.5f,
				t -> set.accept(origin - half + 2.0 * half * t));
	}

	private static SideWindow.Row angle(String label, float value, float def, java.util.function.DoubleConsumer set) {
		return SideWindow.slider(SideWindow.SLIDER, label, SideWindow.fmt("%.2f°", value), (value + 180.0f) / 360.0f,
				(def + 180.0f) / 360.0f, t -> set.accept(t * 360.0f - 180.0f));
	}

	private static List<SideWindow.Row> pageRows() {
		List<SideWindow.Row> r = new ArrayList<>();
		Actor a = sel();
		r.add(SideWindow.button("Character List", "Back", () -> page = false));
		if (a.entity == null) {
			r.add(SideWindow.heading("Could not spawn in this location"));
		}
		r.add(SideWindow.heading("Move and Rotate"));
		r.add(axis("POSITION X", a.x, a.ox, 10.0, v -> a.x = v));
		r.add(axis("POSITION Y", a.z, a.oz, 10.0, v -> a.z = v));
		r.add(axis("HEIGHT", a.y, a.oy, 12.0, v -> a.y = v));
		r.add(angle("ROTATE Z", Mth.wrapDegrees(a.yaw), Mth.wrapDegrees(a.real ? a.lyaw : a.spawnYaw), v -> a.yaw = (float) v));
		r.add(SideWindow.heading("Pose and Expression"));
		r.add(SideWindow.choice("LOOK AT CAMERA", a.lookHead ? "Head" : "Off", d -> a.lookHead = !a.lookHead)
				.options(new String[] {"Off", "Head"}, a.lookHead ? 1 : 0, i -> a.lookHead = i == 1));
		List<String> names = a.jointNames;
		if (names != null && !names.isEmpty()) {
			r.add(SideWindow.heading("Joint Editor"));
			r.add(SideWindow.choice("EDIT JOINTS", editJoints ? "On" : "Off", d -> editJoints = !editJoints));
			joint = Math.min(joint, names.size() - 1);
			String[] labels = new String[names.size()];
			for (int i = 0; i < labels.length; i++) {
				labels[i] = label(names.get(i));
			}
			r.add(SideWindow.choice("JOINT", joint < 0 ? "Select a joint" : labels[joint],
					d -> joint = Math.floorMod(Math.max(joint, d > 0 ? -1 : 0) + d, names.size()))
					.options(labels, Math.max(0, joint), i -> joint = i));
			if (editJoints) {
				r.add(SideWindow.check("HIDE JOINT HANDLES", hideHandles, "", () -> hideHandles = !hideHandles));
			}
			if (joint >= 0) {
				String jn = names.get(joint);
				float[] j = a.joints.getOrDefault(jn, new float[6]);
				r.add(SideWindow.choice("JOINT TOOL", tool == 0 ? "Move" : "Rotate", d -> tool = 1 - tool));
				String[] ax = {"X", "Y", "Z"};
				for (int k = 0; k < 3; k++) {
					int kk = k;
					if (tool == 1) {
						r.add(angle("ROTATE " + ax[k], j[k], 0.0f, v -> edit(a, jn)[kk] = (float) v));
					} else {
						r.add(SideWindow.slider(SideWindow.SLIDER, "MOVE " + ax[k], SideWindow.fmt("%.2f m", j[3 + k]),
								j[3 + k] + 0.5f, 0.5f, t -> edit(a, jn)[3 + kk] = t - 0.5f));
					}
				}
			}
			if (editJoints) {
				r.add(SideWindow.button("RESET JOINT", joint < 0 ? "Select a joint" : labels[joint], () -> {
					if (joint >= 0) {
						a.joints.remove(names.get(joint));
					}
				}).enabled(joint >= 0));
				r.add(SideWindow.button("RESET JOINTS", "Reset", a.joints::clear));
			}
		}
		r.add(SideWindow.button("RESET ACTOR", "Reset", () -> {
			resetActor(a);
			Toast.show("Actor reset to default");
		}));
		if (!a.real) {
			r.add(SideWindow.button("REMOVE ACTOR", "Remove", () -> remove(selected)));
		}
		return r;
	}

	private static float[] edit(Actor a, String jointName) {
		return a.joints.computeIfAbsent(jointName, k -> new float[6]);
	}

	public static String footer() {
		if (!pageOpen()) {
			return "Select a character in the scene or the list to edit";
		}
		if (editJoints) {
			return jointCount() == 0 ? "Waiting for the character rig"
					: hideHandles ? "Handles hidden: sliders only   H: show handles"
							: "Click a joint   G: move   R: rotate   H: hide handles";
		}
		return "Drag actor to move   Shift: turn   Ctrl: height";
	}

	// ------------------------------------------------------------------ in the picture (spec 6.7, 6.9)

	private static int dragActor = -1;
	private static int dragJoint = -1;
	private static boolean dragMoved;
	private static float lastMx, lastMy, pressMx, pressMy;

	public static boolean dragging() {
		return dragActor >= 0;
	}

	/** {x0, y0, x1, y1, depth} of a character's box on screen, or null. */
	private static float[] screenBox(Actor a) {
		AABB b = a.entity != null ? a.entity.getBoundingBox()
				: new AABB(a.x - 0.3, a.y, a.z - 0.3, a.x + 0.3, a.y + 1.8, a.z + 0.3);
		float x0 = 1e9f, y0 = 1e9f, x1 = -1e9f, y1 = -1e9f, depth = 0;
		int n = 0;
		for (int i = 0; i < 8; i++) {
			float[] p = View.project((i & 1) == 0 ? b.minX : b.maxX, (i & 2) == 0 ? b.minY : b.maxY,
					(i & 4) == 0 ? b.minZ : b.maxZ);
			if (p == null) {
				continue;
			}
			x0 = Math.min(x0, p[0]);
			y0 = Math.min(y0, p[1]);
			x1 = Math.max(x1, p[0]);
			y1 = Math.max(y1, p[1]);
			depth += p[2];
			n++;
		}
		return n < 8 ? null : new float[] {x0, y0, x1, y1, depth / n};
	}

	private static int actorAt(float mx, float my) {
		int best = -1;
		float bestDepth = 1e9f;
		for (int i = 0; i < LIST.size(); i++) {
			float[] b = screenBox(LIST.get(i));
			if (b == null) {
				continue;
			}
			float pad = Math.max(11.0f, 0.13f * (b[3] - b[1]));
			if (mx >= b[0] - pad && mx <= b[2] + pad && my >= b[1] - pad && my <= b[3] + pad && b[4] < bestDepth) {
				bestDepth = b[4];
				best = i;
			}
		}
		return best;
	}

	private static int jointAt(Actor a, float mx, float my) {
		int best = -1;
		float bestD = 14.0f;
		for (int i = 0; a.jointNames != null && i < a.jointNames.size(); i++) {
			double[] w = a.jointPos.get(a.jointNames.get(i));
			float[] p = w == null ? null : View.project(w[0], w[1], w[2]);
			if (p != null) {
				float d = (float) Math.hypot(mx - p[0], my - p[1]);
				if (d <= bestD) {
					bestD = d;
					best = i;
				}
			}
		}
		return best;
	}

	public static void press(float mx, float my) {
		View.update();
		pressMx = mx;
		pressMy = my;
		lastMx = mx;
		lastMy = my;
		dragMoved = false;
		dragJoint = -1;
		if (editingJoints() && !hideHandles) {
			int j = jointAt(sel(), mx, my);
			if (j >= 0) {
				joint = j;
				dragJoint = j;
				dragActor = selected;
				return;
			}
		}
		int hit = actorAt(mx, my);
		if (hit < 0) {
			if (!editingJoints()) {
				page = false;   // a click on nothing closes the page
			}
			return;
		}
		if (hit != selected || !page) {
			selected = hit;
			openPage();
		}
		dragActor = hit;
	}

	public static void drag(float mx, float my, boolean shift, boolean ctrl) {
		if (dragActor < 0 || dragActor >= LIST.size()) {
			return;
		}
		if (!dragMoved && Math.hypot(mx - pressMx, my - pressMy) < 3.0) {
			return;
		}
		dragMoved = true;
		Actor a = LIST.get(dragActor);
		float dx = mx - lastMx, dy = my - lastMy;
		lastMx = mx;
		lastMy = my;
		if (dragJoint >= 0 && a.jointNames != null && dragJoint < a.jointNames.size()) {
			float[] j = edit(a, a.jointNames.get(dragJoint));
			float fine = shift ? 0.25f : 1.0f;
			if (tool == 1) {
				// free turn: 1 degree per unit
				j[0] = Mth.wrapDegrees(j[0] - dy * fine);
				j[1] = Mth.wrapDegrees(j[1] + dx * fine);
			} else {
				float k = (float) (dist(a) * 2.0 * View.tanX / Ui.w()) * fine;
				j[3] = Mth.clamp(j[3] + dx * k, -0.5f, 0.5f);
				j[4] = Mth.clamp(j[4] + dy * k, -0.5f, 0.5f);
			}
			return;
		}
		double k = dist(a) * 2.0 * View.tanX / Ui.w();   // blocks per menu unit at its distance
		if (shift) {
			a.yaw = Mth.wrapDegrees(a.yaw + dx);          // 1 degree per unit
		} else if (ctrl) {
			a.y -= dy * k;
		} else {
			double fl = Math.max(1e-6, Math.sqrt(View.fx * View.fx + View.fz * View.fz));
			double rl = Math.max(1e-6, Math.sqrt(View.rx * View.rx + View.rz * View.rz));
			a.x += (View.rx / rl * dx - View.fx / fl * dy) * k;
			a.z += (View.rz / rl * dx - View.fz / fl * dy) * k;
		}
		if (a.entity != null) {
			place(a);
		}
	}

	private static double dist(Actor a) {
		double dx = a.x - View.px, dy = a.y - View.py, dz = a.z - View.pz;
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	public static void release() {
		if (dragActor >= 0) {
			dragActor = -1;
			dragJoint = -1;
			commit();
		}
	}

	/** Delete / Backspace: resets the selected joint while editing joints, else deletes the selected character. */
	public static void deleteKey() {
		Actor a = sel();
		if (a == null) {
			return;
		}
		if (editingJoints() && joint >= 0 && a.jointNames != null) {
			a.joints.remove(a.jointNames.get(joint));
		} else {
			remove(selected);
		}
		commit();
	}

	/** G / R / H while a character page is open. */
	public static boolean key(char c) {
		if (!pageOpen()) {
			return false;
		}
		switch (c) {
			case 'G' -> tool = 0;
			case 'R' -> tool = 1;
			case 'H' -> hideHandles = !hideHandles;
			default -> {
				return false;
			}
		}
		return editJoints;
	}

	public static void draw(GuiGraphicsExtractor gr, float mx, float my) {
		View.update();
		if (!View.ok) {
			return;
		}
		if (!pageOpen()) {
			for (int i = 0; i < LIST.size(); i++) {
				Actor a = LIST.get(i);
				float h = a.entity != null ? a.entity.getBbHeight() : 1.8f;
				float[] c = View.project(a.x, a.y + h * 0.5, a.z);
				if (c == null) {
					continue;
				}
				boolean isSel = i == selected;
				int col = a.entity == null ? 0xFFFF6969 : (isSel ? 0xFFFFE24D : 0xC8FFFFFF);
				Ui.ring(gr, c[0], c[1], 7.0f, 1.6f, col);
				if (isSel || a.entity == null) {
					double yr = Math.toRadians(a.yaw);
					float[] f = View.project(a.x - Math.sin(yr) * 0.9, a.y + h * 0.5, a.z + Math.cos(yr) * 0.9);
					if (f != null) {
						Ui.line(gr, c[0], c[1], f[0], f[1], 1.6f, col);
					}
					Ui.text(gr, a.entity == null ? a.name + " (spawn failed)" : a.name, c[0] + 11.0f, c[1] + 3.0f - 6.0f,
							Ui.TEXT, col, true);
				}
			}
			return;
		}
		Actor a = sel();
		if (!editJoints || hideHandles || a.jointNames == null) {
			return;
		}
		for (int i = 0; i < a.jointNames.size(); i++) {
			double[] w = a.jointPos.get(a.jointNames.get(i));
			float[] p = w == null ? null : View.project(w[0], w[1], w[2]);
			if (p == null) {
				continue;
			}
			if (i == joint) {
				Ui.disc(gr, p[0], p[1], 6.0f, 0xFFFFE24D);
				Ui.ring(gr, p[0], p[1], 11.0f, 1.5f, 0xFFFFE24D);
				Ui.text(gr, label(a.jointNames.get(i)), p[0] + 14.0f, p[1] - 6.0f, Ui.TEXT, 0xFFFFE24D, true);
			} else {
				Ui.disc(gr, p[0], p[1], 5.0f, 0xC0000000);
				Ui.disc(gr, p[0], p[1], 4.0f, 0xDCF5F5F5);
			}
		}
	}

	/** Menu-unit centre of character i (joint < 0) or of one of its joints, for the background test. */
	public static float[] screenPoint(int i, int jointIndex) {
		View.update();
		Ui.measure();
		Actor a = LIST.get(i);
		if (jointIndex >= 0) {
			double[] w = a.jointNames == null || jointIndex >= a.jointNames.size() ? null
					: a.jointPos.get(a.jointNames.get(jointIndex));
			return w == null ? null : View.project(w[0], w[1], w[2]);
		}
		float h = a.entity != null ? a.entity.getBbHeight() : 1.8f;
		return View.project(a.x, a.y + h * 0.5, a.z);
	}

	/** For the background test: one joint's rotation set directly. */
	public static void testJoint(int i, String part, float rx, float ry, float rz) {
		float[] j = edit(LIST.get(i), part);
		j[0] = rx;
		j[1] = ry;
		j[2] = rz;
		commit();
	}

	public static float[] jointEdit(int i, String part) {
		return LIST.get(i).joints.getOrDefault(part, new float[6]);
	}

	public static int jointIndex(int i, String part) {
		Actor a = LIST.get(i);
		return a.jointNames == null ? -1 : a.jointNames.indexOf(part);
	}

	public static String describe(int i) {
		Actor a = LIST.get(i);
		return String.format(Locale.ROOT, "%s at %.2f %.2f %.2f yaw %.1f, in the world %b, joints %s, edits %d", a.name,
				a.x, a.y, a.z, a.yaw, a.entity != null && a.entity.isAlive(),
				a.jointNames == null ? "not drawn yet" : a.jointNames.toString(), a.joints.size());
	}
}
