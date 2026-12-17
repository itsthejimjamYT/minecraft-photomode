package com.itsthejimjam.photomode;


import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
//? if >=1.21.6 {
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
//?} else
/*import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;*/

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
//? if >=1.21.9
import net.minecraft.client.input.KeyEvent;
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

	//? if >=1.21.9 {
	private static final KeyMapping.Category CATEGORY = new KeyMapping.Category(id("main"));
	//?} else
	/*private static final String CATEGORY = "key.categories.photomode.main";*/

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
	private static KeyMapping zoomInKey;
	private static KeyMapping zoomOutKey;
	private static KeyMapping hudKey;
	private static KeyMapping helpKey;
	private static KeyMapping recordKey, playKey;
	private static int zoomHeld;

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
		zoomInKey = register("zoom_in", GLFW.GLFW_KEY_PAGE_UP);
		zoomOutKey = register("zoom_out", GLFW.GLFW_KEY_PAGE_DOWN);
		hudKey = register("game_hud", GLFW.GLFW_KEY_F6);
		helpKey = register("help", GLFW.GLFW_KEY_H);
		recordKey = register("record", GLFW.GLFW_KEY_J);   // works in the game too (James 2026-12-16); no F key, his wish
		playKey = register("play", GLFW.GLFW_KEY_Y);   // free in James's options; R, G and K are other mods' keys there
		// the KEYS window's rows, in its order (spec 3.12)
		Keys.add("camera", "Camera", photoKey, 0, 0);
		Keys.add("settings", "Settings", panelKey, 0, 0);
		Keys.add("clean_view", "Clean View", cleanKey, 0, 0);
		Keys.add("shoot", "Shoot", shootKey, 0, 0);
		Keys.add("focus", "Focus", focusKey, 0, 0);
		Keys.add("zoom_in", "Zoom In", zoomInKey, Keys.CTRL, 0);
		Keys.add("zoom_out", "Zoom Out", zoomOutKey, Keys.CTRL, 0);
		Keys.add("hide_hud", "Game HUD", hudKey, 0, 0);
		Keys.add("freeze", "Freeze Time", freezeKey, 0, 1);
		Keys.add("floating_camera", "Float Cam", floatKey, 0, 1);
		Keys.add("add_light", "+ Light", addLightKey, 0, 1);
		Keys.add("snap_light", "Snap Light To Camera", snapLightKey, 0, 1);
		Keys.add("preview_blur", "Blur While Editing", blurKey, 0, 1);
		Keys.add("record", "Record Gameplay", recordKey, 0, 1);
		Keys.add("play", "Replay: Play / Pause", playKey, 0, 1);
		Keys.add("help", "Help (Keys)", helpKey, Keys.CTRL, 1);
		Keys.load();
		Editor.load();

		//? if >=26.4 {
		/*HudElementRegistry.addLast(id("overlay"), new SettingsOverlay());
		HudElementRegistry.addLast(id("recording"), gr -> Takes.drawHud(gr));
		*///?} else if >=1.21.6 {
		HudElementRegistry.addLast(id("overlay"), new SettingsOverlay());
		HudElementRegistry.addLast(id("recording"), (gr, delta) -> Takes.drawHud(gr));
		//?} else {
		/*// after the game's own HUD, as addLast
		SettingsOverlay overlay = new SettingsOverlay();
		HudRenderCallback.EVENT.register((gr, delta) -> {
			overlay.render(gr, delta);
			Takes.drawHud(gr);
		});
		*///?}
		ClientTickEvents.END_CLIENT_TICK.register(Takes::endTick);

		ClientTickEvents.START_CLIENT_TICK.register(mc -> {
			Studio.tick(mc);
			TimeWeather.tick(mc);
			Takes.tick(mc);
			Takes.askName();
			if (clicked(recordKey)) {
				Takes.toggleRecording();
			}
			if (clicked(photoKey)) {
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
						|| blurKey.consumeClick() || zoomInKey.consumeClick() || zoomOutKey.consumeClick()
						|| hudKey.consumeClick() || helpKey.consumeClick() || playKey.consumeClick()) {
					// no-op
				}
				cleanView = false;
				return;
			}

			if (clicked(panelKey)) {
				// Keybinds aren't polled while a screen is open, so this only ever opens;
				// SettingsPanelScreen handles its own Tab/Esc to close. Also leaves Clean View.
				cleanView = false;
				McWorld.setScreen(new SettingsPanelScreen());
			}
			if (clicked(shootKey)) {
				PhotoCapture.request();
			}
			if (clicked(cleanKey)) {
				setCleanView(!cleanView);
			}

			if (clicked(focusKey)) {
				if (FilterSession.isFocusPicking()) {
					FilterSession.cancelFocusPick();
				} else {
					FilterSession.beginFocusPick();
				}
			}

			if (clicked(floatKey)) {
				FreeCam.toggle();
			}
			if (clicked(playKey) && (Timeline.busy() || Takes.shown())) {   // the menus are hidden
				Timeline.togglePlay();
			}
			if (clicked(freezeKey)) {
				toggleFreeze();
			}
			if (clicked(addLightKey)) {
				Lights.add();
			}
			if (clicked(snapLightKey)) {
				Lights.snapToCamera();
			}
			if (clicked(blurKey)) {
				toggleBlurPreview();
			}
			if (clicked(hudKey)) {
				FilterSession.setGameHudShown(!FilterSession.gameHudShown());
			}
			if (clicked(helpKey)) {
				cleanView = false;
				McWorld.setScreen(new SettingsPanelScreen());
				Keys.setOpen(true);
			}
			// Zoom In / Out repeat while held: at once, after 0.40 s, then every tick (spec 1.1: every 0.06 s)
			clicked(zoomInKey);
			clicked(zoomOutKey);
			int zoom = zoomInKey.isDown() && Keys.modsHeld(zoomInKey) ? 1
					: zoomOutKey.isDown() && Keys.modsHeld(zoomOutKey) ? -1 : 0;
			if (zoom != 0) {
				if (zoomHeld == 0 || zoomHeld >= 8) {
					FilterSession.adjustZoom(zoom);
				}
				zoomHeld++;
			} else {
				zoomHeld = 0;
			}

			// While the camera floats every key is kept from the game (Zelda: input mode 2):
			// the left button is the shutter, everything else the game would act on is dropped.
			if (FreeCam.floating() && Mc.screen() == null) {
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
			Editor.saveIfChanged();
			Takes.finish();
		});

		ModelMods.init();
		LOGGER.info("[Photomode] client ready");
	}

	private static void toggleBlurPreview() {
		DofParams.setPreviewBlur(!DofParams.previewBlur());
		Toast.show(DofParams.previewBlur() ? "Blur shown in the preview"
				: "Blur off in the preview (photos keep it; " + Keys.name(blurKey)
						+ " turns it back on)");
	}

	private static void toggleFreeze() {
		if (FreeCam.canFreeze()) {
			FreeCam.setWorldFrozen(!FreeCam.worldFrozen());
			Toast.show(Takes.shown() ? FreeCam.worldFrozen() ? "Paused" : "Playing" : FreeCam.worldFrozen() ? "Time frozen" : "Time running");
		}
	}

	/** Photo mode's own keys while its menu is open (key mappings are not polled then). */
	public static boolean menuKey(KeyEvent event) {
		if (Keys.matches(shootKey, event)) {
			PhotoCapture.request();
		} else if (Keys.matches(freezeKey, event)) {
			toggleFreeze();
		} else if (Keys.matches(floatKey, event)) {
			FreeCam.toggle();
		} else if (Keys.matches(cleanKey, event)) {
			setCleanView(true);
		} else if (Keys.matches(addLightKey, event)) {
			Lights.add();
		} else if (Keys.matches(snapLightKey, event)) {
			Lights.snapToCamera();
		} else if (Keys.matches(blurKey, event)) {
			toggleBlurPreview();
		} else if (Keys.matches(hudKey, event)) {
			FilterSession.setGameHudShown(!FilterSession.gameHudShown());
		} else if (Keys.matches(helpKey, event)) {
			Keys.setOpen(true);
		} else if (Keys.matches(recordKey, event)) {
			Takes.toggleRecording();
		} else if (SettingsPanelScreen.replayShowing() && Keys.matches(playKey, event)) {
			Timeline.togglePlay();
		} else if (Keys.matches(photoKey, event)) {
			McWorld.setScreen(null);
			cleanView = false;
			FilterSession.exit();
		} else if (Keys.matches(focusKey, event)) {
			var mc = Minecraft.getInstance();
			double mx = Mc.mouseX() / Math.max(1, mc.getWindow().getScreenWidth());
			double my = Mc.mouseY() / Math.max(1, mc.getWindow().getScreenHeight());
			// spec 7b.6: only over the picture, not over the menu strip or a side window
			if (SettingsPanelScreen.pointerOverPicture(Mc.mouseX() / Math.max(1, mc.getWindow().getScreenWidth()) * Ui.w(),
					Mc.mouseY() / Math.max(1, mc.getWindow().getScreenHeight()) * Ui.h())) {
				FilterSession.setFocus((float) mx, 1.0f - (float) my);
				Toast.show("Focus set at the pointer");
			} else {
				Toast.error("Point at the scene, then press the focus key");
			}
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
			reopenMenu = Mc.screen() instanceof SettingsPanelScreen;
			if (FilterSession.isFocusPicking()) {
				FilterSession.cancelFocusPick();
			}
			if (reopenMenu) {
				McWorld.setScreen(null);
			}
			cleanView = true;
		} else {
			cleanView = false;
			if (reopenMenu && FilterSession.isActive()) {
				McWorld.setScreen(new SettingsPanelScreen());
			}
			reopenMenu = false;
		}
	}

	/** Photo mode closes while the menus are hidden: they stay closed. */
	static void endCleanView() {
		cleanView = false;
		reopenMenu = false;
	}

	public static String cleanKeyName() {
		return Keys.name(cleanKey);
	}

	public static String helpKeyName() {
		return Keys.name(helpKey);
	}

	public static boolean isHelpKey(KeyEvent event) {
		return Keys.matches(helpKey, event);
	}

	/** Zoom In / Out while the menu is open (the system's own key repeat repeats it). */
	public static boolean zoomKey(KeyEvent event) {
		int dir = Keys.matches(zoomInKey, event) ? 1 : Keys.matches(zoomOutKey, event) ? -1 : 0;
		if (dir != 0) {
			FilterSession.adjustZoom(dir);
		}
		return dir != 0;
	}

	/** Every queued press of a key is taken; true if one came with exactly the hotkey's modifier keys. */
	private static boolean clicked(KeyMapping k) {
		boolean any = false;
		while (k.consumeClick()) {
			any |= Keys.modsHeld(k);
		}
		return any;
	}

	public static String keyName(String which) {
		KeyMapping k = switch (which) {
			case "settings" -> panelKey;
			case "focus" -> focusKey;
			case "shoot" -> shootKey;
			case "record" -> recordKey;
			case "play" -> playKey;
			default -> photoKey;
		};
		return Keys.name(k);
	}

	private static KeyMapping register(String name, int defaultKey) {
		KeyMapping mapping = new KeyMapping("key.photomode." + name,
				Input.KEYBOARD, Input.game(defaultKey), CATEGORY);
		KeyMappingHelper.registerKeyMapping(mapping);
		return mapping;
	}
}
