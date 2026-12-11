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
import net.minecraft.client.renderer.state.level.CameraRenderState;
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
	private static final String BLOCK = "LightsConfig";
	/** std140: 2 + 4 x 4 vec4 = 18 vec4 = 288 bytes. */
	private static final int SIZE = 288;
	private static final ByteBuffer SCRATCH = MemoryUtil.memAlloc(SIZE);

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
				Lights.clear();
			}
			lastLevel = mc.level;
		}

		Camera cam = mc.gameRenderer.mainCamera();
		CameraRenderState state = mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState;
		Matrix4f proj = state.projectionMatrix;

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
					"[Photomode] lights: projection m00={} m11={} m22={} m32={} m23={} | camera fov={} depthFar={} usable={}",
					proj.m00(), proj.m11(), proj.m22(), proj.m32(), proj.m23(),
					cam == null ? Float.NaN : cam.getFov(), state.depthFar, usable);
		}

		boolean markers = !PhotoCapture.wantsBigFrame() && SettingsPanelScreen.lightsTabShowing();

		SCRATCH.clear();
		Std140Builder b = Std140Builder.intoBuffer(SCRATCH);
		b.putVec4(tanX, tanY, depthA, depthB);
		b.putVec4(markers ? 1.0f : 0.0f, Lights.selectedIndex(), 0.0f, 0.0f);

		Vec3 cp = usable ? cam.position() : Vec3.ZERO;
		Vector3fc fwd = usable ? cam.forwardVector() : null;
		Vector3fc up = usable ? cam.upVector() : null;
		Vector3fc left = usable ? cam.leftVector() : null;
		for (int i = 0; i < Lights.COUNT; i++) {
			Lights.Light l = Lights.get(i);
			if (!usable || !l.on()) {
				b.putVec4(0.0f, 0.0f, 0.0f, 0.0f);
				b.putVec4(0.0f, 0.0f, 0.0f, 0.0f);
				b.putVec4(0.0f, 0.0f, 1.0f, 0.0f);
				b.putVec4(0.0f, 0.0f, 0.0f, 0.0f);
				continue;
			}
			float dx = (float) (l.x() - cp.x);
			float dy = (float) (l.y() - cp.y);
			float dz = (float) (l.z() - cp.z);
			float vx = -(dx * left.x() + dy * left.y() + dz * left.z());
			float vy = dx * up.x() + dy * up.y() + dz * up.z();
			float vz = dx * fwd.x() + dy * fwd.y() + dz * fwd.z();
			Vector3fc aim = l.aim();
			float ax = -(aim.x() * left.x() + aim.y() * left.y() + aim.z() * left.z());
			float ay = aim.x() * up.x() + aim.y() * up.y() + aim.z() * up.z();
			float az = aim.x() * fwd.x() + aim.y() * fwd.y() + aim.z() * fwd.z();
			float[] col = l.linearColor();
			double half = Math.toRadians(l.coneDegrees() * 0.5);
			// the inner 70 % of the cone is at full strength; the rest fades to the edge
			float cosOuter = (float) Math.cos(half);
			float cosInner = (float) Math.cos(half * 0.7);

			b.putVec4(vx, vy, vz, l.rangeBlocks());
			b.putVec4(col[0], col[1], col[2], l.spot() ? 1.0f : 0.0f);
			b.putVec4(ax, ay, az, cosOuter);
			b.putVec4(cosInner, l.shadows() ? 1.0f : 0.0f, 0.0f, 0.0f);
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
				if (buffer == null) {
					buffer = RenderSystem.getDevice().createBuffer(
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
