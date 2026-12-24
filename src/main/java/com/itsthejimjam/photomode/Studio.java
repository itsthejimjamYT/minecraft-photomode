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

//? if >=1.19.4 {
import com.itsthejimjam.photomode.mixin.DisplayInvoker;
import com.itsthejimjam.photomode.mixin.ItemDisplayInvoker;
//?}
import com.mojang.math.Transformation;
import com.mojang.authlib.GameProfile;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
//? if >=1.21.2 {
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
//?} else {
/*import com.itsthejimjam.photomode.McWorld.EntityRenderState;
import com.itsthejimjam.photomode.McWorld.LivingEntityRenderState;
*///?}
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.resources.Identifier;
//? if >=1.19.4
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.player.PlayerModelPart;
//? if >=1.21.9 {
import net.minecraft.world.entity.player.PlayerSkin;
//?} else
/*import net.minecraft.client.resources.PlayerSkin;*/
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
//? if >=1.21.9
import net.minecraft.client.input.KeyEvent;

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
		EntityType<?> type;        // null = a copy of yourself, or of the player {@link #who}
		GameProfile who;           // another player: the copy has their skin and what they wore when it was added
		final Map<EquipmentSlot, ItemStack> came = new java.util.EnumMap<>(EquipmentSlot.class);
		int parts = -1;            // their skin's outer parts shown, a bit each
		LivingEntity entity;       // null while not in the world
		boolean failed;            // its own mod threw an error when it was to be put in the world
		public double x, y, z;
		public float yaw;
		float spawnYaw;
		double ox, oy, oz;         // where it was when its page opened (slider ranges)
		public boolean lookHead;
		/** IDLE ANIMATION: Off (Held) = the model's clock stands at {@link #heldAge}. */
		boolean idle;
		float heldAge = -1.0f;
		/** The player's own character: never spawned or removed; moved and turned only in the picture. */
		boolean real;
		double lpx, lpy, lpz;      // real: where the player itself stood at the last tick
		float lyaw;
		/** part name -> rotate x, y, z (degrees), move x, y, z (blocks). */
		final Map<String, float[]> joints = new LinkedHashMap<>();
		List<String> jointNames;   // from the game's model, the first time it is drawn
		ModelPart mainRoot;
		Matrix4f bodyCarry;   // how the edits moved the body of its own model (Rig.apply), for an elytra
		final Map<String, double[]> jointPos = new LinkedHashMap<>();
		final Map<String, Rig.Info> info = new LinkedHashMap<>();   // world place of each joint, last frame
		String pose = "Default";
		/** Not null: a placed item (the game's id of it), not a character. */
		String item;
		//? if >=1.19.4 {
		Display.ItemDisplay prop;
		//?} else
		/*PmPropItem prop;   /^ no display entities before 1.19.4: our stand-in ^/*/
		String propSig = "";
		float pitch, roll, size = 1.0f;   // items only
		Actor holder;                     // items: the character that holds it
		EquipmentSlot slot;
		final Map<EquipmentSlot, String> applied = new LinkedHashMap<>();   // characters: what was last put in each slot
		/** Picked on its page: slot -> item id, "" = nothing; a slot not in here has what the character came with. */
		final Map<EquipmentSlot, String> gear = new java.util.EnumMap<>(EquipmentSlot.class);
		/** Your own character: what it is drawn with instead of what you really wear ({@link #drawnGear}). */
		final Map<EquipmentSlot, ItemStack> drawn = new java.util.EnumMap<>(EquipmentSlot.class);

		boolean isItem() {
			return item != null;
		}

		Object[] state() {
			Map<String, float[]> j = new LinkedHashMap<>();
			joints.forEach((k, v) -> j.put(k, v.clone()));
			float[] it = {pitch, roll, size};
			// the player's own character is kept as its offset from where the player stands
			return real ? new Object[] {x - lpx, y - lpy, z - lpz, yaw - lyaw, lookHead, j, it, holder, slot, pose, new LinkedHashMap<>(gear)}
					: new Object[] {x, y, z, yaw, lookHead, j, it, holder, slot, pose, new LinkedHashMap<>(gear)};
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
			float[] it = (float[]) s[6];
			pitch = it[0];
			roll = it[1];
			size = it[2];
			holder = (Actor) s[7];
			slot = (EquipmentSlot) s[8];
			pose = (String) s[9];
			gear.clear();
			gear.putAll((Map<EquipmentSlot, String>) s[10]);
		}
	}

	/** A copy of the player: own skin and skin layers, its own identity in the world. */
	private static final class SelfCopy extends RemotePlayer {
		SelfCopy(ClientLevel level, GameProfile profile) {
			//? if >=1.19 && <1.19.3 {
			/*super(level, profile, null);
			*///?} else
			super(level, profile);
		}

		//? if >=1.20.2 {
		@Override
		public PlayerSkin getSkin() {
		//?} else {
		/*@Override
		public net.minecraft.resources.ResourceLocation getSkinTextureLocation() {
			return getSkin().texture();
		}

		@Override
		public String getModelName() {
			return getSkin().model();
		}

		public PlayerSkin getSkin() {
		*///?}
			var p = Minecraft.getInstance().player;
			return p != null ? McWorld.skin(p) : super.getSkin();
		}

		@Override
		public boolean isModelPartShown(PlayerModelPart part) {
			var p = Minecraft.getInstance().player;
			return p == null || p.isModelPartShown(part);
		}
	}

	/** Another player's copy: their skin, as the server gave it or from the skin saved with the scene. */
	private static final class PlayerCopy extends RemotePlayer {
		private final Actor a;
		private java.util.function.Supplier<PlayerSkin> skin;

		PlayerCopy(ClientLevel level, Actor a) {
			//? if >=1.19 && <1.19.3 {
			/*super(level, a.who, null);
			*///?} else
			super(level, a.who);
			this.a = a;
		}

		//? if >=1.20.2 {
		@Override
		public PlayerSkin getSkin() {
		//?} else {
		/*@Override
		public net.minecraft.resources.ResourceLocation getSkinTextureLocation() {
			return getSkin().texture();
		}

		@Override
		public String getModelName() {
			return getSkin().model();
		}

		public PlayerSkin getSkin() {
		*///?}
			if (a == null) {
				return super.getSkin();
			}
			if (skin == null) {
				var mc = Minecraft.getInstance();
				var info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(McWorld.id(a.who));
				skin = info != null ? McWorld.skin(info) : McWorld.skinLookup(a.who);
			}
			return skin.get();
		}

		@Override
		public boolean isModelPartShown(PlayerModelPart part) {
			return a == null || (a.parts & part.getMask()) != 0;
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
	/**
	 * Your own character moved in the Studio is drawn where the menu put it, but the game culls it by where the player
	 * really stands: once that spot was out of view the character disappeared (James 2026-12-16, "now invisible").
	 * Returns whether the moved character is in view, or null when it is not moved (the game decides).
	 */
	public static Boolean ownCull(Entity entity, net.minecraft.client.renderer.culling.Frustum culler) {
		if (LIST.isEmpty() || !FilterSession.isActive()) {
			return null;
		}
		Actor a = LIST.get(0);
		if (!a.real || a.entity != entity) {
			return null;
		}
		double dx = a.x - a.lpx, dy = a.y - a.lpy, dz = a.z - a.lpz;
		if (dx == 0.0 && dy == 0.0 && dz == 0.0) {
			return null;
		}
		return culler.isVisible(entity.getBoundingBox().move(dx, dy, dz).inflate(1.0));
	}

	/** How far your own character is moved in the Studio (blocks), or null: where the game draws an entity at the
	    place it is handed rather than at its render state's (1.21.2 .. 1.21.8, TakeDrawMixin). */
	public static double[] ownOffset(Entity entity) {
		if (LIST.isEmpty() || !FilterSession.isActive()) {
			return null;
		}
		Actor a = LIST.get(0);
		if (!a.real || a.entity != entity) {
			return null;
		}
		double dx = a.x - a.lpx, dy = a.y - a.lpy, dz = a.z - a.lpz;
		return dx == 0.0 && dy == 0.0 && dz == 0.0 ? null : new double[] {dx, dy, dz};
	}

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

	/** A Studio character's place in the list (for saved timelines), or -1. */
	static int indexOf(Object actor) {
		return actor == null ? -1 : LIST.indexOf(actor);
	}

	static Object byIndex(int i) {
		return i >= 0 && i < LIST.size() ? LIST.get(i) : null;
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

	// The Zelda build's categories are its own game's; these are Minecraft's (from each mob's spawn group).
	private static final String[] CATEGORIES = {"All", "Players", "Villagers & Golems", "Hostile Mobs", "Animals",
			"Water Animals"};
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
				int cat = mc == MobCategory.MONSTER ? 3 : mc == MobCategory.MISC ? 2
						: mc == MobCategory.CREATURE || mc == MobCategory.AMBIENT ? 4 : 5;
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
					.append(st[2]).append(',').append(st[3]).append(',').append(a.lookHead).append(a.pitch).append(',')
					.append(a.roll).append(',').append(a.size).append(',').append(System.identityHashCode(a.holder))
					.append(a.slot).append(a.gear);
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
		double dist = Mc.clamp(hit != null ? hit[3] : 3.0, 1.8, 5.0);
		double[] d = View.ray(sx, sy);
		double dl = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
		// Zelda: 0.9 + 0.4 a character; Minecraft's characters are up to a block wide, so a block each (this mod's choice)
		double side = 0.9 + 1.0 * LIST.size();
		// but where it can be seen: with a long lens that place was outside the picture or under the menu's window
		for (double far = dist; far <= 13.0 && (far == dist || hit == null || far < hit[3] - 0.5); far *= 1.6) {
			double free = freeSide(View.px + d[0] / dl * far, View.pz + d[2] / dl * far, View.py + d[1] / dl * far, NEAR_SIDES);
			if (!Double.isNaN(free)) {
				side = free;
				dist = far;
				break;
			}
		}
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
		double y = groundBelow(a.x, top, a.z, subY - 3.0);
		if (Double.isNaN(y) && hit != null) {
			// a camera up in the air: nothing to stand on within reach, so where the focus point meets the world
			double free = freeSide(hit[0], hit[2], hit[1] + 1.0, FAR_SIDES);
			free = Double.isNaN(free) ? 0.0 : free;
			a.x = hit[0] + View.rx / rl * free;
			a.z = hit[2] + View.rz / rl * free;
			y = groundBelow(a.x, hit[1] + 1.5, a.z, hit[1] - 8.0);
			if (Double.isNaN(y)) {
				y = hit[1];
			}
		}
		if (Double.isNaN(y)) {
			y = groundBelow(a.x, top, a.z, top - 64.0);
		}
		a.y = Double.isNaN(y) ? subY : y;
		a.yaw = (float) Math.toDegrees(Math.atan2(-(View.px - a.x), View.pz - a.z));
		a.spawnYaw = a.yaw;
		LIST.add(a);
		selected = LIST.size() - 1;
		openPage();
		commit();
		Toast.show(name + " added: drag to move, Shift: turn, Ctrl: height");
		return true;
	}

	private static final double[] NEAR_SIDES = {0.9, -0.9, 1.9, -1.9, 2.9, -2.9, 0.0}, FAR_SIDES = {0, 1, -1, 2, -2, 3, -3};

	/** The first of these steps to the camera's right of a place that is in the open part of the picture and not
	 *  taken by another character; NaN = none. */
	private static double freeSide(double x, double z, double y, double[] steps) {
		double rl = Math.max(1e-6, Math.sqrt(View.rx * View.rx + View.rz * View.rz));
		double ux = View.rx / rl, uz = View.rz / rl;
		float[] open = SettingsPanelScreen.freePicture();
		next:
		for (double s : steps) {
			double ax = x + ux * s, az = z + uz * s;
			float[] l = View.project(ax - ux * 0.4, y, az - uz * 0.4), r = View.project(ax + ux * 0.4, y, az + uz * 0.4);
			if (l == null || r == null || l[0] < open[0] || r[0] > open[1]) {
				continue;
			}
			for (Actor o : LIST) {
				if (Math.hypot(o.x - ax, o.z - az) < 0.85 && Math.abs(o.y - y) < 4.0) {
					continue next;
				}
			}
			return s;
		}
		return Double.NaN;
	}

	/** The top of the first block below (x, from, z), not lower than "to"; NaN = none. */
	static double groundBelow(double x, double from, double z, double to) {
		Minecraft mc = Minecraft.getInstance();
		BlockHitResult r = mc.level.clip(new ClipContext(new Vec3(x, from, z), new Vec3(x, to, z),
				ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
		return r.getType() == HitResult.Type.BLOCK ? r.getLocation().y : Double.NaN;
	}

	/** A placed item, by the game's id of it ("minecraft:diamond_sword"): at the focus point, half a block up. */
	public static boolean addItem(String id) {
		if (LIST.size() >= MAX) {
			Toast.show("32 characters is the most");
			return false;
		}
		Item it = McWorld.byId(BuiltInRegistries.ITEM, Identifier.parse(id));
		if (it == null || it == Items.AIR) {
			return false;
		}
		double[] s = beforeWall(focusPoint());
		Actor a = new Actor();
		a.item = id;
		a.name = new ItemStack(it).getHoverName().getString();
		a.x = s[0];
		a.z = s[2];
		double floor = groundBelow(a.x, s[1] + 0.1, a.z, s[1] - 0.5);
		a.y = Double.isNaN(floor) ? s[1] : floor + 0.5;
		View.update();
		a.yaw = (float) Math.toDegrees(Math.atan2(-(View.px - a.x), View.pz - a.z));
		a.spawnYaw = a.yaw;
		LIST.add(a);
		selected = LIST.size() - 1;
		openPage();
		commit();
		Toast.show(a.name + " added: drag to move, Shift: turn, Ctrl: height");
		return true;
	}

	/** Half a block towards the camera: an item right on a wall stood half inside it, in the dark. */
	private static double[] beforeWall(double[] p) {
		double dx = View.px - p[0], dy = View.py - p[1], dz = View.pz - p[2], l = Math.sqrt(dx * dx + dy * dy + dz * dz);
		double k = l < 1.0 ? 0.0 : 0.5 / l;
		return new double[] {p[0] + dx * k, p[1] + dy * k, p[2] + dz * k};
	}

	/** Where the focus point's ray meets the world (else 3 blocks ahead of the camera). */
	static double[] focusPoint() {
		View.update();
		Ui.measure();
		float sx = FilterSession.getFocusU() * Ui.w();
		float sy = (1.0f - FilterSession.getFocusV()) * Ui.h();
		double[] hit = View.ok ? View.hit(sx, sy, 60.0) : null;
		if (hit != null) {
			return hit;
		}
		var p = Minecraft.getInstance().player;
		if (!View.ok) {
			return p == null ? new double[3] : new double[] {p.getX(), p.getY(), p.getZ()};
		}
		double[] d = View.ray(sx, sy);
		double dl = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
		return new double[] {View.px + d[0] / dl * 3.0, View.py + d[1] / dl * 3.0, View.pz + d[2] / dl * 3.0};
	}

	/** Focus Follows Target, the world spot under the + mark (spec 7b.6): at the held autofocus distance (camera
	 *  depth), else where a ray through the mark first meets a block or a thing (to 250 m), else null. */
	static double[] focusHit() {
		View.update();
		Ui.measure();
		if (!View.ok) {
			return null;
		}
		float sx = FilterSession.getFocusU() * Ui.w();
		float sy = (1.0f - FilterSession.getFocusV()) * Ui.h();
		float z = AutoFocus.held();
		if (z > 0.15f && z < 250.0f) {
			double[] d = View.ray(sx, sy);
			return new double[] {View.px + d[0] * z, View.py + d[1] * z, View.pz + d[2] * z};
		}
		double[] hit = View.hit(sx, sy, 250.0);
		return hit == null ? null : new double[] {hit[0], hit[1], hit[2]};
	}

	/** Autofocus: changes when a Studio character or item appears, goes or moves (10 cm steps). */
	static long placeSignature() {
		long sig = 1469598103934665603L;
		for (Actor a : LIST) {
			sig = (sig ^ System.identityHashCode(a)) * 1099511628211L;
			LivingEntity e = a.entity;
			sig = (sig ^ (e != null ? 1 : 0)) * 1099511628211L;
			if (e != null) {
				sig = (sig ^ Math.round(e.getX() * 10.0)) * 1099511628211L;
				sig = (sig ^ Math.round(e.getY() * 10.0)) * 1099511628211L;
				sig = (sig ^ Math.round(e.getZ() * 10.0)) * 1099511628211L;
			}
		}
		return sig;
	}

	/** The Studio character or item under the focus point, or null. */
	static Object actorAtFocus() {
		View.update();
		Ui.measure();
		if (!View.ok) {
			return null;
		}
		int i = actorAt(FilterSession.getFocusU() * Ui.w(), (1.0f - FilterSession.getFocusV()) * Ui.h());
		return i < 0 ? null : LIST.get(i);
	}

	/** Your own live character (the list's first entry), not a placed one. */
	static boolean isOwn(Object actor) {
		return ((Actor) actor).real;
	}

	static String nameOf(Object actor) {
		return ((Actor) actor).name;
	}

	/** The middle of a character (or an item's place); null once it has left the scene. */
	static double[] centreOf(Object actor) {
		Actor a = (Actor) actor;
		if (!LIST.contains(a)) {
			return null;
		}
		if (a.isItem() && a.holder != null) {
			a = a.holder;
		}
		float h = a.isItem() ? 0.0f : a.entity != null ? a.entity.getBbHeight() : 1.8f;
		return new double[] {a.x, a.y + h * 0.5, a.z};
	}

	/** The selected character's place, else the focus point's. */
	static double[] subject() {
		Actor a = sel();
		return a != null ? new double[] {a.x, a.y, a.z} : focusPoint();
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

	/** The players a copy can be made of: those the server lists, those in sight, those in the take shown. */
	private static List<GameProfile> players() {
		Minecraft mc = Minecraft.getInstance();
		Map<UUID, GameProfile> all = new LinkedHashMap<>();
		if (mc.getConnection() != null) {
			//? if >=1.19.3 {
			mc.getConnection().getListedOnlinePlayers().forEach(i -> all.put(McWorld.id(i.getProfile()), i.getProfile()));
			//?} else
			/*mc.getConnection().getOnlinePlayers().forEach(i -> all.put(McWorld.id(i.getProfile()), i.getProfile()));*/
		}
		if (mc.level != null) {
			mc.level.players().forEach(p -> {
				if (p.getId() >= 0) {   // stand-ins and copies have ids below 0
					all.putIfAbsent(McWorld.id(p.getGameProfile()), p.getGameProfile());
				}
			});
		}
		Takes.playersShown().forEach((id, e) -> all.putIfAbsent(id, e.getGameProfile()));
		NAMED.forEach(all::putIfAbsent);
		REMOVED.forEach(all::remove);
		if (mc.player != null) {
			all.remove(mc.player.getUUID());
		}
		List<GameProfile> l = new ArrayList<>(all.values());
		l.sort(Comparator.comparing(McWorld::name, String.CASE_INSENSITIVE_ORDER));
		return l;
	}

	/** That player as they are in the picture now: their stand-in while a take is shown, else they themselves; or null. */
	private static net.minecraft.world.entity.player.Player seen(UUID id) {
		if (Takes.shown()) {
			return Takes.playersShown().get(id);
		}
		var level = Minecraft.getInstance().level;
		return level == null ? null : level.getPlayerByUUID(id);
	}

	/** In view: the copy takes their place (they are not drawn while it is there); else it comes to the focus point. */
	static boolean addPlayer(GameProfile who) {
		var p = seen(McWorld.id(who));
		if (!add(null, McWorld.name(who))) {
			return false;
		}
		Actor a = sel();
		a.who = who;
		if (p != null) {
			for (EquipmentSlot s : EquipmentSlot.values()) {
				a.came.put(s, p.getItemBySlot(s).copy());
			}
			a.parts = 0;
			for (PlayerModelPart part : PlayerModelPart.values()) {
				a.parts |= p.isModelPartShown(part) ? part.getMask() : 0;
			}
			float[] at = View.project(p.getX(), p.getY() + 1.0, p.getZ());
			if (at != null && at[0] >= 0 && at[0] <= Ui.w() && at[1] >= 0 && at[1] <= Ui.h()
					&& p.distanceToSqr(View.px, View.py, View.pz) < 32.0 * 32.0) {   // (this mod's choice)
				a.x = p.getX();
				a.y = p.getY();
				a.z = p.getZ();
				a.yaw = a.spawnYaw = p.yBodyRot;
				openPage();
			}
		}
		committed = snap();   // one step back takes it away again, not to the focus point first
		committedSig = sig();
		return true;
	}

	/** Test: by name. */
	public static String testAddPlayer(String name) {
		for (GameProfile g : players()) {
			if (McWorld.name(g).equals(name)) {
				addPlayer(g);
			}
		}
		return players().stream().map(McWorld::name).toList() + ", scene " + LIST.stream().map(a -> a.name).toList();
	}

	/** Test: the copies of other players, and whether their own skin is there (not one of the game's default ones). */
	public static String testNamed() {
		StringBuilder b = new StringBuilder();
		for (Actor a : LIST) {
			if (a.who != null && a.entity instanceof PlayerCopy p) {
				b.append(a.name).append(" skin ").append(McWorld.skinTexture(McWorld.skin(p))).append("; ");
			}
		}
		return b.toString();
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
		Actor gone = LIST.remove(i);
		despawn(gone);
		for (Actor a : LIST) {
			if (a.holder == gone) {
				a.holder = null;   // what it held lies where it was placed again
				a.slot = null;
			}
		}
		selected = Math.min(selected, LIST.size() - 1);
		page = false;
		commit();
	}

	private static void resetActor(Actor a) {
		a.joints.clear();
		a.gear.clear();
		a.pose = "Default";
		a.pitch = 0.0f;
		a.roll = 0.0f;
		a.size = 1.0f;
		a.lookHead = false;
		a.idle = false;
		a.heldAge = -1.0f;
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
		return a.joints.isEmpty() && a.gear.isEmpty() && !a.lookHead && a.x == a.lpx && a.y == a.lpy && a.z == a.lpz && a.yaw == a.lyaw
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
		Backdrop.remove();
		Effects.clear();
		java.util.Arrays.fill(HIDE, false);
		selected = -1;
		page = false;
		commit();
		Toast.show("Scene cleared");
	}

	/** A new world: the scene and its history go (the old world's characters went with it). */
	public static void forget() {
		for (Actor a : LIST) {
			a.entity = null;
			a.prop = null;
		}
		LIST.clear();
		Backdrop.remove();
		Effects.clear();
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
		Rig.straighten();
	}

	private static void despawn(Actor a) {
		if (!a.real && a.entity != null && world != null) {
			world.removeEntity(a.entity.getId(), Entity.RemovalReason.DISCARDED);
		}
		if (a.prop != null && world != null) {
			world.removeEntity(a.prop.getId(), Entity.RemovalReason.DISCARDED);
		}
		a.prop = null;
		a.propSig = "";
		a.applied.clear();
		a.entity = null;
		a.jointNames = null;
		a.mainRoot = null;
		a.jointPos.clear();
		a.info.clear();
	}

	private static ItemStack stack(String id) {
		Identifier key = id == null ? null : Identifier.tryParse(id);   // (a hand-edited scene can hold anything)
		Item it = key == null ? null : McWorld.byId(BuiltInRegistries.ITEM, key);
		return it == null ? ItemStack.EMPTY : new ItemStack(it);
	}

	private static void spawnItem(Actor a, Minecraft mc) {
		try {
			//? if >=1.19.4 {
			Display.ItemDisplay d = McWorld.create(net.minecraft.world.entity.EntityTypes.ITEM_DISPLAY, mc.level, false);
			if (d == null) {
				return;
			}
			((ItemDisplayInvoker) d).photomode$setItemStack(stack(a.item));
			//?} else
			/*var d = new PmPropItem(mc.level, stack(a.item));   /^ before 1.19.4: no display entities ^/*/
			d.setId(nextId--);
			a.prop = d;
			a.propSig = "";
			placeItem(a);
			McWorld.addEntity(mc.level, d);
		} catch (RuntimeException ex) {
			Photomode.LOGGER.warn("studio: could not place {}", a.name, ex);
			a.prop = null;
			failed(a);
		}
	}

	/** A placed item: its place, and its turn and size (kept in the display's own transformation). */
	private static void placeItem(Actor a) {
		var d = a.prop;
		McWorld.snapTo(d, a.x, a.y, a.z, 0.0f, 0.0f);
		d.setOldPosAndRot();
		//? if <1.19.4 {
		/*d.pose(a.yaw, a.pitch, a.roll, a.size);   /^ our stand-in draws it so (legacy/PropItem) ^/
		*///?} else {
		String sig = a.yaw + "," + a.pitch + "," + a.roll + "," + a.size;
		if (!sig.equals(a.propSig)) {
			a.propSig = sig;
			Quaternionf q = new Quaternionf().rotateY((float) Math.toRadians(180.0f - a.yaw))
					.rotateX((float) Math.toRadians(a.pitch)).rotateZ((float) Math.toRadians(a.roll));
			((DisplayInvoker) d).photomode$setTransformation(new Transformation(new Vector3f(), q,
					new Vector3f(a.size, a.size, a.size), new Quaternionf()));
		}
		d.tick();   // the display takes its new values in its own tick (which a frozen world would not run)
		//?}
	}

	/** What a character has in a slot: the item "put on" it, else its page's pick ("" = nothing); null = what it came with. */
	private static String wants(Actor a, EquipmentSlot s) {
		String want = a.gear.get(s);
		for (Actor it : LIST) {
			if (it.holder == a && it.slot == s) {
				want = it.item;
			}
		}
		return want;
	}

	/** Above 0 while the game reads your own character for the picture. */
	private static int reading;

	public static void reading(Entity e, boolean in) {
		if (e == Minecraft.getInstance().player) {
			reading = in ? 1 : 0;
		}
	}

	/** Your own character is drawn with the gear picked here; what you really wear is the server's to say and stays. */
	public static ItemStack drawnGear(LivingEntity e, EquipmentSlot s) {
		if (reading == 0 || e != Minecraft.getInstance().player || LIST.isEmpty() || !LIST.get(0).real || !FilterSession.isActive()) {
			return null;
		}
		return LIST.get(0).drawn.get(s);
	}

	private static void syncDrawn(Actor a) {
		for (EquipmentSlot s : EquipmentSlot.values()) {
			String want = wants(a, s);
			if (want == null) {
				a.applied.remove(s);
				a.drawn.remove(s);
			} else if (!want.equals(a.applied.get(s))) {
				a.applied.put(s, want);
				a.drawn.put(s, want.isEmpty() ? ItemStack.EMPTY : stack(want));
			}
		}
	}

	// ---- the Gear rows of a character's page

	private static final Map<String, List<ItemEntry>> GEAR = new LinkedHashMap<>();

	/** What can go in a slot, other mods' things too: armor and the like by the items' own data; for the hands, the game's
	 *  Combat and Tools tabs and what mods add (anything else goes through Add Items). */
	private static List<ItemEntry> gearFor(LivingEntity e, EquipmentSlot s) {
		boolean hand = s.getType() == EquipmentSlot.Type.HAND;
		return GEAR.computeIfAbsent(hand ? "hand" : EntityType.getKey(e.getType()) + " " + s.getName(), k -> {
			List<ItemEntry> l = new ArrayList<>();
			if (hand) {
				// anything can be held (James 2026-12-18): every item in the game, other mods' too. The game's Combat and
				// Tools tabs come first (swords, bows ...), then the rest by name; the search bar in the list finds the rest.
				itemTypes();   // has the game fill its tabs
				java.util.Set<Item> in = new java.util.LinkedHashSet<>();
				for (String tab : new String[] {"combat", "tools_and_utilities"}) {
					var t = McWorld.creativeTab(tab);
					if (t != null) {
						McWorld.tabItems(t).forEach(i -> in.add(i.getItem()));
					}
				}
				for (Item i : in) {
					l.add(entry(i));
				}
				List<ItemEntry> other = new ArrayList<>();
				for (Item i : BuiltInRegistries.ITEM) {
					if (!in.contains(i) && i != net.minecraft.world.item.Items.AIR) {
						other.add(entry(i));
					}
				}
				other.sort(Comparator.comparing(ItemEntry::name));
				l.addAll(other);
				return l;
			}
			boolean animal = s.getType() != EquipmentSlot.Type.HUMANOID_ARMOR;
			//? if <1.20.5 {
			/*// an animal's armor is worn in the CHEST slot here, whose type is the people's armor type: an animal is a
			// character whose renderer draws no worn armor (a cow was offered chestplates it can't show)
			// (the head slot keeps the people's list: helmets, heads and pumpkins are drawn by the head layer, as on a villager)
			animal = s != EquipmentSlot.HEAD && !drawsArmor(e);
			*///?}
			for (Item i : BuiltInRegistries.ITEM) {
				if (McWorld.wearable(i, e, s, animal)) {
					l.add(entry(i));
				}
			}
			return l;
		});
	}

	private static ItemEntry entry(Item i) {
		return new ItemEntry(new ItemStack(i).getHoverName().getString(), BuiltInRegistries.ITEM.getKey(i).toString());
	}

	/** The slots whose things are drawn on this character, by what its renderer draws. */
	/** The character's renderer draws worn armor (people, zombies, armor stands ...). */
	private static boolean drawsArmor(LivingEntity e) {
		if (Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(e)
				//? if >=1.21.2 {
				instanceof net.minecraft.client.renderer.entity.LivingEntityRenderer<?, ?, ?> r) {
				//?} else
				/*instanceof net.minecraft.client.renderer.entity.LivingEntityRenderer<?, ?> r) {*/
			for (Object l : ((com.itsthejimjam.photomode.mixin.RendererLayersAccessor) r).photomode$layers()) {
				if (l instanceof net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer) {
					return true;
				}
			}
		}
		return false;
	}

	private static List<EquipmentSlot> gearSlots(LivingEntity e) {
		boolean armor = false, hands = false, mouth = false, head = false;
		if (Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(e)
				//? if >=1.21.2 {
				instanceof net.minecraft.client.renderer.entity.LivingEntityRenderer<?, ?, ?> r) {
				//?} else
				/*instanceof net.minecraft.client.renderer.entity.LivingEntityRenderer<?, ?> r) {*/
			for (Object l : ((com.itsthejimjam.photomode.mixin.RendererLayersAccessor) r).photomode$layers()) {
				armor |= l instanceof net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
				hands |= l instanceof net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
				head |= l instanceof net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
				mouth |= l.getClass().getSimpleName().matches(".*(HeldItem|ArmsItem|CarryingItem).*")   // (names only help outside Fabric's renamed classes)
						|| l instanceof net.minecraft.client.renderer.entity.layers.CrossedArmsItemLayer
						|| l instanceof net.minecraft.client.renderer.entity.layers.FoxHeldItemLayer
						|| l instanceof net.minecraft.client.renderer.entity.layers.DolphinCarryingItemLayer;
			}
		}
		List<EquipmentSlot> s = new ArrayList<>();
		if (hands || mouth) {
			s.add(EquipmentSlot.MAINHAND);
		}
		if (hands) {
			s.add(EquipmentSlot.OFFHAND);
		}
		if (armor || head) {
			s.add(EquipmentSlot.HEAD);
		}
		if (armor) {
			s.add(EquipmentSlot.CHEST);
			s.add(EquipmentSlot.LEGS);
			s.add(EquipmentSlot.FEET);
		}
		for (EquipmentSlot o : McWorld.animalSlots()) {
			// before 1.20.5 the animal slot is the chest one, and only a horse's chest takes animal armor
			if (!s.contains(o) && (o != EquipmentSlot.CHEST || McWorld.animalArmor(e, o)) && !gearFor(e, o).isEmpty()) {
				s.add(o);
			}
		}
		return s;
	}

	private static void gearRows(List<SideWindow.Row> r, Actor a) {
		List<EquipmentSlot> slots = a.entity == null ? List.of() : gearSlots(a.entity);
		if (slots.isEmpty()) {
			return;
		}
		r.add(SideWindow.heading("Gear"));
		boolean lefty = a.entity.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT, two = slots.contains(EquipmentSlot.OFFHAND);
		for (EquipmentSlot s : slots) {
			String label = switch (s) {
				case MAINHAND -> !two ? "HELD ITEM" : lefty ? "LEFT HAND" : "RIGHT HAND";
				case OFFHAND -> lefty ? "RIGHT HAND" : "LEFT HAND";
				default -> McWorld.animalArmor(a.entity, s) ? "ARMOR" : s.getName().toUpperCase(Locale.ROOT);
			};
			String now = wants(a, s);
			// the list's search bar narrows it while it is open (SideWindow); the options array is kept between frames
			List<ItemEntry> l = gearFor(a.entity, s);
			String[] opts = GEAR_OPTS.computeIfAbsent(l, k -> {
				String[] o = new String[k.size() + 2];
				o[0] = "Default";
				o[1] = "None";
				for (int i = 0; i < k.size(); i++) {
					o[i + 2] = k.get(i).name();
				}
				return o;
			});
			int cur = now == null ? 0 : now.isEmpty() ? 1 : -1;
			for (int i = 0; i < l.size() && cur < 0; i++) {
				if (l.get(i).id().equals(now)) {
					cur = i + 2;
				}
			}
			int at = cur;   // -1: something put on from Add Items
			java.util.function.IntConsumer pick = i -> setGear(a, s, i == 0 ? null : i == 1 ? "" : l.get(i - 2).id());
			r.add(SideWindow.choice(label, at >= 0 ? opts[at] : stack(now).getHoverName().getString(),
					d -> pick.accept(Math.floorMod(Math.max(at, 0) + d, opts.length))).options(opts, Math.max(at, 0), pick)
					.searchable(2).reset(() -> setGear(a, s, null)));
		}
	}

	private static final Map<List<ItemEntry>, String[]> GEAR_OPTS = new java.util.IdentityHashMap<>();

	/** id null = what it came with, "" = nothing. */
	static void setGear(Actor a, EquipmentSlot s, String id) {
		for (Actor o : LIST) {
			if (o.holder == a && o.slot == s) {
				o.holder = null;   // what was put there lies where it was placed again
				o.slot = null;
			}
		}
		if (id == null) {
			a.gear.remove(s);
		} else {
			a.gear.put(s, id);
		}
	}

	/** Test: gear by character number, slot name and item id ("-" = default); gives the slots on its page. */
	public static String testGear(int i, String slot, String id) {
		if (slot != null) {
			setGear(LIST.get(i), EquipmentSlot.byName(slot), id.equals("-") ? null : id);
			commit();
		}
		StringBuilder b = new StringBuilder(LIST.get(i).name).append(':');
		for (EquipmentSlot s : gearSlots(LIST.get(i).entity)) {
			b.append(' ').append(s.getName()).append('(').append(gearFor(LIST.get(i).entity, s).size()).append(")=").append(wants(LIST.get(i), s));
		}
		return b.toString();
	}

	public static String testItemCount() {
		int n = 0;
		for (Item i : BuiltInRegistries.ITEM) {
			n += i != net.minecraft.world.item.Items.AIR ? 1 : 0;
		}
		return n + " (a hand offers " + gearFor(LIST.get(0).entity, EquipmentSlot.MAINHAND).size() + ")";
	}

	public static boolean testOffers(int i, String slot, String id) {
		return gearFor(LIST.get(i).entity, EquipmentSlot.byName(slot)).stream().anyMatch(e -> e.id().equals(id));
	}

	/** Test: the search bar of Add Items (2) or Add Player (1) as after a click on it. */
	public static void testTyping(int list) {
		page = false;
		section = list;
		finding = list == 2;
		naming = list == 1;
	}

	public static String testTyped(int list) {
		return list == 2 ? typedItem : typedName;
	}

	public static void testPage(int i) {
		selected = i;
		openPage();
	}

	/** Test: on the open character page, how many items each gear row offers (all of them: the list's own search bar
	 *  narrows them) and whether it has the bar; then a middle click (the row's reset) on row {@code reset} if given. */
	public static String testSearch(String reset) {
		StringBuilder b = new StringBuilder("lists:");
		boolean oldSearch = false;
		for (SideWindow.Row r : pageRows()) {
			if (r.options != null && r.searchPinned >= 0) {
				b.append(' ').append(r.label).append('(').append(r.options.length - 2).append(")=").append(r.value);
			}
			oldSearch |= r.label.equals("Search");
		}
		b.append(oldSearch ? " [OLD SEARCH ROW STILL THERE]" : " [no Search row]");
		if (reset != null) {
			for (SideWindow.Row r : pageRows()) {
				if (r.label.equals(reset) && r.reset != null) {
					r.reset.run();
					commit();
					b.append("; middle click on ").append(reset);
				}
			}
		}
		return b.toString();
	}

	/** Test: Add Items with Type All, Quick Jump as first shown and Search q: rows offered, and the Quick Jump value. */
	public static String testAddItems(String q) {
		boolean pg = page;
		int sec = section, ty = itemType, le = itemLetter;
		page = false;
		section = 2;
		itemType = 0;
		itemLetter = 0;
		typedItem = q;
		int n = 0;
		String jump = "?";
		for (SideWindow.Row r : listRows()) {
			if ("+ Add".equals(r.value)) {
				n++;
			}
			if (r.label.equals("Quick Jump")) {
				jump = r.value;
			}
		}
		page = pg;
		section = sec;
		itemType = ty;
		itemLetter = le;
		typedItem = "";
		return "add items, Quick Jump " + jump + ", search '" + q + "': " + n + " rows";
	}

	public static boolean testRoundTrip() {
		List<String> a = new ArrayList<>(), b = new ArrayList<>();
		writeScene(a);
		readScene(a);
		writeScene(b);
		return a.equals(b);
	}

	private static void syncHeld(Actor a, Minecraft mc) {
		for (EquipmentSlot s : EquipmentSlot.values()) {
			String want = wants(a, s);
			if (!java.util.Objects.equals(want, a.applied.get(s)) || (want == null && a.applied.containsKey(s))) {
				if (want == null) {
					a.applied.remove(s);
					a.entity.setItemSlot(s, a.who != null ? a.came.getOrDefault(s, ItemStack.EMPTY).copy()
							: a.type == null ? mc.player.getItemBySlot(s).copy() : ItemStack.EMPTY);
				} else {
					a.applied.put(s, want);
					a.entity.setItemSlot(s, want.isEmpty() ? ItemStack.EMPTY : stack(want));
				}
			}
		}
	}

	private static void spawn(Actor a, Minecraft mc) {
		if (a.isItem()) {
			if (a.holder == null) {
				spawnItem(a, mc);
			}
			return;
		}
		try {
			LivingEntity e;
			if (a.who != null) {
				e = new PlayerCopy(mc.level, a);
				e.setUUID(UUID.randomUUID());
				for (EquipmentSlot s : EquipmentSlot.values()) {
					e.setItemSlot(s, a.came.getOrDefault(s, ItemStack.EMPTY).copy());
				}
			} else if (a.type == null) {
				e = new SelfCopy(mc.level, mc.player.getGameProfile());
				e.setUUID(UUID.randomUUID());
				for (EquipmentSlot s : EquipmentSlot.values()) {
					e.setItemSlot(s, mc.player.getItemBySlot(s).copy());
				}
			} else if (McWorld.create(a.type, mc.level, false) instanceof LivingEntity le) {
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
			McWorld.snapTo(e, a.x, a.y, a.z, a.yaw, 0.0f);
			a.entity = e;
			place(a);
			McWorld.addEntity(mc.level, e);
		} catch (RuntimeException ex) {
			Photomode.LOGGER.warn("studio: could not add {}", a.name, ex);
			a.entity = null;
			failed(a);
		}
	}

	/** Its own mod won't let it stand here: said once, not tried again at every tick. */
	private static void failed(Actor a) {
		a.failed = true;
		Toast.error(a.name + " can't be shown in the Studio");
	}

	/** Look at Camera: Head. {head turn from the body, pitch}. The head turns as far as the game lets a head turn
	 *  (ESTIMATE: 75 degrees sideways, 60 up / down; Zelda's limits were not found). */
	private static float[] headTo(Actor a, float eyeHeight) {
		double dx = View.px - a.x, dy = View.py - (a.y + eyeHeight), dz = View.pz - a.z;
		float want = (float) Math.toDegrees(Math.atan2(-dx, dz));
		return new float[] {Mc.clamp(Mth.wrapDegrees(want - a.yaw), -75.0f, 75.0f),
				Mc.clamp((float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))), -60.0f, 60.0f)};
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
		McWorld.snapTo(e, a.x, a.y, a.z, a.yaw, pitch);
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
				syncDrawn(a);
				continue;
			}
			if (a.isItem()) {
				if (a.prop != null && (!up || a.holder != null)) {
					despawn(a);
				} else if (up && a.prop == null && a.holder == null && !a.failed) {
					spawnItem(a, mc);
				}
				if (a.prop != null) {
					placeItem(a);
				}
				continue;
			}
			if (up && a.entity == null && !a.failed) {
				spawn(a, mc);
			} else if (!up && a.entity != null) {
				despawn(a);
			}
			if (a.entity != null) {
				place(a);
				syncHeld(a, mc);
			}
		}
		if (up) {
			Effects.tick(mc);
		}
	}

	// ------------------------------------------------------------------ the game's model: joints

	private static String label(String part) {
		return Rig.label(part);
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
			if (found != null && !found.idle) {
				// IDLE ANIMATION Off (Held): the model's own clock (breathing, arm sway, tails) stands still
				EntityRenderState es = (EntityRenderState) state;
				if (found.heldAge < 0.0f) {
					found.heldAge = es.ageInTicks;
				}
				es.ageInTicks = found.heldAge;
			}
			if (found != null && state instanceof LivingEntityRenderState ls) {
				// a placed character's body and head are set in what is drawn: the mob's own tick turns its body
				// after its head (and its head to look around), which shook the body against place() every tick
				ls.bodyRot = found.yaw;
				if (found.lookHead && View.ok) {
					float[] h = headTo(found, ls.eyeHeight);
					ls.yRot = h[0];
					ls.xRot = h[1];
				} else {
					ls.yRot = 0.0f;
					ls.xRot = 0.0f;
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

	/** Right after the game set a model up for drawing: add this character's joint edits. */
	/** A posed character, or one whose joints are open: drawn with the game's own model (see ModelMods). */
	static boolean wantsGameModel(Entity e) {
		if (!FilterSession.isActive()) {
			return false;
		}
		for (int i = 0; i < LIST.size(); i++) {
			Actor a = LIST.get(i);
			if (a.entity == e) {
				return !a.joints.isEmpty() || (i == selected && pageOpen() && editJoints);
			}
		}
		return false;
	}

	/** Model mods (Entity Model Features) hold this one's animation: a Studio character, or anything while time is
	 *  frozen (and not run by HOLD TO UNFREEZE). */
	static boolean holdsAnimation(Entity e) {
		if (!FilterSession.isActive()) {
			return false;
		}
		if (FreeCam.worldFrozen() && !TimeWeather.runHeld()) {
			return true;
		}
		return e.getId() <= -7_000_000;
	}

	//? if >=1.21.2 && <1.21.9 {
	/*// 1.21.2 .. 1.21.8: the character being drawn now (StudioTagMixin) and its own model; the models of its layers are
	// posed while they are drawn and put back after (StudioPoseMixin), as a layer may draw one model several times.
	private static Object drawState;
	private static Model drawMain;

	private static net.minecraft.client.model.geom.PartPose[] drawMainPose;

	/^* From StudioTagMixin, right after the game set the character's own model up (before the joint edits go on). ^/
	public static void drawing(Object state, Model main) {
		drawState = state;
		drawMain = main;
		drawMainPose = null;
		if (main instanceof net.minecraft.client.model.HumanoidModel<?> h && state != null && TAGS.containsKey(state)) {
			drawMainPose = new net.minecraft.client.model.geom.PartPose[] {h.head.storePose(), h.hat.storePose(),
					h.body.storePose(), h.rightArm.storePose(), h.leftArm.storePose(), h.rightLeg.storePose(),
					h.leftLeg.storePose()};
		}
	}

	/^* From StudioCopyMixin: the armour copied the character's model with its edits on; it gets the game's own set-up
	 *  back, and its own edits once as it is drawn (layerIn). ^/
	public static void copied(net.minecraft.client.model.HumanoidModel<?> from, net.minecraft.client.model.HumanoidModel<?> to) {
		if (from != drawMain || drawMainPose == null || to == from) {
			return;
		}
		ModelPart[] parts = {to.head, to.hat, to.body, to.rightArm, to.leftArm, to.rightLeg, to.leftLeg};
		for (int i = 0; i < parts.length; i++) {
			parts[i].loadPose(drawMainPose[i]);
		}
	}

	/^* A model is about to be drawn: its joints as they were, or null when nothing was changed. ^/
	public static net.minecraft.client.model.geom.PartPose[] layerIn(Model model) {
		if (drawState == null || model == drawMain || TAGS.isEmpty() || !TAGS.containsKey(drawState)) {
			return null;
		}
		if (model instanceof net.minecraft.client.model.SkullModelBase) {
			return null;   // a worn head: CustomHeadLayer already placed it on the posed head; its own "head" part posed too = every head edit twice
		}
		List<ModelPart> parts = model.allParts();
		net.minecraft.client.model.geom.PartPose[] before = new net.minecraft.client.model.geom.PartPose[parts.size()];
		for (int i = 0; i < before.length; i++) {
			before[i] = parts.get(i).storePose();
		}
		applyPose(model, drawState, false);
		return before;
	}

	public static void layerOut(Model model, net.minecraft.client.model.geom.PartPose[] before) {
		List<ModelPart> parts = model.allParts();
		for (int i = 0; i < before.length && i < parts.size(); i++) {
			parts.get(i).loadPose(before[i]);
		}
		Rig.apply(model.root(), null, null, null, null);   // bent elbows and knees straight again
	}
	*///?}

	/** @param mainModel the character's own model (not a layer's: armour, held things) */
	//? if >=1.21.9 {
	public static void applyPose(Model<?> model, Object state, boolean mainModel) {
		Actor a = TAGS.get(state);
		ModelPart root = model.root();
	//?} else if >=1.21.2 {
	/*public static void applyPose(Model model, Object state, boolean mainModel) {
		Actor a = TAGS.get(state);
		ModelPart root = model.root();
	*///?} else {
	/*public static void applyPose(Model model, Object state, boolean mainModel) {
		Actor a = TAGS.get(state);
		ModelPart root = McWorld.root(model);
		if (root == null) {
			return;
		}
	*///?}
		if (a == null || a.entity == null) {
			Rig.apply(root, null, null, null, null);   // the elbows and knees of a shared model go straight again
			return;
		}
		//? if <1.21.2
		/*McWorld.keep(root);*/
		boolean first = a.jointNames == null || (mainModel && root != a.mainRoot);
		if (first) {
			// also when another mod swapped the model: its joints are read again
			if (a.jointNames != null && sel() == a) {
				joint = -1;
			}
			a.mainRoot = root;
			a.jointPos.clear();
			a.info.clear();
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
		if (!main && Rig.wornOnBody(root)) {
			Rig.carry(root, a.bodyCarry, 0.125f);   // the game draws the elytra 2 px behind the body
		}
		Matrix4f carry = Rig.apply(root, a.joints, m, a.info, main ? a.jointPos : null);
		if (main) {
			a.bodyCarry = carry;
			List<String> now = Rig.names(root);
			if (!now.equals(a.jointNames)) {
				if (a.jointNames != null && sel() == a) {
					joint = -1;   // the model changed under us (another mod's model in or out)
				}
				a.jointNames = now;
			}
		}
	}

	// ------------------------------------------------------------------ the STUDIO window's rows

	public static String title() {
		return pageOpen() ? sel().name.toUpperCase(Locale.ROOT) : "STUDIO";
	}

	public static List<SideWindow.Row> rows() {
		return pageOpen() ? pageRows() : listRows();
	}

	// ---- the list page: Scene | Add Character | Add Items | Add Effects | Backdrop (spec 6.6)

	private static final String[] SECTIONS = {"Scene", "Add Character", "Add Items", "Add Effects", "Backdrop"};
	private static int section;
	private static final float[] sectionX = new float[SECTIONS.length * 3];   // x0, x1, line of each tab

	/** Every section is shown (placed items: display entities from 1.19.4, our stand-in before, legacy/PropItem). */
	private static boolean sectionShown(int i) {
		return true;
	}

	private static String sectionLabel(int i) {
		return i == 0 ? "Scene (" + LIST.size() + "/" + MAX + ")" : SECTIONS[i];
	}

	private static void drawSections(GuiGraphicsExtractor gr, float x0, float y0, float x1, float y1, float mx,
			float my) {
		float x = x0, line = 0;
		for (int i = 0; i < SECTIONS.length; i++) {
			if (!sectionShown(i)) {
				continue;
			}
			String t = sectionLabel(i);
			float fs = Ui.TEXT * 0.85f;   // fits inside its 13-unit box (the full size ran over its edges)
			float w = Ui.textW(t, fs) + 12.0f;
			if (x + w > x1 && x > x0) {
				x = x0;
				line++;
			}
			float ty = y0 + line * 15.0f;
			boolean hot = mx >= x && mx < x + w && my >= ty && my < ty + 14.0f;
			if (i == section) {
				Ui.fill(gr, x, ty + 1.0f, x + w - 3.0f, ty + 14.0f, 0xFFFFE24D);
			} else {
				Ui.frame(gr, x, ty + 1.0f, x + w - 3.0f, ty + 14.0f, 1.0f, hot ? 0xFFFFFFFF : 0x55FFFFFF);
			}
			Ui.text(gr, t, x + 4.5f, ty + 7.5f - fs * 0.5f - 0.5f, fs, i == section ? 0xFF000000 : (hot ? 0xFFFFFFFF : 0xFFBBBBBB), false);
			sectionX[i * 3] = x;
			sectionX[i * 3 + 1] = x + w;
			sectionX[i * 3 + 2] = ty;
			x += w;
		}
	}

	private static void sectionMouse(int phase, float mx, float my, float x0, float y0, float x1, float y1) {
		if (phase != 0) {
			return;
		}
		for (int i = 0; i < SECTIONS.length; i++) {
			if (sectionShown(i) && mx >= sectionX[i * 3] && mx < sectionX[i * 3 + 1] && my >= sectionX[i * 3 + 2]
					&& my < sectionX[i * 3 + 2] + 15.0f) {
				section = i;
			}
		}
	}

	/** For the background test. */
	public static void setSection(int i) {
		section = Mc.clamp(i, 0, SECTIONS.length - 1);
		section = sectionShown(section) ? section : 0;
		page = false;
	}

	private record ItemEntry(String name, String id) {
	}

	// ---- Hide Players / Monsters / Villagers / Animals (spec 6.6: Zelda's Hide Link / Monsters / NPCs / Animals)
	public static final String[] HIDE_LABELS = {"Hide Players", "Hide Monsters", "Hide Villagers", "Hide Animals", "Hide Name Tags"};
	static final boolean[] HIDE = new boolean[HIDE_LABELS.length];

	static boolean anyHidden() {
		return HIDE[0] || HIDE[1] || HIDE[2] || HIDE[3] || HIDE[4];
	}

	/** Names over players, named mobs and copies are left out of the picture. */
	public static boolean hideTags() {
		return HIDE[4] && FilterSession.isActive();
	}

	// ---- Add Character > Username: any player's skin, looked up where the game itself looks skins up (James 2026-12-16)
	private static final java.util.Set<UUID> REMOVED = new java.util.HashSet<>();   // taken off the Players list by hand
	private static final Map<UUID, GameProfile> NAMED = new LinkedHashMap<>();   // those looked up since the game started
	private static boolean naming;
	private static boolean looking;
	private static String typedName = "";

	/** A username is being typed: every key belongs to it. */
	static boolean naming() {
		return naming && section == 1 && !page || finding && (page || section == 2);
	}

	static void stopNaming() {
		naming = false;
		finding = false;
	}

	// ---- Search: part of an item's name, typed; narrows the gear lists and Add Items (James 2026-12-17)
	private static boolean finding;
	private static String typedItem = "";

	private static boolean found(String name) {
		return typedItem.isEmpty() || name.toLowerCase(Locale.ROOT).contains(typedItem.toLowerCase(Locale.ROOT));
	}

	private static SideWindow.Row searchRow() {
		return SideWindow.button("Search", finding ? typedItem + "_" : typedItem,
				() -> finding = true).field().reset(() -> {
					typedItem = "";
					finding = false;
				});
	}

	static void nameChar(int c) {
		if (finding && (page || section == 2)) {
			if (typedItem.length() < 24 && (c == ' ' || c == '_' || c == '-' || Character.isLetterOrDigit(c))) {
				typedItem += (char) c;
			}
			return;
		}
		if (typedName.length() < 16 && (c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '_')) {
			typedName += (char) c;
		}
	}

	static void nameKey(KeyEvent e) {
		if (finding && (page || section == 2)) {
			int k = Input.key(e);
			if (e.isEscape() || k == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || k == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) {
				finding = false;
			} else if (k == org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE) {
				typedItem = typedItem.substring(0, Math.max(0, typedItem.length() - 1));
			}
			return;
		}
		if (e.isEscape()) {
			naming = false;
		} else if (Input.key(e) == org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE) {
			typedName = typedName.substring(0, Math.max(0, typedName.length() - 1));
		} else if (e.isPaste()) {
			Minecraft.getInstance().keyboardHandler.getClipboard().trim().chars().forEach(Studio::nameChar);
		} else if (Input.key(e) == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || Input.key(e) == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) {
			naming = false;
			if (!typedName.isEmpty()) {
				lookUp(typedName);
			}
		}
	}

	private static void lookUp(String name) {
		if (Dialogs.testOff) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		looking = true;
		java.util.concurrent.CompletableFuture.supplyAsync(() -> {
			UUID[] id = new UUID[1];
			Exception[] no = new Exception[1];
			//? if >=1.21.9 {
			mc.services().profileRepository().findProfilesByNames(new String[] {name}, new com.mojang.authlib.ProfileLookupCallback() {
				@Override
				public void onProfileLookupSucceeded(String n, UUID u) {
					id[0] = u;
				}

				@Override
				public void onProfileLookupFailed(String n, Exception e) {
					no[0] = e;
				}
			});
			//?} else if >=1.20.4 {
			/*new com.mojang.authlib.yggdrasil.YggdrasilAuthenticationService(mc.getProxy()).createProfileRepository()
					.findProfilesByNames(new String[] {name}, new com.mojang.authlib.ProfileLookupCallback() {
				@Override
				public void onProfileLookupSucceeded(GameProfile g) {
					id[0] = g.getId();
				}

				@Override
				public void onProfileLookupFailed(String n, Exception e) {
					no[0] = e;
				}
			});
			*///?} else {
			/*new com.mojang.authlib.yggdrasil.YggdrasilAuthenticationService(mc.getProxy()).createProfileRepository()
					.findProfilesByNames(new String[] {name}, com.mojang.authlib.Agent.MINECRAFT, new com.mojang.authlib.ProfileLookupCallback() {
				@Override
				public void onProfileLookupSucceeded(GameProfile g) {
					id[0] = g.getId();
				}

				@Override
				public void onProfileLookupFailed(GameProfile g, Exception e) {
					no[0] = e;
				}
			});
			*///?}
			if (id[0] == null) {
				//? if <26.3 {
				if (no[0] instanceof com.mojang.authlib.yggdrasil.ProfileNotFoundException) {
				//?} else
				/*if (no[0] instanceof com.mojang.authlib.services.ProfileNotFoundException) {*/
					return java.util.Optional.<GameProfile>empty();
				}
				throw new IllegalStateException("name lookup failed", no[0]);
			}
			//? if >=1.21.9 {
			var r = mc.services().sessionService().fetchProfile(id[0], true);
			//?} else if >=1.20.4 {
			/*var r = mc.getMinecraftSessionService().fetchProfile(id[0], true);
			*///?} else {
			/*GameProfile filled = mc.getMinecraftSessionService().fillProfileProperties(new GameProfile(id[0], null), true);
			var r = filled.getProperties().isEmpty() ? null : new Object() {
				GameProfile profile() {
					return filled;
				}
			};
			*///?}
			if (r == null) {
				throw new IllegalStateException("skin lookup failed");
			}
			return java.util.Optional.of(r.profile());
		//? if >=1.21.2 {
		}, net.minecraft.util.Util.ioPool()).whenCompleteAsync((r, e) -> {
		//?} else
		/*}, net.minecraft.Util.ioPool()).whenCompleteAsync((r, e) -> {*/
			looking = false;
			if (e != null) {
				org.slf4j.LoggerFactory.getLogger("photomode").warn("[Photomode] username lookup", e);
				Toast.show("Can't reach Minecraft's servers");
			} else if (r.isEmpty()) {
				Toast.show("No player named " + name);
			} else {
				GameProfile g = r.get();
				typedName = "";
				if (mc.player != null && McWorld.id(g).equals(mc.player.getUUID())) {
					if (FilterSession.isActive()) {
						addSelf();
					}
					return;
				}
				NAMED.put(McWorld.id(g), g);
				REMOVED.remove(McWorld.id(g));
				if (FilterSession.isActive()) {   // photo mode closed meanwhile: it waits in the list
					addPlayer(g);
				}
			}
		}, mc);
	}

	/** Test: IDLE ANIMATION of the last placed character. */
	/** Test: open a section of the list page (3 effects, 4 backdrop) and drag a handle (axis 0 = the ring). */
	public static String testGizmo(int sec, int what, int axis, float ddx, float ddy, boolean shift, boolean ctrl) {
		page = false;
		section = sec;
		float[] p = Gizmo.testPoint(what, what == 2 ? Math.max(0, Effects.editing()) : 0, axis);
		if (p == null) {
			return "off screen";
		}
		float[] c = Gizmo.testPoint(what, what == 2 ? Math.max(0, Effects.editing()) : 0, 0);
		// grab an arrow a little inside its tip, the ring at its centre
		float gx = axis == 0 ? p[0] : c[0] + (p[0] - c[0]) * 0.8f, gy = axis == 0 ? p[1] : c[1] + (p[1] - c[1]) * 0.8f;
		String held = Gizmo.testDrag(gx, gy, gx + ddx, gy + ddy, shift, ctrl);
		return "held " + held + String.format(java.util.Locale.ROOT, "; backdrop %.2f %.2f %.2f turn %.1f; fx %s",
				Backdrop.x, Backdrop.y, Backdrop.z, Backdrop.turn, Effects.testGizmo("show"));
	}

	public static void testSection(int sec) {
		page = false;
		section = sec;
	}

	public static void testDelete() {
		deleteKey();
	}

	public static void testIdle(boolean on) {
		Actor a = LIST.get(LIST.size() - 1);
		a.idle = on;
		a.heldAge = -1.0f;
	}

	public static void testHide(int i, boolean on) {
		HIDE[i] = on;
	}

	/** A thing of the world (never a Studio character) that one of the hide switches leaves out of the picture. */
	public static boolean hiddenInPicture(Entity e) {
		if (e instanceof net.minecraft.world.entity.player.Player && e.getId() > -7_000_000 && FilterSession.isActive()) {
			UUID id = Takes.recordedId(e);
			for (Actor a : LIST) {
				if (a.who != null && McWorld.id(a.who).equals(id)) {
					return true;   // their copy stands in for them
				}
			}
		}
		if (!anyHidden() || !FilterSession.isActive() || e.getId() <= -7_000_000) {
			return false;
		}
		if (e instanceof net.minecraft.world.entity.player.Player) {
			return HIDE[0];
		}
		if (e instanceof net.minecraft.world.entity.npc.Npc) {
			return HIDE[2];
		}
		if (e instanceof net.minecraft.world.entity.monster.Enemy) {
			return HIDE[1];
		}
		var cat = e.getType().getCategory();
		return HIDE[3] && cat != net.minecraft.world.entity.MobCategory.MISC && cat != net.minecraft.world.entity.MobCategory.MONSTER;
	}

	// ---- Add Items: Type = the game's own creative-inventory tabs
	private static List<net.minecraft.world.item.CreativeModeTab> itemTabs;
	private static List<java.util.Set<String>> itemTabIds;
	private static int itemType;

	public static String[] itemTypes() {
		var mc = Minecraft.getInstance();
		if (itemTabs == null && mc.level != null && mc.player != null) {
			try {
				List<net.minecraft.world.item.CreativeModeTab> tabs = new ArrayList<>();
				List<java.util.Set<String>> ids = new ArrayList<>();
				for (var tab : McWorld.creativeTabs()) {
					var shown = McWorld.tabItems(tab);
					if (shown.isEmpty()) {
						continue;
					}
					java.util.Set<String> in = new java.util.HashSet<>();
					for (ItemStack s : shown) {
						in.add(BuiltInRegistries.ITEM.getKey(s.getItem()).toString());
					}
					tabs.add(tab);
					ids.add(in);
				}
				itemTabs = tabs;
				itemTabIds = ids;
			} catch (RuntimeException ex) {
				Photomode.LOGGER.warn("studio: creative tabs not read", ex);
			}
		}
		if (itemTabs == null) {
			return new String[] {"All"};
		}
		String[] t = new String[itemTabs.size() + 1];
		t[0] = "All";
		for (int i = 0; i < itemTabs.size(); i++) {
			t[i + 1] = itemTabs.get(i).getDisplayName().getString();
		}
		return t;
	}

	/** Test: how many items a Type holds. */
	public static int testItemsOfType(int type) {
		itemTypes();
		return type == 0 || itemTabIds == null ? items().size() : itemTabIds.get(type - 1).size();
	}

	private static List<ItemEntry> items;
	private static int itemLetter;
	private static final String[] LETTERS = "All A B C D E F G H I J K L M N O P Q R S T U V W X Y Z".split(" ");

	private static List<ItemEntry> items() {
		if (items == null) {
			List<ItemEntry> c = new ArrayList<>();
			for (Item it : BuiltInRegistries.ITEM) {
				if (it != Items.AIR) {
					c.add(new ItemEntry(new ItemStack(it).getHoverName().getString(), BuiltInRegistries.ITEM.getKey(it).toString()));
				}
			}
			c.sort(Comparator.comparing(ItemEntry::name));
			items = c;
		}
		return items;
	}

	private static boolean jumpHas(String name) {
		char c = Character.toUpperCase(name.isEmpty() ? 'A' : name.charAt(0));
		return jump == 0 || jump == (c < 'E' ? 1 : c < 'I' ? 2 : c < 'M' ? 3 : c < 'Q' ? 4 : c < 'U' ? 5 : 6);
	}

	private static List<SideWindow.Row> listRows() {
		List<SideWindow.Row> r = new ArrayList<>();
		r.add(SideWindow.custom("@sections", 31.0f, Studio::drawSections, Studio::sectionMouse));
		boolean full = LIST.size() >= MAX;
		if (section == 0) {
			for (int i = 0; i < LIST.size(); i++) {
				int idx = i;
				SideWindow.Row row = SideWindow.button((i + 1) + ": " + LIST.get(i).name, "Edit", () -> {
					selected = idx;
					openPage();
				}).shown(LIST.get(i).name);
				r.add(LIST.get(i).real ? row : row.second("Remove", () -> remove(idx)));
			}
			r.add(SideWindow.button("Scene Backup", "Save", SaveStates::saveScene).second("Load Last",
					SaveStates::loadLastScene));
			if (LIST.size() > (LIST.isEmpty() || !LIST.get(0).real ? 0 : 1) || !sig().equals(restSig()) || Backdrop.on()
					|| Effects.count() > 0 || anyHidden()) {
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
			for (int h = 0; h < HIDE.length; h++) {
				int k = h;
				r.add(SideWindow.choice(HIDE_LABELS[h], HIDE[h] ? "On" : "Off", d -> HIDE[k] = !HIDE[k]).reset(() -> HIDE[k] = false));
			}
		} else if (section == 1) {
			r.add(SideWindow.choice("Category", CATEGORIES[category],
					d -> category = Math.floorMod(category + d, CATEGORIES.length)).options(CATEGORIES, category,
							i -> category = i).reset(() -> category = 0));
			r.add(SideWindow.choice("Quick Jump", JUMPS[jump], d -> jump = Math.floorMod(jump + d, JUMPS.length))
					.options(JUMPS, jump, i -> jump = i).reset(() -> jump = 0));
			// "All": every group under its own heading, names A to Z inside each
			for (int cat = 1; cat < CATEGORIES.length; cat++) {
				if (category != 0 && category != cat) {
					continue;
				}
				List<SideWindow.Row> rows = new ArrayList<>();
				if (cat == 1) {
					var p = Minecraft.getInstance().player;
					// "Add Player": a search bar; type a name, Enter looks the skin up and adds them (James 2026-12-19)
					rows.add(SideWindow.button("Add Player", looking ? "Loading..." : naming ? typedName + "_" : typedName,
							() -> naming = !looking).field().enabled(!full).reset(() -> {
								typedName = "";
								naming = false;
							}));
					rows.add(SideWindow.button(p == null ? "You" : p.getName().getString(), "+ Add", Studio::addSelf)
							.enabled(!full));
					for (GameProfile g : players()) {
						if (jumpHas(McWorld.name(g))) {
							UUID id = McWorld.id(g);
							rows.add(SideWindow.button("player " + id, "+ Add", () -> addPlayer(g)).shown(McWorld.name(g))
									.enabled(!full).second("Remove", () -> {
										// off the list, and their copies out of the scene (James 2026-12-19)
										NAMED.remove(id);
										REMOVED.add(id);
										for (int i = LIST.size() - 1; i >= 0; i--) {
											GameProfile w = LIST.get(i).who;
											if (w != null && McWorld.id(w).equals(id)) {
												remove(i);
											}
										}
									}));
						}
					}
				}
				for (Entry e : catalog()) {
					if (e.category != cat) {
						continue;
					}
					if (!jumpHas(e.name)) {
						continue;
					}
					rows.add(SideWindow.button(e.name, "+ Add", () -> add(e.type, e.name)).enabled(!full));
				}
				if (!rows.isEmpty()) {
					if (category == 0) {
						r.add(SideWindow.heading(CATEGORIES[cat]));
					}
					r.addAll(rows);
				}
			}
		} else if (section == 2) {
			r.add(searchRow());   // the search bar on top (James 2026-12-19)
			String[] types = itemTypes();
			itemType = Math.min(itemType, types.length - 1);
			r.add(SideWindow.choice("Type", types[itemType], d -> itemType = Math.floorMod(itemType + d, types.length))
					.options(types, itemType, i -> itemType = i).reset(() -> itemType = 0));
			java.util.Set<String> inType = itemType > 0 ? itemTabIds.get(itemType - 1) : null;
			r.add(SideWindow.choice("Quick Jump", LETTERS[itemLetter],
					d -> itemLetter = Math.floorMod(itemLetter + d, LETTERS.length)).options(LETTERS, itemLetter,
							i -> itemLetter = i).reset(() -> itemLetter = 0));
			char want = itemLetter == 0 ? 0 : LETTERS[itemLetter].charAt(0);
			for (ItemEntry e : items()) {
				if (!e.name.isEmpty() && (want == 0 || Character.toUpperCase(e.name.charAt(0)) == want) && found(e.name)
						&& (inType == null || inType.contains(e.id))) {
					r.add(SideWindow.button(e.id, "+ Add", () -> addItem(e.id)).shown(e.name).enabled(!full));
				}
			}
		} else if (section == 3) {
			Effects.rows(r);
		} else {
			Backdrop.rows(r);
		}
		return r;
	}

	private static SideWindow.Row axis(String label, double value, double origin, double half,
			java.util.function.DoubleConsumer set) {
		return SideWindow.slider(SideWindow.SLIDER, label, SideWindow.fmt("%.2f m", value),
				(float) Mc.clamp((value - origin + half) / (2.0 * half), 0.0, 1.0), 0.5f,
				t -> set.accept(origin - half + 2.0 * half * t));
	}

	private static SideWindow.Row angle(String label, float value, float def, java.util.function.DoubleConsumer set) {
		return SideWindow.slider(SideWindow.SLIDER, label, SideWindow.fmt("%.2f°", value), (value + 180.0f) / 360.0f,
				(def + 180.0f) / 360.0f, t -> set.accept(t * 360.0f - 180.0f));
	}

	private static int holderPick;
	private static int customPick;

	/** The characters an item can be put on: those in the world. */
	private static List<Actor> holders() {
		List<Actor> h = new ArrayList<>();
		for (Actor a : LIST) {
			if (!a.isItem() && a.entity != null) {
				h.add(a);
			}
		}
		return h;
	}

	private static void itemRows(List<SideWindow.Row> r, Actor a) {
		if (a.holder == null) {
			r.add(SideWindow.heading("Move and Rotate"));
			r.add(axis("POSITION X", a.x, a.ox, 10.0, v -> a.x = v));
			r.add(axis("POSITION Y", a.z, a.oz, 10.0, v -> a.z = v));
			r.add(axis("HEIGHT", a.y, a.oy, 12.0, v -> a.y = v));
			r.add(angle("ROTATE X", a.pitch, 0.0f, v -> a.pitch = (float) v));
			r.add(angle("ROTATE Y", a.roll, 0.0f, v -> a.roll = (float) v));
			r.add(angle("ROTATE Z", Mth.wrapDegrees(a.yaw), Mth.wrapDegrees(a.spawnYaw), v -> a.yaw = (float) v));
			// this mod's own row: 0.1 .. 4 times the item's size, log scale
			double lo = Math.log(0.1), hi = Math.log(4.0);
			r.add(SideWindow.slider(SideWindow.SLIDER, "SIZE", SideWindow.fmt("%.0f%%", a.size * 100.0f),
					(float) ((Math.log(a.size) - lo) / (hi - lo)), (float) ((0.0 - lo) / (hi - lo)),
					t -> a.size = (float) Math.exp(lo + (hi - lo) * t)));
		}
		r.add(SideWindow.heading("Put It On a Character"));
		List<Actor> hs = holders();
		if (hs.isEmpty()) {
			r.add(SideWindow.heading("Add a character first"));
		} else {
			if (a.holder != null) {
				holderPick = Math.max(0, hs.indexOf(a.holder));
			}
			holderPick = Math.min(holderPick, hs.size() - 1);
			if (hs.size() > 1) {
				String[] names = new String[hs.size()];
				for (int i = 0; i < names.length; i++) {
					names[i] = hs.get(i).name;
				}
				r.add(SideWindow.choice("CHARACTER", names[holderPick],
						d -> holderPick = Math.floorMod(holderPick + d, names.length)).options(names, holderPick,
								i -> holderPick = i).reset(() -> holderPick = 0));
			}
			Actor h = hs.get(holderPick);
			boolean lefty = h.entity.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT;
			EquipmentSlot right = lefty ? EquipmentSlot.OFFHAND : EquipmentSlot.MAINHAND;
			EquipmentSlot left = lefty ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
			String[] labels = {"Move to Right Hand", "Move to Left Hand", "Move to Head"};
			EquipmentSlot[] slots = {right, left, EquipmentSlot.HEAD};
			for (int i = 0; i < 3; i++) {
				EquipmentSlot sl = slots[i];
				boolean there = a.holder == h && a.slot == sl;
				r.add(SideWindow.button(labels[i], there ? "Drop" : "Move", () -> {
					if (there) {
						a.holder = null;
						a.slot = null;
					} else {
						for (Actor o : LIST) {
							if (o != a && o.holder == h && o.slot == sl) {
								o.holder = null;   // one thing a hand
								o.slot = null;
							}
						}
						a.holder = h;
						a.slot = sl;
					}
				}));
			}
		}
		r.add(SideWindow.button("REMOVE ITEM", "Remove", () -> remove(selected)));
	}

	private static List<SideWindow.Row> pageRows() {
		List<SideWindow.Row> r = new ArrayList<>();
		Actor a = sel();
		r.add(SideWindow.button("Character List", "Back", () -> page = false));
		if (a.isItem()) {
			itemRows(r, a);
			return r;
		}
		if (a.entity == null) {
			r.add(SideWindow.heading("Could not spawn in this location"));
		}
		r.add(SideWindow.heading("Move and Rotate"));
		r.add(axis("POSITION X", a.x, a.ox, 10.0, v -> a.x = v));
		r.add(axis("POSITION Y", a.z, a.oz, 10.0, v -> a.z = v));
		r.add(axis("HEIGHT", a.y, a.oy, 12.0, v -> a.y = v));
		float[] whole = a.joints.getOrDefault("root", new float[6]);
		r.add(angle("ROTATE X", whole[0], 0.0f, v -> edit(a, "root")[0] = (float) v));
		r.add(angle("ROTATE Y", whole[2], 0.0f, v -> edit(a, "root")[2] = (float) v));
		r.add(angle("ROTATE Z", Mth.wrapDegrees(a.yaw), Mth.wrapDegrees(a.real ? a.lyaw : a.spawnYaw), v -> a.yaw = (float) v));
		gearRows(r, a);
		List<String> names = a.jointNames;
		r.add(SideWindow.heading("Pose"));
		// IDLE ANIMATION row removed (James 2026-12-16); characters stay held (a.idle stays false)
		if (names != null && names.contains("left_arm") && names.contains("torso")) {
			// spec 6.10: Default, the character's own game poses, other characters' from the pose bank as
			// "{label} ({source})", then the shared poses
			List<String> shared = Poses.sharedNames();
			String own = PoseBank.sourceOf(a.type);
			List<PoseBank.Entry> bank = new ArrayList<>();
			for (PoseBank.Entry e : PoseBank.entries()) {
				if (e.source().equals(own)) {
					bank.add(e);
				}
			}
			for (PoseBank.Entry e : PoseBank.entries()) {
				if (!e.source().equals(own)) {
					bank.add(e);
				}
			}
			String[] opts = new String[1 + bank.size() + shared.size()];
			opts[0] = "Default";
			for (int i = 0; i < bank.size(); i++) {
				opts[1 + i] = bank.get(i).shown(own);
			}
			for (int i = 0; i < shared.size(); i++) {
				opts[1 + bank.size() + i] = shared.get(i);
			}
			int cur = Math.max(0, java.util.Arrays.asList(opts).indexOf(a.pose));
			java.util.function.IntConsumer pick = i -> {
				a.pose = opts[i];
				a.joints.clear();
				if (i > 0 && i <= bank.size()) {
					a.joints.putAll(PoseBank.jointsFor(bank.get(i - 1), a.info));
				} else if (i > bank.size()) {
					a.joints.putAll(Poses.shared(opts[i]));
				}
			};
			r.add(SideWindow.choice("POSE", opts[cur], d -> pick.accept(Math.floorMod(cur + d, opts.length)))
					.options(opts, cur, pick).reset(() -> pick.accept(0)));
		}
		r.add(SideWindow.choice("LOOK AT CAMERA", a.lookHead ? "Head" : "Off", d -> a.lookHead = !a.lookHead)
				.options(new String[] {"Off", "Head"}, a.lookHead ? 1 : 0, i -> a.lookHead = i == 1)
				.reset(() -> a.lookHead = false));
		if (names != null && !names.isEmpty()) {
			r.add(SideWindow.heading("Joint Editor"));
			r.add(SideWindow.choice("EDIT JOINTS", editJoints ? "On" : "Off", d -> editJoints = !editJoints)
					.reset(() -> editJoints = false));
			joint = Math.min(joint, names.size() - 1);
			String[] labels = new String[names.size()];
			for (int i = 0; i < labels.length; i++) {
				labels[i] = label(names.get(i));
			}
			r.add(SideWindow.choice("JOINT", joint < 0 ? "Select a joint" : labels[joint],
					d -> joint = Math.floorMod(Math.max(joint, d > 0 ? -1 : 0) + d, names.size()))
					.options(labels, Math.max(0, joint), i -> joint = i).reset(() -> joint = -1));
			if (editJoints) {
				r.add(SideWindow.check("HIDE JOINT HANDLES", hideHandles, "", () -> hideHandles = !hideHandles)
						.reset(() -> hideHandles = false));
			}
			if (joint >= 0) {
				String jn = names.get(joint);
				float[] j = a.joints.getOrDefault(jn, new float[6]);
				r.add(SideWindow.choice("JOINT TOOL", tool == 0 ? "Move" : "Rotate", d -> tool = 1 - tool).reset(() -> tool = 1));
				String[] ax = {"X", "Y", "Z"};
				for (int k = 0; k < 3; k++) {
					int kk = k;
					if (tool == 1) {
						r.add(angle("JOINT ROTATE " + ax[k], j[k], 0.0f, v -> edit(a, jn)[kk] = (float) v)
								.shown("ROTATE " + ax[k]));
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
				r.add(SideWindow.button("RESET JOINTS", "Reset", () -> {
					a.joints.keySet().removeIf(k -> !k.equals("root"));
					a.pose = "Default";
				}));
			}
			List<String> custom = Poses.customNames();
			customPick = Math.max(0, Math.min(customPick, custom.size() - 1));
			String picked = custom.isEmpty() ? null : custom.get(customPick);
			String[] copts = custom.isEmpty() ? new String[] {"None saved"} : custom.toArray(new String[0]);
			java.util.function.IntConsumer use = i -> {
				if (!custom.isEmpty()) {
					customPick = Math.floorMod(i, custom.size());
					String n = custom.get(customPick);
					a.joints.clear();
					a.joints.putAll(Poses.custom(n));
					a.pose = "Default";
					Toast.show(n + " loaded");
				}
			};
			r.add(SideWindow.choice("CUSTOM POSE", picked == null ? "None saved" : picked, d -> use.accept(customPick + d))
					.options(copts, customPick, use).reset(() -> {
						a.joints.clear();
						a.pose = "Default";
					}).enabled(picked != null));
			r.add(SideWindow.button("SAVE CUSTOM POSE", "Save", () -> {
				String n = Poses.saveCustom(a.joints);
				customPick = Poses.customNames().indexOf(n);
				Toast.show(n + " saved");
			}));
			r.add(SideWindow.button("DELETE CUSTOM POSE", picked == null ? "None" : picked, () -> {
				if (picked != null) {
					Poses.deleteCustom(picked);
					Toast.show(picked + " deleted");
				}
			}).enabled(picked != null));
		}
		if (!a.real && a.entity instanceof net.minecraft.world.entity.monster.Enemy) {
			// monsters only (spec 6.8): spawned again in place
			r.add(SideWindow.button("RESET ANIMATION", "Reset", () -> {
				despawn(a);
				a.heldAge = -1.0f;
				spawn(a, Minecraft.getInstance());
			}));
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
							: "Drag a handle: the limb follows   Shift: fine   G: move   R: rotate   H: hide handles";
		}
		return "Drag actor to move   Shift: turn   Ctrl: height";
	}

	// ------------------------------------------------------------------ in the picture (spec 6.7, 6.9)

	private static int dragActor = -1;
	private static int dragJoint = -1;
	private static boolean dragMoved;
	private static float lastMx, lastMy, pressMx, pressMy;

	public static boolean dragging() {
		return dragActor >= 0 || Gizmo.holding();
	}

	static int section() {
		return section;
	}

	/** {x0, y0, x1, y1, depth} of a character's box on screen, or null. */
	private static float[] screenBox(Actor a) {
		double hs = 0.5 * a.size;
		AABB b = a.isItem() ? new AABB(a.x - hs, a.y - hs, a.z - hs, a.x + hs, a.y + hs, a.z + hs)
				: a.entity != null ? a.entity.getBoundingBox()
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
			if (LIST.get(i).isItem() && LIST.get(i).holder != null) {
				continue;
			}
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

	// ---- joint handles (spec 6.9): tool Rotate = three rings, tool Move = three arrows, 0.28 m, on the selected joint
	private static final float HANDLE_M = 0.28f;
	private static final int[] AXIS_COL = {0xFFF04646, 0xFF6EDC50, 0xFF4682FF};
	/** The handle being dragged: 0 none (the joint itself), 1..3 the X / Y / Z ring or arrow. */
	private static int dragAxis;
	private static float[] dragStart;
	/** Ring drag: the screen tangent (unit) at the grabbed point, menu units per degree of turn. */
	private static float tanX, tanY;
	private static int hoverAxis;

	private static Rig.Info selInfo(Actor a) {
		return a == null || a.jointNames == null || joint < 0 || joint >= a.jointNames.size() ? null
				: a.info.get(a.jointNames.get(joint));
	}

	private static float[] proj(Vector3f v) {
		return View.project(View.px + v.x, View.py + v.y, View.pz + v.z);
	}

	/** Two unit vectors across the ring of rotation k. */
	private static Vector3f[] across(Vector3f ax) {
		Vector3f t = Math.abs(ax.y) < 0.9f ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
		Vector3f u = new Vector3f(ax).cross(t).normalize();
		Vector3f v = new Vector3f(ax).cross(u).normalize();
		return new Vector3f[] {u, v};
	}

	private static Vector3f ringPoint(Vector3f c, Vector3f[] uv, double ang) {
		return new Vector3f(c).add(new Vector3f(uv[0]).mul((float) Math.cos(ang) * HANDLE_M))
				.add(new Vector3f(uv[1]).mul((float) Math.sin(ang) * HANDLE_M));
	}

	private static float segD(float px, float py, float ax, float ay, float bx, float by) {
		float dx = bx - ax, dy = by - ay;
		float t = Mc.clamp(((px - ax) * dx + (py - ay) * dy) / Math.max(1e-6f, dx * dx + dy * dy), 0.0f, 1.0f);
		return (float) Math.hypot(px - (ax + dx * t), py - (ay + dy * t));
	}

	/** {axis 1..3, ring point angle * 1000} of the handle under the pointer, or null. */
	private static double[] handleAt(Actor a, float mx, float my) {
		Rig.Info in = selInfo(a);
		if (in == null || !editingJoints() || hideHandles) {
			return null;
		}
		float[] j = a.joints.getOrDefault(a.jointNames.get(joint), new float[6]);
		Vector3f c = Rig.pivot(in);
		float[] cs = proj(c);
		if (cs == null) {
			return null;
		}
		double[] best = null;
		float bestD = 16.0f;
		for (int k = 0; k < 3; k++) {
			if (tool == 0) {
				Vector3f d = Rig.moveDir(in, k);
				float[] t = proj(new Vector3f(c).add(new Vector3f(d).normalize().mul(HANDLE_M)));
				if (t == null) {
					continue;
				}
				float sx = cs[0] + (t[0] - cs[0]) * 0.3f, sy = cs[1] + (t[1] - cs[1]) * 0.3f;
				float dd = segD(mx, my, sx, sy, t[0], t[1]);
				if (dd <= bestD) {
					bestD = dd;
					best = new double[] {k + 1, 0};
				}
			} else {
				if (Math.hypot(mx - cs[0], my - cs[1]) <= 12.0) {
					return null;
				}
				Vector3f[] uv = across(Rig.rotAxis(in, j, k));
				float[] prev = null;
				for (int s = 0; s <= 32; s++) {
					double ang = 2.0 * Math.PI * s / 32;
					float[] p = proj(ringPoint(c, uv, ang));
					if (p != null && prev != null) {
						float dd = segD(mx, my, prev[0], prev[1], p[0], p[1]);
						if (dd <= bestD) {
							bestD = dd;
							best = new double[] {k + 1, ang};
						}
					}
					prev = p;
				}
			}
		}
		return best;
	}

	private static void drawHandles(GuiGraphicsExtractor gr, Actor a) {
		Rig.Info in = selInfo(a);
		if (in == null) {
			return;
		}
		float[] j = a.joints.getOrDefault(a.jointNames.get(joint), new float[6]);
		Vector3f c = Rig.pivot(in);
		float[] cs = proj(c);
		if (cs == null) {
			return;
		}
		for (int k = 0; k < 3; k++) {
			boolean act = (dragJoint >= 0 ? dragAxis : hoverAxis) == k + 1;
			int col = AXIS_COL[k];
			if (tool == 0) {
				float[] t = proj(new Vector3f(c).add(Rig.moveDir(in, k).normalize().mul(HANDLE_M)));
				if (t == null) {
					continue;
				}
				Ui.line(gr, cs[0], cs[1], t[0], t[1], act ? 3.5f : 2.0f, col);
				float dx = t[0] - cs[0], dy = t[1] - cs[1];
				float ln = Math.max(1e-3f, (float) Math.sqrt(dx * dx + dy * dy));
				float hx = dx / ln, hy = dy / ln, hs = act ? 9.0f : 7.0f;
				Ui.tri(gr, t[0] + hx * hs, t[1] + hy * hs, t[0] - hy * hs * 0.5f, t[1] + hx * hs * 0.5f,
						t[0] + hy * hs * 0.5f, t[1] - hx * hs * 0.5f, col);
			} else {
				Vector3f[] uv = across(Rig.rotAxis(in, j, k));
				float[] prev = null;
				for (int s = 0; s <= 32; s++) {
					float[] p = proj(ringPoint(c, uv, 2.0 * Math.PI * s / 32));
					if (p != null && prev != null) {
						Ui.line(gr, prev[0], prev[1], p[0], p[1], act ? 4.2f : 2.6f, col);
					}
					prev = p;
				}
				for (int b = 0; b < 3; b++) {   // three beads on each ring
					float[] p = proj(ringPoint(c, uv, 2.0 * Math.PI * (b / 3.0 + k / 9.0)));
					if (p != null) {
						float r = act ? 5.2f : 4.0f;
						Ui.disc(gr, p[0], p[1], r + 1.2f, 0xC0000000);
						Ui.disc(gr, p[0], p[1], r, col);
					}
				}
			}
		}
	}

	/** Test: on character i, joint `part`, tool (0 Move, 1 Rotate): grab handle axis (1..3) and drag by ddx, ddy. */
	public static String testHandle(int i, String part, int useTool, int axis, float ddx, float ddy) {
		View.update();
		selected = i;
		page = true;
		editJoints = true;
		hideHandles = false;
		Actor a = LIST.get(i);
		joint = a.jointNames == null ? -1 : a.jointNames.indexOf(part);
		tool = useTool;
		Rig.Info in = selInfo(a);
		if (in == null) {
			return "no joint " + part;
		}
		float[] j0 = a.joints.getOrDefault(part, new float[6]);
		Vector3f c = Rig.pivot(in);
		float[] g = null;
		if (useTool == 0) {
			float[] cs = proj(c), ts = proj(new Vector3f(c).add(Rig.moveDir(in, axis - 1).normalize().mul(HANDLE_M)));
			if (cs != null && ts != null) {
				g = new float[] {cs[0] + (ts[0] - cs[0]) * 0.7f, cs[1] + (ts[1] - cs[1]) * 0.7f};
			}
		} else {
			// the ring point farthest from the centre on screen (never hidden behind the centre)
			Vector3f[] uv = across(Rig.rotAxis(in, j0, axis - 1));
			float[] cs = proj(c);
			float best = -1;
			for (int s = 0; s < 32 && cs != null; s++) {
				float[] p = proj(ringPoint(c, uv, 2.0 * Math.PI * s / 32));
				if (p != null && Math.hypot(p[0] - cs[0], p[1] - cs[1]) > best) {
					best = (float) Math.hypot(p[0] - cs[0], p[1] - cs[1]);
					g = p;
				}
			}
		}
		if (g == null) {
			return "handle off screen";
		}
		press(g[0], g[1]);
		String grabbed = "grabbed joint " + dragJoint + " axis " + dragAxis;
		for (int s = 1; s <= 10; s++) {
			drag(g[0] + ddx * s / 10.0f, g[1] + ddy * s / 10.0f, false, false);
		}
		release();
		float[] j = a.joints.getOrDefault(part, new float[6]);
		return grabbed + String.format(java.util.Locale.ROOT, ": rot %.1f %.1f %.1f move %.3f %.3f %.3f", j[0], j[1], j[2],
				j[3], j[4], j[5]);
	}

	/** Test: the camera in front of character i, dist blocks away, the character a little left of the middle. */
	public static void testFaceActor(int i, double dist) {
		Actor a = LIST.get(i);
		double y = Math.toRadians(a.yaw);
		double fx = -Math.sin(y), fz = Math.cos(y);
		float camYaw = a.yaw + 180.0f;
		double cy = Math.toRadians(camYaw);
		double rx = -Math.cos(cy), rz = -Math.sin(cy);
		FreeCam.goTo(a.x + fx * dist + rx * 0.18 * dist, a.y + 1.5, a.z + fz * dist + rz * 0.18 * dist,
				Mth.wrapDegrees(camYaw), 5.0f, 0.0f);
	}

	/** Test: pick a joint and tool for a picture of its handles. */
	public static void testShowHandles(int i, String part, int useTool) {
		selected = i;
		page = true;
		editJoints = true;
		hideHandles = false;
		Actor a = LIST.get(i);
		joint = a.jointNames == null ? -1 : a.jointNames.indexOf(part);
		tool = useTool;
	}

	/** Esc during a joint drag: the joint is put back. */
	public static boolean cancelDrag() {
		Actor a = sel();
		if (dragJoint < 0 || a == null || dragStart == null || a.jointNames == null || dragJoint >= a.jointNames.size()) {
			return false;
		}
		System.arraycopy(dragStart, 0, edit(a, a.jointNames.get(dragJoint)), 0, 6);
		dragJoint = -1;
		dragActor = -1;
		return true;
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
		if (!pageOpen() && Gizmo.press(mx, my)) {
			return;   // a backdrop / effect handle
		}
		Gizmo.lastClicked = 0;
		pressMx = mx;
		pressMy = my;
		lastMx = mx;
		lastMy = my;
		dragMoved = false;
		dragJoint = -1;
		if (editingJoints() && !hideHandles) {
			dragAxis = 0;
			double[] h = handleAt(sel(), mx, my);
			int j = h != null ? joint : jointAt(sel(), mx, my);
			if (j >= 0) {
				joint = j;
				dragJoint = j;
				dragActor = selected;
				dragStart = edit(sel(), sel().jointNames.get(j)).clone();
				if (h != null) {
					dragAxis = (int) h[0];
					if (tool == 1) {
						// the ring's screen tangent at the grabbed point: where that point goes for +1 degree
						Rig.Info in = selInfo(sel());
						Vector3f c = Rig.pivot(in);
						Vector3f[] uv = across(Rig.rotAxis(in, dragStart, dragAxis - 1));
						Vector3f w = ringPoint(c, uv, h[1]);
						float[] p0 = proj(w), p1 = proj(Rig.turned(in, dragStart, dragAxis - 1, 1.0f, w));
						float gx = p0 == null || p1 == null ? 1 : p1[0] - p0[0], gy = p0 == null || p1 == null ? 0 : p1[1] - p0[1];
						float gl = Math.max(1e-4f, (float) Math.hypot(gx, gy));
						tanX = gx / gl;
						tanY = gy / gl;
					}
				}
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
		if (editingJoints()) {
			// while joints are edited a drag never moves the character (James 2026-12-16: a missed head ring moved
			// him off screen); a click on another character picks it
			if (hit != selected) {
				selected = hit;
				openPage();
			}
			return;
		}
		if (hit != selected || !page) {
			selected = hit;
			openPage();
		}
		dragActor = hit;
		// the height the character was grabbed at: where the mouse's ray passes it
		Actor a = LIST.get(hit);
		double[] d = View.ray(mx, my);
		double flat = Math.sqrt(d[0] * d[0] + d[2] * d[2]);
		double away = Math.sqrt((a.x - View.px) * (a.x - View.px) + (a.z - View.pz) * (a.z - View.pz));
		grabUp = flat < 1e-3 ? 0.0 : Mc.clamp(View.py + d[1] / flat * away - a.y, 0.0, 3.0);
	}

	private static double grabUp;

	public static void drag(float mx, float my, boolean shift, boolean ctrl) {
		if (Gizmo.holding()) {
			Gizmo.drag(mx, my, shift, ctrl);
			return;
		}
		if (dragActor < 0 || dragActor >= LIST.size()) {
			return;
		}
		if (!dragMoved && Math.hypot(mx - pressMx, my - pressMy) < 3.0) {
			return;
		}
		dragMoved = true;
		Actor a = LIST.get(dragActor);
		float dx = mx - lastMx, dy = my - lastMy;
		float oldMx = lastMx, oldMy = lastMy;
		lastMx = mx;
		lastMy = my;
		if (dragJoint >= 0 && a.jointNames != null && dragJoint < a.jointNames.size()) {
			float[] j = edit(a, a.jointNames.get(dragJoint));
			float fine = shift ? 0.25f : 1.0f;
			Rig.Info in = a.info.get(a.jointNames.get(dragJoint));
			if (in == null) {
				return;
			}
			if (dragAxis > 0 && tool == 1) {
				// a ring: 1 degree per unit along the ring's tangent where it was grabbed
				int k = dragAxis - 1;
				j[k] = Mth.wrapDegrees(j[k] + (dx * tanX + dy * tanY) * fine);
			} else if (dragAxis > 0) {
				// an arrow: 0.28 m per arrow length on screen, from where the drag started
				int k = dragAxis - 1;
				Vector3f c = Rig.pivot(in);
				Vector3f d = Rig.moveDir(in, k);
				float per = d.length();
				float[] cs = proj(c), ts = proj(new Vector3f(c).add(new Vector3f(d).normalize().mul(HANDLE_M)));
				if (cs != null && ts != null && per > 1e-6f) {
					float ax = ts[0] - cs[0], ay = ts[1] - cs[1];
					float along = (dx * ax + dy * ay) / Math.max(1e-3f, ax * ax + ay * ay) * HANDLE_M * fine;
					j[3 + k] = Mc.clamp(j[3 + k] + along / per, -0.5f, 0.5f);
				}
			} else if (tool == 1) {
				// the joint turns so that its end (the handle) follows the mouse
				Rig.drag(in, j, dx * fine, dy * fine);
			} else {
				// free move on the plane facing the camera
				Vector3f c = Rig.pivot(in);
				double[] p0 = View.onPlane(oldMx, oldMy, View.px + c.x, View.py + c.y, View.pz + c.z);
				double[] p1 = View.onPlane(oldMx + dx * fine, oldMy + dy * fine, View.px + c.x, View.py + c.y, View.pz + c.z);
				Vector3f m = Rig.moveFor(in, new Vector3f((float) (p1[0] - p0[0]), (float) (p1[1] - p0[1]), (float) (p1[2] - p0[2])));
				j[3] = Mc.clamp(j[3] + m.x, -0.5f, 0.5f);
				j[4] = Mc.clamp(j[4] + m.y, -0.5f, 0.5f);
				j[5] = Mc.clamp(j[5] + m.z, -0.5f, 0.5f);
			}
			return;
		}
		double k = dist(a) * 2.0 * View.tanX / Ui.w();   // blocks per menu unit at its distance
		if (shift) {
			a.yaw = Mth.wrapDegrees(a.yaw + dx);          // 1 degree per unit
		} else if (ctrl) {
			a.y -= dy * k;
		} else {
			// the ground under the mouse moves the character by as much as the ground moved under the mouse, so it
			// stays under the cursor (a fixed speed per mouse unit, grown with the distance, ran away from the camera)
			// (measured at the height it was grabbed at; seen from less than a block above that, one pixel would be
			// many blocks, so lower down then, at most to its feet)
			double plane = a.y + Mc.clamp(View.py - 1.0 - a.y, 0.0, grabUp);
			double[] h0 = ground(oldMx, oldMy, plane), h1 = ground(mx, my, plane);
			if (h0 != null && h1 != null) {
				double sx = h1[0] - h0[0], sz = h1[2] - h0[2];
				double step = Math.sqrt(sx * sx + sz * sz), most = Math.max(0.25, 0.05 * dist(a));
				if (step > most) {   // near the horizon one pixel is many blocks: never more than this a move
					sx *= most / step;
					sz *= most / step;
				}
				a.x += sx;
				a.z += sz;
			}
		}
		if (a.prop != null) {
			placeItem(a);
		} else if (a.entity != null) {
			place(a);
		}
	}

	/** Where the mouse's ray meets the level y = planeY, at most 64 blocks away; null when it does not. */
	private static double[] ground(float mx, float my, double planeY) {
		double[] r = View.ray(mx, my);
		if (Math.abs(r[1]) < 1e-4) {
			return null;
		}
		double t = (planeY - View.py) / r[1];
		double len = t * Math.sqrt(r[0] * r[0] + r[1] * r[1] + r[2] * r[2]);
		if (t <= 0.0 || len > 64.0) {
			return null;
		}
		return new double[] {View.px + r[0] * t, planeY, View.pz + r[2] * t};
	}

	private static double dist(Actor a) {
		double dx = a.x - View.px, dy = a.y - View.py, dz = a.z - View.pz;
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	public static void release() {
		if (Gizmo.release()) {
			commit();
		}
		if (dragActor >= 0) {
			dragActor = -1;
			dragJoint = -1;
			commit();
		}
	}

	/** Delete / Backspace: resets the selected joint while editing joints, else deletes the selected character. */
	public static void deleteKey() {
		if (Gizmo.delete()) {
			commit();
			return;
		}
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
		Gizmo.draw(gr);
		if (!pageOpen()) {
			for (int i = 0; i < LIST.size(); i++) {
				Actor a = LIST.get(i);
				if (a.isItem() && a.holder != null) {
					continue;   // in a character's hand
				}
				float h = a.isItem() ? 0.0f : a.entity != null ? a.entity.getBbHeight() : 1.8f;
				float[] c = View.project(a.x, a.y + h * 0.5, a.z);
				if (c == null) {
					continue;
				}
				boolean isSel = i == selected;
				boolean missing = a.isItem() ? a.prop == null : a.entity == null;
				int col = missing ? 0xFFFF6969 : (isSel ? 0xFFFFE24D : 0xC8FFFFFF);
				Ui.ring(gr, c[0], c[1], 7.0f, 1.6f, col);
				if (isSel || missing) {
					double yr = Math.toRadians(a.yaw);
					float[] f = View.project(a.x - Math.sin(yr) * 0.9, a.y + h * 0.5, a.z + Math.cos(yr) * 0.9);
					if (f != null) {
						Ui.line(gr, c[0], c[1], f[0], f[1], 1.6f, col);
					}
					Ui.text(gr, missing ? a.name + " (spawn failed)" : a.name, c[0] + 11.0f, c[1] + 3.0f - 6.0f,
							Ui.TEXT, col, true);
				}
			}
			return;
		}
		Actor a = sel();
		if (!editJoints || hideHandles || a.jointNames == null) {
			return;
		}
		hoverAxis = 0;
		if (dragJoint < 0) {
			double[] h = handleAt(a, mx, my);
			hoverAxis = h == null ? 0 : (int) h[0];
		}
		drawHandles(gr, a);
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

	/** Test: a point on character i (menu units) that is no joint dot and no handle, or null. */
	public static float[] testPointOffJoints(int i) {
		View.update();
		Ui.measure();
		Actor a = LIST.get(i);
		float[] b = screenBox(a);
		if (b == null) {
			return null;
		}
		for (int gy = 1; gy < 10; gy++) {
			for (int gx = 0; gx <= 10; gx++) {
				float x = b[0] + (b[2] - b[0]) * gx / 10.0f, y = b[1] + (b[3] - b[1]) * gy / 10.0f;
				if (actorAt(x, y) == i && jointAt(a, x, y) < 0 && handleAt(a, x, y) == null) {
					boolean far = true;
					for (int j = 0; a.jointNames != null && j < a.jointNames.size(); j++) {
						double[] w = a.jointPos.get(a.jointNames.get(j));
						float[] q = w == null ? null : View.project(w[0], w[1], w[2]);
						far &= q == null || Math.hypot(q[0] - x, q[1] - y) > 24.0;
					}
					if (far) {
						return new float[] {x, y};
					}
				}
			}
		}
		return null;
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

	// ------------------------------------------------------------------ saved scenes (SaveStates)

	static void writeScene(List<String> out) {
		for (Actor a : LIST) {
			String kind = a.real ? "me" : a.isItem() ? "item" : a.who != null ? "player" : a.type == null ? "self" : "mob";
			String id = a.isItem() ? a.item : a.who != null ? McWorld.id(a.who).toString() : a.type == null ? "-" : EntityType.getKey(a.type).toString();
			out.add(String.format(Locale.ROOT, "actor %s %s %.4f %.4f %.4f %.3f %d %.3f %.3f %.4f %d %s", kind, id, a.x, a.y,
					a.z, a.yaw, a.lookHead ? 1 : 0, a.pitch, a.roll, a.size, a.holder == null ? -1 : LIST.indexOf(a.holder),
					a.slot == null ? "-" : a.slot.getName()));
			out.add("name " + a.name);
			if (a.who != null) {
				out.add("parts " + a.parts);
				a.came.forEach((s, i) -> {
					if (!i.isEmpty()) {
						out.add("wore " + s.getName() + " " + BuiltInRegistries.ITEM.getKey(i.getItem()));
					}
				});
				for (var t : McWorld.properties(a.who).get("textures")) {
					//? if >=1.20.2 {
					out.add("skin " + t.value() + " " + (t.signature() == null ? "-" : t.signature()));
					//?} else
					/*out.add("skin " + t.getValue() + " " + (t.getSignature() == null ? "-" : t.getSignature()));*/
				}
			}
			out.add("pose " + a.pose);
			a.gear.forEach((s, g) -> out.add("gear " + s.getName() + " " + (g.isEmpty() ? "-" : g)));
			Poses.writeJoints(out, a.joints);
		}
		if (Backdrop.on()) {
			out.add(Backdrop.write());
		}
		Effects.write(out);
	}

	/** The scene as a saved one describes it; what was there goes. */
	static void readScene(List<String> lines) {
		for (Actor a : LIST) {
			despawn(a);
		}
		LIST.removeIf(a -> !a.real);
		Backdrop.remove();
		Effects.clear();
		Actor me = LIST.isEmpty() ? null : LIST.get(0);
		if (me != null) {
			resetActor(me);
		}
		List<Actor> order = new ArrayList<>();
		List<Integer> holderOf = new ArrayList<>();
		java.util.Set<String> gone = new java.util.LinkedHashSet<>();
		Actor cur = null;
		for (String line : lines) {
			String[] f = line.trim().split(" +");
			try {
				switch (f[0]) {
					case "actor" -> {
						Actor a;
						if ((f[1].equals("mob") && !BuiltInRegistries.ENTITY_TYPE.containsKey(Identifier.parse(f[2])))
								|| (f[1].equals("item") && !BuiltInRegistries.ITEM.containsKey(Identifier.parse(f[2])))) {
							gone.add(f[2]);   // its mod is not installed any more (the game would give a pig, or nothing)
							cur = null;
							order.add(null);
							holderOf.add(-1);
							continue;
						}
						if (f[1].equals("me")) {
							a = me;
						} else {
							a = new Actor();
							if (f[1].equals("item")) {
								a.item = f[2];
							} else if (f[1].equals("player")) {
								a.who = new GameProfile(UUID.fromString(f[2]), "-");
							} else if (f[1].equals("mob")) {
								a.type = McWorld.byId(BuiltInRegistries.ENTITY_TYPE, Identifier.parse(f[2]));
							}
							if (LIST.size() < MAX) {
								LIST.add(a);
							}
						}
						cur = a;
						order.add(a);
						holderOf.add(Integer.parseInt(f[11]));
						if (a != null) {
							a.x = Double.parseDouble(f[3]);
							a.y = Double.parseDouble(f[4]);
							a.z = Double.parseDouble(f[5]);
							a.yaw = Float.parseFloat(f[6]);
							if (!a.real) {
								a.spawnYaw = a.yaw;
							}
							a.lookHead = f[7].equals("1");
							a.pitch = Float.parseFloat(f[8]);
							a.roll = Float.parseFloat(f[9]);
							a.size = Float.parseFloat(f[10]);
							a.slot = f[12].equals("-") ? null : EquipmentSlot.byName(f[12]);
						}
					}
					case "name" -> {
						if (cur != null && !cur.real) {
							cur.name = line.trim().substring(5);
							if (cur.who != null) {
								cur.who = new GameProfile(McWorld.id(cur.who), cur.name);
							}
						}
					}
					case "parts" -> cur.parts = Integer.parseInt(f[1]);
					case "wore" -> cur.came.put(EquipmentSlot.byName(f[1]), stack(f[2]));
					case "skin" -> {
						com.google.common.collect.Multimap<String, com.mojang.authlib.properties.Property> m =
								com.google.common.collect.HashMultimap.create();
						m.put("textures", new com.mojang.authlib.properties.Property("textures", f[1], f[2].equals("-") ? null : f[2]));
						cur.who = McWorld.profile(McWorld.id(cur.who), McWorld.name(cur.who), m);
					}
					case "pose" -> {
						if (cur != null) {
							cur.pose = line.trim().substring(5);
						}
					}
					case "gear" -> {
						if (cur != null) {
							cur.gear.put(EquipmentSlot.byName(f[1]), f[2].equals("-") ? "" : f[2]);
						}
					}
					case "joint" -> {
						if (cur != null) {
							Poses.readJoint(f, cur.joints);
						}
					}
					case "backdrop" -> Backdrop.read(f);
					case "fx" -> Effects.read(f);
					default -> {
					}
				}
			} catch (RuntimeException e) {
				Photomode.LOGGER.warn("[Photomode] saved scene: line not read: {}", line);
			}
		}
		if (!gone.isEmpty()) {
			Toast.error("Left out, not in this game: " + String.join(", ", gone));
		}
		for (int i = 0; i < order.size(); i++) {
			int h = holderOf.get(i);
			Actor a = order.get(i);
			if (a != null && h >= 0 && h < order.size() && order.get(h) != null && a.slot != null) {
				a.holder = order.get(h);
			} else if (a != null) {
				a.slot = null;
			}
		}
		selected = -1;
		page = false;
		commit();
	}

	/** For the background test: a backdrop behind character i. */
	public static void testBackdrop(int behindActor, int colour, int style) {
		selected = behindActor;
		Backdrop.add();
		Backdrop.colour = colour;
		Backdrop.style = style;
		selected = -1;
	}

	public static String describeScene() {
		int items = 0, held = 0, posed = 0;
		for (Actor a : LIST) {
			items += a.isItem() ? 1 : 0;
			held += a.holder != null ? 1 : 0;
			posed += a.joints.isEmpty() ? 0 : 1;
		}
		return String.format(Locale.ROOT, "%d in the scene (%d items, %d held, %d posed), backdrop %b, effects %d, lights %d",
				LIST.size(), items, held, posed, Backdrop.on(), Effects.count(), Lights.count());
	}

	/** For the background test. */
	public static void testPose(int i, String label) {
		Actor a = LIST.get(i);
		a.joints.clear();
		a.joints.putAll(Poses.shared(label));
		a.pose = label;
	}

	/** Test: give character i a pose from the pose bank, by its label and source; returns the menu name. */
	public static String testBankPose(int i, String label, String source) {
		Actor a = LIST.get(i);
		for (PoseBank.Entry e : PoseBank.entries()) {
			if (e.label().equals(label) && e.source().equals(source)) {
				a.joints.clear();
				a.joints.putAll(PoseBank.jointsFor(e, a.info));
				a.pose = e.shown(PoseBank.sourceOf(a.type));
				return a.pose;
			}
		}
		return null;
	}

	public static void testHold(int item, int holder, EquipmentSlot slot) {
		LIST.get(item).holder = LIST.get(holder);
		LIST.get(item).slot = slot;
	}

	public static String describe(int i) {
		Actor a = LIST.get(i);
		return String.format(Locale.ROOT, "%s at %.2f %.2f %.2f yaw %.1f, in the world %b, joints %s, edits %d", a.name,
				a.x, a.y, a.z, a.yaw, a.entity != null && a.entity.isAlive(),
				a.jointNames == null ? "not drawn yet" : a.jointNames.toString(), a.joints.size());
	}
}
