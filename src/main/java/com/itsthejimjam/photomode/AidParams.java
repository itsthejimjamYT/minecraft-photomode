package com.itsthejimjam.photomode;

import java.nio.ByteBuffer;
import java.util.Map;

import com.itsthejimjam.photomode.mixin.PostChainAccessor;
import com.itsthejimjam.photomode.mixin.PostPassAccessor;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;

import org.lwjgl.system.MemoryUtil;

/**
 * Feeds the finishing pass's {@code AidConfig} block: the clip-warning (zebra) and
 * focus-peaking overlays, plus an animation clock for the zebras.
 */
public final class AidParams {
	private static final String BLOCK = "AidConfig";
	private static final int SIZE = 16;
	private static final ByteBuffer SCRATCH = MemoryUtil.memAlloc(SIZE);

	private static GpuBuffer buffer;

	private AidParams() {
	}

	public static void apply(PostChain chain) {
		if (!ensureBuffer(chain)) {
			return;
		}
		// The viewfinder aids are preview-only — force them off during a capture so the
		// magenta peaking edges / zebra stripes never bake into the saved photo.
		boolean capturing = PhotoCapture.wantsBigFrame();
		float zebras = !capturing && FilterSession.isClipWarning() ? 1.0f : 0.0f;
		float peaking = !capturing && FilterSession.isPeaking() ? 1.0f : 0.0f;
		float time = (float) ((System.currentTimeMillis() % 100000L) / 1000.0);

		SCRATCH.clear();
		Std140Builder.intoBuffer(SCRATCH)
				.putFloat(zebras)
				.putFloat(peaking)
				.putFloat(time)
				.putFloat(0.0f);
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
							() -> "photomode AidConfig",
							GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST,
							(long) SIZE);
				}
				uniforms.put(BLOCK, buffer);
				current.close();
				return true;
			}
		} catch (Throwable t) {
			Photomode.LOGGER.warn("[Photomode] Aid uniform setup failed: {}", t.toString());
		}
		return false;
	}
}
