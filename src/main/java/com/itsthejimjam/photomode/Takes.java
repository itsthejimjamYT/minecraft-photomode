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
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
//? if >=1.21.9 {
import net.minecraft.world.entity.player.PlayerSkin;
//?} else
/*import net.minecraft.client.resources.PlayerSkin;*/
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
	/** No time limit (James 2026-12-16). Only when takes fill this share of the memory the game may use is the recording
	 *  saved and ended, before the game would run out and lose it (the share is this mod's choice). */
	private static final double MEMORY_SHARE = 0.45;
	/** A long recording is saved as it goes, this often (this mod's choice): a crash loses no more than that. */
	private static final int AUTOSAVE_TICKS = 5 * 60 * 20;
	/** Usual sizes in memory (ESTIMATE). */
	private static final long EVENT_BYTES = 170, CHANGE_BYTES = 90, TRACK_BYTES = 400;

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
		/** {sample, index of the track ridden or -1}; a lead goes in the same list as {sample, LEAD - the holder's index}. */
		final List<int[]> rides = new ArrayList<>();

		// recording
		Object[] last;
		ItemStack[] gear;
		int seen, ride = -1, lead = LEAD;

		// playing
		Entity ghost;
		int at = -1;       // samples shown: at .. at + 1
		int remade;
		boolean bad;
		Supplier<PlayerSkin> skin;

		float v(int i, int k) {
			return s[row[i] * N + k];
		}

		/** Room kept for growing is given back once nothing is added any more. */
		void trim() {
			if (row.length > count) {
				row = Arrays.copyOf(row, count);
			}
			if (s.length > rows * N) {
				s = Arrays.copyOf(s, rows * N);
			}
		}

		/** As it is now, for saving while the recording goes on: the arrays only ever grow at their end. */
		Track still() {
			Track t = new Track();
			t.type = type;
			t.profile = profile;
			t.self = self;
			t.living = living;
			t.name = name;
			t.index = index;
			t.first = first;
			t.count = count;
			t.data = data;
			t.tickCount = tickCount;
			t.walkScale = walkScale;
			t.scale = scale;
			t.eye = eye;
			t.row = row;
			t.rows = rows;
			t.s = s;
			t.changes.addAll(changes);
			t.rides.addAll(rides);
			return t;
		}

		boolean alive(int tick) {
			return tick >= first && tick + 1 < first + count;
		}

		public String name() {
			return name;
		}
	}

	/** In {@link Track#rides}: no lead; LEAD - 1 - n = held by track n. */
	static final int LEAD = -2;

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

		/** About how much memory it takes. */
		long bytes() {
			long b = clock.length * 8L + events.size() * EVENT_BYTES;
			for (Track t : tracks) {
				b += TRACK_BYTES + t.row.length * 4L + t.s.length * 4L + t.changes.size() * CHANGE_BYTES;
			}
			return b;
		}
	}

	// ------------------------------------------------------------------ recording

	private static Take rec;
	private static ClientLevel recLevel;
	private static RegistryAccess recRegs;
	/** How much of the memory allowed for takes is in use, 1 = full; and what the take already on the timeline has of it. */
	private static double recFull;
	private static long recOther;
	private static volatile boolean saving;
	/** One file at a time, in order; the thread goes away by itself when idle. */
	private static final ThreadPoolExecutor SAVER = new ThreadPoolExecutor(1, 1, 1, TimeUnit.SECONDS, new LinkedBlockingQueue<>(),
			r -> new Thread(r, "photomode take"));
	static {
		SAVER.allowCoreThreadTimeOut(true);
	}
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
			askName = true;   // from the next tick: the key that stopped it must not land in the name
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || Timeline.exporting()) {
			return;
		}
		if (FilterSession.isActive()) {
			if (SettingsPanelScreen.isOpen()) {
				McWorld.setScreen(null);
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
		Take other = Timeline.take();
		TakeFile.keep(other);   // any other take is let go of: room for this one
		recOther = other == null ? 0 : other.bytes();
		recFull = 0;
		recLevel = mc.level;
		recRegs = mc.level.registryAccess();
		rec = t;
	}

	private static boolean askName;

	/** Start of a client tick. */
	static void askName() {
		if (askName) {
			askName = false;
			TakeNames.ask();
		}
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
			k.trim();
		}
		TakeFile.keep(t);
		// the Replay tab opens on the live world, the take is on its menu (James 2026-12-16: several takes in one run)
		Timeline.useTake(null);
		Timeline.head = 0;
		TakeNames.add(t);
		// a long take takes a while to pack: not on the game's own thread
		SAVER.execute(() -> {
			String s;
			try {
				TakeFile.write(t, file(t), regs);
				s = (why != null ? why : "Take saved") + ": " + Timeline.clock(t.seconds());
			} catch (Exception e) {
				Photomode.LOGGER.error("[Photomode] take not saved", e);
				s = "The take could not be saved";
			}
			String said = s;
			Minecraft.getInstance().execute(() -> say(said));
		});
	}

	/** A saved take gets another name, once its file is written. */
	static void rename(String from, String wish) {
		SAVER.execute(() -> {
			String to = wish;
			boolean ok = false;
			try {
				for (int i = 2; new File(TakeFile.folder(), to + TakeFile.EXT).exists(); i++) {
					to = wish + " (" + i + ")";
				}
				java.nio.file.Files.move(new File(TakeFile.folder(), from + TakeFile.EXT).toPath(),
						new File(TakeFile.folder(), to + TakeFile.EXT).toPath());
				ok = true;
			} catch (Exception e) {
				Photomode.LOGGER.error("[Photomode] take not renamed", e);
			}
			String name = to;
			boolean done = ok;
			Minecraft.getInstance().execute(() -> {
				if (done) {
					TakeFile.renamed(from, name);
					say("Take named \"" + name + "\"");
				} else {
					Toast.error("The take could not be named");
				}
			});
		});
	}

	private static File file(Take t) {
		return new File(TakeFile.folder(), t.name + TakeFile.EXT);
	}

	/** What there is so far goes to the take's file, while the recording goes on. */
	private static void autosave() {
		if (saving) {
			return;   // the last one is still being written
		}
		Take t = new Take();
		t.name = rec.name;
		t.world = rec.world;
		t.ox = rec.ox;
		t.oy = rec.oy;
		t.oz = rec.oz;
		t.ticks = rec.ticks;
		t.clock = rec.clock;
		for (Track k : rec.tracks) {
			t.tracks.add(k.seen == rec.ticks - 1 ? k.still() : k);   // one that is gone does not change any more
		}
		t.events.addAll(rec.events);
		RegistryAccess regs = recRegs;
		saving = true;
		SAVER.execute(() -> {
			try {
				TakeFile.write(t, file(t), regs);
				testAutosaves++;
			} catch (Exception e) {
				Photomode.LOGGER.error("[Photomode] take not saved on the way", e);
			} finally {
				saving = false;
			}
		});
	}

	/** The game closes: a running recording is saved, and what is being written gets done. */
	public static void finish() {
		if (rec != null) {
			stopRecording(null);
		}
		SAVER.shutdown();
		try {
			SAVER.awaitTermination(10, TimeUnit.MINUTES);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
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
			t.name = McWorld.name(p.getGameProfile());
		}
		if (e instanceof LivingEntity le) {
			t.living = true;
			t.walkScale = McWorld.walkScale(le);
			t.scale = McWorld.scale(le);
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
			stopRecording("The world changed, take saved");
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
		recOf.values().removeIf(t -> {   // gone (or out of sight: it starts anew if it comes back)
			if (t.seen == tick) {
				return false;
			}
			t.last = null;
			t.gear = null;
			t.trim();
			return true;
		});
		for (Map.Entry<Entity, Track> en : recOf.entrySet()) {
			Entity v = en.getKey().getVehicle();
			Track t = en.getValue(), vt = v == null ? null : recOf.get(v);
			int ride = vt == null ? -1 : vt.index;
			if (ride != t.ride) {
				t.ride = ride;
				t.rides.add(new int[] {t.count - 1, ride});
			}
			if (McWorld.leashable(en.getKey())) {   // the game sends leads apart from everything else
				Entity h = McWorld.leashHolder(en.getKey());
				Track ht = h == null ? null : recOf.get(h);
				int lead = ht == null ? LEAD : LEAD - 1 - ht.index;
				if (lead != t.lead) {
					t.lead = lead;
					t.rides.add(new int[] {t.count - 1, lead});
				}
			}
		}
		if (tick >= rec.clock.length) {
			rec.clock = Arrays.copyOf(rec.clock, rec.clock.length + rec.clock.length / 2);
		}
		rec.clock[tick] = Mc.dayTime(mc.level);
		rec.ticks++;
		if (rec.ticks % 100 == 0) {
			recFull = (recOther + rec.bytes()) / (Runtime.getRuntime().maxMemory() * MEMORY_SHARE);
			if (recFull >= 1.0) {
				stopRecording("The game's memory is full, take saved");
				return;
			}
		}
		if (rec.ticks % testAutosaveTicks == 0) {
			autosave();
		}
	}

	private static void sample(Track t, Entity e) {
		int i = t.count++;
		if (t.count > t.row.length) {
			t.row = Arrays.copyOf(t.row, t.row.length + t.row.length / 2);
		}
		if ((t.rows + 1) * N > t.s.length) {
			t.s = Arrays.copyOf(t.s, t.s.length + t.s.length / 2);
		}
		float[] s = t.s;
		int o = t.rows * N;
		net.minecraft.core.BlockPos hung = McWorld.attachedTo(e);
		if (hung != null) {   // placed by its block, not by its middle
			s[o + X] = (float) (hung.getX() - rec.ox);
			s[o + Y] = (float) (hung.getY() - rec.oy);
			s[o + Z] = (float) (hung.getZ() - rec.oz);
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
		int flags = McWorld.onGround(e) ? GROUND : 0;
		if (e instanceof LivingEntity le) {
			s[o + BODY] = le.yBodyRot;
			s[o + HEAD] = le.yHeadRot;
			WalkAnimationAccessor w = McWorld.walk(le);
			s[o + WALK] = w.photomode$position();
			s[o + WALKV] = w.photomode$speed();
			s[o + SWING] = Swings.at(le);
			s[o + HURT] = le.hurtTime;
			s[o + DEATH] = le.deathTime;
			flags |= (Swings.on(le) ? SWINGING : 0) | (Swings.offHand(le) ? OFFHAND : 0);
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
		SynchedEntityData.DataItem<?>[] items = syncedItems(e.getEntityData());
		if (t.last == null) {
			t.last = new Object[items.length];
		}
		for (int k = 0; k < items.length; k++) {
			if (i == 0 || !same(items[k].getValue(), t.last[k])) {
				SynchedEntityData.DataValue<?> dv = McWorld.dataValue(items[k]);   // a copy of its own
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
	/** The tracks there at the moment shown, and the first one that begins later (tracks lie in order of their start):
	 *  an hour holds thousands, and going through them all for every tick would be slow. */
	private static final List<Track> there = new ArrayList<>();
	private static int later;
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
		if (!SaveStates.isHere(t.world)) {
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
		there.clear();
		later = 0;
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
		there.clear();
		if (mc.level == shownLevel) {
			liveBlocks.forEach((p, s) -> put(p, (BlockState) s[0], (CompoundTag) s[1]));
			for (Ev e : shown.events) {
				if (e.type == CRACK) {
					shownLevel.destroyBlockProgress(-1000 - e.i, e.pos, -1);
				}
			}
			// SLOW MOTION may have been changed while the take was shown: the single-player server knows the speed
			var server = mc.getSingleplayerServer();
			shownLevel.tickRateManager().setTickRate(server == null ? clientRate : server.tickRateManager().tickrate());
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
		if (shown != null && (mc.level != shownLevel || !FilterSession.isActive() && !testKeep)) {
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
		double t = Mc.clamp(Timeline.head * 20.0, 0.0, shown.ticks - 1.0);
		int n = Math.min((int) t, shown.ticks - 2);
		part = (float) (t - n);
		if (n == tick) {
			settle();
			return;
		}
		if (Timeline.playing && tick >= 0 && n > tick && n - tick <= 40) {
			settle();
			while (tick < n) {
				tick++;
				step(tick, n - tick < 3);   // at high speed only the last steps run the stand-ins' own ticks
			}
		} else {
			jump(n);
		}
	}

	/** A stand-in's own tick, for what the game never sends; place and pose stay the take's. */
	private static void live(Track t, int i) {
		quiet = true;
		try {
			if (t.ghost instanceof Player) {   // a player's cape follows from where they were before they moved
				t.ghost.setPos(shown.ox + t.v(i, X), shown.oy + t.v(i, Y), shown.oz + t.v(i, Z));
			}
			t.ghost.tick();
		} catch (RuntimeException ex) {
			Photomode.LOGGER.warn("[Photomode] take: {} could not tick: {}", t.name, ex.toString());
		} finally {
			quiet = false;
		}
		pose(t, i);
	}

	/** The playhead jumped: what the stand-ins work out by themselves (wings, tentacles, capes) starts from nothing. */
	private static boolean rough;

	/** Once the playhead rests or plays on after a jump: the stand-ins live through the second before it, unseen. */
	private static void settle() {
		if (!rough) {
			return;
		}
		rough = false;
		int n = tick, from = Math.max(0, n - Math.min(20, 8000 / Math.max(1, there.size())));   // (this mod's choice)
		for (Track t : there) {
			if (t.ghost != null && !t.ghost.isRemoved() && n > t.first) {
				int i = Math.max(0, from - t.first);
				changes(t, -1, i);
				pose(t, i);
			}
		}
		int e = evAt;
		while (e > 0 && shown.events.get(e - 1).tick > from + 1) {
			e--;
		}
		for (int k = from + 1; k <= n; k++) {
			for (Track t : there) {
				if (t.ghost == null || t.ghost.isRemoved() || k <= t.first) {
					continue;
				}
				changes(t, t.at, k - t.first);
				pose(t, k - t.first);
				live(t, k - t.first);
			}
			for (; e < evAt && shown.events.get(e).tick <= k + 1; e++) {
				if (shown.events.get(e).type == ENTITY_EVENT) {
					run(shown.events.get(e));
				}
			}
		}
		for (Track t : there) {
			if (t.ghost != null && t.ghost.isRemoved()) {
				t.remade = 0;
				make(t, n - t.first);
			}
		}
		rides(n);
	}

	private static void jump(int n) {
		rough = true;
		McWorld.clearParticles();   // smoke and sparks of another moment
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
		boolean on = tick >= 0 && n >= tick;
		tick = n;
		for (Track t : there) {
			if (!t.alive(n)) {
				drop(t);
			}
		}
		there.clear();
		for (later = 0; later < shown.tracks.size() && shown.tracks.get(later).first <= n; later++) {
			Track t = shown.tracks.get(later);
			if (!t.alive(n)) {
				continue;
			}
			there.add(t);
			if (t.ghost == null || t.ghost.isRemoved()) {
				make(t, n - t.first);
			} else {
				changes(t, on ? t.at : -1, n - t.first);   // forward: only what is new since
				pose(t, n - t.first);
			}
		}
		rides(n);
	}

	private static void step(int n, boolean tickThem) {
		for (; later < shown.tracks.size() && shown.tracks.get(later).first <= n; later++) {
			there.add(shown.tracks.get(later));
		}
		there.removeIf(t -> {
			if (t.alive(n)) {
				return false;
			}
			drop(t);
			return true;
		});
		for (Track t : there) {
			int i = n - t.first;
			if (t.ghost == null || t.ghost.isRemoved()) {
				make(t, i);
				continue;
			}
			changes(t, t.at, i);
			pose(t, i);
			if (tickThem) {
				live(t, i);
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
				case PARTICLE -> McWorld.addParticle(l, (ParticleOptions) e.a, (e.i & 1) != 0,
						(e.i & 2) != 0, e.d[0], e.d[1], e.d[2], e.d[3], e.d[4], e.d[5]);
				case SOUND -> {
					// far from normal speed the sounds would pile up or drag: left out (this mod's choice)
					if (Timeline.rate() >= 0.45 && Timeline.rate() <= 2.05) {
						l.playLocalSound(e.d[0], e.d[1], e.d[2], (SoundEvent) e.a, (SoundSource) e.b, (float) e.d[3], (float) e.d[4], false);
					}
				}
				case DESTROY -> l.addDestroyBlockEffect(e.pos, (BlockState) e.a);
				case BREAKING -> McWorld.breakingEffect(l, e.pos, Direction.from3DDataValue(e.i));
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
			//? if >=1.19 && <1.19.3 {
			/*super(level, t.profile, null);
			*///?} else
			super(level, t.profile);
			track = t;
		}

		//? if >=1.20.2 {
		@Override
		public PlayerSkin getSkin() {
		//?} else {
		/*@Override
		public net.minecraft.resources.ResourceLocation getSkinTextureLocation() {
			return getSkin().texture();
		}

		@Override
		public String getModelName() {
			return getSkin().model();
		}

		public PlayerSkin getSkin() {
		*///?}
			Minecraft mc = Minecraft.getInstance();
			if (track == null) {
				return super.getSkin();
			}
			if (mc.player != null && mc.player.getUUID().equals(McWorld.id(track.profile))) {
				return McWorld.skin(mc.player);
			}
			if (track.skin == null) {
				var info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(McWorld.id(track.profile));
				track.skin = info != null ? McWorld.skin(info) : McWorld.skinLookup(track.profile);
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
			Entity g = t.profile != null ? new TakePlayer(shownLevel, t) : McWorld.create(t.type, shownLevel, true);
			if (g == null || g instanceof FishingHook) {   // a fishing line needs its player's own state: left out
				t.bad = true;
				return;
			}
			//? if >=1.19 {
			g.recreateFromPacket(new ClientboundAddEntityPacket(nextId, UUID.randomUUID(), shown.ox + t.v(i, X), shown.oy + t.v(i, Y),
					shown.oz + t.v(i, Z), t.v(i, XROT), t.v(i, YROT), t.type, t.data, Vec3.ZERO, t.v(i, HEAD)));
			//?} else {
			/*// before 1.19 the packet has no head turn: set as its own packet would
			g.recreateFromPacket(new ClientboundAddEntityPacket(nextId, UUID.randomUUID(), shown.ox + t.v(i, X), shown.oy + t.v(i, Y),
					shown.oz + t.v(i, Z), t.v(i, XROT), t.v(i, YROT), t.type, t.data, Vec3.ZERO));
			g.setYHeadRot(t.v(i, HEAD));
			*///?}
			do {   // an ender dragon's parts take the ids after its own; round again in a long session
				nextId = nextId + 32 >= ID_TO ? ID_FROM : nextId + 16;
			} while (shownLevel.getEntity(nextId) != null);
			g.noPhysics = true;
			if (g instanceof LivingEntity le && t.scale != 1.0f) {
				McWorld.setScale(le, t.scale);
			}
			t.ghost = g;
			changes(t, -1, i);
			//? if <1.20
			/*g.refreshDimensions();   /^ before 1.20 a slime's size is only applied when told (1.20.1 Slime(): fixupDimensions) ^/*/
			pose(t, i);
			McWorld.addEntity(shownLevel, g);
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
				// only what differs: being told is itself something to a few kinds (a camel starts its dash pause)
				var items = syncedItems(t.ghost.getEntityData());
				data.values().removeIf(d -> d.id() < items.length && same(items[d.id()].getValue(), d.value()));
				if (!data.isEmpty()) {
					McWorld.assignData(t.ghost.getEntityData(), new ArrayList<>(data.values()));
				}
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
			WalkAnimationAccessor w = McWorld.walk(le);
			McWorld.setWalkScale(le, t.walkScale);
			w.photomode$setSpeedOld(t.v(i, WALKV));
			w.photomode$setSpeed(t.v(j, WALKV));
			w.photomode$setPosition(t.v(j, WALK));
			Swings.set(le, t.v(i, SWING), t.v(j, SWING), (flags & SWINGING) != 0, (flags & OFFHAND) != 0);
			le.hurtTime = (int) t.v(j, HURT);
			le.deathTime = (int) t.v(j, DEATH);
		}
	}

	/** The same angle, within half a turn of {@code to}. */
	private static float near(float a, float to) {
		return a - Math.round((a - to) / 360.0f) * 360.0f;
	}

	private static void rides(int n) {
		for (Track t : there) {
			if (t.ghost == null || t.rides.isEmpty()) {
				continue;
			}
			int ride = -1, lead = LEAD;
			for (int[] r : t.rides) {
				if (r[0] <= n - t.first + 1) {
					if (r[1] <= LEAD) {
						lead = r[1];
					} else {
						ride = r[1];
					}
				}
			}
			if (McWorld.leashable(t.ghost)) {
				Entity h = lead == LEAD ? null : shown.tracks.get(LEAD - 1 - lead).ghost;
				if (McWorld.leashHolder(t.ghost) != h) {
					McWorld.setLeash(t.ghost, h);
				}
			}
			Entity v = ride < 0 ? null : shown.tracks.get(ride).ghost;
			if (t.ghost.getVehicle() != v) {
				quiet = true;
				try {
					t.ghost.stopRiding();
					if (v != null) {
						McWorld.ride(t.ghost, v);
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
		double at = Mc.clamp(Timeline.head * 20.0, 0.0, k.ticks - 1.0) - t.first;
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

	/** The players of the take shown who are there at the playhead, yourself left out. */
	static Map<java.util.UUID, Player> playersShown() {
		Map<java.util.UUID, Player> m = new LinkedHashMap<>();
		if (shown != null) {
			for (Track t : there) {
				if (t.profile != null && !t.self && t.ghost instanceof Player p) {
					m.put(McWorld.id(t.profile), p);
				}
			}
		}
		return m;
	}

	/** Who a player in the picture is: a stand-in has an id of its own. */
	static java.util.UUID recordedId(Entity e) {
		return e instanceof TakePlayer p && p.track != null ? McWorld.id(p.track.profile) : e.getUUID();
	}

	static Track of(Entity ghost) {
		if (shown != null) {
			for (Track t : there) {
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

	/** Every synced value of an entity, by id. */
	static SynchedEntityData.DataItem<?>[] syncedItems(SynchedEntityData data) {
		//? if >=1.20.5 {
		return ((SyncedDataAccessor) data).photomode$items();
		//?} else {
		/*var map = ((SyncedDataAccessor) data).photomode$itemMap();
		int n = 0;
		for (int id : map.keySet()) {
			n = Math.max(n, id + 1);
		}
		SynchedEntityData.DataItem<?>[] items = new SynchedEntityData.DataItem<?>[n];
		map.forEach((id, item) -> items[id] = item);
		return items;
		*///?}
	}

	// ------------------------------------------------------------------ on the game's own screen

	/** "REC 0:12" while recording, and what became of the take (outside photo mode). */
	public static void drawHud(GuiGraphicsExtractor gr) {
		boolean say = note != null && System.currentTimeMillis() < noteUntil && !FilterSession.isActive();
		if (rec == null && !say || Photomode.cleanView() || PhotoCapture.wantsBigFrame()) {
			return;
		}
		//? if >=1.21.6
		gr.nextStratum();
		Ui.begin(gr);
		try {
			int s = (int) recordedSeconds();
			String at = s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
					: String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
			String full = recFull >= 0.7 ? String.format(Locale.ROOT, "   memory %d%%", (int) (recFull * 100)) : "";
			String t = rec != null ? "REC " + at + "   " + Photomode.keyName("record") + " to stop" + full : note;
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

	/** Test: a take stays up outside photo mode, and a camera for both the live game and the take {x, y, z, yaw, pitch}:
	 *  the same picture twice, without the lens and the look in between. */
	public static float testTickMillis;   // a long recording in less time
	public static boolean testKeep;
	public static double[] testCam;

	/** Test: the number of the track a live entity is being recorded to, or -1. */
	public static int testTrack(Entity e) {
		Track t = rec == null ? null : recOf.get(e);
		return t == null ? -1 : t.index;
	}

	public static Entity testStandIn(int track) {
		return shown == null ? null : shown.tracks.get(track).ghost;
	}

	public static String testTrackKind(int track) {
		return shown == null || track >= shown.tracks.size() ? null : EntityType.getKey(shown.tracks.get(track).type).getPath();
	}

	/** Test: as if other takes filled the memory. */
	/** Test: the newest take under the timeline, its name not asked. */
	public static void testPickLast() {
		TakeNames.testSkip();
		Timeline.useTake(TakeFile.load(TakeFile.saved().get(0).name()));
	}

	public static void testSkipNames() {
		TakeNames.testSkip();
	}

	public static String testNames() {
		return "naming " + TakeNames.open() + ", on " + (Timeline.take() == null ? "live world" : Timeline.take().name) + ", saved "
				+ TakeFile.saved().stream().map(TakeFile.Saved::name).toList();
	}


	public static void testMemoryFull() {
		recOther = Runtime.getRuntime().maxMemory();
	}

	public static int testAutosaveTicks = AUTOSAVE_TICKS;
	public static volatile int testAutosaves;

	/** Test: the chosen take over and over until it is this long, as a recording of that length would be. */
	public static String testLong(double seconds, RegistryAccess regs) throws Exception {
		Take a = Timeline.take(), t = new Take();
		t.name = "long test";
		t.world = a.world;
		t.ox = a.ox;
		t.oy = a.oy;
		t.oz = a.oz;
		int times = (int) Math.ceil(seconds * 20 / a.ticks);
		t.ticks = times * a.ticks;
		t.clock = new long[t.ticks];
		for (int q = 0; q < times; q++) {
			int from = q * a.ticks, base = t.tracks.size();
			System.arraycopy(a.clock, 0, t.clock, from, a.ticks);
			for (Track k : a.tracks) {
				Track c = k.still();
				c.first = k.first + from;
				c.index = t.tracks.size();
				c.rides.replaceAll(r -> new int[] {r[0], r[1] == -1 || r[1] == LEAD ? r[1] : r[1] < 0 ? r[1] - base : r[1] + base});
				t.tracks.add(c);
			}
			for (Ev e : a.events) {
				Ev c = new Ev();
				c.tick = e.tick + from;
				c.type = e.type;
				c.i = e.type == ENTITY_EVENT || e.type == EMITTER ? e.i + base : e.i;
				c.j = e.j;
				c.pos = e.pos;
				c.a = e.a;
				c.b = e.b;
				c.d = e.d;
				c.nbt = e.nbt;
				t.events.add(c);
			}
		}
		long t0 = System.nanoTime();
		TakeFile.write(t, file(t), regs);
		long t1 = System.nanoTime();
		Take back = TakeFile.read(file(t), regs);
		long t2 = System.nanoTime();
		Timeline.useTake(back);
		return String.format(Locale.ROOT, "%s, %d tracks, %d of %d events, %.0f MB in memory, file %.1f MB, written in %.1f s, read in %.1f s",
				Timeline.clock(back.seconds()), back.tracks.size(), back.events.size(), t.events.size(), back.bytes() / 1e6,
				file(t).length() / 1e6, (t1 - t0) / 1e9, (t2 - t1) / 1e9);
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
