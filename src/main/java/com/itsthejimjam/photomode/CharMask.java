package com.itsthejimjam.photomode;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;

import net.minecraft.client.Minecraft;
//? if >=1.21.9
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * Lights > LIGHTS (spec 6.4 row 6): Characters + Scene / Characters Only / Scene Only. Needs to know which pixels are
 * characters: while a light wants that, every living thing is drawn a second time into the game's entity-outline
 * picture (the one the Glowing effect uses), and only its depth is read: where it matches the scene's depth, a
 * character is the surface seen there. The outline the game would draw from it is not shown (unless something really
 * glows, then the game's own outline effect runs as usual).
 */
public final class CharMask {
	private CharMask() {
	}

	public static final String[] OPTIONS = {"Characters + Scene", "Characters Only", "Scene Only"};

	private static boolean realGlow;
	/** 1.21.2 .. 1.21.4: the game's next post chain (its outline chain) adds nothing (CharMaskChainMixin). */
	public static boolean skipChain;
	private static boolean forcedThisFrame;
	/** Tiled photo: the mask of the whole photo, put together tile by tile like its depth. */
	private static GpuTextureView bigView;

	/** A light on wants the characters told apart (and this path can do it). */
	public static boolean wanted() {
		if (!FilterSession.isActive() || !available()) {
			return false;
		}
		for (int i = 0; i < Lights.count(); i++) {
			Lights.Light l = Lights.get(i);
			if (l.on && l.affect != 0) {
				return true;
			}
		}
		return false;
	}

	/** The row is shown only where the mask can be made (not under a shader pack: its own renderer draws there). */
	public static boolean available() {
		// (tried 2026-12-18 with Iris 1.11.4 + Complementary on 26.2: the outline picture holds no characters there)
		return !ShaderPackCompat.shaderPackActive();
	}

	//? if >=1.21.9 {
	/** From the render-state extraction of every entity. */
	public static void tag(Entity entity, EntityRenderState state) {
		if (state.outlineColor != 0) {
			realGlow = true;
			return;
		}
		if (entity instanceof LivingEntity && wanted()) {
			state.outlineColor = 0xFFFFFFFF;
			forcedThisFrame = true;
		}
	}
	//?} else {
	/*/^* From the game's question whether an entity is drawn into the outline picture (it then takes the entity's team
	    colour, white without a team): every living thing is, while the mask is wanted. ^/
	public static boolean glowing(Entity entity, boolean glows) {
		if (glows) {
			realGlow = true;
			return true;
		}
		if (entity instanceof LivingEntity && wanted()) {
			forcedThisFrame = true;
			return true;
		}
		return false;
	}
	*///?}

	/** The game's outline effect and its blit onto the screen: only when something really glows. */
	public static boolean hideOutline() {
		return forcedThisFrame && !realGlow;
	}

	/** After the outline blit: the next frame starts again. */
	public static void endFrame() {
		realGlow = false;
		forcedThisFrame = false;
	}

	/** The mask's depth for the light pass, or null (then every light lights everything). */
	public static GpuTextureView view() {
		if (bigView != null) {
			return bigView;
		}
		if (!wanted()) {
			return null;
		}
		RenderTarget t = Mc.outlineTarget();
		return t == null ? null : Mc.depthView(t);
	}

	public static GpuTexture outlineDepth() {
		RenderTarget t = Mc.outlineTarget();
		return t == null || !wanted() ? null : Mc.depthTexture(t);
	}

	public static void setBig(GpuTexture tex) {
		if (bigView != null) {
			bigView.close();
			bigView = null;
		}
		if (tex != null) {
			bigView = RenderSystem.getDevice().createTextureView(tex);
		}
	}
}
