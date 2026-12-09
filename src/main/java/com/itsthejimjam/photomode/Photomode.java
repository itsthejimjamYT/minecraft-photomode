package com.itsthejimjam.photomode;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;

import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Client-only entrypoint. No items, no blocks, no server component at all: one keybind
 * enters/exits photo mode (mirroring Realistic Digital Camera's session, minus the item);
 * everything else — the settings panel, the shutter, the render mixins — only does
 * anything while a session is active.
 */
public final class Photomode implements ClientModInitializer {
	public static final String MOD_ID = "photomode";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	private static final KeyMapping.Category CATEGORY = new KeyMapping.Category(id("main"));

	private static KeyMapping photoKey;
	private static KeyMapping panelKey;
	private static KeyMapping focusKey;
	private static boolean wasUseKeyDown = false;

	/** The "open settings panel" mapping, so the panel can close on the same key. */
	public static KeyMapping panelKey() {
		return panelKey;
	}

	@Override
	public void onInitializeClient() {
		JbsConfig.load();
		CustomRecipes.load();

		photoKey = register("photo", GLFW.GLFW_KEY_P);
		panelKey = register("panel", GLFW.GLFW_KEY_TAB);
		focusKey = register("focus", GLFW.GLFW_KEY_F);

		HudElementRegistry.addLast(id("overlay"), new SettingsOverlay());

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (photoKey.consumeClick()) {
				if (FilterSession.isActive()) {
					FilterSession.exit();
				} else {
					FilterSession.enter();
				}
			}

			if (!FilterSession.isActive()) {
				// Keybinds are inert outside photo mode, mirroring the camera's PhotoKeys —
				// drain them so a click queued just before entering doesn't fire once inside.
				while (panelKey.consumeClick()) {
					// no-op
				}
				while (focusKey.consumeClick()) {
					// no-op
				}
				return;
			}

			while (panelKey.consumeClick()) {
				// Keybinds aren't polled while a screen is open, so this only ever opens;
				// SettingsPanelScreen handles its own Tab/Esc to close.
				mc.setScreenAndShow(new SettingsPanelScreen());
			}

			while (focusKey.consumeClick()) {
				if (FilterSession.isFocusPicking()) {
					FilterSession.cancelFocusPick();
				} else {
					FilterSession.beginFocusPick();
				}
			}

			// Right-click leaves photo mode, matching the camera. Poll the key STATE (not
			// the consumed click queue, which is timing- and hand-dependent) and fire once
			// on the press edge, only outside any screen (the panel/popups own their own
			// right-click behaviour there — this must not fight them).
			boolean useDown = mc.options.keyUse.isDown();
			if (useDown && !wasUseKeyDown && mc.gui.screen() == null) {
				wasUseKeyDown = true;
				FilterSession.exit();
			} else {
				wasUseKeyDown = useDown;
			}

			FilterSession.driveAutoExposure();
		});

		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
			CustomRecipes.save();
			JbsConfig.saveIfDirty();
		});

		LOGGER.info("[Photomode] client ready");
	}

	private static KeyMapping register(String name, int defaultKey) {
		KeyMapping mapping = new KeyMapping("key.photomode." + name,
				InputConstants.Type.KEYSYM, defaultKey, CATEGORY);
		KeyMappingHelper.registerKeyMapping(mapping);
		return mapping;
	}
}
