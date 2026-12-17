package com.itsthejimjam.photomode.legacy;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * Minecraft before 1.20.3 has no tick rate manager (the /tick command): this is its part photo mode uses. One for the
 * single-player server and one for this client, set as the game's are: what the server is set to reaches the client
 * (the game sends it in a packet). Mixins make the game follow it (mixin/LegacyTick*.java).
 */
public final class TickRateManager {
	public static final TickRateManager SERVER = new TickRateManager(true);
	public static final TickRateManager CLIENT = new TickRateManager(false);

	private final boolean server;
	private volatile float tickrate = 20.0f;
	private volatile boolean frozen;
	private volatile int frozenTicksToRun;

	private TickRateManager(boolean server) {
		this.server = server;
	}

	/** The manager of a server, a server level or a client level. */
	public static TickRateManager of(Object owner) {
		if (owner instanceof net.minecraft.server.MinecraftServer || owner instanceof net.minecraft.server.level.ServerLevel) {
			return SERVER;
		}
		return CLIENT;
	}

	public float tickrate() {
		return tickrate;
	}

	public void setTickRate(float rate) {
		tickrate = Math.max(rate, 1.0f);
		if (server) {
			CLIENT.tickrate = tickrate;
		}
	}

	public boolean isFrozen() {
		return frozen;
	}

	public void setFrozen(boolean f) {
		frozen = f;
		if (server) {
			CLIENT.frozen = f;
		}
	}

	public boolean stepGameIfPaused(int ticks) {
		if (!frozen) {
			return false;
		}
		frozenTicksToRun += ticks;
		if (server) {
			CLIENT.frozenTicksToRun += ticks;
		}
		return true;
	}

	public boolean runsNormally() {
		return !frozen || frozenTicksToRun > 0;
	}

	/** As the game's: players (and what carries them) keep moving in a frozen world. */
	public boolean isEntityFrozen(Entity e) {
		for (Entity p : e.getIndirectPassengers()) {
			if (p instanceof Player) {
				return false;
			}
		}
		return !runsNormally() && !(e instanceof Player);
	}

	/** Once a tick: a step asked for is used up. */
	public void tick() {
		if (frozenTicksToRun > 0) {
			frozenTicksToRun--;
		}
	}

	/** Milliseconds a tick takes. */
	public long millisPerTick() {
		return (long) Math.max(1.0, 1000.0 / tickrate);
	}
}
