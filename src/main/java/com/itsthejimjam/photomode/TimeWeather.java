package com.itsthejimjam.photomode;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;

/**
 * The Time / Weather window (docs/zelda-ui-spec.md 3.11), the rows Minecraft can do.
 * Day time and weather are changed in the PICTURE only (this client's clock and rain
 * level): the world itself, its save and other players are untouched, and both go back
 * when photo mode closes (spec 1.4: weather back to the game's).
 */
public final class TimeWeather {
	private TimeWeather() {
	}

	/** The kinds Minecraft has (Zelda's Cloudy, Dark Clouds, Dark Rain and Ash have no Minecraft weather: hidden). */
	public static final String[] WEATHER = {"Game's", "Clear", "Rain", "Thunderstorm", "Snow"};

	// Weather effects drawn by this mod over the picture from depth (spec 3.11 defaults); session only, as in Zelda
	public static float fog, fogBright = 0.75f, fogSat, rain, snow, wind, lightning, clouds;
	public static float fogDist = 3.5f, seed = 1.0f, tintDeg = 32.0f;
	/** World direction (radians, from +X toward +Z) the camera faced when Lightning went up. */
	public static float boltAngle;
	/** Seconds of weather animation; stands still while the world is frozen. */
	private static double clock;
	private static long lastNs;

	/** Ticks added to every clock this client shows (0 = the game's own time). */
	private static long offset;
	/** HOLD DAYTIME (spec 3.11: On while the camera is up): the shown time of day stands still. */
	private static boolean hold = true;
	private static long heldTicks, openTicks;
	/** The time being typed (digits and one ':'), or null. */
	private static String typed;
	/** SLOW MOTION: the live world's speeds (the same numbers as the Replay timeline's). */
	private static final String[] SLOWS = {"Off", "0.75x", "0.5x", "0.25x", "0.1x"};
	private static final float[] SLOW_RATES = {1.0f, 0.75f, 0.5f, 0.25f, 0.1f};
	private static int slow;
	/** The Replay timeline plays the live world at this speed (0 = it doesn't). */
	private static double replayRate;
	private static boolean rateChanged;
	private static float rateBefore = 20.0f;
	private static int weather;
	private static float savedRain, savedThunder;
	/** The rain this class set last: anything else in the world came from the server since. */
	private static float setRain = -1.0f;

	public static long clockOffset() {
		return FilterSession.isActive() ? offset : 0L;
	}

	/** The clock this client shows for the game's {@code ticks}: a take brings its own (HOLD DAYTIME still wins). */
	public static long shownTicks(long ticks) {
		if (raw) {
			return ticks;
		}
		long keyed = FilterSession.isActive() ? Timeline.dayNow() : -1;
		if (keyed < 0) {
			firstDay = Long.MIN_VALUE;
		} else {   // the Replay timeline's daytime keys, from the day they took over
			if (firstDay == Long.MIN_VALUE) {
				firstDay = Math.floorDiv(ticks, 24000L) * 24000L;
			}
			return firstDay + keyed;
		}
		if (hold && FilterSession.isActive()) {   // the held time of day, on the day nearest to the game's
			long t = ticks + offset;
			return t + Math.floorMod(heldTicks - t + 12000L, 24000L) - 12000L + Timeline.dayTicks();
		}
		long rec = hold ? -1L : Takes.clockTicks();
		return (rec >= 0 ? rec : ticks) + clockOffset();
	}

	/** Set while the game's own clock is asked for. */
	private static boolean raw;
	private static long firstDay = Long.MIN_VALUE;

	/** The world's own clock, read through the shown-time hook (the game's clock tick before 26.1). */
	public static long raw(java.util.function.LongSupplier read) {
		boolean was = raw;
		raw = true;
		try {
			return read.getAsLong();
		} finally {
			raw = was;
		}
	}

	private static long gameTicks() {
		raw = true;
		try {
			return Mc.dayTime(Minecraft.getInstance().level);
		} finally {
			raw = false;
		}
	}

	static long dayTicks() {
		ClientLevel l = Minecraft.getInstance().level;
		return l == null ? 0L : Math.floorMod(Mc.dayTime(l), 24000L);
	}

	/** The game's day starts at 06:00 (tick 0). */
	public static int hour() {
		return (int) ((dayTicks() / 1000L + 6L) % 24L);
	}

	public static int minute() {
		return (int) (dayTicks() % 1000L * 60L / 1000L);
	}

	public static void setHour(int h) {
		setShown(Math.floorMod(h + 18, 24) * 1000L);
	}

	/** Shows this tick of the day (0 = 06:00). */
	private static void setShown(long want) {
		Timeline.releaseDay();
		want = Math.floorMod(want, 24000L);
		offset = Math.floorMod(offset + want - dayTicks(), 24000L);
		heldTicks = Math.floorMod(want - Timeline.dayTicks(), 24000L);
	}

	/** Camera opened: Hold Daytime on, at the time shown now (the DAY TIME reset goes back to it). */
	public static void onOpen() {
		offset = 0L;
		hold = false;
		openTicks = dayTicks();
		hold = true;
		heldTicks = openTicks;
		typed = null;
	}

	public static boolean holding() {
		return hold;
	}

	public static void setHold(boolean on) {
		long now = dayTicks();   // the time shown stays
		hold = on;
		setShown(now);
	}

	// ---- typing a time (spec 3.11: digits and one ':', at most 5; Enter applies HH:MM, HHMM, HMM or HH; Esc cancels)

	public static boolean typing() {
		return typed != null;
	}

	/** A key while the Time / Weather window is up; {@code overDayTime} = the pointer is on the DAY TIME row. */
	public static boolean typeKey(int key, boolean shift, boolean overDayTime) {
		boolean digit = key >= org.lwjgl.glfw.GLFW.GLFW_KEY_0 && key <= org.lwjgl.glfw.GLFW.GLFW_KEY_9
				|| key >= org.lwjgl.glfw.GLFW.GLFW_KEY_KP_0 && key <= org.lwjgl.glfw.GLFW.GLFW_KEY_KP_9;
		boolean colon = key == org.lwjgl.glfw.GLFW.GLFW_KEY_SEMICOLON && shift;
		if (typed == null) {
			if (!(digit && overDayTime)) {
				return false;
			}
			typed = "";
		}
		if (digit || colon) {
			char c = colon ? ':' : (char) ('0' + (key >= org.lwjgl.glfw.GLFW.GLFW_KEY_KP_0 ? key - org.lwjgl.glfw.GLFW.GLFW_KEY_KP_0
					: key - org.lwjgl.glfw.GLFW.GLFW_KEY_0));
			if (typed.length() < 5 && !(c == ':' && typed.contains(":"))) {
				typed += c;
			}
		} else if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE) {
			typed = typed.isEmpty() ? "" : typed.substring(0, typed.length() - 1);
		} else if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) {
			applyTyped(typed);
			typed = null;
		} else if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
			typed = null;
		}
		return true;
	}

	/** "18:30" for a tick of the day. */
	static String hhmm(long ticks) {
		long m = Math.floorMod(ticks, 24000L) * 60 / 1000 + 6 * 60;
		return String.format(java.util.Locale.ROOT, "%02d:%02d", m / 60 % 24, m % 60);
	}

	/** HH:MM, HHMM, HMM or HH; true when it was a time. */
	public static boolean applyTyped(String t) {
		int ticks = ticksOf(t);
		if (ticks < 0) {
			return false;
		}
		setShown(ticks);
		Toast.show("Time set to " + hhmm(ticks));
		return true;
	}

	/** The tick of the day for a typed time; -1 = not a time (said to the user). */
	static int ticksOf(String t) {
		int h = -1, m = 0;
		try {
			if (t.contains(":")) {
				String[] p = t.split(":", -1);
				h = Integer.parseInt(p[0]);
				m = p[1].isEmpty() ? 0 : Integer.parseInt(p[1]);
			} else if (t.length() == 4 || t.length() == 3) {
				h = Integer.parseInt(t.substring(0, t.length() - 2));
				m = Integer.parseInt(t.substring(t.length() - 2));
			} else if (t.length() >= 1 && t.length() <= 2) {
				h = Integer.parseInt(t);
			}
		} catch (NumberFormatException e) {
			h = -1;
		}
		if (h < 0 || h > 23 || m < 0 || m > 59) {
			Toast.show("Enter HHMM (e.g. 0530, 1234) or HH:MM");
			return -1;
		}
		// the game's day starts at 06:00 (tick 0); 1000 ticks an hour
		return Math.floorMod(h - 6, 24) * 1000 + (int) Math.ceil(m * 1000.0 / 60.0);
	}

	// ---- STEP FRAME / SLOW MOTION (single player: the server's tick manager)

	public static void step() {
		var server = Minecraft.getInstance().getSingleplayerServer();
		if (server != null && FreeCam.worldFrozen()) {
			server.execute(() -> server.tickRateManager().stepGameIfPaused(1));
		}
	}

	/** HOLD TO UNFREEZE (James 2026-12-16, in place of STEP FRAME): time runs only while the button is held. */
	private static boolean runHeld;

	public static boolean runHeld() {
		return runHeld;
	}

	public static void holdRun(boolean down) {
		if (down && FreeCam.worldFrozen()) {
			runHeld = true;
			FreeCam.setWorldFrozen(false);
		} else if (!down && runHeld) {
			runHeld = false;
			if (FilterSession.isActive()) {   // (closing photo mode with the button held let the world go)
				FreeCam.setWorldFrozen(true);
			}
		}
	}

	public static boolean slowMotion() {
		return slow > 0;
	}

	public static void setSlowMotion(int i) {
		slow = Math.floorMod(i, SLOWS.length);
		applyRate();
	}

	/** The Replay timeline plays the live world at {@code rate} (1 = as it is); 0 when it stops. */
	static void setReplayRate(double rate) {
		replayRate = rate;
		applyRate();
	}

	/** One place sets the world's speed: the timeline's while it plays, else SLOW MOTION's. */
	private static void applyRate() {
		var server = Minecraft.getInstance().getSingleplayerServer();
		if (server == null) {
			rateChanged = false;
			return;
		}
		double f = replayRate > 0 && replayRate != 1.0 ? replayRate : SLOW_RATES[slow];
		if (f == 1.0 && !rateChanged) {
			return;
		}
		if (!rateChanged) {
			rateBefore = server.tickRateManager().tickrate();
		}
		rateChanged = f != 1.0;
		float rate = f == 1.0 ? rateBefore : Math.max(1.0f, Math.min(10000.0f, (float) (20.0 * f)));   // the game's own lowest and highest
		server.execute(() -> server.tickRateManager().setTickRate(rate));
	}

	public static void stepHour(int dir) {
		setHour(Math.floorMod(hour() + dir, 24));
	}

	/** DAY TIME's reset: the time when the camera opened. */
	public static void resetTime() {
		setShown(openTicks);
	}

	public static int weatherIndex() {
		return weather;
	}

	public static void setWeatherIndex(int i) {
		ClientLevel l = Minecraft.getInstance().level;
		i = Math.floorMod(i, WEATHER.length);
		if (l != null && weather == 0 && i != 0) {
			savedRain = l.getRainLevel(1.0f);
			savedThunder = l.getThunderLevel(1.0f);
			setRain = -1.0f;
		}
		if (l != null && weather != 0 && i == 0) {
			noteRain(l);
			var server = Minecraft.getInstance().getSingleplayerServer();
			var real = server == null ? null : server.getLevel(l.dimension());
			if (real != null) {   // single player: as it is now (it may have changed while photo mode was open)
				savedRain = real.getRainLevel(1.0f);
				savedThunder = savedRain > 0.0f ? real.getThunderLevel(1.0f) / savedRain : 0.0f;   // the game's own answer is thunder x rain
			} else {   // the server sends small steps and none at the end: the last one seen may be just short of it
				savedRain = savedRain < 0.03f ? 0.0f : savedRain > 0.97f ? 1.0f : savedRain;
			}
			l.setRainLevel(savedRain);
			l.setThunderLevel(savedThunder);
		}
		weather = i;
	}

	private static void noteRain(ClientLevel l) {
		float now = l.getRainLevel(1.0f);
		if (setRain >= 0.0f && now != setRain) {
			savedRain = now;   // the server's own weather went on meanwhile
		}
	}

	/** Every client tick while photo mode is up: hold the chosen weather. */
	public static void tick(Minecraft mc) {
		if (runHeld && !FilterSession.isActive()) {
			runHeld = false;   // photo mode was closed with the button held: the world goes on running
		} else if (runHeld && !SettingsPanelScreen.isOpen()) {
			holdRun(false);   // the release never reached the window (menu closed)
		}
		if (mc.level != null && hold && FilterSession.isActive()) {
			offset = Math.floorMod(heldTicks - gameTicks(), 24000L);
		}
		if (mc.level != null && weather != 0 && FilterSession.isActive()) {
			noteRain(mc.level);
			setRain = weather >= 2 ? 1.0f : 0.0f;
			mc.level.setRainLevel(setRain);   // Snow: falls as rain does, drawn as snow (SnowWeatherMixin)
			mc.level.setThunderLevel(weather == 3 ? 1.0f : 0.0f);
		}
	}

	/** Save Scene lines (Zelda's Save State keeps `scene_weather` and `day_time`). */
	public static void write(List<String> out) {
		out.add(String.format(java.util.Locale.ROOT, "scene_weather %d %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.2f %.2f %.1f %.4f",
				weather, fog, fogBright, fogSat, rain, snow, wind, lightning, clouds, fogDist, seed, tintDeg, boltAngle));
		out.add("day_time " + offset);   // (up to 1.0.2: a distance from the game's clock)
		out.add("day_shown " + dayTicks());
	}

	public static void read(List<String> lines) {
		for (String line : lines) {
			String[] f = line.split(" +");
			try {
				if (f[0].equals("scene_weather") && f.length >= 14) {
					setWeatherIndex(Integer.parseInt(f[1]));
					fog = Float.parseFloat(f[2]);
					fogBright = Float.parseFloat(f[3]);
					fogSat = Float.parseFloat(f[4]);
					rain = Float.parseFloat(f[5]);
					snow = Float.parseFloat(f[6]);
					wind = Float.parseFloat(f[7]);
					lightning = Float.parseFloat(f[8]);
					clouds = Float.parseFloat(f[9]);
					fogDist = Float.parseFloat(f[10]);
					seed = Float.parseFloat(f[11]);
					tintDeg = Float.parseFloat(f[12]);
					boltAngle = Float.parseFloat(f[13]);
				} else if (f[0].equals("day_time")) {
					offset = Math.floorMod(Long.parseLong(f[1]), 24000L);
				} else if (f[0].equals("day_shown")) {
					setShown(Long.parseLong(f[1]));
				}
			} catch (RuntimeException e) {
				Photomode.LOGGER.warn("[Photomode] saved scene: weather line not read: {}", line);
			}
		}
	}

	public static boolean forceSnow() {
		return weather == 4 && FilterSession.isActive();
	}

	public static void onClose() {
		setWeatherIndex(0);
		offset = 0L;
		typed = null;
		setSlowMotion(0);
	}

	public static void resetPage() {
		if (FreeCam.worldFrozen() && !Takes.shown()) {
			FreeCam.setWorldFrozen(false);
		}
		onClose();
		setShown(openTicks);
		hold = true;
		fogBright = 0.75f;
		fogDist = 3.5f;
		seed = 1.0f;
		tintDeg = 32.0f;
		clearWeather();
		fogSat = 0;
	}

	/** CLEAR WEATHER: fog, rain, snow, wind, lightning and clouds to 0. */
	public static void clearWeather() {
		fog = rain = snow = wind = lightning = clouds = 0;
	}

	public static boolean anyEffect() {
		return fog > 0.001f || rain > 0.001f || snow > 0.001f || lightning > 0.001f || clouds > 0.001f;
	}

	/** Once a frame from LightParams: the animation clock. */
	public static float clock() {
		long now = System.nanoTime();
		double dt = lastNs == 0 ? 0 : Math.min((now - lastNs) * 1e-9, 0.25);
		lastNs = now;
		if (!FreeCam.worldFrozen()) {
			clock = (clock + dt * (Timeline.playing ? Timeline.rate() : 1.0)) % 100000.0;
		}
		return (float) clock;
	}

	/** The tint's pure hue as display RGB. */
	public static float[] hueRgb() {
		float h = ((tintDeg % 360f) + 360f) % 360f / 60f;
		float x = 1f - Math.abs(h % 2f - 1f);
		return h < 1 ? new float[] {1, x, 0} : h < 2 ? new float[] {x, 1, 0} : h < 3 ? new float[] {0, 1, x}
				: h < 4 ? new float[] {0, x, 1} : h < 5 ? new float[] {x, 0, 1} : new float[] {1, 0, x};
	}

	private static void setLightning(float v) {
		if (lightning <= 0.001f && v > 0.001f) {
			var cam = Mc.camera();
			if (cam != null) {
				var f = McWorld.camForward(cam);
				boltAngle = (float) Math.atan2(f.z(), f.x());   // the shader's second axis is world +Z (view space is left-handed)
			}
		}
		lightning = v;
	}

	private static String pct(float v) {
		return SideWindow.fmt("%.0f%%", v * 100f);
	}

	/** Spec 3.11: two section tabs, Time Controls | Weather Effects. */
	private static final String[] SECTIONS = {"Time Controls", "Weather Effects"};
	private static int section;

	public static void setSection(int i) {
		section = Math.floorMod(i, SECTIONS.length);
	}

	public static List<SideWindow.Row> rows() {
		List<SideWindow.Row> r = new ArrayList<>();
		r.add(SideWindow.tabs(SECTIONS, section, TimeWeather::setSection));
		if (section == 0) {
			timeRows(r);
		} else {
			weatherRows(r);
		}
		return r;
	}

	private static void timeRows(List<SideWindow.Row> r) {
		if (FreeCam.canFreeze()) {
			r.add(SideWindow.choice("FREEZE TIME", FreeCam.worldFrozen() ? "Frozen" : "Running",
					d -> FreeCam.setWorldFrozen(!FreeCam.worldFrozen()))
					.reset(() -> FreeCam.setWorldFrozen(FilterSession.freezeOpenIndex() == 1)));
		}
		boolean server = Minecraft.getInstance().getSingleplayerServer() != null;
		if (server) {
			r.add(SideWindow.button("HOLD TO UNFREEZE", runHeld ? "Running" : "Hold", () -> holdRun(true))
					.whileHeld(() -> holdRun(false)).enabled(FreeCam.worldFrozen() || runHeld));
			r.add(SideWindow.choice("SLOW MOTION", SLOWS[slow], d -> setSlowMotion(slow + d))
					.options(SLOWS, slow, TimeWeather::setSlowMotion).reset(() -> setSlowMotion(0)));
		}
		String shownTime = typed != null ? (typed.isEmpty() ? "__:00" : typed + "_") : SideWindow.fmt("%02d:%02d", hour(), minute());
		r.add(SideWindow.slider(SideWindow.SLIDER, "DAY TIME", shownTime, hour() / 23.0f,
				Math.floorMod(openTicks / 1000L + 6L, 24L) / 23.0f, t -> setHour(Math.round(t * 23.0f))).grid(1.0f / 23.0f).reset(TimeWeather::resetTime));
		r.add(SideWindow.choice("HOLD DAYTIME", hold ? "On" : "Off", d -> setHold(!hold)).reset(() -> setHold(true)));
	}

	private static void weatherRows(List<SideWindow.Row> r) {
		r.add(SideWindow.choice("GAME WEATHER", WEATHER[weather], d -> setWeatherIndex(weather + d))
				.options(WEATHER, weather, TimeWeather::setWeatherIndex).reset(() -> setWeatherIndex(0)));
		r.add(SideWindow.slider(SideWindow.SLIDER, "ATMOS FOG", pct(fog), fog, 0f, v -> fog = v));
		r.add(SideWindow.slider(SideWindow.SLIDER, "FOG BRIGHTNESS", pct(fogBright), fogBright, 0.75f, v -> fogBright = v)
				.enabled(fog > 0.001f));
		r.add(SideWindow.slider(SideWindow.SLIDER, "FOG SATURATION", pct(fogSat), fogSat, 0f, v -> fogSat = v)
				.enabled(fog > 0.001f));
		r.add(SideWindow.slider(SideWindow.SLIDER, "RAIN", pct(rain), rain, 0f, v -> rain = v));
		r.add(SideWindow.slider(SideWindow.SLIDER, "SNOW", pct(snow), snow, 0f, v -> snow = v));
		r.add(SideWindow.slider(SideWindow.SLIDER, "WIND", SideWindow.fmt("%+.0f%%", wind * 100f), (wind + 1f) / 2f, 0.5f,
				v -> wind = Math.round(v * 200f) / 100f - 1f).enabled(rain > 0.001f || snow > 0.001f));
		r.add(SideWindow.slider(SideWindow.SLIDER, "LIGHTNING", pct(lightning), lightning, 0f, TimeWeather::setLightning));
		r.add(SideWindow.slider(SideWindow.SLIDER, "STORM CLOUDS", pct(clouds), clouds, 0f, v -> clouds = v));
		boolean any = anyEffect();
		r.add(SideWindow.slider(SideWindow.SLIDER, "FOG DISTANCE", SideWindow.fmt("%.1f m", fogDist), (fogDist - 0.5f) / 14.5f,
				3.0f / 14.5f, v -> fogDist = Math.round((0.5f + v * 14.5f) * 10f) / 10f).enabled(any));
		r.add(SideWindow.slider(SideWindow.SLIDER, "WEATHER SEED", SideWindow.fmt("%.1f", seed), seed / 20f, 1f / 20f,
				v -> seed = Math.round(v * 200f) / 10f).enabled(any));
		r.add(SideWindow.slider(SideWindow.HUE, "WEATHER TINT", SideWindow.fmt("%.0f\u00B0", tintDeg), tintDeg / 360f,
				32f / 360f, v -> tintDeg = Math.round(v * 360f)).enabled(any));
		r.add(SideWindow.button("CLEAR WEATHER", "Clear", TimeWeather::clearWeather).enabled(any));
	}
}
