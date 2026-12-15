package com.itsthejimjam.photomode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

import com.itsthejimjam.photomode.mixin.EntityRenderDispatcherAccessor;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.entity.state.PiglinRenderState;
import net.minecraft.client.renderer.entity.state.SkeletonRenderState;
import net.minecraft.client.renderer.entity.state.ZombieRenderState;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.monster.piglin.PiglinArmPose;

/**
 * The Pose Bank (spec 3.8 "Build Pose Bank", 6.10 POSE list): the game's own character poses, taken from its own
 * models. The Zelda build plays every character's animations and keeps the joints; here each model with a head, body,
 * two arms and two legs is set up for each of the game's own states (aiming a bow, blocking, crouching, a zombie's
 * arms, a piglin's dance ...) and its parts are read. A character offers its own kind's poses under their names and
 * the other kinds' as "{label} ({source})". Kept in {@code photomode/states/posebank.txt}.
 */
public final class PoseBank {
	private PoseBank() {
	}

	/** One pose: label, source kind, part -> {rotate x, y, z (deg, the game's own value), the same less the
	 *  source's standing pose (deg), move x, y, z less the standing pose (blocks)}. */
	public record Entry(String label, String source, Map<String, float[]> parts) {
		public String shown(String ownSource) {
			return source.equals(ownSource) ? label : label + " (" + source + ")";
		}
	}

	private static final String[] PARTS = {"head", "body", "right_arm", "left_arm", "right_leg", "left_leg"};
	private static final List<Entry> BANK = new ArrayList<>();
	private static boolean loaded;

	private static Path file() {
		return Poses.dir().resolve("posebank.txt");
	}

	public static boolean built() {
		load();
		return !BANK.isEmpty();
	}

	public static String status() {
		return built() ? "built (click: rebuild)" : "not built yet";
	}

	public static List<Entry> entries() {
		load();
		return BANK;
	}

	/** The source name for a Studio character's kind (null = a copy of yourself). */
	public static String sourceOf(EntityType<?> type) {
		return type == null ? "Player" : type.getDescription().getString();
	}

	// ------------------------------------------------------------------ building

	@SuppressWarnings({"rawtypes", "unchecked"})
	public static int build() {
		Minecraft mc = Minecraft.getInstance();
		List<Entry> out = new ArrayList<>();
		if (mc.player != null) {
			EntityRenderer pr = mc.getEntityRenderDispatcher().getPlayerRenderer(mc.player);
			String src = "Player";
			add(out, src, pr, "Walk", s -> walk(s));
			add(out, src, pr, "Crouch", s -> ((HumanoidRenderState) s).isCrouching = true);
			add(out, src, pr, "Sit", s -> ((HumanoidRenderState) s).isPassenger = true);
			add(out, src, pr, "Swim", s -> {
				((HumanoidRenderState) s).swimAmount = 1.0f;
				((LivingEntityRenderState) s).walkAnimationPos = 5.0f;
			});
			add(out, src, pr, "Swing", s -> {
				((ArmedEntityRenderState) s).attackTime = 0.25f;
				((ArmedEntityRenderState) s).attackArm = HumanoidArm.RIGHT;
			});
			arm(out, src, pr, "Hold Item", HumanoidModel.ArmPose.ITEM, 0);
			arm(out, src, pr, "Block", HumanoidModel.ArmPose.BLOCK, 0);
			arm(out, src, pr, "Aim Bow", HumanoidModel.ArmPose.BOW_AND_ARROW, 0);
			arm(out, src, pr, "Throw Trident", HumanoidModel.ArmPose.THROW_TRIDENT, 0);
			arm(out, src, pr, "Crossbow Charge", HumanoidModel.ArmPose.CROSSBOW_CHARGE, 12);
			arm(out, src, pr, "Crossbow Aim", HumanoidModel.ArmPose.CROSSBOW_HOLD, 0);
			arm(out, src, pr, "Spyglass", HumanoidModel.ArmPose.SPYGLASS, 0);
			arm(out, src, pr, "Horn", HumanoidModel.ArmPose.TOOT_HORN, 0);
			arm(out, src, pr, "Brush", HumanoidModel.ArmPose.BRUSH, 10);
			arm(out, src, pr, "Spear", HumanoidModel.ArmPose.SPEAR, 10);
		}
		Map<EntityType<?>, EntityRenderer<?, ?>> renderers = ((EntityRenderDispatcherAccessor) mc.getEntityRenderDispatcher())
				.photomode$renderers();
		EntityRenderer zr = renderers.get(net.minecraft.world.entity.EntityTypes.ZOMBIE);
		if (zr != null) {
			String src = sourceOf(net.minecraft.world.entity.EntityTypes.ZOMBIE);
			add(out, src, zr, "Arms Out", s -> { });
			add(out, src, zr, "Attack", s -> {
				((ZombieRenderState) s).isAggressive = true;
				((ArmedEntityRenderState) s).attackTime = 0.25f;
			});
		}
		EntityRenderer sr = renderers.get(net.minecraft.world.entity.EntityTypes.SKELETON);
		if (sr != null) {
			add(out, sourceOf(net.minecraft.world.entity.EntityTypes.SKELETON), sr, "Aim Bow", s -> {
				((SkeletonRenderState) s).isAggressive = true;
				((SkeletonRenderState) s).isHoldingBow = true;
			});
		}
		EntityRenderer pg = renderers.get(net.minecraft.world.entity.EntityTypes.PIGLIN);
		if (pg != null) {
			String src = sourceOf(net.minecraft.world.entity.EntityTypes.PIGLIN);
			add(out, src, pg, "Admire", s -> ((PiglinRenderState) s).armPose = PiglinArmPose.ADMIRING_ITEM);
			add(out, src, pg, "Dance", s -> {
				((PiglinRenderState) s).armPose = PiglinArmPose.DANCING;
				((EntityRenderState) s).ageInTicks = 5.0f;
			});
			add(out, src, pg, "Crossbow Charge", s -> {
				((PiglinRenderState) s).armPose = PiglinArmPose.CROSSBOW_CHARGE;
				((PiglinRenderState) s).maxCrossbowChageDuration = 25.0f;
				((HumanoidRenderState) s).ticksUsingItem = 12.0f;
			});
			add(out, src, pg, "Crossbow Aim", s -> ((PiglinRenderState) s).armPose = PiglinArmPose.CROSSBOW_HOLD);
			add(out, src, pg, "Attack", s -> {
				((PiglinRenderState) s).armPose = PiglinArmPose.ATTACKING_WITH_MELEE_WEAPON;
				((ArmedEntityRenderState) s).attackTime = 0.25f;
			});
		}
		BANK.clear();
		BANK.addAll(out);
		loaded = true;
		save();
		Photomode.LOGGER.info("[Photomode] pose bank built: {} poses", BANK.size());
		return BANK.size();
	}

	private static void walk(Object s) {
		((LivingEntityRenderState) s).walkAnimationPos = 0.0f;
		((LivingEntityRenderState) s).walkAnimationSpeed = 1.0f;
	}

	private static void arm(List<Entry> out, String src, EntityRenderer<?, ?> r, String label, HumanoidModel.ArmPose pose,
			float ticks) {
		add(out, src, r, label, s -> {
			ArmedEntityRenderState a = (ArmedEntityRenderState) s;
			a.rightArmPose = pose;
			a.mainArm = HumanoidArm.RIGHT;
			if (ticks > 0 && s instanceof HumanoidRenderState h) {
				h.isUsingItem = true;
				h.ticksUsingItem = ticks;
				h.maxCrossbowChargeDuration = 25.0f;
			}
		});
	}

	@SuppressWarnings({"rawtypes", "unchecked"})
	private static void add(List<Entry> out, String source, EntityRenderer r, String label, Consumer<Object> set) {
		if (!(r instanceof LivingEntityRenderer lr) || !(lr.getModel() instanceof HumanoidModel model)) {
			return;
		}
		try {
			float[][] neutral = read((EntityModel) model, r, s -> { });
			float[][] posed = read((EntityModel) model, r, set);
			Map<String, float[]> parts = new LinkedHashMap<>();
			boolean differs = false;
			for (int i = 0; i < PARTS.length; i++) {
				float[] v = new float[9];
				for (int k = 0; k < 3; k++) {
					v[k] = (float) Math.toDegrees(posed[i][k]);
					v[3 + k] = (float) Math.toDegrees(posed[i][k] - neutral[i][k]);
					v[6 + k] = (posed[i][3 + k] - neutral[i][3 + k]) / 16.0f;
					differs |= Math.abs(v[3 + k]) > 0.5f || Math.abs(v[6 + k]) > 0.01f;
				}
				parts.put(PARTS[i], v);
			}
			if (!differs && !label.equals("Arms Out")) {
				return;   // the state does not show on this model
			}
			out.add(new Entry(label, source, parts));
		} catch (Throwable t) {
			Photomode.LOGGER.warn("[Photomode] pose bank: {} ({}) could not be read: {}", label, source, t.toString());
		}
	}

	@SuppressWarnings({"rawtypes", "unchecked"})
	private static float[][] read(EntityModel model, EntityRenderer r, Consumer<Object> set) {
		EntityRenderState state = r.createRenderState();
		set.accept(state);
		HumanoidModel h = (HumanoidModel) model;
		try {
			model.setupAnim(state);
			ModelPart[] ps = {h.head, h.body, h.rightArm, h.leftArm, h.rightLeg, h.leftLeg};
			float[][] v = new float[ps.length][];
			for (int i = 0; i < ps.length; i++) {
				ModelPart p = ps[i];
				v[i] = new float[] {p.xRot, p.yRot, p.zRot, p.x, p.y, p.z};
			}
			return v;
		} finally {
			model.resetPose();   // the model is shared with every character drawn: leave it standing
		}
	}

	// ------------------------------------------------------------------ use

	/** The Studio joints that give this pose to a character, whose own parts stand as last drawn ({@code info}). */
	static Map<String, float[]> jointsFor(Entry e, Map<String, Rig.Info> info) {
		Map<String, float[]> j = new LinkedHashMap<>();
		for (Map.Entry<String, float[]> p : e.parts().entrySet()) {
			float[] v = p.getValue();
			Rig.Info in = info == null ? null : info.get(p.getKey());
			float[] o = new float[6];
			for (int k = 0; k < 3; k++) {
				float base = in == null ? Float.NaN : (float) Math.toDegrees(k == 0 ? in.bx : k == 1 ? in.by : in.bz);
				// the game's own angle less this character's own (a zombie's raised arms come down for a bow), else
				// the change from the source's standing pose
				o[k] = Float.isNaN(base) ? v[3 + k] : v[k] - base;
				o[3 + k] = v[6 + k];
			}
			boolean zero = true;
			for (float f : o) {
				zero &= Math.abs(f) < 1e-3f;
			}
			if (!zero) {
				j.put(p.getKey(), o);
			}
		}
		return j;
	}

	// ------------------------------------------------------------------ file

	private static void load() {
		if (loaded) {
			return;
		}
		loaded = true;
		BANK.clear();
		Path f = file();
		if (!Files.exists(f)) {
			return;
		}
		try {
			Entry cur = null;
			for (String line : Files.readAllLines(f, StandardCharsets.UTF_8)) {
				String t = line.trim();
				if (t.startsWith("bank ")) {
					String[] ls = t.substring(5).split("\\|", 2);
					cur = new Entry(ls[0], ls.length > 1 ? ls[1] : "?", new LinkedHashMap<>());
					BANK.add(cur);
				} else if (t.startsWith("part ") && cur != null) {
					String[] fs = t.split(" ");
					float[] v = new float[9];
					for (int k = 0; k < 9 && k + 2 < fs.length; k++) {
						v[k] = Float.parseFloat(fs[k + 2]);
					}
					cur.parts().put(fs[1], v);
				}
			}
		} catch (IOException | RuntimeException ex) {
			Photomode.LOGGER.warn("[Photomode] pose bank could not be read: {}", ex.toString());
			BANK.clear();
		}
	}

	private static void save() {
		List<String> out = new ArrayList<>();
		out.add("# photomode pose bank: the game's own poses, rotate x y z (deg) | less standing (deg) | move (blocks)");
		for (Entry e : BANK) {
			out.add("bank " + e.label() + "|" + e.source());
			e.parts().forEach((k, v) -> {
				StringBuilder s = new StringBuilder("part ").append(k);
				for (float f : v) {
					s.append(' ').append(String.format(Locale.ROOT, "%.4f", f));
				}
				out.add(s.toString());
			});
		}
		try {
			Files.createDirectories(file().getParent());
			Files.write(file(), out, StandardCharsets.UTF_8);
		} catch (IOException ex) {
			Photomode.LOGGER.warn("[Photomode] pose bank could not be saved: {}", ex.toString());
		}
	}
}
