package com.itsthejimjam.photomode;

import java.nio.ByteBuffer;
import java.util.function.Consumer;

//? if >=26.2 {
import com.mojang.blaze3d.GpuFormat;
//?} else
/*import com.mojang.blaze3d.textures.TextureFormat;*/
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.state.level.CameraRenderState;

/** The game's own things whose place differs between Minecraft versions. */
public final class Mc {
	private Mc() {
	}

	public static Screen screen() {
		//? if >=26.2 {
		return Minecraft.getInstance().gui.screen();
		//?} else
		/*return Minecraft.getInstance().screen;*/
	}

	public static Camera camera() {
		//? if >=26.2 {
		return Minecraft.getInstance().gameRenderer.mainCamera();
		//?} else
		/*return Minecraft.getInstance().gameRenderer.getMainCamera();*/
	}

	public static RenderTarget main() {
		//? if >=26.2 {
		return Minecraft.getInstance().gameRenderer.mainRenderTarget();
		//?} else
		/*return Minecraft.getInstance().getMainRenderTarget();*/
	}

	/** Reads a buffer the GPU has written (USAGE_MAP_READ). */
	public static void read(GpuBuffer buffer, Consumer<ByteBuffer> reader) {
		//? if >=26.2 {
		try (var view = buffer.map(true, false)) {
			reader.accept(view.data());
		}
		//?} else {
		/*try (var view = RenderSystem.getDevice().createCommandEncoder().mapBuffer(buffer, true, false)) {
			reader.accept(view.data());
		}
		*///?}
	}

	/** An 8-bit picture to draw into. */
	public static TextureTarget target(String name, int w, int h, boolean depth) {
		//? if >=26.2 {
		return new TextureTarget(name, w, h, depth, GpuFormat.RGBA8_UNORM);
		//?} else
		/*return new TextureTarget(name, w, h, depth);*/
	}

	/** An 8-bit texture. */
	public static GpuTexture texture(String name, int usage, int w, int h) {
		return RenderSystem.getDevice().createTexture(name, usage,
				//? if >=26.2 {
				GpuFormat.RGBA8_UNORM,
				//?} else
				/*TextureFormat.RGBA8,*/
				w, h, 1, 1);
	}

	/** The game can draw into 16-bit pictures (before 26.2 its renderer only knows 8 bits a channel). */
	public static boolean has16Bit() {
		//? if >=26.2 {
		return true;
		//?} else
		/*return false;*/
	}

	/** The game's depth is 1 at the camera and 0 far away (before 26.2: 0 and 1, as shader packs keep it). */
	public static boolean reversedDepth() {
		//? if >=26.2 {
		return true;
		//?} else
		/*return false;*/
	}

	public static CameraRenderState cameraState() {
		//? if >=26.2 {
		return Minecraft.getInstance().gameRenderer.gameRenderState().levelRenderState.cameraRenderState;
		//?} else
		/*return Minecraft.getInstance().gameRenderer.getGameRenderState().levelRenderState.cameraRenderState;*/
	}
}
