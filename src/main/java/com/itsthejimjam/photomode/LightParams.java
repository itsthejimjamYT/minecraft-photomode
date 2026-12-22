package com.itsthejimjam.photomode;

import java.nio.ByteBuffer;
import java.util.Map;

import com.itsthejimjam.photomode.mixin.PostChainAccessor;
import com.itsthejimjam.photomode.mixin.PostPassAccessor;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.world.phys.Vec3;

import org.joml.Matrix4f;
import org.joml.Vector3fc;
import org.lwjgl.system.MemoryUtil;

/**
 * Feeds the lights pass's {@code LightsConfig} block every frame: the camera's view
 * angles and depth mapping (read from the projection matrix the game rendered with), and
 * each light moved from world coordinates into the camera's view space (x right, y up,
 * z ahead), so the shader needs no matrices.
 */
public final class LightParams {
	/** Lab (PM_LIGHTDBG=1): under a shader pack the lights pass tints what the depth puts within 10 blocks red, to see
	 *  whether the depth's outlines sit on the picture's. */
	private static final boolean DEPTH_DEBUG = System.getenv("PM_LIGHTDBG") != null;

	private static final String BLOCK = "LightsConfig";
	/** std140: 2 + 6 x 4 vec4 = 26 vec4 = 416 bytes. */
	private static final int SIZE = 592;   // + 6 vec4 of weather
	private static final ByteBuffer SCRATCH = MemoryUtil.memAlloc(SIZE);

	/** How much a light of power 1 adds to a surface's own colour right at the light.
	 *  ESTIMATE: a design value of this mod (the Zelda build scales by a measured scene gain). */
	private static final float POWER_GAIN = 1.0f;

	private static GpuBuffer buffer;
	private static Object lastLevel;
	private static boolean logged;

	private LightParams() {
	}

	public static void apply(PostChain chain) {
		if (!ensureBuffer(chain)) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != lastLevel) {
			// lights belong to the world they were placed in
			if (lastLevel != null) {
				Lights.forget();
			}
			lastLevel = mc.level;
		}

		Camera cam = Mc.camera();
		Matrix4f proj = Mc.projection();

		// Perspective matrix: x_clip = m00 x, y_clip = m11 y, w_clip = -z, and
		// z_clip = m22 z + m32. With the distance ahead d = -z the depth the game stores is
		// z_clip / w_clip = m32 / d - m22, so d = m32 / (depth + m22). A conventional
		// (shader-pack) depth buffer over the same near / far planes is 1 minus that.
		float tanX = 1.0f / Math.abs(proj.m00());
		float tanY = 1.0f / Math.abs(proj.m11());
		// With Iris the matrix is the OpenGL kind instead (seen in the log: m22 = -1.0000978,
		// m32 = -0.10000488 = near 0.05, far 1024): depth = 0.5 * (-m22 - m32 / d) + 0.5, so
		// d = (-m32 / 2) / ((1 - depth) + (-m22 - 1) / 2). The shader uses 1 - depth there.
		boolean glKind = proj.m32() < 0.0f;
		float depthA = glKind ? (-proj.m22() - 1.0f) * 0.5f : proj.m22();
		float depthB = glKind ? -proj.m32() * 0.5f : proj.m32();
		boolean usable = Float.isFinite(tanX) && Float.isFinite(tanY) && depthB > 0.0f
				&& Math.abs(proj.m23() + 1.0f) < 1e-4f && cam != null && cam.isInitialized();

		if (!logged && Lights.anyOn()) {
			logged = true;
			Photomode.LOGGER.info(
					"[Photomode] lights: projection m00={} m11={} m22={} m32={} m23={} usable={}",
					proj.m00(), proj.m11(), proj.m22(), proj.m32(), proj.m23(),
					usable);
		}

		View.update();
		Lights.frame();

		SCRATCH.clear();
		Std140Builder b = Std140Builder.intoBuffer(SCRATCH);
		b.putVec4(tanX, tanY, depthA, depthB);
		// x, w: the picture's centre off the axis (shift lens), in NDC: NDC x = m00 * (x / -z) - m20
		b.putVec4(usable ? proj.m20() : 0.0f, CharMask.view() != null ? 1.0f : 0.0f, Lights.ambient(),
				usable ? proj.m21() : 0.0f);

		// Lights > LIGHTS only where the characters can be told apart (CharMask); elsewhere (a shader pack: the row is
		// hidden there) every light lights everything. Before, a light set to Characters Only lit nothing under a
		// shader pack and Scene Only lit the characters too (James 2026-12-18).
		boolean maskOn = CharMask.view() != null;
		// w of the last weather row: 1 = soften the lights' edges, where the picture's outlines and the depth's may
		// not agree (a shader pack's temporal anti-aliasing)
		float softEdges = ShaderPackCompat.shaderPackActive() ? (DEPTH_DEBUG ? 2.0f : 1.0f) : 0.0f;
		Vec3 cp = usable ? McWorld.camPos(cam) : Vec3.ZERO;
		Vector3fc fwd = usable ? McWorld.camForward(cam) : null;
		Vector3fc up = usable ? McWorld.camUp(cam) : null;
		Vector3fc left = usable ? McWorld.camLeft(cam) : null;
		for (int i = 0; i < Lights.MAX; i++) {
			Lights.Light l = i < Lights.count() ? Lights.get(i) : null;
			if (!usable || l == null || !l.on) {
				b.putVec4(0.0f, 0.0f, 0.0f, 0.0f);
				b.putVec4(0.0f, 0.0f, 0.0f, 0.0f);
				b.putVec4(0.0f, 0.0f, 1.0f, 0.0f);
				b.putVec4(0.0f, 0.0f, 0.0f, 0.0f);
				continue;
			}
			float dx = (float) (l.x - cp.x);
			float dy = (float) (l.y - cp.y);
			float dz = (float) (l.z - cp.z);
			float vx = -(dx * left.x() + dy * left.y() + dz * left.z());
			float vy = dx * up.x() + dy * up.y() + dz * up.z();
			float vz = dx * fwd.x() + dy * fwd.y() + dz * fwd.z();
			float[] aim = l.dir();
			float ax = -(aim[0] * left.x() + aim[1] * left.y() + aim[2] * left.z());
			float ay = aim[0] * up.x() + aim[1] * up.y() + aim[2] * up.z();
			float az = aim[0] * fwd.x() + aim[1] * fwd.y() + aim[2] * fwd.z();
			float[] col = l.color();
			// Zelda's spot: outer half angle = Outer Angle, inner = outer x (1 - 0.9 x edge softness)
			double outer = Math.toRadians(Math.max(3.0f, Math.min(85.0f, l.coneDeg)));
			float cosOuter = (float) Math.cos(outer);
			float cosInner = (float) Math.cos(outer * (1.0f - l.soft * 0.9f));

			b.putVec4(vx, vy, vz, l.radius);
			// w: 1 = spot, plus 2 x LIGHTS (Characters Only 3, Scene Only 5)
			b.putVec4(col[0] * l.power * POWER_GAIN, col[1] * l.power * POWER_GAIN, col[2] * l.power * POWER_GAIN,
					1.0f + 2.0f * (maskOn ? l.affect : 0));
			b.putVec4(ax, ay, az, cosOuter);
			b.putVec4(cosInner, l.shadow ? 1.0f : 0.0f, l.diffuse, l.spec ? 1.0f : 0.0f);
		}
		if (usable && Backdrop.on()) {
			float bx = (float) (Backdrop.x - cp.x), by = (float) (Backdrop.y - cp.y), bz = (float) (Backdrop.z - cp.z);
			double[] n = Backdrop.normal();
			float nx = (float) n[0], nz = (float) n[2];
			float[] col = Backdrop.rgb();
			b.putVec4(-(bx * left.x() + by * left.y() + bz * left.z()), bx * up.x() + by * up.y() + bz * up.z(),
					bx * fwd.x() + by * fwd.y() + bz * fwd.z(), 1.0f);
			b.putVec4(-(nx * left.x() + nz * left.z()), nx * up.x() + nz * up.z(), nx * fwd.x() + nz * fwd.z(),
					Backdrop.halfWidth());
			// along the wall = its facing turned a quarter round the vertical
			b.putVec4(-(nz * left.x() - nx * left.z()), nz * up.x() - nx * up.z(), nz * fwd.x() - nx * fwd.z(),
					Backdrop.floorReach());
			b.putVec4(-left.y(), up.y(), fwd.y(), Backdrop.tall());
			b.putVec4(col[0], col[1], col[2], Backdrop.edgeBlocks());
		} else {
			for (int i = 0; i < 5; i++) {
				b.putVec4(0.0f, 0.0f, 0.0f, 0.0f);
			}
		}
		// weather (W0..W5)
		boolean wx = TimeWeather.anyEffect() && usable;
		float[] hue = TimeWeather.hueRgb();
		b.putVec4(TimeWeather.fog, TimeWeather.fogBright, TimeWeather.fogSat, TimeWeather.fogDist);
		b.putVec4(hue[0], hue[1], hue[2], TimeWeather.seed);
		b.putVec4(TimeWeather.rain, TimeWeather.snow, TimeWeather.wind, TimeWeather.lightning);
		b.putVec4(TimeWeather.clouds, TimeWeather.clock(), TimeWeather.boltAngle, wx ? 1.0f : 0.0f);
		if (usable) {
			b.putVec4(-left.y(), up.y(), fwd.y(), 0.0f);
			b.putVec4(-left.x(), up.x(), fwd.x(), softEdges);
		} else {
			b.putVec4(0.0f, 0.0f, 0.0f, 0.0f);
			b.putVec4(0.0f, 0.0f, 0.0f, softEdges);
		}
		SCRATCH.rewind();

		RenderSystem.getDevice().createCommandEncoder().writeToBuffer(buffer.slice(), SCRATCH);
	}

	private static boolean ensureBuffer(PostChain chain) {
		try {
			for (PostPass pass : ((PostChainAccessor) chain).photomode$passes()) {
				Map<String, GpuBuffer> uniforms = ((PostPassAccessor) pass).photomode$customUniforms();
				GpuBuffer current = uniforms.get(BLOCK);
				if (current == null) {
					continue;
				}
				if (current == buffer) {
					return true;
				}
				if (buffer == null || buffer.isClosed()) {   // the game closes it with the chain when resources reload
					buffer = Mc.buffer(
							() -> "photomode LightsConfig",
							GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST,
							(long) SIZE);
				}
				uniforms.put(BLOCK, buffer);
				current.close();
				return true;
			}
		} catch (Throwable t) {
			Photomode.LOGGER.warn("[Photomode] lights uniform setup failed: {}", t.toString());
		}
		return false;
	}
}
