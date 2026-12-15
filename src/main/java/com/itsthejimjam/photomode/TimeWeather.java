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
	private static int weather;
	private static float savedRain, savedThunder;

	public static long clockOffset() {
		return FilterSession.isActive() ? offset : 0L;
	}

	private static long dayTicks() {
		ClientLevel l = Minecraft.getInstance().level;
		return l == null ? 0L : Math.floorMod(l.getDefaultClockTime(), 24000L);
	}

	/** The game's day starts at 06:00 (tick 0). */
	public static int hour() {
		return (int) ((dayTicks() / 1000L + 6L) % 24L);
	}

	public static int minute() {
		return (int) (dayTicks() % 1000L * 60L / 1000L);
	}

	public static void setHour(int h) {
		long want = Math.floorMod(h + 18, 24) * 1000L;
		offset = Math.floorMod(offset + want - dayTicks(), 24000L);
	}

	public static void stepHour(int dir) {
		setHour(Math.floorMod(hour() + dir, 24));
	}

	public static void resetTime() {
		offset = 0L;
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
		}
		if (l != null && weather != 0 && i == 0) {
			l.setRainLevel(savedRain);
			l.setThunderLevel(savedThunder);
		}
		weather = i;
	}

	/** Every client tick while photo mode is up: hold the chosen weather. */
	public static void tick(Minecraft mc) {
		if (mc.level != null && weather != 0 && FilterSession.isActive()) {
			mc.level.setRainLevel(weather >= 2 ? 1.0f : 0.0f);   // Snow: falls as rain does, drawn as snow (SnowWeatherMixin)
			mc.level.setThunderLevel(weather == 3 ? 1.0f : 0.0f);
		}
	}

	/** Save Scene lines (Zelda's Save State keeps `scene_weather` and `day_time`). */
	public static void write(List<String> out) {
		out.add(String.format(java.util.Locale.ROOT, "scene_weather %d %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.2f %.2f %.1f %.4f",
				weather, fog, fogBright, fogSat, rain, snow, wind, lightning, clouds, fogDist, seed, tintDeg, boltAngle));
		out.add("day_time " + offset);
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
	}

	public static void resetPage() {
		if (FreeCam.worldFrozen()) {
			FreeCam.setWorldFrozen(false);
		}
		onClose();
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
			clock = (clock + dt) % 100000.0;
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
			var cam = Minecraft.getInstance().gameRenderer.mainCamera();
			if (cam != null) {
				var f = cam.forwardVector();
				boltAngle = (float) Math.atan2(f.z(), f.x());   // the shader's second axis is world +Z (view space is left-handed)
			}
		}
		lightning = v;
	}

	private static String pct(float v) {
		return SideWindow.fmt("%.0f%%", v * 100f);
	}

	public static List<SideWindow.Row> rows() {
		List<SideWindow.Row> r = new ArrayList<>();
		r.add(SideWindow.heading("Time Controls"));
		if (FreeCam.canFreeze()) {
			r.add(SideWindow.choice("FREEZE TIME", FreeCam.worldFrozen() ? "Frozen" : "Running",
					d -> FreeCam.setWorldFrozen(!FreeCam.worldFrozen())));
		}
		r.add(SideWindow.slider(SideWindow.SLIDER, "DAY TIME", SideWindow.fmt("%02d:%02d", hour(), minute()),
				hour() / 23.0f, -1.0f, t -> setHour(Math.round(t * 23.0f))).reset(TimeWeather::resetTime));
		r.add(SideWindow.heading("Weather Effects"));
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
		return r;
	}
}
