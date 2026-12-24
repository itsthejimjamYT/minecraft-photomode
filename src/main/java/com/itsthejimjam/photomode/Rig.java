package com.itsthejimjam.photomode;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import com.itsthejimjam.photomode.mixin.ModelPartAccessor;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The Studio's joints on the game's own models.
 *
 * <p>A model with a head, a body, two arms and two legs (players, zombies, skeletons ...) gets ten joints: Head,
 * Torso, an Arm and an Elbow each side, a Leg and a Knee each side. The game's arm and leg are one box each, so the
 * box is rebuilt as two at its middle and the lower half becomes a part of its own hanging on the upper one (the model
 * looks the same until the elbow or knee is bent). Torso turns the body, head and arms together about the waist.
 * Any other model keeps the game's own parts as joints.
 *
 * <p>The models are shared by every character of that kind, so the parts made here are set back to straight every
 * time a model is set up, and bent only for a character the Studio poses.
 */
public final class Rig {

	/** What a drag needs to know about one joint, from the last time its model was drawn. */
	public static final class Info {
		final Matrix4f parent = new Matrix4f();   // the joint's parent in view-relative world space
		float px, py, pz;                         // pivot in the parent, blocks
		float bx, by, bz;                         // the game's own rotation, radians
		final Vector3f tip = new Vector3f();      // the end of what the joint moves, blocks, in the joint's own space
		boolean hinge;                            // elbows and knees: a drag bends on one axis
	}

	private static final class Lower {
		String name;
		ModelPart part;
		final List<ModelPart[]> layers = new ArrayList<>();   // {the game's layer part, its lower half}
		final Vector3f upperTip = new Vector3f();
		final Vector3f lowerTip = new Vector3f();
		float x, y, z;   // where the part hangs on the upper half

		/** Straight and in its place: the game doesn't know this part and never puts it back itself. */
		void rest() {
			part.setPos(x, y, z);
			part.setRotation(0.0f, 0.0f, 0.0f);
		}
	}

	private static final class Seg {
		boolean humanoid;
		final Map<String, Lower> lowers = new LinkedHashMap<>();
		float bodyBottom;   // px below the body's own origin
	}

	private static final Map<ModelPart, Seg> SEGS = new WeakHashMap<>();
	/** Every lower half made here, by its part: found again when another mod swaps a model's parts in and out. */
	private static final Map<ModelPart, Lower> LOWERS = new WeakHashMap<>();
	/** Boxes that could not be rebuilt (another mod's own kind): not tried again every frame. */
	private static final java.util.Set<ModelPart.Cube> NOCUT = java.util.Collections.newSetFromMap(new WeakHashMap<>());
	private static final String[] LIMBS = {"left_arm", "right_arm", "left_leg", "right_leg"};
	private static final String[] SKIP = {"hat", "jacket", "sleeve", "pants", "cloak", "ear", "armor", "saddle"};

	private Rig() {
	}

	private static ModelPartAccessor acc(ModelPart p) {
		return (ModelPartAccessor) (Object) p;
	}

	public static String label(String joint) {
		String s = switch (joint) {
			case "torso" -> "Torso";
			case "left_arm_lower" -> "Left Elbow";
			case "right_arm_lower" -> "Right Elbow";
			case "left_leg_lower" -> "Left Knee";
			case "right_leg_lower" -> "Right Knee";
			default -> joint.replace('_', ' ');
		};
		StringBuilder b = new StringBuilder();
		for (String w : s.split(" ")) {
			if (!w.isEmpty()) {
				b.append(b.length() > 0 ? " " : "").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
			}
		}
		return b.toString();
	}

	// ------------------------------------------------------------------ cutting an arm or leg in two

	/** Before 1.20: a box told which of its six faces it leaves out (bit i, in the order made; mixin/CubeFacesMixin). */
	public interface Faces {
		void photomode$skipFaces(int mask);
	}

	/** How a box was declared: texture offset and size, how much it is drawn bigger than its numbers, mirrored. */
	private record Spec(int u, int v, float tw, float th, float gx, float gy, float gz, boolean mirror) {
	}

	private static final Set<Direction> ALL = EnumSet.allOf(Direction.class);
	private static final Set<Direction> SIDES = EnumSet.of(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST);
	private static final Set<Direction> ENDS = EnumSet.of(Direction.UP, Direction.DOWN);

	private static ModelPart.Cube box(Spec sp, int u, int v, float x, float y, float z, float w, float h, float d,
			Set<Direction> faces) {
		//? if >=1.20 {
		return new ModelPart.Cube(u, v, x, y, z, w, h, d, sp.gx, sp.gy, sp.gz, sp.mirror, sp.tw, sp.th, faces);
		//?} else {
		/*/^ before 1.20 a box has all six faces, made in this order: east, west, down, up, north, south (CubeFacesMixin) ^/
		ModelPart.Cube c = new ModelPart.Cube(u, v, x, y, z, w, h, d, sp.gx, sp.gy, sp.gz, sp.mirror, sp.tw, sp.th);
		Direction[] order = {Direction.EAST, Direction.WEST, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH};
		int skip = 0;
		for (int i = 0; i < order.length; i++) {
			skip |= faces.contains(order[i]) ? 0 : 1 << i;
		}
		((Faces) c).photomode$skipFaces(skip);
		return c;
		*///?}
	}

	/** A box's faces: per face its corners as {x, y, z (px, the part's own space), u, v}. */
	private static float[][][] faces(ModelPart.Cube c) {
		//? if >=1.21.2 {
		float[][][] out = new float[c.polygons.length][][];
		for (int i = 0; i < out.length; i++) {
			ModelPart.Vertex[] vs = c.polygons[i].vertices();
			out[i] = new float[vs.length][];
			for (int k = 0; k < vs.length; k++) {
				//? if >=1.21.9 {
				out[i][k] = new float[] {vs[k].x(), vs[k].y(), vs[k].z(), vs[k].u(), vs[k].v()};
				//?} else
				/*out[i][k] = new float[] {vs[k].pos().x(), vs[k].pos().y(), vs[k].pos().z(), vs[k].u(), vs[k].v()};*/
			}
		}
		return out;
		//?} else {
		/*/^ before 1.21.2 the faces are private: the box draws them into this list instead (corners / 16 when drawn) ^/
		List<float[]> corners = new ArrayList<>();
		//? if >=1.21 {
		c.compile(new com.mojang.blaze3d.vertex.PoseStack().last(), new com.mojang.blaze3d.vertex.VertexConsumer() {
			@Override
			public void addVertex(float x, float y, float z, int color, float u, float v, int overlay, int light,
					float nx, float ny, float nz) {
				corners.add(new float[] {x * 16.0f, y * 16.0f, z * 16.0f, u, v});
			}

			@Override
			public com.mojang.blaze3d.vertex.VertexConsumer addVertex(float x, float y, float z) {
				return this;
			}

			@Override
			public com.mojang.blaze3d.vertex.VertexConsumer setColor(int r, int g, int b, int a) {
				return this;
			}

			@Override
			public com.mojang.blaze3d.vertex.VertexConsumer setUv(float u, float v) {
				return this;
			}

			@Override
			public com.mojang.blaze3d.vertex.VertexConsumer setUv1(int u, int v) {
				return this;
			}

			@Override
			public com.mojang.blaze3d.vertex.VertexConsumer setUv2(int u, int v) {
				return this;
			}

			@Override
			public com.mojang.blaze3d.vertex.VertexConsumer setNormal(float x, float y, float z) {
				return this;
			}
		}, 0, 0, -1);
		//?} else {
		/^c.compile(new com.mojang.blaze3d.vertex.PoseStack().last(), new com.mojang.blaze3d.vertex.VertexConsumer() {
			@Override
			public void vertex(float x, float y, float z, float r, float g, float b, float a, float u, float v, int overlay,
					int light, float nx, float ny, float nz) {
				corners.add(new float[] {x * 16.0f, y * 16.0f, z * 16.0f, u, v});
			}

			@Override
			public com.mojang.blaze3d.vertex.VertexConsumer vertex(double x, double y, double z) {
				return this;
			}

			@Override
			public com.mojang.blaze3d.vertex.VertexConsumer color(int r, int g, int b, int a) {
				return this;
			}

			@Override
			public com.mojang.blaze3d.vertex.VertexConsumer uv(float u, float v) {
				return this;
			}

			@Override
			public com.mojang.blaze3d.vertex.VertexConsumer overlayCoords(int u, int v) {
				return this;
			}

			@Override
			public com.mojang.blaze3d.vertex.VertexConsumer uv2(int u, int v) {
				return this;
			}

			@Override
			public com.mojang.blaze3d.vertex.VertexConsumer normal(float x, float y, float z) {
				return this;
			}

			@Override
			public void endVertex() {
			}

			@Override
			public void defaultColor(int r, int g, int b, int a) {
			}

			@Override
			public void unsetDefaultColor() {
			}
		}, 0, 0, 1.0f, 1.0f, 1.0f, 1.0f);
		^///?}
		float[][][] out = new float[corners.size() / 4][4][];
		for (int i = 0; i < corners.size(); i++) {
			out[i / 4][i % 4] = corners.get(i);
		}
		return out;
		*///?}
	}

	private static boolean same(ModelPart.Cube ca, ModelPart.Cube cb) {
		float[][][] a = faces(ca), b = faces(cb);
		if (a.length != b.length) {
			return false;
		}
		for (int i = 0; i < a.length; i++) {
			for (float[] va : a[i]) {
				boolean found = false;
				for (float[] vb : b[i]) {
					found |= Math.abs(va[0] - vb[0]) < 1e-3f && Math.abs(va[1] - vb[1]) < 1e-3f
							&& Math.abs(va[2] - vb[2]) < 1e-3f && Math.abs(va[3] - vb[3]) < 1e-4f
							&& Math.abs(va[4] - vb[4]) < 1e-4f;
				}
				if (!found) {
					return false;
				}
			}
		}
		return true;
	}

	/**
	 * A box keeps its corners but not how it was declared. The declaration is found by trying: the one that builds
	 * the very same faces is taken; null if none does (then the limb is left in one piece).
	 */
	private static Spec derive(ModelPart.Cube c) {
		float minU = 9, minV = 9, lx = Float.MAX_VALUE, ly = Float.MAX_VALUE, lz = Float.MAX_VALUE;
		for (float[][] p : faces(c)) {
			for (float[] v : p) {
				minU = Math.min(minU, v[3]);
				minV = Math.min(minV, v[4]);
				lx = Math.min(lx, v[0]);
				ly = Math.min(ly, v[1]);
				lz = Math.min(lz, v[2]);
			}
		}
		float[] sizes = {64, 32, 128, 16, 256, 48, 96, 512};
		for (float tw : sizes) {
			for (float th : sizes) {
				for (int m = 0; m < 2; m++) {
					Spec sp = new Spec(Math.round(minU * tw), Math.round(minV * th), tw, th, c.minX - lx, c.minY - ly,
							c.minZ - lz, m == 1);
					if (same(c, box(sp, sp.u, sp.v, c.minX, c.minY, c.minZ, c.maxX - c.minX, c.maxY - c.minY,
							c.maxZ - c.minZ, ALL))) {
						return sp;
					}
				}
			}
		}
		return null;
	}

	/**
	 * The boxes of a part cut at height s (px, the part's own space): {upper boxes, lower boxes}, the lower ones
	 * moved by -(cx, s, cz). Made with the game's own box constructor (so other renderers, such as Sodium's, draw
	 * them too): the upper half keeps the texture's upper rows, the lower half's sides start further down the
	 * texture and its two end faces come from a second box. Null if a box cannot be rebuilt.
	 */
	private static List<List<ModelPart.Cube>> cut(ModelPart part, float s, float cx, float cz) {
		List<ModelPart.Cube> upper = new ArrayList<>();
		List<ModelPart.Cube> lower = new ArrayList<>();
		for (ModelPart.Cube c : acc(part).photomode$cubes()) {
			if (c.maxY <= s + 0.01f) {
				upper.add(c);
				continue;
			}
			Spec sp = derive(c);
			if (sp == null) {
				return null;
			}
			float w = c.maxX - c.minX, h = c.maxY - c.minY, d = c.maxZ - c.minZ;
			if (c.minY >= s - 0.01f) {
				lower.add(box(sp, sp.u, sp.v, c.minX - cx, c.minY - s, c.minZ - cz, w, h, d, ALL));
				continue;
			}
			float hu = s - c.minY;
			if (Math.abs(hu - Math.round(hu)) > 0.01f) {
				return null;   // the cut has to fall on a texture row
			}
			upper.add(box(sp, sp.u, sp.v, c.minX, c.minY, c.minZ, w, hu, d, ALL));
			lower.add(box(sp, sp.u, sp.v + Math.round(hu), c.minX - cx, 0.0f, c.minZ - cz, w, h - hu, d, SIDES));
			lower.add(box(sp, sp.u, sp.v, c.minX - cx, 0.0f, c.minZ - cz, w, h - hu, d, ENDS));
		}
		return List.of(upper, lower);
	}

	private static boolean still(ModelPart p) {
		return p.x == 0 && p.y == 0 && p.z == 0 && p.xRot == 0 && p.yRot == 0 && p.zRot == 0;
	}

	private static Seg segment(ModelPart root) {
		Seg seg = new Seg();
		Map<String, ModelPart> top = acc(root).photomode$children();
		seg.humanoid = top.containsKey("head") && top.containsKey("body");
		for (String n : LIMBS) {
			seg.humanoid &= top.containsKey(n);
		}
		if (!seg.humanoid) {
			return seg;
		}
		List<ModelPart.Cube> body = acc(top.get("body")).photomode$cubes();
		seg.bodyBottom = body.isEmpty() ? 12.0f : body.get(0).maxY;
		for (String n : LIMBS) {
			try {
				ModelPart limb = top.get(n);
				ModelPart had = acc(limb).photomode$children().get(n + "_lower");
				if (had != null && LOWERS.containsKey(had)) {
					seg.lowers.put(n, LOWERS.get(had));   // already cut
					continue;
				}
				List<ModelPart.Cube> cubes = acc(limb).photomode$cubes();
				if (cubes.isEmpty() || NOCUT.contains(cubes.get(0))) {
					continue;
				}
				ModelPart.Cube main = cubes.get(0);
				float h = main.maxY - main.minY;
				if (h < 8.0f || h < 1.5f * (main.maxX - main.minX)) {
					continue;   // too short to have a middle joint
				}
				float s = main.minY + Math.round(h * 0.5f);
				float cx = (main.minX + main.maxX) * 0.5f, cz = (main.minZ + main.maxZ) * 0.5f;
				// plan every cut first: nothing is changed unless the whole limb can be rebuilt
				List<List<ModelPart.Cube>> own = cut(limb, s, cx, cz);
				Map<String, List<List<ModelPart.Cube>>> layers = new LinkedHashMap<>();
				boolean ok = own != null;
				for (Map.Entry<String, ModelPart> ch : acc(limb).photomode$children().entrySet()) {
					if (ok && still(ch.getValue()) && acc(ch.getValue()).photomode$children().isEmpty()) {
						List<List<ModelPart.Cube>> c = cut(ch.getValue(), s, cx, cz);
						ok = c != null;
						layers.put(ch.getKey(), c);
					}
				}
				if (!ok) {
					NOCUT.add(main);
					Photomode.LOGGER.info("[Photomode] {} keeps one piece: its boxes could not be rebuilt", n);
					continue;
				}
				Lower lw = new Lower();
				lw.name = n + "_lower";
				lw.upperTip.set(cx / 16.0f, s / 16.0f, cz / 16.0f);
				lw.lowerTip.set(0.0f, (main.maxY - s) / 16.0f, 0.0f);
				Map<String, ModelPart> lowerKids = new LinkedHashMap<>();
				for (Map.Entry<String, List<List<ModelPart.Cube>>> e : layers.entrySet()) {
					ModelPart layer = acc(limb).photomode$children().get(e.getKey());
					acc(layer).photomode$setCubes(e.getValue().get(0));
					ModelPart half = new ModelPart(e.getValue().get(1), new LinkedHashMap<>());
					lowerKids.put(e.getKey() + "_lower", half);
					lw.layers.add(new ModelPart[] {layer, half});
				}
				acc(limb).photomode$setCubes(own.get(0));
				lw.part = new ModelPart(own.get(1), lowerKids);
				lw.x = cx;
				lw.y = s;
				lw.z = cz;
				lw.rest();
				//? if >=1.19
				lw.part.setInitialPose(PartPose.offset(cx, s, cz));   // (1.18.2 has no initial pose)
				Map<String, ModelPart> kids = new LinkedHashMap<>(acc(limb).photomode$children());
				kids.put(lw.name, lw.part);
				acc(limb).photomode$setChildren(kids);
				seg.lowers.put(n, lw);
				LOWERS.put(lw.part, lw);
			} catch (Throwable t) {
				Photomode.LOGGER.warn("[Photomode] could not give {} a middle joint: {}", n, t.toString());
			}
		}
		return seg;
	}

	// ------------------------------------------------------------------ every time a model is set up

	/** The joints of this model, in menu order. */
	public static List<String> names(ModelPart root) {
		Seg seg = SEGS.get(root);
		List<String> out = new ArrayList<>();
		if (seg != null && seg.humanoid) {
			out.add("head");
			out.add("torso");
			for (String n : LIMBS) {
				out.add(n);
				if (seg.lowers.containsKey(n)) {
					out.add(n + "_lower");
				}
			}
			return out;
		}
		collect(root, out);
		return out;
	}

	private static void collect(ModelPart part, List<String> out) {
		for (Map.Entry<String, ModelPart> c : acc(part).photomode$children().entrySet()) {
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

	/** The end of what a part moves: for a head a point in front of the face, else the far end of its first box. */
	private static void tipOf(String name, ModelPart p, Vector3f out) {
		List<ModelPart.Cube> cubes = acc(p).photomode$cubes();
		if (cubes.isEmpty()) {
			out.set(0.0f, 0.0f, 0.0f);
			return;
		}
		ModelPart.Cube c = cubes.get(0);
		float cx = (c.minX + c.maxX) * 0.5f, cy = (c.minY + c.maxY) * 0.5f, cz = (c.minZ + c.maxZ) * 0.5f;
		if (name.equals("head")) {
			out.set(cx / 16.0f, cy / 16.0f, (c.minZ - 3.0f) / 16.0f);
			return;
		}
		float[][] ends = {{c.minX, cy, cz}, {c.maxX, cy, cz}, {cx, c.minY, cz}, {cx, c.maxY, cz}, {cx, cy, c.minZ},
				{cx, cy, c.maxZ}};
		float best = -1.0f;
		for (float[] e : ends) {
			float d = e[0] * e[0] + e[1] * e[1] + e[2] * e[2];
			if (d > best) {
				best = d;
				out.set(e[0] / 16.0f, e[1] / 16.0f, e[2] / 16.0f);
			}
		}
	}

	private static Info info(Map<String, Info> infos, String name) {
		return infos.computeIfAbsent(name, k -> new Info());
	}

	/**
	 * After the game set a model up: straighten the parts made here, then, for a posed character, add its joint
	 * edits. {@code rootM} (the model's place relative to the camera) is given for the character's main model only:
	 * then the joints' places are noted for the handles and for drags.
	 *
	 * @param joints joint name -> rotate x, y, z (degrees), move x, y, z (blocks); null = not a posed character
	 * @return for a model with a head, body, arms and legs: how its body was moved and turned by the edits (the
	 *         Torso and the body's own joint, not the whole-character tilt), in the model's space; else null
	 */
	public static Matrix4f apply(ModelPart root, Map<String, float[]> joints, Matrix4f rootM, Map<String, Info> infos,
			Map<String, double[]> tips) {
		Seg seg = SEGS.get(root);
		if (seg == null && joints == null) {
			return null;
		}
		if (joints != null) {
			// every frame for a posed character: another mod (Entity Model Features) swaps the boxes and children
			// of the very same parts between its own model and the game's
			seg = segment(root);
			SEGS.put(root, seg);
		}
		for (Lower lw : seg.lowers.values()) {
			lw.rest();
			for (ModelPart[] pair : lw.layers) {
				pair[1].visible = pair[0].visible;
				//? if >=1.19
				pair[1].skipDraw = pair[0].skipDraw;   // (1.18.2 has no skipDraw)
			}
		}
		if (joints == null) {
			return null;
		}
		Matrix4f torso = null;
		Matrix4f bodyCarry = null;
		Map<String, ModelPart> top = acc(root).photomode$children();
		// "root": the whole character tilted about the point between its feet (the model's floor is 24 px down)
		Matrix4f whole = null;
		float[] rt = joints.get("root");
		if (rt != null) {
			whole = new Matrix4f().translate(rt[3], 1.5f + rt[4], rt[5]).rotateZYX(rad(rt[2]), rad(rt[1]), rad(rt[0]))
					.translate(0.0f, -1.5f, 0.0f);
			if (rootM != null) {
				rootM = new Matrix4f(rootM).mul(whole);
			}
		}
		if (seg.humanoid) {
			ModelPart body = top.get("body");
			float wx = body.x / 16.0f, wy = (body.y + seg.bodyBottom) / 16.0f, wz = body.z / 16.0f;
			float[] t = joints.get("torso");
			if (t != null) {
				torso = new Matrix4f().translate(wx + t[3], wy + t[4], wz + t[5])
						.rotateZYX(rad(t[2]), rad(t[1]), rad(t[0])).translate(-wx, -wy, -wz);
			}
			if (rootM != null) {
				Info in = info(infos, "torso");
				in.parent.set(rootM);
				in.px = wx + (t == null ? 0 : t[3]);
				in.py = wy + (t == null ? 0 : t[4]);
				in.pz = wz + (t == null ? 0 : t[5]);
				in.bx = in.by = in.bz = 0.0f;
				in.tip.set(0.0f, -seg.bodyBottom / 32.0f, 0.0f);   // its handle: the middle of the chest
				note(in, t, "torso", tips);
			}
		}
		// another character (creeper, villager, animals ...): a turned or moved "body" carries the head, arms, wings,
		// tail and the rest at the top of the model, as the player's torso does; legs stay where they stand
		Matrix4f carry = null;
		float[] bj = joints.get("body");
		ModelPart bodyPart = top.get("body");
		if (!seg.humanoid && bj != null && bodyPart != null) {
			ModelPart b = bodyPart;
			Matrix4f before = new Matrix4f().translate(b.x / 16.0f, b.y / 16.0f, b.z / 16.0f)
					.rotateZYX(b.zRot, b.yRot, b.xRot);
			Matrix4f after = new Matrix4f().translate(b.x / 16.0f + bj[3], b.y / 16.0f + bj[4], b.z / 16.0f + bj[5])
					.rotateZYX(b.zRot + rad(bj[2]), b.yRot + rad(bj[1]), b.xRot + rad(bj[0]));
			carry = after.mul(before.invert());
		}
		for (Map.Entry<String, ModelPart> c : top.entrySet()) {
			String n = c.getKey();
			boolean upper = seg.humanoid ? torso != null && (n.equals("head") || n.equals("body") || n.endsWith("_arm"))
					: carry != null && !n.equals("body") && !n.contains("leg");
			Matrix4f turn = seg.humanoid ? torso : carry;
			Matrix4f pm = rootM == null ? null : new Matrix4f(rootM);
			if (upper && pm != null) {
				pm.mul(turn);
			}
			boolean body = seg.humanoid && n.equals("body");
			Matrix4f bodyBefore = body ? local(c.getValue()) : null;
			part(seg, n, c.getValue(), joints, pm, infos, tips, body);
			if (body) {
				// what the edits did to the body: things worn on it that are models of their own (an elytra) follow
				bodyCarry = (upper ? new Matrix4f(turn) : new Matrix4f()).mul(local(c.getValue())).mul(bodyBefore.invert());
			}
			Matrix4f pre = !upper ? whole : (whole == null ? turn : new Matrix4f(whole).mul(turn));
			if (pre != null) {
				// the tilt and the torso's turn go on top of the part's own place and rotation
				ModelPart p = c.getValue();
				Matrix4f m = new Matrix4f(pre).translate(p.x / 16.0f, p.y / 16.0f, p.z / 16.0f)
						.rotateZYX(p.zRot, p.yRot, p.xRot);
				Vector3f pos = m.getTranslation(new Vector3f());
				Vector3f e = eulerZYX(m);
				p.setPos(pos.x * 16.0f, pos.y * 16.0f, pos.z * 16.0f);
				p.setRotation(e.x, e.y, e.z);
			}
		}
		return bodyCarry;
	}

	/** A part's place and turn in its parent, blocks. */
	private static Matrix4f local(ModelPart p) {
		return new Matrix4f().translate(p.x / 16.0f, p.y / 16.0f, p.z / 16.0f).rotateZYX(p.zRot, p.yRot, p.xRot);
	}

	/** A model worn on the body that has no body part of its own (an elytra: two wings only). */
	public static boolean wornOnBody(ModelPart root) {
		Map<String, ModelPart> top = acc(root).photomode$children();
		return top.containsKey("left_wing") && top.containsKey("right_wing") && !top.containsKey("body");
	}

	/**
	 * Such a model follows the body: {@code bodyCarry} (from {@link #apply} on the character's own model) goes on its
	 * top parts. {@code dz}: how far the game draws it behind the character's model (blocks; the elytra 0.125).
	 */
	public static void carry(ModelPart root, Matrix4f bodyCarry, float dz) {
		if (bodyCarry == null) {
			return;
		}
		Matrix4f c = new Matrix4f().translate(0.0f, 0.0f, -dz).mul(bodyCarry).translate(0.0f, 0.0f, dz);
		for (ModelPart p : acc(root).photomode$children().values()) {
			Matrix4f m = new Matrix4f(c).mul(local(p));
			Vector3f pos = m.getTranslation(new Vector3f());
			Vector3f e = eulerZYX(m);
			p.setPos(pos.x * 16.0f, pos.y * 16.0f, pos.z * 16.0f);
			p.setRotation(e.x, e.y, e.z);
		}
	}

	/**
	 * The x, y, z turns (applied z after y after x, as a model part takes them) of a matrix. The library's own
	 * reading loses the turn when y is a quarter turn (a limb twisted by exactly 90 degrees came out untwisted
	 * once a torso turn was on top), so that case is read here with z = 0.
	 */
	private static Vector3f eulerZYX(Matrix4f m) {
		float sy = -m.m02();
		if (Math.abs(sy) > 0.99999f) {
			float s = Math.signum(sy);
			return new Vector3f((float) Math.atan2(m.m10() * s, m.m11()), s * (float) (Math.PI / 2.0), 0.0f);
		}
		return m.getEulerAnglesZYX(new Vector3f());
	}

	private static float rad(float deg) {
		return (float) Math.toRadians(deg);
	}

	private static void part(Seg seg, String name, ModelPart p, Map<String, float[]> joints, Matrix4f parentM,
			Map<String, Info> infos, Map<String, double[]> tips, boolean hidden) {
		boolean made = name.endsWith("_lower") && isMade(seg, p);
		float[] j = joints.get(name);
		if (parentM != null && !hidden) {
			Info in = info(infos, name);
			in.parent.set(parentM);
			in.px = p.x / 16.0f + (j == null ? 0 : j[3]);
			in.py = p.y / 16.0f + (j == null ? 0 : j[4]);
			in.pz = p.z / 16.0f + (j == null ? 0 : j[5]);
			in.bx = p.xRot;
			in.by = p.yRot;
			in.bz = p.zRot;
			in.hinge = made;
			Lower lw = seg.lowers.get(name);
			if (lw != null) {
				in.tip.set(lw.upperTip);
			} else if (made) {
				in.tip.set(seg.lowers.get(name.substring(0, name.length() - 6)).lowerTip);
			} else {
				tipOf(name, p, in.tip);
			}
			note(in, j, name, tips);
		}
		if (j != null) {
			p.xRot += rad(j[0]);
			p.yRot += rad(j[1]);
			p.zRot += rad(j[2]);
			p.x += j[3] * 16.0f;
			p.y += j[4] * 16.0f;
			p.z += j[5] * 16.0f;
		}
		Matrix4f pm = parentM == null ? null : new Matrix4f(parentM).translate(p.x / 16.0f, p.y / 16.0f, p.z / 16.0f)
				.rotateZYX(p.zRot, p.yRot, p.xRot);
		for (Map.Entry<String, ModelPart> c : acc(p).photomode$children().entrySet()) {
			part(seg, c.getKey(), c.getValue(), joints, pm, infos, tips, false);
		}
	}

	private static boolean isMade(Seg seg, ModelPart p) {
		for (Lower lw : seg.lowers.values()) {
			if (lw.part == p) {
				return true;
			}
		}
		return false;
	}

	/** Where a joint's end is (relative to the camera) with these rotations (degrees) added to the game's own. */
	private static Vector3f end(Info in, float rx, float ry, float rz) {
		return new Matrix4f(in.parent).translate(in.px, in.py, in.pz)
				.rotateZYX(in.bz + rad(rz), in.by + rad(ry), in.bx + rad(rx)).transformPosition(new Vector3f(in.tip));
	}

	private static Matrix4f frame(Info in, float[] j) {
		return new Matrix4f(in.parent).translate(in.px, in.py, in.pz)
				.rotateZYX(in.bz + rad(j[2]), in.by + rad(j[1]), in.bx + rad(j[0]));
	}

	/** The joint's pivot, view-relative blocks (add View.p for the world). */
	public static Vector3f pivot(Info in) {
		return new Matrix4f(in.parent).transformPosition(new Vector3f(in.px, in.py, in.pz));
	}

	/** Where a point fixed to the joint (view-relative w) goes when rotation k (0 x, 1 y, 2 z) changes by deg. */
	public static Vector3f turned(Info in, float[] j, int k, float deg, Vector3f w) {
		Matrix4f now = frame(in, j);
		float[] t = j.clone();
		t[k] += deg;
		Vector3f local = new Matrix4f(now).invert().transformPosition(new Vector3f(w));
		return frame(in, t).transformPosition(local);
	}

	/** The world axis (unit, view-relative) that rotation k turns about: z of the parent, y after z, x after z and y. */
	public static Vector3f rotAxis(Info in, float[] j, int k) {
		Matrix4f m = new Matrix4f(in.parent);
		if (k <= 1) {
			m.rotateZ(in.bz + rad(j[2]));
		}
		if (k == 0) {
			m.rotateY(in.by + rad(j[1]));
		}
		return m.transformDirection(new Vector3f(k == 0 ? 1 : 0, k == 1 ? 1 : 0, k == 2 ? 1 : 0)).normalize();
	}

	/** MOVE values (parent axes) that move the joint by this world (view-relative) step. */
	public static Vector3f moveFor(Info in, Vector3f world) {
		return new Matrix4f(in.parent).invert().transformDirection(new Vector3f(world));
	}

	/** Blocks of world movement per block of MOVE k, and its direction (unit, view-relative). */
	public static Vector3f moveDir(Info in, int k) {
		return new Matrix4f(in.parent).transformDirection(new Vector3f(k == 0 ? 1 : 0, k == 1 ? 1 : 0, k == 2 ? 1 : 0));
	}

	private static void note(Info in, float[] j, String name, Map<String, double[]> tips) {
		if (tips == null) {
			return;
		}
		Vector3f o = j == null ? end(in, 0, 0, 0) : end(in, j[0], j[1], j[2]);
		tips.put(name, new double[] {View.px + o.x, View.py + o.y, View.pz + o.z});
	}

	/**
	 * A drag of a joint's handle by dx, dy menu units: the joint turns so that its end follows the mouse (the turn
	 * about each axis is tried by one degree, and the mix of the three that moves the end most nearly by dx, dy on
	 * screen is taken).
	 */
	public static void drag(Info in, float[] j, float dx, float dy) {
		if (in == null) {
			return;
		}
		Vector3f o = end(in, j[0], j[1], j[2]);
		float[] s0 = View.project(View.px + o.x, View.py + o.y, View.pz + o.z);
		if (s0 == null) {
			return;
		}
		int axes = in.hinge ? 1 : 3;
		float[][] col = new float[3][2];
		for (int k = 0; k < axes; k++) {
			Vector3f q = end(in, j[0] + (k == 0 ? 1 : 0), j[1] + (k == 1 ? 1 : 0), j[2] + (k == 2 ? 1 : 0));
			float[] s = View.project(View.px + q.x, View.py + q.y, View.pz + q.z);
			if (s == null) {
				return;
			}
			col[k][0] = s[0] - s0[0];
			col[k][1] = s[1] - s0[1];
		}
		// damped least squares: turn = Jt (J Jt + d)^-1 (dx, dy)
		float a = 0, b = 0, d = 0;
		for (int k = 0; k < axes; k++) {
			a += col[k][0] * col[k][0];
			b += col[k][0] * col[k][1];
			d += col[k][1] * col[k][1];
		}
		float damp = 0.02f * (a + d) + 1e-5f;
		a += damp;
		d += damp;
		float det = a * d - b * b;
		if (Math.abs(det) < 1e-9f) {
			return;
		}
		float y0 = (d * dx - b * dy) / det, y1 = (a * dy - b * dx) / det;
		for (int k = 0; k < axes; k++) {
			float turn = Mc.clamp(col[k][0] * y0 + col[k][1] * y1, -25.0f, 25.0f);
			j[k] = Mth.wrapDegrees(j[k] + turn);
		}
	}

	/**
	 * From StudioHandMixin, right after the game placed a held thing at an arm (the arm's own part only): the arm's
	 * lower half made here is added, so the thing stays in the hand when the elbow is bent. Nothing changes while the
	 * elbow is straight and unmoved.
	 */
	public static void handFollows(ModelPart root, boolean left, com.mojang.blaze3d.vertex.PoseStack poseStack) {
		if (root == null) {
			return;
		}
		String n = left ? "left_arm" : "right_arm";
		ModelPart arm = acc(root).photomode$children().get(n);
		ModelPart low = arm == null ? null : acc(arm).photomode$children().get(n + "_lower");
		Lower lw = low == null ? null : LOWERS.get(low);
		if (lw == null) {
			return;
		}
		// the lower half turns about the elbow (its pivot, where the cut was made) and may be moved from there
		float px = lw.upperTip.x * 16.0f, py = lw.upperTip.y * 16.0f, pz = lw.upperTip.z * 16.0f;
		if (low.xRot == 0.0f && low.yRot == 0.0f && low.zRot == 0.0f && low.x == px && low.y == py && low.z == pz) {
			return;
		}
		low.translateAndRotate(poseStack);
		poseStack.translate(-lw.upperTip.x, -lw.upperTip.y, -lw.upperTip.z);
	}

	/** Photo mode closed: every elbow and knee made here goes straight again. */
	public static void straighten() {
		for (Seg seg : SEGS.values()) {
			for (Lower lw : seg.lowers.values()) {
				lw.rest();
			}
		}
	}
}
