package com.itsthejimjam.photomode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import com.itsthejimjam.photomode.mixin.EntityRenderDispatcherAccessor;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
//? if >=1.21.2 {
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.entity.state.PiglinRenderState;
import net.minecraft.client.renderer.entity.state.SkeletonRenderState;
import net.minecraft.client.renderer.entity.state.ZombieRenderState;
//?}
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.monster.piglin.PiglinArmPose;

/**
 * The Pose Bank (spec 3.8 "Build Pose Bank", 6.10 POSE list): the game's own character poses, taken from its own
 * models. The Zelda build plays every character's animations and keeps the joints; here each model with a head, body,
 * two arms and two legs is set up for each of the game's own states (aiming a bow, blocking, crouching, a zombie's
 * arms, a piglin's dance ...) and its parts are read. A character offers its own kind's poses under their names and
 * the other kinds' as "{label} ({source})". Read the first time the POSE list is shown (it is instant: no Build Pose
 * Bank button, at James's word 2026-12-16).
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

	/** The bank, read from the game's models the first time it is needed (instant: nothing to build by hand). */
	public static List<Entry> entries() {
		if (!loaded && Minecraft.getInstance().player != null) {
			build();
		}
		return BANK;
	}

	/** The source name for a Studio character's kind (null = a copy of yourself). */
	public static String sourceOf(EntityType<?> type) {
		return type == null ? "Player" : type.getDescription().getString();
	}

	// ------------------------------------------------------------------ building

	//? if >=1.21.2 {
	@SuppressWarnings({"rawtypes", "unchecked"})
	public static int build() {
		Minecraft mc = Minecraft.getInstance();
		List<Entry> out = new ArrayList<>();
		if (mc.player != null) {
			//? if <26.3 && >=1.21.9 {
			EntityRenderer pr = mc.getEntityRenderDispatcher().getPlayerRenderer(mc.player);
			//?} else
			/*EntityRenderer pr = mc.getEntityRenderDispatcher().getRenderer(mc.player);*/
			String src = "Player";
			add(out, src, pr, "Walk", s -> walk(s));
			add(out, src, pr, "Crouch", s -> ((HumanoidRenderState) s).isCrouching = true);
			add(out, src, pr, "Sit", s -> ((HumanoidRenderState) s).isPassenger = true);
			add(out, src, pr, "Swim", s -> {
				((HumanoidRenderState) s).swimAmount = 1.0f;
				((LivingEntityRenderState) s).walkAnimationPos = 5.0f;
			});
			add(out, src, pr, "Swing", s -> {
				Swings.quarter((ArmedEntityRenderState) s);
			});
			arm(out, src, pr, "Hold Item", HumanoidModel.ArmPose.ITEM, 0);
			arm(out, src, pr, "Block", HumanoidModel.ArmPose.BLOCK, 0);
			arm(out, src, pr, "Aim Bow", HumanoidModel.ArmPose.BOW_AND_ARROW, 0);
			//? if >=1.21.11 {
			arm(out, src, pr, "Throw Trident", HumanoidModel.ArmPose.THROW_TRIDENT, 0);
			//?} else
			/*arm(out, src, pr, "Throw Trident", HumanoidModel.ArmPose.THROW_SPEAR, 0);*/
			arm(out, src, pr, "Crossbow Charge", HumanoidModel.ArmPose.CROSSBOW_CHARGE, 12);
			arm(out, src, pr, "Crossbow Aim", HumanoidModel.ArmPose.CROSSBOW_HOLD, 0);
			arm(out, src, pr, "Spyglass", HumanoidModel.ArmPose.SPYGLASS, 0);
			arm(out, src, pr, "Horn", HumanoidModel.ArmPose.TOOT_HORN, 0);
			arm(out, src, pr, "Brush", HumanoidModel.ArmPose.BRUSH, 10);
			//? if >=1.21.11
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
				Swings.quarter((ArmedEntityRenderState) s);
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
				((HumanoidRenderState) s).ticksUsingItem = 12;   // (a float from 1.21.11, an int before)
			});
			add(out, src, pg, "Crossbow Aim", s -> ((PiglinRenderState) s).armPose = PiglinArmPose.CROSSBOW_HOLD);
			add(out, src, pg, "Attack", s -> {
				((PiglinRenderState) s).armPose = PiglinArmPose.ATTACKING_WITH_MELEE_WEAPON;
				Swings.quarter((ArmedEntityRenderState) s);
			});
		}
		BANK.clear();
		BANK.addAll(out);
		loaded = true;
		Photomode.LOGGER.info("[Photomode] pose bank built: {} poses", BANK.size());
		return BANK.size();
	}

	private static void walk(Object s) {
		((LivingEntityRenderState) s).walkAnimationPos = 0.0f;
		((LivingEntityRenderState) s).walkAnimationSpeed = 1.0f;
	}

	private static void arm(List<Entry> out, String src, EntityRenderer<?, ?> r, String label, HumanoidModel.ArmPose pose,
			int ticks) {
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
	//?} else {
	/*/^ Before 1.21.2 a model is set up straight from an entity, not from a render state: each pose is set on a
	   stand-in entity of that kind (made here, never added to the world) and on the model's own fields. ^/

	/^* What a pose sets (the fields the 26.2 code sets in the render state). ^/
	private static final class Probe {
		boolean crouching, riding, aggressive, swing;
		float swimAmount, walkPos, walkSpeed, age;
		int ticksUsing;
		HumanoidModel.ArmPose rightArmPose;
		PiglinArmPose piglin;
	}

	private static Probe probe = new Probe();

	@SuppressWarnings({"rawtypes", "unchecked"})
	public static int build() {
		Minecraft mc = Minecraft.getInstance();
		List<Entry> out = new ArrayList<>();
		net.minecraft.client.multiplayer.ClientLevel level = mc.level;
		if (mc.player != null && level != null) {
			EntityRenderer pr = mc.getEntityRenderDispatcher().getRenderer(mc.player);
			net.minecraft.world.entity.LivingEntity pe = new net.minecraft.client.player.RemotePlayer(level,
					new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "Pose")
					//? if >=1.19 && <1.19.3
					/^, null^/
					) {
				@Override
				public int getTicksUsingItem() {
					return probe.ticksUsing;
				}

				@Override
				public boolean isUsingItem() {
					return probe.ticksUsing > 0;
				}

				@Override
				public net.minecraft.world.item.ItemStack getUseItem() {
					return probe.ticksUsing > 0 ? new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CROSSBOW)
							: net.minecraft.world.item.ItemStack.EMPTY;
				}
			};
			String src = "Player";
			add(out, src, pr, pe, "Walk", s -> walk(s));
			add(out, src, pr, pe, "Crouch", s -> s.crouching = true);
			add(out, src, pr, pe, "Sit", s -> s.riding = true);
			add(out, src, pr, pe, "Swim", s -> {
				s.swimAmount = 1.0f;
				s.walkPos = 5.0f;
			});
			add(out, src, pr, pe, "Swing", s -> s.swing = true);
			arm(out, src, pr, pe, "Hold Item", HumanoidModel.ArmPose.ITEM, 0);
			arm(out, src, pr, pe, "Block", HumanoidModel.ArmPose.BLOCK, 0);
			arm(out, src, pr, pe, "Aim Bow", HumanoidModel.ArmPose.BOW_AND_ARROW, 0);
			/^ the trident's throw is THROW_SPEAR before 1.21.2; the spear itself (26.x) is not in this version ^/
			arm(out, src, pr, pe, "Throw Trident", HumanoidModel.ArmPose.THROW_SPEAR, 0);
			arm(out, src, pr, pe, "Crossbow Charge", HumanoidModel.ArmPose.CROSSBOW_CHARGE, 12);
			arm(out, src, pr, pe, "Crossbow Aim", HumanoidModel.ArmPose.CROSSBOW_HOLD, 0);
			arm(out, src, pr, pe, "Spyglass", HumanoidModel.ArmPose.SPYGLASS, 0);
			/^ the horn came in 1.19, the brush in 1.20: by name, left out where the game has none ^/
			arm(out, src, pr, pe, "Horn", armPose("TOOT_HORN"), 0);
			arm(out, src, pr, pe, "Brush", armPose("BRUSH"), 10);
		}
		Map<EntityType<?>, EntityRenderer<?>> renderers = ((EntityRenderDispatcherAccessor) mc.getEntityRenderDispatcher())
				.photomode$renderers();
		EntityRenderer zr = renderers.get(net.minecraft.world.entity.EntityType.ZOMBIE);
		if (zr != null && level != null) {
			String src = sourceOf(net.minecraft.world.entity.EntityType.ZOMBIE);
			var ze = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
			add(out, src, zr, ze, "Arms Out", s -> { });
			add(out, src, zr, ze, "Attack", s -> {
				s.aggressive = true;
				s.swing = true;
			});
		}
		EntityRenderer sr = renderers.get(net.minecraft.world.entity.EntityType.SKELETON);
		if (sr != null && level != null) {
			var se = net.minecraft.world.entity.EntityType.SKELETON.create(level);
			if (se != null) {
				se.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,
						new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BOW));
			}
			add(out, sourceOf(net.minecraft.world.entity.EntityType.SKELETON), sr, se, "Aim Bow", s -> s.aggressive = true);
		}
		EntityRenderer pg = renderers.get(net.minecraft.world.entity.EntityType.PIGLIN);
		if (pg != null && level != null) {
			String src = sourceOf(net.minecraft.world.entity.EntityType.PIGLIN);
			var ge = new net.minecraft.world.entity.monster.piglin.Piglin(net.minecraft.world.entity.EntityType.PIGLIN, level) {
				@Override
				public PiglinArmPose getArmPose() {
					return probe.piglin != null ? probe.piglin : super.getArmPose();
				}

				@Override
				public int getTicksUsingItem() {
					return probe.ticksUsing;
				}

				@Override
				public net.minecraft.world.item.ItemStack getUseItem() {
					return probe.ticksUsing > 0 ? new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CROSSBOW)
							: net.minecraft.world.item.ItemStack.EMPTY;
				}
			};
			add(out, src, pg, ge, "Admire", s -> s.piglin = PiglinArmPose.ADMIRING_ITEM);
			add(out, src, pg, ge, "Dance", s -> {
				s.piglin = PiglinArmPose.DANCING;
				s.age = 5.0f;
			});
			add(out, src, pg, ge, "Crossbow Charge", s -> {
				s.piglin = PiglinArmPose.CROSSBOW_CHARGE;
				s.ticksUsing = 12;
			});
			add(out, src, pg, ge, "Crossbow Aim", s -> s.piglin = PiglinArmPose.CROSSBOW_HOLD);
			add(out, src, pg, ge, "Attack", s -> {
				s.piglin = PiglinArmPose.ATTACKING_WITH_MELEE_WEAPON;
				s.swing = true;
			});
		}
		BANK.clear();
		BANK.addAll(out);
		loaded = true;
		Photomode.LOGGER.info("[Photomode] pose bank built: {} poses", BANK.size());
		return BANK.size();
	}

	private static void walk(Probe s) {
		s.walkPos = 0.0f;
		s.walkSpeed = 1.0f;
	}

	/^ The arm pose of that name, or null where this version of the game has none. ^/
	private static HumanoidModel.ArmPose armPose(String name) {
		for (HumanoidModel.ArmPose p : HumanoidModel.ArmPose.values()) {
			if (p.name().equals(name)) {
				return p;
			}
		}
		return null;
	}

	private static void arm(List<Entry> out, String src, EntityRenderer<?> r, net.minecraft.world.entity.LivingEntity e,
			String label, HumanoidModel.ArmPose pose, int ticks) {
		if (pose == null) {
			return;
		}
		add(out, src, r, e, label, s -> {
			s.rightArmPose = pose;
			s.ticksUsing = ticks;
		});
	}

	@SuppressWarnings({"rawtypes", "unchecked"})
	private static void add(List<Entry> out, String source, EntityRenderer r, net.minecraft.world.entity.LivingEntity e,
			String label, Consumer<Probe> set) {
		if (e == null || !(r instanceof LivingEntityRenderer lr) || !(lr.getModel() instanceof HumanoidModel model)) {
			return;
		}
		try {
			float[][] neutral = read(model, e, s -> { });
			float[][] posed = read(model, e, set);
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
		} finally {
			probe = new Probe();
		}
	}

	@SuppressWarnings({"rawtypes", "unchecked"})
	private static float[][] read(HumanoidModel h, net.minecraft.world.entity.LivingEntity e, Consumer<Probe> set) {
		Probe p = new Probe();
		set.accept(p);
		probe = p;
		// the model is shared with every character drawn: everything it holds is put back after
		ModelPart root = McWorld.root(h);
		List<ModelPart> all = root != null ? root.getAllParts().toList()
				: List.of(h.head, h.hat, h.body, h.rightArm, h.leftArm, h.rightLeg, h.leftLeg);
		List<net.minecraft.client.model.geom.PartPose> before = new ArrayList<>();
		for (ModelPart m : all) {
			before.add(m.storePose());
		}
		float attack = h.attackTime, swim = h.swimAmount;
		boolean riding = h.riding, young = h.young, crouching = h.crouching;
		HumanoidModel.ArmPose left = h.leftArmPose, right = h.rightArmPose;
		try {
			if (e instanceof net.minecraft.world.entity.Mob m) {
				m.setAggressive(p.aggressive);
			}
			e.swingingArm = net.minecraft.world.InteractionHand.MAIN_HAND;
			h.leftArmPose = HumanoidModel.ArmPose.EMPTY;
			h.rightArmPose = HumanoidModel.ArmPose.EMPTY;
			h.prepareMobModel(e, p.walkPos, p.walkSpeed, 0.0f);
			h.attackTime = p.swing ? 0.25f : 0.0f;
			h.riding = p.riding;
			h.young = false;
			h.crouching = p.crouching;
			h.swimAmount = p.swimAmount;
			if (p.rightArmPose != null) {
				h.rightArmPose = p.rightArmPose;
			}
			h.setupAnim(e, p.walkPos, p.walkSpeed, p.age, 0.0f, 0.0f);
			ModelPart[] ps = {h.head, h.body, h.rightArm, h.leftArm, h.rightLeg, h.leftLeg};
			float[][] v = new float[ps.length][];
			for (int i = 0; i < ps.length; i++) {
				ModelPart q = ps[i];
				v[i] = new float[] {q.xRot, q.yRot, q.zRot, q.x, q.y, q.z};
			}
			return v;
		} finally {
			for (int i = 0; i < all.size(); i++) {
				all.get(i).loadPose(before.get(i));
			}
			h.attackTime = attack;
			h.swimAmount = swim;
			h.riding = riding;
			h.young = young;
			h.crouching = crouching;
			h.leftArmPose = left;
			h.rightArmPose = right;
		}
	}
	*///?}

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
}
