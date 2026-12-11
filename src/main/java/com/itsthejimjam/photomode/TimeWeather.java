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

	public static final String[] WEATHER = {"Game's", "Clear", "Rain", "Thunderstorm"};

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
			mc.level.setRainLevel(weather >= 2 ? 1.0f : 0.0f);
			mc.level.setThunderLevel(weather == 3 ? 1.0f : 0.0f);
		}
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
		return r;
	}
}
