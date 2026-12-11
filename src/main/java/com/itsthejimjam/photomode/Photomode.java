package com.itsthejimjam.photomode;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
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
	private static KeyMapping floatKey;
	private static KeyMapping shootKey;
	private static KeyMapping cleanKey;
	private static KeyMapping addLightKey;
	private static KeyMapping snapLightKey;
	private static KeyMapping blurKey;
	private static boolean cleanView = false;
	private static boolean reopenMenu = false;
	private static KeyMapping freezeKey;

	/** The "open settings panel" mapping, so the panel can close on the same key. */
	public static KeyMapping panelKey() {
		return panelKey;
	}

	@Override
	public void onInitializeClient() {
		JbsConfig.load();
		CustomRecipes.load();

		photoKey = register("photo", GLFW.GLFW_KEY_P);   // James 2026-12-11: F10 is smooth camera in Minecraft
		shootKey = register("shoot", GLFW.GLFW_KEY_F8);
		cleanKey = register("clean_view", GLFW.GLFW_KEY_H);   // Zelda has P here; P is the camera key in this mod
		panelKey = register("panel", GLFW.GLFW_KEY_TAB);
		focusKey = register("focus", GLFW.GLFW_KEY_F);
		floatKey = register("float", GLFW.GLFW_KEY_F4);
		freezeKey = register("freeze", GLFW.GLFW_KEY_X);
		addLightKey = register("add_light", GLFW.GLFW_KEY_L);
		snapLightKey = register("snap_light", GLFW.GLFW_KEY_K);
		blurKey = register("blur_preview", GLFW.GLFW_KEY_B);

		HudElementRegistry.addLast(id("overlay"), new SettingsOverlay());

		ClientTickEvents.START_CLIENT_TICK.register(mc -> {
			Studio.tick(mc);
			TimeWeather.tick(mc);
			while (photoKey.consumeClick()) {
				if (FilterSession.isActive()) {
					cleanView = false;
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
				while (floatKey.consumeClick() || freezeKey.consumeClick() || shootKey.consumeClick()
						|| cleanKey.consumeClick() || addLightKey.consumeClick() || snapLightKey.consumeClick()
						|| blurKey.consumeClick()) {
					// no-op
				}
				cleanView = false;
				return;
			}

			while (panelKey.consumeClick()) {
				// Keybinds aren't polled while a screen is open, so this only ever opens;
				// SettingsPanelScreen handles its own Tab/Esc to close. Also leaves Clean View.
				cleanView = false;
				mc.setScreenAndShow(new SettingsPanelScreen());
			}
			while (shootKey.consumeClick()) {
				PhotoCapture.request();
			}
			while (cleanKey.consumeClick()) {
				setCleanView(!cleanView);
			}

			while (focusKey.consumeClick()) {
				if (FilterSession.isFocusPicking()) {
					FilterSession.cancelFocusPick();
				} else {
					FilterSession.beginFocusPick();
				}
			}

			while (floatKey.consumeClick()) {
				FreeCam.toggle();
			}
			while (freezeKey.consumeClick()) {
				toggleFreeze();
			}
			while (addLightKey.consumeClick()) {
				Lights.add();
			}
			while (snapLightKey.consumeClick()) {
				Lights.snapToCamera();
			}
			while (blurKey.consumeClick()) {
				toggleBlurPreview();
			}

			// While the camera floats every key is kept from the game (Zelda: input mode 2):
			// the left button is the shutter, everything else the game would act on is dropped.
			if (FreeCam.floating() && mc.gui.screen() == null) {
				while (mc.options.keyAttack.consumeClick()) {
					if (FilterSession.isFocusPicking()) {
						FilterSession.commitFocus();   // otherwise a click does nothing: photos are the Shoot key
					}
				}
				KeyMapping.releaseAll();
			}

			FilterSession.driveAutoExposure();
		});

		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
			CustomRecipes.save();
			JbsConfig.saveIfDirty();
		});

		LOGGER.info("[Photomode] client ready");
	}

	private static void toggleBlurPreview() {
		DofParams.setPreviewBlur(!DofParams.previewBlur());
		Toast.show(DofParams.previewBlur() ? "Blur shown in the preview"
				: "Blur off in the preview (photos keep it; " + blurKey.getTranslatedKeyMessage().getString()
						+ " turns it back on)");
	}

	private static void toggleFreeze() {
		if (FreeCam.canFreeze()) {
			FreeCam.setWorldFrozen(!FreeCam.worldFrozen());
			Toast.show(FreeCam.worldFrozen() ? "Time frozen" : "Time running");
		}
	}

	/** Photo mode's own keys while its menu is open (key mappings are not polled then). */
	public static boolean menuKey(net.minecraft.client.input.KeyEvent event) {
		if (shootKey.matches(event)) {
			PhotoCapture.request();
		} else if (freezeKey.matches(event)) {
			toggleFreeze();
		} else if (floatKey.matches(event)) {
			FreeCam.toggle();
		} else if (cleanKey.matches(event)) {
			setCleanView(true);
		} else if (addLightKey.matches(event)) {
			Lights.add();
		} else if (snapLightKey.matches(event)) {
			Lights.snapToCamera();
		} else if (blurKey.matches(event)) {
			toggleBlurPreview();
		} else if (photoKey.matches(event)) {
			Minecraft.getInstance().setScreenAndShow(null);
			cleanView = false;
			FilterSession.exit();
		} else if (focusKey.matches(event)) {
			var mc = Minecraft.getInstance();
			double mx = mc.mouseHandler.xpos() / Math.max(1, mc.getWindow().getScreenWidth());
			double my = mc.mouseHandler.ypos() / Math.max(1, mc.getWindow().getScreenHeight());
			FilterSession.setFocus((float) mx, 1.0f - (float) my);
			Toast.show("Focus set at the pointer");
		} else {
			return false;
		}
		return true;
	}

	/** Clean View: all of photo mode's drawing hidden except the framing bars. */
	public static boolean cleanView() {
		return cleanView && FilterSession.isActive();
	}

	public static void setCleanView(boolean on) {
		Minecraft mc = Minecraft.getInstance();
		if (on) {
			reopenMenu = mc.gui.screen() instanceof SettingsPanelScreen;
			if (FilterSession.isFocusPicking()) {
				FilterSession.cancelFocusPick();
			}
			if (reopenMenu) {
				mc.setScreenAndShow(null);
			}
			cleanView = true;
		} else {
			cleanView = false;
			if (reopenMenu && FilterSession.isActive()) {
				mc.setScreenAndShow(new SettingsPanelScreen());
			}
			reopenMenu = false;
		}
	}

	public static String cleanKeyName() {
		return cleanKey.getTranslatedKeyMessage().getString();
	}

	public static String keyName(String which) {
		KeyMapping k = switch (which) {
			case "settings" -> panelKey;
			case "focus" -> focusKey;
			case "shoot" -> shootKey;
			default -> photoKey;
		};
		return k.getTranslatedKeyMessage().getString();
	}

	private static KeyMapping register(String name, int defaultKey) {
		KeyMapping mapping = new KeyMapping("key.photomode." + name,
				InputConstants.Type.KEYSYM, defaultKey, CATEGORY);
		KeyMappingHelper.registerKeyMapping(mapping);
		return mapping;
	}
}
