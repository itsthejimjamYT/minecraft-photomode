package com.itsthejimjam.photomode;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

import com.itsthejimjam.photomode.mixin.LevelParticleInvoker;
import com.itsthejimjam.photomode.mixin.SyncedDataAccessor;
import com.itsthejimjam.photomode.mixin.WalkAnimationAccessor;
import com.mojang.authlib.GameProfile;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Gameplay takes (James 2026-12-16; Zelda's takes are that game's own memory, so this is written for Minecraft): what
 * this client sees is kept tick by tick (every entity's place, pose, gear and synced state; block changes; particles;
 * sounds) and played back in the real world under the Replay timeline by stand-ins.
 *
 * <p>While a take is shown the live entities are left out of the picture and stand still, the single-player server is
 * frozen, and each stand-in (an entity of the same kind) holds sample n as its "old" and n + 1 as its "new" state; the
 * renderer is given the take's own fraction between the two ({@link #partial}), so any speed, pausing and scrubbing
 * draw what was there. Forward steps also run the stand-in's own tick, for what the game never sends (a creeper's
 * swelling, wing beats). All of it is on this client only: nothing is sent, no block of the save is changed, and the
 * live blocks come back when the take is left. Files: {@link TakeFile}.
 */
public final class Takes {
	private Takes() {
	}

	/** Stand-ins' entity ids: above the Studio's (-7,100,000 and down), counted up. */
	private static final int ID_FROM = -6_900_000, ID_TO = -6_000_000;
	/** Longest take in ticks: 20 minutes (ESTIMATE, this mod's own limit, to keep memory in hand). */
	private static final int MAX_TICKS = 20 * 60 * 20;

	// floats of one sample
	private static final int X = 0, Y = 1, Z = 2, YROT = 3, XROT = 4, BODY = 5, HEAD = 6, WALK = 7, WALKV = 8, SWING = 9,
			HURT = 10, DEATH = 11, DX = 12, DY = 13, DZ = 14, FLAGS = 15;
	static final int N = 16;
	private static final int GROUND = 1, SWINGING = 2, OFFHAND = 4;

	/** A synced value ({@code slot} -1) or a worn item that changed at a sample of its track. */
	record Change(int tick, SynchedEntityData.DataValue<?> data, int slot, ItemStack item) {
	}

	/** One entity over the time it was there. */
	public static final class Track {
		EntityType<?> type;
		GameProfile profile;      // players
		boolean self, living;
		String name = "";
		int index, first, count, data, tickCount;
		float walkScale = 1.0f, scale = 1.0f, eye = 1.6f;
		/** Row of each sample in {@link #s}: an entity standing still shares one row. */
		int[] row = new int[64];
		int rows;
		float[] s = new float[N * 16];
		final List<Change> changes = new ArrayList<>();
		final List<int[]> rides = new ArrayList<>();   // {sample, index of the track ridden or -1}

		// recording
		Object[] last;
		ItemStack[] gear;
		int seen, ride = -1;

		// playing
		Entity ghost;
		int at = -1;       // samples shown: at .. at + 1
		int remade;
		boolean bad;
		Supplier<PlayerSkin> skin;

		float v(int i, int k) {
			return s[row[i] * N + k];
		}

		boolean alive(int tick) {
			return tick >= first && tick + 1 < first + count;
		}

		public String name() {
			return name;
		}
	}

	static final int BLOCK = 0, BLOCK_EVENT = 1, PARTICLE = 2, SOUND = 3, DESTROY = 4, BREAKING = 5, ENTITY_EVENT = 6,
			EMITTER = 7, CRACK = 8, FLASH = 9;

	static final class Ev {
		int tick, type, i, j;
		BlockPos pos;
		Object a, b;
		double[] d;
		CompoundTag nbt;
	}

	public static final class Take {
		public String name = "";
		String world = "";
		double ox, oy, oz;
		public int ticks;
		final List<Track> tracks = new ArrayList<>();
		final List<Ev> events = new ArrayList<>();
		long[] clock = new long[256];   // the world's clock, each tick

		public double seconds() {
			return Math.max(0, ticks - 1) / 20.0;
		}
	}

	// ------------------------------------------------------------------ recording

	private static Take rec;
	private static ClientLevel recLevel;
	private static RegistryAccess recRegs;
	private static final Map<Entity, Track> recOf = new IdentityHashMap<>();
	private static String note;
	private static long noteUntil;
	/** Above 0 inside the game's own block ambience, rain, block entity and particle ticks: those run again when played. */
	private static int ambient;
	/** Inside a stand-in's own tick or event: what it sprays or plays was recorded already. */
	private static boolean quiet;

	public static void ambient(boolean in) {
		if (Minecraft.getInstance().isSameThread()) {
			ambient = Math.max(0, ambient + (in ? 1 : -1));
		}
	}

	public static boolean recording() {
		return rec != null;
	}

	public static double recordedSeconds() {
		return rec == null ? 0 : rec.ticks / 20.0;
	}

	private static void say(String s) {
		if (FilterSession.isActive()) {
			Toast.show(s);
		} else {
			note = s;
			noteUntil = System.currentTimeMillis() + 3000L;
		}
	}

	/** The hotkey and the Replay tab's button: starts (leaving photo mode, so you can play) or stops. */
	public static void toggleRecording() {
		if (rec != null) {
			stopRecording(null);
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || Timeline.exporting()) {
			return;
		}
		if (FilterSession.isActive()) {
			if (SettingsPanelScreen.isOpen()) {
				mc.setScreenAndShow(null);
			}
			FilterSession.exit();
		}
		Take t = new Take();
		t.world = SaveStates.world();
		t.ox = Math.floor(mc.player.getX());
		t.oy = Math.floor(mc.player.getY());
		t.oz = Math.floor(mc.player.getZ());
		t.name = new SimpleDateFormat("yyyy-MM-dd HH.mm.ss").format(new Date());
		recOf.clear();
		recLevel = mc.level;
		recRegs = mc.level.registryAccess();
		rec = t;
	}

	private static void stopRecording(String why) {
		Take t = rec;
		RegistryAccess regs = recRegs;
		rec = null;
		recOf.clear();
		recLevel = null;
		recRegs = null;
		if (t.ticks < 3) {
			say("Nothing recorded");
			return;
		}
		for (Track k : t.tracks) {
			k.last = null;
			k.gear = null;
		}
		TakeFile.keep(t);
		Timeline.useTake(t);
		Timeline.head = 0;
		// a long take takes a while to pack: not on the game's own thread
		Thread w = new Thread(() -> {
			String s;
			try {
				TakeFile.write(t, new File(TakeFile.folder(), t.name + TakeFile.EXT), regs);
				s = why != null ? why : String.format(Locale.ROOT, "Take saved: %.1f s", t.seconds());
			} catch (Exception e) {
				Photomode.LOGGER.error("[Photomode] take not saved", e);
				s = "The take could not be saved";
			}
			String said = s;
			Minecraft.getInstance().execute(() -> say(said));
		}, "photomode take");
		w.start();
	}

	private static Track begin(Entity e, Minecraft mc) {
		Track t = new Track();
		t.index = rec.tracks.size();
		t.type = e.getType();
		t.first = rec.ticks;
		t.name = e.hasCustomName() ? e.getCustomName().getString() : e.getType().getDescription().getString();
		t.tickCount = Math.max(1, e.tickCount);
		t.eye = e.getEyeHeight();
		t.gear = new ItemStack[EquipmentSlot.values().length];
		Arrays.fill(t.gear, ItemStack.EMPTY);
		if (e instanceof Player p) {
			t.profile = p.getGameProfile();
			t.self = e == mc.player;
			t.name = p.getGameProfile().name();
		}
		if (e instanceof LivingEntity le) {
			t.living = true;
			t.walkScale = ((WalkAnimationAccessor) le.walkAnimation).photomode$positionScale();
			t.scale = le.getAttributes().hasAttribute(Attributes.SCALE) ? (float) le.getAttributeValue(Attributes.SCALE) : 1.0f;
		}
		if (e instanceof FallingBlockEntity fb) {
			t.data = Block.getId(fb.getBlockState());
		} else if (e instanceof HangingEntity h) {
			t.data = h.getDirection().get3DDataValue();
		}
		rec.tracks.add(t);
		recOf.put(e, t);
		return t;
	}

	private static boolean same(Object a, Object b) {
		return a instanceof ItemStack x && b instanceof ItemStack y ? ItemStack.matches(x, y) : Objects.equals(a, b);
	}

	/** The end of each client tick. */
	public static void endTick(Minecraft mc) {
		ambient = 0;
		if (rec == null) {
			return;
		}
		if (mc.level != recLevel || mc.player == null) {
			stopRecording("Take saved: it ended at the world change");
			return;
		}
		if (mc.isPaused() || !mc.level.tickRateManager().runsNormally()) {
			return;
		}
		int tick = rec.ticks;
		for (Entity e : mc.level.entitiesForRendering()) {
			if (e.isRemoved() || e.getId() < 0 || e.isSpectator()) {
				continue;   // the Studio's characters have ids below 0
			}
			Track t = recOf.get(e);
			if (t == null) {
				t = begin(e, mc);
			}
			sample(t, e);
			t.seen = tick;
		}
		recOf.values().removeIf(t -> t.seen != tick);   // gone (or out of sight: it starts anew if it comes back)
		for (Map.Entry<Entity, Track> en : recOf.entrySet()) {
			Entity v = en.getKey().getVehicle();
			Track t = en.getValue(), vt = v == null ? null : recOf.get(v);
			int ride = vt == null ? -1 : vt.index;
			if (ride != t.ride) {
				t.ride = ride;
				t.rides.add(new int[] {t.count - 1, ride});
			}
		}
		if (tick >= rec.clock.length) {
			rec.clock = Arrays.copyOf(rec.clock, rec.clock.length * 2);
		}
		rec.clock[tick] = mc.level.getDefaultClockTime();
		rec.ticks++;
		if (rec.ticks >= MAX_TICKS) {
			stopRecording("Take saved: 20 minutes is the most");
		}
	}

	private static void sample(Track t, Entity e) {
		int i = t.count++;
		if (t.count > t.row.length) {
			t.row = Arrays.copyOf(t.row, t.row.length * 2);
		}
		if ((t.rows + 1) * N > t.s.length) {
			t.s = Arrays.copyOf(t.s, t.s.length * 2);
		}
		float[] s = t.s;
		int o = t.rows * N;
		if (e instanceof BlockAttachedEntity b) {   // placed by its block, not by its middle
			s[o + X] = (float) (b.getPos().getX() - rec.ox);
			s[o + Y] = (float) (b.getPos().getY() - rec.oy);
			s[o + Z] = (float) (b.getPos().getZ() - rec.oz);
		} else {
			s[o + X] = (float) (e.getX() - rec.ox);
			s[o + Y] = (float) (e.getY() - rec.oy);
			s[o + Z] = (float) (e.getZ() - rec.oz);
		}
		s[o + YROT] = e.getYRot();
		s[o + XROT] = e.getXRot();
		Vec3 v = e.getDeltaMovement();
		s[o + DX] = (float) v.x;
		s[o + DY] = (float) v.y;
		s[o + DZ] = (float) v.z;
		int flags = e.onGround() ? GROUND : 0;
		if (e instanceof LivingEntity le) {
			s[o + BODY] = le.yBodyRot;
			s[o + HEAD] = le.yHeadRot;
			WalkAnimationAccessor w = (WalkAnimationAccessor) le.walkAnimation;
			s[o + WALK] = w.photomode$position();
			s[o + WALKV] = w.photomode$speed();
			s[o + SWING] = le.attackAnim;
			s[o + HURT] = le.hurtTime;
			s[o + DEATH] = le.deathTime;
			flags |= (le.swinging ? SWINGING : 0) | (le.swingingArm == InteractionHand.OFF_HAND ? OFFHAND : 0);
			for (EquipmentSlot slot : EquipmentSlot.values()) {
				int k = slot.ordinal();
				ItemStack now = le.getItemBySlot(slot);
				if (!ItemStack.matches(now, t.gear[k])) {
					t.gear[k] = now.copy();
					t.changes.add(new Change(i, null, k, t.gear[k]));
				}
			}
		}
		s[o + FLAGS] = flags;
		if (t.rows > 0 && Arrays.equals(s, o, o + N, s, o - N, o)) {
			t.row[i] = t.rows - 1;
		} else {
			t.row[i] = t.rows++;
		}
		SynchedEntityData.DataItem<?>[] items = ((SyncedDataAccessor) e.getEntityData()).photomode$items();
		if (t.last == null) {
			t.last = new Object[items.length];
		}
		for (int k = 0; k < items.length; k++) {
			if (i == 0 || !same(items[k].getValue(), t.last[k])) {
				SynchedEntityData.DataValue<?> dv = items[k].value();   // a copy of its own
				t.last[k] = dv.value();
				t.changes.add(new Change(i, dv, -1, null));
			}
		}
	}

	private static boolean catches() {
		return rec != null && Minecraft.getInstance().isSameThread() && ambient == 0;
	}

	private static Ev ev(int type) {
		Ev e = new Ev();
		e.type = type;
		e.tick = rec.ticks;
		rec.events.add(e);
		return e;
	}

	// ---- from the hooks

	/** Before a block of this client's world changes; the event is put in now: changes it sets off come after it. */
	public static Object blockBefore(ClientLevel level, BlockPos pos) {
		if (rec == null || level != recLevel || !Minecraft.getInstance().isSameThread()) {
			return null;
		}
		Ev e = ev(BLOCK);
		e.pos = pos.immutable();
		e.a = level.getBlockState(pos);
		BlockEntity be = level.getBlockEntity(pos);
		e.nbt = be == null ? null : be.saveWithFullMetadata(level.registryAccess());
		return e;
	}

	public static void blockAfter(ClientLevel level, BlockPos pos, Object before) {
		if (before != null && rec != null) {
			Ev e = (Ev) before;
			e.b = level.getBlockState(pos);
			if (e.b == e.a) {
				rec.events.remove(rec.events.lastIndexOf(e));
			}
		}
	}

	public static void blockEvent(BlockPos pos, Block block, int b0, int b1) {
		if (catches()) {
			Ev e = ev(BLOCK_EVENT);
			e.pos = pos.immutable();
			e.a = block;
			e.i = b0;
			e.j = b1;
		}
	}

	/** True = this one must not be shown (a stand-in's own tick made it; the take has the real one). */
	public static boolean particle(ParticleOptions p, boolean override, boolean always, double... d) {
		if (quiet) {
			return true;
		}
		if (catches()) {
			Ev e = ev(PARTICLE);
			e.a = p;
			e.i = (override ? 1 : 0) | (always ? 2 : 0);
			e.d = d;
		}
		return false;
	}

	public static boolean sound(double x, double y, double z, SoundEvent s, SoundSource src, float vol, float pitch) {
		if (quiet) {
			return true;
		}
		if (catches()) {
			Ev e = ev(SOUND);
			e.a = s;
			e.b = src;
			e.d = new double[] {x, y, z, vol, pitch};
		}
		return false;
	}

	public static void destroyEffect(BlockPos pos, BlockState state) {
		if (!quiet && catches()) {
			Ev e = ev(DESTROY);
			e.pos = pos.immutable();
			e.a = state;
		}
	}

	public static void breakingEffect(BlockPos pos, Direction dir) {
		if (!quiet && catches()) {
			Ev e = ev(BREAKING);
			e.pos = pos.immutable();
			e.i = dir.get3DDataValue();
		}
	}

	public static void crack(int id, BlockPos pos, int progress) {
		if (catches()) {
			Ev e = ev(CRACK);
			e.pos = pos.immutable();
			e.i = id;
			e.j = progress;
		}
	}

	public static void flash(int ticks) {
		if (ticks > 1 && catches()) {
			ev(FLASH).i = ticks;
		}
	}

	/** An entity event packet (death, a golem's swing ...), or the stars of a critical hit ({@code stars}: 4, 5). */
	public static void entityEvent(Entity e, int id, boolean stars) {
		Track t = e == null || !catches() ? null : recOf.get(e);
		if (t != null) {
			Ev v = ev(stars || id == 35 ? EMITTER : ENTITY_EVENT);
			v.i = t.index;
			v.j = id;
		}
	}

	// ------------------------------------------------------------------ playing

	private static Take shown;
	private static ClientLevel shownLevel;
	private static int tick = -1;      // samples tick .. tick + 1 are shown
	private static float part;
	private static int evAt;           // events before this one have been done
	private static int nextId = ID_FROM;
	private static final Map<BlockPos, Object[]> liveBlocks = new LinkedHashMap<>();
	private static boolean clientFrozen;
	private static float clientRate = 20.0f;
	private static Take refused;

	public static boolean shown() {
		return shown != null;
	}

	/** A live thing the take's stand-ins replace: not drawn, not ticked, not focused on. */
	public static boolean hides(Entity e) {
		return shown != null && e.getId() >= ID_TO;
	}

	public static boolean standIn(Entity e) {
		return e.getId() >= ID_FROM && e.getId() < ID_TO;
	}

	/** The renderer's fraction between two ticks, for a stand-in: the take's own. */
	public static float partial(Entity e, float game) {
		return shown != null && standIn(e) ? part : game;
	}

	/** Puts a take in the picture; false (with the reason said) when it can't play here. */
	public static boolean show(Take t) {
		if (shown == t) {
			return true;
		}
		hide();
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || t.ticks < 3) {
			return false;
		}
		if (rec != null) {
			Toast.error("Gameplay is being recorded: stop that first");
			return false;
		}
		if (!t.world.equals(SaveStates.world())) {
			Toast.error("That take was recorded in another world: go there to play it");
			return false;
		}
		if (!mc.level.getChunkSource().hasChunk(Mth.floor(t.ox) >> 4, Mth.floor(t.oz) >> 4)) {
			Toast.error(String.format(Locale.ROOT, "That take was recorded at %.0f %.0f %.0f: go there to play it", t.ox, t.oy, t.oz));
			return false;
		}
		shown = t;
		shownLevel = mc.level;
		tick = -1;
		evAt = 0;
		nextId = ID_FROM;
		clientFrozen = mc.level.tickRateManager().isFrozen();
		clientRate = mc.level.tickRateManager().tickrate();
		FreeCam.holdServer(true);
		// the world as it was when the take began
		for (Ev e : t.events) {
			if (e.type == BLOCK && !liveBlocks.containsKey(e.pos)) {
				BlockEntity be = mc.level.getBlockEntity(e.pos);
				liveBlocks.put(e.pos, new Object[] {mc.level.getBlockState(e.pos),
						be == null ? null : be.saveWithFullMetadata(mc.level.registryAccess())});
				put(e.pos, (BlockState) e.a, e.nbt);
			}
		}
		frame();
		return true;
	}

	/** Back to the live world. */
	public static void hide() {
		if (shown == null) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		for (Track t : shown.tracks) {
			drop(t);
			t.bad = false;
		}
		if (mc.level == shownLevel) {
			liveBlocks.forEach((p, s) -> put(p, (BlockState) s[0], (CompoundTag) s[1]));
			for (Ev e : shown.events) {
				if (e.type == CRACK) {
					shownLevel.destroyBlockProgress(-1000 - e.i, e.pos, -1);
				}
			}
			shownLevel.tickRateManager().setTickRate(clientRate);
			shownLevel.tickRateManager().setFrozen(clientFrozen);
		}
		liveBlocks.clear();
		shown = null;
		shownLevel = null;
		tick = -1;
		FreeCam.holdServer(false);
	}

	private static void put(BlockPos pos, BlockState state, CompoundTag nbt) {
		ClientLevel l = shownLevel;
		l.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		if (nbt != null) {
			BlockEntity be = BlockEntity.loadStatic(pos, state, nbt, l.registryAccess());
			if (be != null) {
				l.setBlockEntity(be);
			}
		}
	}

	/** A block the server changes while a take is shown: kept for when the live world comes back. True = not now. */
	public static boolean liveBlock(ClientLevel level, BlockPos pos, BlockState state) {
		Object[] s = shown == null || level != shownLevel ? null : liveBlocks.get(pos);
		if (s == null) {
			return false;
		}
		s[0] = state;
		s[1] = null;
		return true;
	}

	/** Start of each client tick: the chosen take comes up with the Replay tab. */
	public static void tick(Minecraft mc) {
		if (shown != null && (mc.level != shownLevel || !FilterSession.isActive())) {
			hide();
		}
		Take t = Timeline.take();
		if (t != refused) {
			refused = null;
		}
		if (shown == null && t != null && refused == null && rec == null && FilterSession.isActive()
				&& SettingsPanelScreen.replayShowing() && !show(t)) {
			refused = t;   // said once
		}
		clockRate();
	}

	/** This client runs while the take plays (its particles, chest lids ...) and stands still otherwise. */
	private static void clockRate() {
		if (shown != null) {
			var m = shownLevel.tickRateManager();
			m.setFrozen(!Timeline.playing);
			m.setTickRate((float) (20.0 * Timeline.rate()));
		}
	}

	/** Once a frame, after the playhead moved and before the entities are drawn. */
	public static void frame() {
		testFrames++;
		long now = System.nanoTime();
		testLongest = Math.max(testLongest, now - testLast);
		testLast = now;
		if (shown == null || Minecraft.getInstance().level != shownLevel) {
			return;
		}
		clockRate();
		double t = Mth.clamp(Timeline.head * 20.0, 0.0, shown.ticks - 1.0);
		int n = Math.min((int) t, shown.ticks - 2);
		part = (float) (t - n);
		if (n == tick) {
			return;
		}
		if (Timeline.playing && tick >= 0 && n > tick && n - tick <= 40) {
			while (tick < n) {
				tick++;
				step(tick, n - tick < 3);   // at high speed only the last steps run the stand-ins' own ticks
			}
		} else {
			jump(n);
		}
	}

	private static void jump(int n) {
		Minecraft.getInstance().particleEngine.clearParticles();   // smoke and sparks of another moment
		List<Ev> ev = shown.events;
		// an event at tick k happened between samples k - 1 and k: done once k is the newer of the two shown
		while (evAt < ev.size() && ev.get(evAt).tick <= n + 1) {
			Ev e = ev.get(evAt++);
			if (e.type == BLOCK) {
				put(e.pos, (BlockState) e.b, null);
			}
		}
		while (evAt > 0 && ev.get(evAt - 1).tick > n + 1) {
			Ev e = ev.get(--evAt);
			if (e.type == BLOCK) {
				put(e.pos, (BlockState) e.a, e.nbt);
			} else if (e.type == CRACK) {
				shownLevel.destroyBlockProgress(-1000 - e.i, e.pos, -1);
			}
		}
		tick = n;
		for (Track t : shown.tracks) {
			if (!t.alive(n)) {
				drop(t);
			} else if (t.ghost == null || t.ghost.isRemoved()) {
				make(t, n - t.first);
			} else {
				changes(t, -1, n - t.first);
				pose(t, n - t.first);
			}
		}
		rides(n);
	}

	private static void step(int n, boolean tickThem) {
		for (Track t : shown.tracks) {
			if (!t.alive(n)) {
				drop(t);
				continue;
			}
			int i = n - t.first;
			if (t.ghost == null || t.ghost.isRemoved()) {
				make(t, i);
				continue;
			}
			changes(t, t.at, i);
			pose(t, i);
			if (tickThem) {
				quiet = true;
				try {
					t.ghost.tick();
				} catch (RuntimeException ex) {
					Photomode.LOGGER.warn("[Photomode] take: {} could not tick: {}", t.name, ex.toString());
				} finally {
					quiet = false;
				}
				pose(t, i);
			}
		}
		rides(n);
		List<Ev> ev = shown.events;
		while (evAt < ev.size() && ev.get(evAt).tick <= n + 1) {
			run(ev.get(evAt++));
		}
	}

	private static void run(Ev e) {
		ClientLevel l = shownLevel;
		try {
			switch (e.type) {
				case BLOCK -> put(e.pos, (BlockState) e.b, null);
				case BLOCK_EVENT -> l.blockEvent(e.pos, (Block) e.a, e.i, e.j);
				case PARTICLE -> ((LevelParticleInvoker) l).photomode$addParticle((ParticleOptions) e.a, (e.i & 1) != 0,
						(e.i & 2) != 0, e.d[0], e.d[1], e.d[2], e.d[3], e.d[4], e.d[5]);
				case SOUND -> {
					// far from normal speed the sounds would pile up or drag: left out (this mod's choice)
					if (Timeline.rate() >= 0.45 && Timeline.rate() <= 2.05) {
						l.playLocalSound(e.d[0], e.d[1], e.d[2], (SoundEvent) e.a, (SoundSource) e.b, (float) e.d[3], (float) e.d[4], false);
					}
				}
				case DESTROY -> l.addDestroyBlockEffect(e.pos, (BlockState) e.a);
				case BREAKING -> l.addBreakingBlockEffect(e.pos, Direction.from3DDataValue(e.i));
				case CRACK -> l.destroyBlockProgress(-1000 - e.i, e.pos, e.j);
				case FLASH -> l.setSkyFlashTime(e.i);
				case EMITTER -> {
					Entity g = shown.tracks.get(e.i).ghost;
					if (g != null) {
						var engine = Minecraft.getInstance().particleEngine;
						if (e.j == 35) {
							engine.createTrackingEmitter(g, ParticleTypes.TOTEM_OF_UNDYING, 30);
						} else {
							engine.createTrackingEmitter(g, e.j == 5 ? ParticleTypes.ENCHANTED_HIT : ParticleTypes.CRIT);
						}
					}
				}
				case ENTITY_EVENT -> {
					Entity g = shown.tracks.get(e.i).ghost;
					if (g != null && e.j != 21 && e.j != 63) {   // those two only start a sound that follows the live one
						quiet = true;
						try {
							g.handleEntityEvent((byte) e.j);
						} finally {
							quiet = false;
						}
					}
				}
				default -> {
				}
			}
		} catch (RuntimeException ex) {
			Photomode.LOGGER.warn("[Photomode] take: event {} left out: {}", e.type, ex.toString());
		}
	}

	private static void drop(Track t) {
		if (t.ghost != null) {
			t.ghost.ejectPassengers();
			t.ghost.stopRiding();
			if (shownLevel != null && shownLevel.getEntity(t.ghost.getId()) == t.ghost) {
				shownLevel.removeEntity(t.ghost.getId(), Entity.RemovalReason.DISCARDED);
			}
		}
		t.ghost = null;
		t.at = -1;
		t.remade = 0;
	}

	/** A recorded player with their own skin. */
	private static final class TakePlayer extends RemotePlayer {
		private final Track track;

		TakePlayer(ClientLevel level, Track t) {
			super(level, t.profile);
			track = t;
		}

		@Override
		public PlayerSkin getSkin() {
			Minecraft mc = Minecraft.getInstance();
			if (track == null) {
				return super.getSkin();
			}
			if (mc.player != null && mc.player.getUUID().equals(track.profile.id())) {
				return mc.player.getSkin();
			}
			if (track.skin == null) {
				var info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(track.profile.id());
				track.skin = info != null ? info::getSkin : mc.getSkinManager().createLookup(track.profile, false);
			}
			return track.skin.get();
		}

		@Override
		public boolean isModelPartShown(PlayerModelPart part) {
			var p = Minecraft.getInstance().player;
			return track != null && track.self && p != null ? p.isModelPartShown(part) : super.isModelPartShown(part);
		}
	}

	/** Your own recorded character: no name over it, as in the live game. */
	public static boolean nameless(Entity e) {
		return e instanceof TakePlayer p && p.track != null && p.track.self;
	}

	private static void make(Track t, int i) {
		if (t.bad) {
			return;
		}
		if (t.ghost != null && ++t.remade > 5) {
			t.bad = true;   // it keeps removing itself (its own tick): left out
			return;
		}
		quiet = true;
		try {
			Entity g = t.profile != null ? new TakePlayer(shownLevel, t) : t.type.create(shownLevel, EntitySpawnReason.LOAD);
			if (g == null || g instanceof FishingHook) {   // a fishing line needs its player's own state: left out
				t.bad = true;
				return;
			}
			g.recreateFromPacket(new ClientboundAddEntityPacket(nextId, UUID.randomUUID(), shown.ox + t.v(i, X), shown.oy + t.v(i, Y),
					shown.oz + t.v(i, Z), t.v(i, XROT), t.v(i, YROT), t.type, t.data, Vec3.ZERO, t.v(i, HEAD)));
			nextId += 16;   // an ender dragon's parts take the ids after its own
			g.noPhysics = true;
			if (g instanceof LivingEntity le && t.scale != 1.0f && le.getAttribute(Attributes.SCALE) != null) {
				le.getAttribute(Attributes.SCALE).setBaseValue(t.scale);
			}
			t.ghost = g;
			changes(t, -1, i);
			pose(t, i);
			shownLevel.addEntity(g);
		} catch (RuntimeException ex) {
			Photomode.LOGGER.warn("[Photomode] take: {} left out", t.name, ex);
			t.ghost = null;
			t.bad = true;
		} finally {
			quiet = false;
		}
	}

	/** Gear and synced state that changed after the pair at {@code from} (-1 = all), up to sample i + 1. */
	private static void changes(Track t, int from, int i) {
		int lo = 0;
		if (from >= 0) {
			int hi = t.changes.size();
			while (lo < hi) {
				int mid = (lo + hi) >>> 1;
				if (t.changes.get(mid).tick() <= from + 1) {
					lo = mid + 1;
				} else {
					hi = mid;
				}
			}
		}
		Map<Integer, SynchedEntityData.DataValue<?>> data = null;
		Map<Integer, ItemStack> gear = null;
		for (; lo < t.changes.size() && t.changes.get(lo).tick() <= i + 1; lo++) {
			Change c = t.changes.get(lo);
			if (c.data() != null) {
				data = data == null ? new LinkedHashMap<>() : data;
				data.put(c.data().id(), c.data());
			} else {
				gear = gear == null ? new LinkedHashMap<>() : gear;
				gear.put(c.slot(), c.item());
			}
		}
		if (data == null && gear == null) {
			return;
		}
		boolean was = quiet;
		quiet = true;
		try {
			if (t.ghost instanceof LivingEntity le) {
				if (from < 0) {   // jumped: what was put on later comes off
					for (EquipmentSlot slot : EquipmentSlot.values()) {
						if (gear == null || !gear.containsKey(slot.ordinal())) {
							le.setItemSlot(slot, ItemStack.EMPTY);
						}
					}
				}
				if (gear != null) {
					gear.forEach((slot, item) -> le.setItemSlot(EquipmentSlot.values()[slot], item));
				}
			}
			if (data != null) {
				t.ghost.getEntityData().assignValues(new ArrayList<>(data.values()));
			}
		} finally {
			quiet = was;
		}
	}

	/** Old = sample i, new = sample i + 1. */
	private static void pose(Track t, int i) {
		Entity g = t.ghost;
		int j = i + 1;
		t.at = i;
		g.tickCount = t.tickCount + j;
		g.setPos(shown.ox + t.v(i, X), shown.oy + t.v(i, Y), shown.oz + t.v(i, Z));
		g.setYRot(t.v(i, YROT));
		g.setXRot(t.v(i, XROT));
		g.setOldPosAndRot();
		g.setPos(shown.ox + t.v(j, X), shown.oy + t.v(j, Y), shown.oz + t.v(j, Z));
		g.setYRot(near(t.v(j, YROT), t.v(i, YROT)));
		g.setXRot(t.v(j, XROT));
		g.setDeltaMovement(t.v(j, DX), t.v(j, DY), t.v(j, DZ));
		int flags = (int) t.v(j, FLAGS);
		g.setOnGround((flags & GROUND) != 0);
		if (g instanceof LivingEntity le) {
			le.yBodyRotO = t.v(i, BODY);
			le.yBodyRot = near(t.v(j, BODY), le.yBodyRotO);
			le.yHeadRotO = t.v(i, HEAD);
			le.yHeadRot = near(t.v(j, HEAD), le.yHeadRotO);
			WalkAnimationAccessor w = (WalkAnimationAccessor) le.walkAnimation;
			w.photomode$setPositionScale(t.walkScale);
			w.photomode$setSpeedOld(t.v(i, WALKV));
			w.photomode$setSpeed(t.v(j, WALKV));
			w.photomode$setPosition(t.v(j, WALK));
			le.oAttackAnim = t.v(i, SWING);
			le.attackAnim = t.v(j, SWING);
			le.swinging = (flags & SWINGING) != 0;
			le.swingingArm = (flags & OFFHAND) != 0 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
			le.hurtTime = (int) t.v(j, HURT);
			le.deathTime = (int) t.v(j, DEATH);
		}
	}

	/** The same angle, within half a turn of {@code to}. */
	private static float near(float a, float to) {
		return a - Math.round((a - to) / 360.0f) * 360.0f;
	}

	private static void rides(int n) {
		for (Track t : shown.tracks) {
			if (t.ghost == null || t.rides.isEmpty()) {
				continue;
			}
			int ride = -1;
			for (int[] r : t.rides) {
				if (r[0] <= n - t.first + 1) {
					ride = r[1];
				}
			}
			Entity v = ride < 0 ? null : shown.tracks.get(ride).ghost;
			if (t.ghost.getVehicle() != v) {
				quiet = true;
				try {
					t.ghost.stopRiding();
					if (v != null) {
						t.ghost.startRiding(v, true, false);
					}
				} finally {
					quiet = false;
				}
				pose(t, n - t.first);
			}
		}
	}

	// ------------------------------------------------------------------ for focus and the clock

	/** Where a recorded character's eyes are at the playhead, or null when it is not there then. */
	static double[] eyes(Track t) {
		Take k = shown;
		if (k == null || t.index >= k.tracks.size() || k.tracks.get(t.index) != t) {
			return null;
		}
		double at = Mth.clamp(Timeline.head * 20.0, 0.0, k.ticks - 1.0) - t.first;
		if (at < 0 || at > t.count - 1) {
			return null;
		}
		int i = Math.min((int) at, t.count - 1), j = Math.min(i + 1, t.count - 1);
		double f = at - i;
		float h = t.ghost != null ? t.ghost.getEyeHeight() : t.eye;
		return new double[] {k.ox + Mth.lerp(f, t.v(i, X), t.v(j, X)), k.oy + Mth.lerp(f, t.v(i, Y), t.v(j, Y)) + h,
				k.oz + Mth.lerp(f, t.v(i, Z), t.v(j, Z))};
	}

	/** The recorded characters there at the playhead. */
	static List<Track> living() {
		List<Track> l = new ArrayList<>();
		if (shown != null) {
			for (Track t : shown.tracks) {
				if (t.living && eyes(t) != null) {
					l.add(t);
				}
			}
		}
		return l;
	}

	/** Your own recorded character at the playhead. */
	static Track self() {
		for (Track t : living()) {
			if (t.self) {
				return t;
			}
		}
		return null;
	}

	static Track of(Entity ghost) {
		if (shown != null) {
			for (Track t : shown.tracks) {
				if (t.ghost == ghost) {
					return t;
				}
			}
		}
		return null;
	}

	static Track byIndex(int i) {
		Take k = Timeline.take();
		return k != null && i >= 0 && i < k.tracks.size() ? k.tracks.get(i) : null;
	}

	/** The world's clock at the playhead of the take shown, or -1. */
	static long clockTicks() {
		return shown == null || tick < 0 ? -1L : shown.clock[Math.min(tick, shown.ticks - 1)];
	}

	// ------------------------------------------------------------------ on the game's own screen

	/** "REC 0:12" while recording, and what became of the take (outside photo mode). */
	public static void drawHud(GuiGraphicsExtractor gr) {
		boolean say = note != null && System.currentTimeMillis() < noteUntil && !FilterSession.isActive();
		if (rec == null && !say || Photomode.cleanView() || PhotoCapture.wantsBigFrame()) {
			return;
		}
		gr.nextStratum();
		Ui.begin(gr);
		try {
			int s = (int) recordedSeconds();
			String t = rec != null ? String.format(Locale.ROOT, "REC %d:%02d   %s to stop", s / 60, s % 60, Photomode.keyName("record")) : note;
			float w = Ui.textW(t) + (rec != null ? 24 : 12);
			float x = (Ui.w() - w) / 2.0f, y = 8;
			Ui.fill(gr, x, y, x + w, y + 18, 0x90000000);
			if (rec != null) {
				Ui.disc(gr, x + 10, y + 9, 3.5f, 0xFFF25C5C);
			}
			Ui.text(gr, t, x + (rec != null ? 18 : 6), y + 3, 0xFFFFFFFF, false);
		} finally {
			Ui.end(gr);
		}
	}

	// ------------------------------------------------------------------ test hooks

	/** Reads the chosen take's file again and puts that one in its place. */
	public static String testReload() {
		Take was = Timeline.take();
		TakeFile.keep(null);
		Take t = was == null ? null : TakeFile.load(was.name);
		if (t == null) {
			return "not read";
		}
		Timeline.useTake(t);
		int changes = 0, before = 0;
		for (Track k : t.tracks) {
			changes += k.changes.size();
		}
		for (Track k : was.tracks) {
			before += k.changes.size();
		}
		return describe() + ", " + changes + " of " + before + " changes, " + new File(TakeFile.folder(), was.name + TakeFile.EXT).length() + " bytes";
	}

	public static int testFrames;
	public static long testLongest, testLast;

	public static String describe() {
		Take t = shown != null ? shown : Timeline.take();
		if (t == null) {
			return "no take";
		}
		int ghosts = 0, rows = 0;
		int[] n = new int[10];
		for (Track k : t.tracks) {
			ghosts += k.ghost != null && !k.ghost.isRemoved() ? 1 : 0;
			rows += k.rows;
		}
		for (Ev e : t.events) {
			n[e.type]++;
		}
		return String.format(Locale.ROOT, "%d ticks, %d tracks, %d rows, %d stand-ins now, events %s (blocks, block events, particles,"
				+ " sounds, broken, breaking, entity events, emitters, cracks, flashes), %s at tick %d", t.ticks, t.tracks.size(), rows,
				ghosts, Arrays.toString(n), shown != null ? "shown" : "not shown", tick);
	}

	/** The first stand-in of a kind ("zombie", "player"): {x, y, z} as drawn now, or null. */
	public static double[] testGhost(String path) {
		if (shown != null) {
			for (Track t : shown.tracks) {
				if (t.ghost != null && EntityType.getKey(t.type).getPath().equals(path)) {
					Vec3 p = t.ghost.getPosition(part);
					return new double[] {p.x, p.y, p.z};
				}
			}
		}
		return null;
	}
}
