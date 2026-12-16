package com.itsthejimjam.photomode;

import com.mojang.blaze3d.platform.NativeImage;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/**
 * Double exposure, between the two shots (James 2026-12-16: "show a preview of the combined result before the
 * second, so settings / exposure type can be changed first"): the first exposure is laid over the live view as a
 * camera's live view does it, at the strength the second shot leaves it (Second Shot share), so the framing and the
 * balance can be judged and changed before the shutter. It is a picture over the view, not the saved blend: Even
 * mixes in linear light and Screen / Lighten / Darken work differently from a plain overlay.
 */
public final class DoubleGhost {
	private DoubleGhost() {
	}

	private static final Identifier ID = Photomode.id("double_first");
	private static DynamicTexture tex;
	private static int w, h;

	/** On the render thread: keep a copy of the first exposure for the overlay. */
	static void set(NativeImage first) {
		clear();
		try {
			NativeImage copy = new NativeImage(first.getWidth(), first.getHeight(), false);
			copy.copyFrom(first);
			w = copy.getWidth();
			h = copy.getHeight();
			tex = new DynamicTexture(() -> "photomode double exposure first shot", copy);
			Minecraft.getInstance().getTextureManager().register(ID, tex);
		} catch (Throwable t) {
			Photomode.LOGGER.warn("[Photomode] double exposure: first shot not shown over the view: {}", t.toString());
			clear();
		}
	}

	static void clear() {
		if (tex != null) {
			Minecraft.getInstance().getTextureManager().release(ID);
			tex = null;
		}
	}

	public static boolean shown() {
		return tex != null && PhotoCapture.doubleOn();
	}

	/** Over the framed picture fx0..fx1, fy0..fy1 (menu units). */
	public static void draw(GuiGraphicsExtractor gr, float fx0, float fy0, float fx1, float fy1) {
		if (!shown()) {
			return;
		}
		float share = Math.max(0.0f, Math.min(1.0f, (PhotoCapture.doubleBalance + 1) / 10.0f));
		int alpha = Math.round((1.0f - share) * 255.0f);
		gr.pose().pushMatrix();
		gr.pose().translate(fx0, fy0);
		gr.pose().scale((fx1 - fx0) / 1000.0f, (fy1 - fy0) / 1000.0f);
		gr.blit(RenderPipelines.GUI_TEXTURED, ID, 0, 0, 0.0f, 0.0f, 1000, 1000, w, h, w, h, alpha << 24 | 0xFFFFFF);
		gr.pose().popMatrix();
	}
}
