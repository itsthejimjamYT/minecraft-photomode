package com.itsthejimjam.photomode.test.harness.impl;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;

/**
 * Everything of the harness that depends on the Minecraft version, in one place. Private parts of the game are
 * reached by reflection: tests only run in a development client, where the game's own names are in use.
 */
public final class Mcx {
	private Mcx() {
	}

	// ---- reflection helpers ----

	public static Field field(Class<?> c, String name) {
		for (Class<?> k = c; k != null; k = k.getSuperclass()) {
			try {
				Field f = k.getDeclaredField(name);
				f.setAccessible(true);
				return f;
			} catch (NoSuchFieldException ignored) {
			}
		}
		throw new IllegalStateException("no field " + name + " in " + c.getName());
	}

	public static Method method(Class<?> c, String name, Class<?>... types) {
		for (Class<?> k = c; k != null; k = k.getSuperclass()) {
			try {
				Method m = k.getDeclaredMethod(name, types);
				m.setAccessible(true);
				return m;
			} catch (NoSuchMethodException ignored) {
			}
		}
		throw new IllegalStateException("no method " + name + " in " + c.getName());
	}

	private static Object call(Method m, Object on, Object... args) {
		try {
			return m.invoke(on, args);
		} catch (java.lang.reflect.InvocationTargetException e) {
			if (e.getCause() instanceof RuntimeException r) {
				throw r;
			}
			if (e.getCause() instanceof Error r) {
				throw r;
			}
			throw new RuntimeException(e.getCause());
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
	}

	private static Object get(Field f, Object on) {
		try {
			return f.get(on);
		} catch (IllegalAccessException e) {
			throw new RuntimeException(e);
		}
	}

	// ---- screens ----

	public static Screen screen(Minecraft mc) {
		return mc.gui.screen();
	}

	public static void setScreen(Minecraft mc, Screen s) {
		mc.gui.setScreen(s);
	}

	public static boolean overlayGone(Minecraft mc) {
		return mc.gui.overlay() == null;
	}

	private static final Field RENDERABLES = field(Screen.class, "renderables");

	@SuppressWarnings("unchecked")
	public static List<Renderable> renderables(Screen s) {
		return (List<Renderable>) get(RENDERABLES, s);
	}

	/** Presses the first button in the screen whose text is the translation of {@code key}. */
	public static boolean clickButton(Screen screen, String key) {
		if (screen == null) {
			return false;
		}
		String text = Component.translatable(key).getString();
		for (Renderable r : renderables(screen)) {
			if (r instanceof net.minecraft.client.gui.components.AbstractWidget w && pressIfMatches(w, text)) {
				return true;
			}
			if (r instanceof net.minecraft.client.gui.layouts.LayoutElement layout) {
				boolean[] found = {false};
				layout.visitWidgets(w -> {
					if (!found[0]) {
						found[0] = pressIfMatches(w, text);
					}
				});
				if (found[0]) {
					return true;
				}
			}
		}
		return false;
	}

	private static boolean pressIfMatches(AbstractWidget w, String text) {
		var click = new MouseButtonInfo(-1, 0);
		if (w instanceof net.minecraft.client.gui.components.Button b && text.equals(b.getMessage().getString())) {
			b.onPress(click);
			return true;
		}
		if (w instanceof net.minecraft.client.gui.components.CycleButton<?> c
				&& text.equals(((Component) get(field(net.minecraft.client.gui.components.CycleButton.class, "name"), c)).getString())) {
			c.onPress(click);
			return true;
		}
		return false;
	}

	// ---- input ----

	private static final Method KEY_PRESS = method(net.minecraft.client.KeyboardHandler.class, "keyPress", long.class, int.class, KeyEvent.class);
	private static final Method CHAR_TYPED = method(net.minecraft.client.KeyboardHandler.class, "charTyped", long.class, CharacterEvent.class);
	private static final Method ON_BUTTON = method(net.minecraft.client.MouseHandler.class, "onButton", long.class, MouseButtonInfo.class, int.class);
	private static final Method ON_SCROLL = method(net.minecraft.client.MouseHandler.class, "onScroll", long.class, double.class, double.class);
	private static final Method ON_MOVE = method(net.minecraft.client.MouseHandler.class, "onMove", long.class, double.class, double.class);
	private static final Field MAPPING_KEY = field(net.minecraft.client.KeyMapping.class, "key");

	public static InputConstants.Key boundKey(net.minecraft.client.KeyMapping m) {
		return (InputConstants.Key) get(MAPPING_KEY, m);
	}

	public static long handle(Minecraft mc) {
		return mc.getWindow().handle();
	}

	public static InputConstants.Key keysym(int code) {
		return InputConstants.Type.KEYSYM.getOrCreate(code);
	}

	public static InputConstants.Key mouse(int button) {
		return InputConstants.Type.MOUSE.getOrCreate(button);
	}

	public static void keyEvent(Minecraft mc, InputConstants.Key key, int action) {
		switch (key.getType()) {
			case KEYSYM -> call(KEY_PRESS, mc.keyboardHandler, handle(mc), action, new KeyEvent(key.getValue(), 0, 0));
			case SCANCODE -> call(KEY_PRESS, mc.keyboardHandler, handle(mc), action, new KeyEvent(-1, key.getValue(), 0));
			case MOUSE -> call(ON_BUTTON, mc.mouseHandler, handle(mc), new MouseButtonInfo(key.getValue(), 0), action);
		}
	}

	public static void typeChar(Minecraft mc, int codePoint) {
		call(CHAR_TYPED, mc.keyboardHandler, handle(mc), new CharacterEvent(codePoint));
	}

	public static void scroll(Minecraft mc, double x, double y) {
		call(ON_SCROLL, mc.mouseHandler, handle(mc), x, y);
	}

	public static void cursor(Minecraft mc, double x, double y) {
		call(ON_MOVE, mc.mouseHandler, handle(mc), x, y);
	}

	public static double cursorX(Minecraft mc) {
		return mc.mouseHandler.xpos();
	}

	public static double cursorY(Minecraft mc) {
		return mc.mouseHandler.ypos();
	}

	// ---- options: our tweaks and the defaults to come back to ----

	private static final Map<String, Object> DEFAULTS = new HashMap<>();

	/** Called at the end of the Options constructor (the file is loaded by then). */
	public static void initOptions(Options o) {
		o.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;   // messes with the consistency
		o.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
		o.onboardAccessibility = false;   // messes with the game starting
		o.renderDistance().set(5);   // chunk rendering finishes sooner
		o.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MUSIC).set(0.0);
		o.maxAnisotropyBit().set(0);
		o.chunkSectionFadeInTime().set(0.0);
		visitOptions(o, false);
	}

	public static void restoreOptions(Options o) {
		visitOptions(o, true);
	}

	/** Walks all options with the game's own reader / writer (an interface the game keeps to itself: a proxy fits). */
	private static void visitOptions(Options o, boolean restore) {
		try {
			Class<?> access = Class.forName("net.minecraft.client.Options$FieldAccess");
			InvocationHandler h = (proxy, m, a) -> {
				if (!m.getName().equals("process")) {
					return InvocationHandler.invokeDefault(proxy, m, a);
				}
				String key = (String) a[0];
				if (a.length == 2 && a[1] instanceof OptionInstance<?> opt) {
					if (restore) {
						@SuppressWarnings("unchecked")
						OptionInstance<Object> any = (OptionInstance<Object>) opt;
						any.set(DEFAULTS.get(key));
					} else {
						DEFAULTS.put(key, opt.get());
					}
					return null;
				}
				if (restore) {
					return DEFAULTS.get(key);
				}
				DEFAULTS.put(key, a[1]);
				return a[1];
			};
			Object visitor = Proxy.newProxyInstance(access.getClassLoader(), new Class<?>[] {access}, h);
			call(method(Options.class, "processOptions", access), o, visitor);
		} catch (ClassNotFoundException e) {
			throw new RuntimeException(e);
		}
	}

	// ---- one frame for a picture ----

	private static final Constructor<?> DEFAULT_DELTA = ctor();

	private static Constructor<?> ctor() {
		try {
			Constructor<?> c = Class.forName("net.minecraft.client.DeltaTracker$DefaultValue").getDeclaredConstructor(float.class);
			c.setAccessible(true);
			return c;
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
	}

	public static DeltaTracker deltaOf(float partial) {
		try {
			return (DeltaTracker) DEFAULT_DELTA.newInstance(partial);
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
	}

	/** Draws one frame at {@code partial}; {@code done} gets the picture when the GPU has it (it is closed afterwards). */
	public static void screenshotFrame(Minecraft mc, float partial, java.util.function.Consumer<com.mojang.blaze3d.platform.NativeImage> done) {
		DeltaTracker delta = deltaOf(partial);
		mc.gameRenderer.update(delta);
		mc.gameRenderer.extract(delta, true);
		mc.gameRenderer.render(delta, true);
		com.mojang.blaze3d.systems.RenderSystem.getDevice().createCommandEncoder().submit();
		net.minecraft.client.Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), done);
	}

	public static void resizeTarget(Minecraft mc, int w, int h) {
		mc.getWindow().setWidth(w);
		mc.getWindow().setHeight(h);
		mc.gameRenderer.mainRenderTarget().resize(w, h);
	}

	public static int windowWidth(Minecraft mc) {
		return mc.getWindow().getWidth();
	}

	public static int windowHeight(Minecraft mc) {
		return mc.getWindow().getHeight();
	}

	public static int screenWidth(Minecraft mc) {
		return mc.getWindow().getScreenWidth();
	}

	public static int screenHeight(Minecraft mc) {
		return mc.getWindow().getScreenHeight();
	}

	// ---- worlds ----

	public static void startConnecting(Minecraft mc, String address) {
		var data = new net.minecraft.client.multiplayer.ServerData("localhost", address, net.minecraft.client.multiplayer.ServerData.Type.OTHER);
		net.minecraft.client.gui.screens.ConnectScreen.startConnecting(mc.gui.screen(), mc,
				net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(address), data, false, null);
	}

	public static void openWorld(Minecraft mc, String folder) {
		mc.createWorldOpenFlows().openWorld(folder, () -> {
			throw new AssertionError("World opening should not be canceled");
		});
	}

	/** Opens the create-world screen, sets it up, and gives back the folder the world will get. */
	public static java.nio.file.Path openCreateWorld(Minecraft mc, boolean consistent,
			java.util.function.Consumer<net.minecraft.client.gui.screens.worldselection.WorldCreationUiState> adjust) {
		Screen old = mc.gui.screen();
		net.minecraft.client.gui.screens.worldselection.CreateWorldScreen.openFresh(mc, () -> mc.gui.setScreen(old));
		if (!(mc.gui.screen() instanceof net.minecraft.client.gui.screens.worldselection.CreateWorldScreen create)) {
			throw new AssertionError("CreateWorldScreen.openFresh did not set the current screen");
		}
		var state = create.getUiState();
		if (consistent) {
			var flat = state.getSettings().worldgenLoadContext().lookupOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET)
					.getOrThrow(net.minecraft.world.level.levelgen.presets.WorldPresets.FLAT);
			state.setWorldType(new net.minecraft.client.gui.screens.worldselection.WorldCreationUiState.WorldTypeEntry(flat));
			state.setSeed("1");
			state.setGenerateStructures(false);
			state.getGameRules().set(net.minecraft.world.level.gamerules.GameRules.ADVANCE_TIME, false, null);
			state.getGameRules().set(net.minecraft.world.level.gamerules.GameRules.ADVANCE_WEATHER, false, null);
			state.getGameRules().set(net.minecraft.world.level.gamerules.GameRules.SPAWN_MOBS, false, null);
			state.getGameRules().set(net.minecraft.world.level.gamerules.GameRules.RESPAWN_RADIUS, 0, null);
		}
		adjust.accept(state);
		return mc.getLevelSource().getBaseDir().resolve(state.getTargetFolder());
	}

	public static boolean experimentalWarningShown(Minecraft mc) {
		return mc.gui.screen() instanceof net.minecraft.client.gui.screens.ConfirmScreen c
				&& c.getTitle().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
				&& "selectWorld.warning.experimental.title".equals(t.getKey());
	}

	public static boolean backupQuestionShown(Minecraft mc) {
		return mc.gui.screen() instanceof net.minecraft.client.gui.screens.BackupConfirmScreen;
	}

	public static boolean inWorld(Minecraft mc) {
		return mc.level != null;
	}

	public static boolean worldLoaded(Minecraft mc) {
		return mc.level != null && !(Mcx.screen(mc) instanceof net.minecraft.client.gui.screens.LevelLoadingScreen);
	}

	public static void saveAndLeave(Minecraft mc) {
		mc.level.disconnect(Component.translatable("menu.savingLevel"));
		mc.disconnect(new net.minecraft.client.gui.screens.GenericMessageScreen(Component.translatable("menu.savingLevel")), false);
	}

	public static void leaveServer(Minecraft mc) {
		mc.level.disconnect(Component.literal("Disconnecting"));
		mc.disconnectWithSavingScreen();
	}

	public static int renderDistance(Minecraft mc) {
		return mc.options.getEffectiveRenderDistance();
	}

	private static final Field CHUNK_STORAGE = field(net.minecraft.client.multiplayer.ClientChunkCache.class, "storage");
	private static final Field LIGHT_QUEUE = field(net.minecraft.client.multiplayer.ClientLevel.class, "lightUpdateQueue");

	public static boolean chunksDownloaded(Minecraft mc) {
		int dist = renderDistance(mc);
		var level = java.util.Objects.requireNonNull(mc.level);
		Object storage = get(CHUNK_STORAGE, level.getChunkSource());
		int cx = (Integer) get(field(storage.getClass(), "viewCenterX"), storage);
		int cz = (Integer) get(field(storage.getClass(), "viewCenterZ"), storage);
		for (int dz = -dist; dz <= dist; dz++) {
			for (int dx = -dist; dx <= dist; dx++) {
				if (level.getChunk(cx + dx, cz + dz, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false) == null) {
					return false;
				}
			}
		}
		return true;
	}

	public static boolean chunksRendered(Minecraft mc) {
		var level = java.util.Objects.requireNonNull(mc.level);
		return ((java.util.Collection<?>) get(LIGHT_QUEUE, level)).isEmpty() && mc.levelRenderer.hasRenderedAllSections();
	}
}
