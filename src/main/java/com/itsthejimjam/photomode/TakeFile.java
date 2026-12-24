package com.itsthejimjam.photomode;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import com.itsthejimjam.photomode.Takes.Change;
import com.itsthejimjam.photomode.Takes.Ev;
import com.itsthejimjam.photomode.Takes.Take;
import com.itsthejimjam.photomode.Takes.Track;

import io.netty.buffer.Unpooled;

import net.minecraft.client.Minecraft;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Saved takes: {@code photomode/takes/<name>.pmtake} in the game folder, packed (gzip). Items, synced values and
 * particles are written with the game's own network codecs, block states by name; so a take belongs to the Minecraft
 * version (and the mods) it was recorded with.
 */
final class TakeFile {
	private TakeFile() {
	}

	static final String EXT = ".pmtake";
	private static final int MAGIC = 0x504D5432;   // "PMT2"

	/** The take used last, kept in memory: undo and "Live world" and back don't read the file again. */
	private static Take recent;

	static void keep(Take t) {
		recent = t;
	}

	private static final Map<String, String> NEW_NAMES = new HashMap<>();   // timelines (undo too) know a take by its name

	static void renamed(String from, String to) {
		NEW_NAMES.put(from, to);
		for (Take t : new Take[] {recent, Timeline.take()}) {
			if (t != null && t.name.equals(from)) {
				t.name = to;
			}
		}
	}

	static File folder() {
		return new File(Minecraft.getInstance().gameDirectory, "photomode/takes");
	}

	record Saved(String name, double seconds) {
	}

	private static final Map<String, Object[]> HEADS = new HashMap<>();   // path and time -> {world, ticks}

	/** This world's takes, newest first. */
	static List<Saved> saved() {
		List<Saved> l = new ArrayList<>();
		File[] fs = folder().listFiles((d, n) -> n.endsWith(EXT));
		if (fs == null) {
			return l;
		}
		Arrays.sort(fs, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
		for (File f : fs) {
			Object[] h = HEADS.computeIfAbsent(f.getPath() + f.lastModified(), k -> head(f));
			if (h[0] instanceof String w && SaveStates.isHere(w)) {
				l.add(new Saved(stem(f), Math.max(0, (int) h[1] - 1) / 20.0));
			}
		}
		return l;
	}

	private static String stem(File f) {
		return f.getName().substring(0, f.getName().length() - EXT.length());
	}

	private static Object[] head(File f) {
		try (DataInputStream in = new DataInputStream(new GZIPInputStream(new FileInputStream(f)))) {
			if (in.readInt() == MAGIC) {
				return new Object[] {in.readUTF(), in.readInt()};
			}
		} catch (IOException e) {
			Photomode.LOGGER.warn("[Photomode] take not read: {}", f);
		}
		return new Object[] {"", 0};
	}

	static Take load(String named) {
		String name = new File(folder(), named + EXT).isFile() ? named : NEW_NAMES.getOrDefault(named, named);
		if (recent != null && recent.name.equals(name)) {
			return recent;
		}
		File f = new File(folder(), name + EXT);
		var level = Minecraft.getInstance().level;
		if (!f.isFile() || level == null) {
			return null;
		}
		try {
			recent = read(f, level.registryAccess());
			return recent;
		} catch (Exception e) {
			Photomode.LOGGER.warn("[Photomode] take not read: {}", f, e);
			return null;
		}
	}

	static void delete(String name) {
		boolean gone = new File(folder(), name + EXT).delete();
		if (gone && recent != null && recent.name.equals(name)) {
			recent = null;
		}
		Toast.show(gone ? "Take deleted: " + name : "That take could not be deleted");
	}

	/** The block states of a file, written once each by name (their numbers differ from game to game). */
	private static final class Palette {
		final List<BlockState> list = new ArrayList<>();
		private final Map<BlockState, Integer> ids = new HashMap<>();

		int id(Object s) {
			return ids.computeIfAbsent((BlockState) s, k -> {
				list.add(k);
				return list.size() - 1;
			});
		}
	}

	private static boolean falling(Track k) {
		return k.type == net.minecraft.world.entity.EntityTypes.FALLING_BLOCK;
	}

	static void write(Take t, File file, RegistryAccess regs) throws IOException {
		Palette pal = new Palette();
		for (Track k : t.tracks) {
			if (falling(k)) {
				pal.id(Block.stateById(k.data));
			}
		}
		for (Ev e : t.events) {
			if (e.a instanceof BlockState) {
				pal.id(e.a);
			}
			if (e.b instanceof BlockState) {
				pal.id(e.b);
			}
		}
		Files.createDirectories(file.getParentFile().toPath());
		File part = new File(file.getPath() + ".part");
		RegistryFriendlyByteBuf b = new RegistryFriendlyByteBuf(Unpooled.buffer(1 << 16), regs);
		RegistryFriendlyByteBuf one = new RegistryFriendlyByteBuf(Unpooled.buffer(256), regs);
		try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(new FileOutputStream(part), 1 << 16))) {
			out.writeInt(MAGIC);
			out.writeUTF(t.world);
			out.writeInt(t.ticks);
			b.writeVarInt(pal.list.size());
			for (BlockState s : pal.list) {
				b.writeNbt(NbtUtils.writeBlockState(s));
			}
			b.writeDouble(t.ox);
			b.writeDouble(t.oy);
			b.writeDouble(t.oz);
			for (int i = 0; i < t.ticks; i++) {
				b.writeLong(t.clock[i]);
			}
			b.writeVarInt(t.tracks.size());
			flush(b, out);
			for (Track k : t.tracks) {
				track(b, one, k, pal);
				flush(b, out);
			}
			b.writeVarInt(t.events.size());
			for (Ev e : t.events) {
				// each in a block of its own: one that can't be written or read is skipped, the rest stays
				one.clear();
				int type = e.type;
				try {
					event(one, e, pal);
				} catch (RuntimeException ex) {
					one.clear();
					type = 255;
				}
				b.writeVarInt(e.tick);
				b.writeByte(type);
				block(b, one);
				if (b.readableBytes() > PART) {
					flush(b, out);
				}
			}
			flush(b, out);
		} finally {
			b.release();
			one.release();
		}
		Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
	}

	/** The events lie in parts of about this many bytes: hours of them never have to fit one buffer. */
	private static final int PART = 1 << 20;

	private static void block(RegistryFriendlyByteBuf b, RegistryFriendlyByteBuf one) {
		b.writeVarInt(one.readableBytes());
		b.writeBytes(one, one.readerIndex(), one.readableBytes());
	}

	private static void flush(RegistryFriendlyByteBuf b, DataOutputStream out) throws IOException {
		out.writeInt(b.readableBytes());
		b.readBytes(out, b.readableBytes());
		b.clear();
	}

	private static void track(RegistryFriendlyByteBuf b, RegistryFriendlyByteBuf one, Track k, Palette pal) {
		b.writeIdentifier(EntityType.getKey(k.type));
		b.writeBoolean(k.profile != null);
		if (k.profile != null) {
			ByteBufCodecs.GAME_PROFILE.encode(b, k.profile);
		}
		b.writeBoolean(k.self);
		b.writeBoolean(k.living);
		b.writeUtf(k.name);
		b.writeVarInt(k.first);
		b.writeVarInt(k.count);
		b.writeVarInt(falling(k) ? pal.id(Block.stateById(k.data)) : k.data);
		b.writeVarInt(k.tickCount);
		b.writeFloat(k.walkScale);
		b.writeFloat(k.scale);
		b.writeFloat(k.eye);
		b.writeVarInt(k.rows);
		for (int i = 0; i < k.count; i++) {
			b.writeBoolean(i > 0 && k.row[i] == k.row[i - 1]);
		}
		for (int c = 0; c < Takes.N; c++) {   // value by value: packs far better than sample by sample
			for (int i = 0; i < k.rows; i++) {
				b.writeFloat(k.s[i * Takes.N + c]);
			}
		}
		b.writeVarInt(k.changes.size());
		for (Change c : k.changes) {
			one.clear();
			try {
				if (c.data() != null) {
					c.data().write(one);
				} else {
					ItemStack.OPTIONAL_STREAM_CODEC.encode(one, c.item());
				}
			} catch (RuntimeException ex) {
				one.clear();
			}
			b.writeVarInt(c.tick());
			b.writeByte(c.slot());
			block(b, one);
		}
		b.writeVarInt(k.rides.size());
		for (int[] r : k.rides) {
			b.writeVarInt(r[0]);
			b.writeVarInt(r[1]);
		}
	}

	private static void event(RegistryFriendlyByteBuf b, Ev e, Palette pal) {
		if (e.pos != null) {
			b.writeBlockPos(e.pos);
		}
		switch (e.type) {
			case Takes.BLOCK -> {
				b.writeVarInt(pal.id(e.a));
				b.writeVarInt(pal.id(e.b));
				b.writeNbt(e.nbt);
			}
			case Takes.DESTROY -> b.writeVarInt(pal.id(e.a));
			case Takes.BLOCK_EVENT -> {
				b.writeIdentifier(BuiltInRegistries.BLOCK.getKey((Block) e.a));
				b.writeVarInt(e.i);
				b.writeVarInt(e.j);
			}
			case Takes.PARTICLE -> {
				b.writeByte(e.i);
				for (double d : e.d) {
					b.writeDouble(d);
				}
				ParticleTypes.STREAM_CODEC.encode(b, (ParticleOptions) e.a);
			}
			case Takes.SOUND -> {
				for (double d : e.d) {
					b.writeDouble(d);
				}
				b.writeIdentifier(McWorld.soundId((SoundEvent) e.a));
				b.writeEnum((SoundSource) e.b);
			}
			default -> {
				b.writeVarInt(e.i);
				b.writeVarInt(e.j);
			}
		}
	}

	private static RegistryFriendlyByteBuf next(DataInputStream in, RegistryAccess regs) throws IOException {
		int n = in.readInt();
		byte[] d = in.readNBytes(n);
		if (d.length != n) {
			throw new IOException("the file ends early");
		}
		return new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(d), regs);
	}

	static Take read(File file, RegistryAccess regs) throws IOException {
		Take t = new Take();
		t.name = stem(file);
		try (DataInputStream in = new DataInputStream(new GZIPInputStream(new FileInputStream(file), 1 << 16))) {
			if (in.readInt() != MAGIC) {
				throw new IOException("not a take");
			}
			t.world = in.readUTF();
			t.ticks = in.readInt();
			RegistryFriendlyByteBuf b = next(in, regs);
			BlockState[] st = new BlockState[b.readVarInt()];
			for (int i = 0; i < st.length; i++) {
				//? if >=1.19.3 {
				st[i] = NbtUtils.readBlockState(regs.lookupOrThrow(Registries.BLOCK), b.readNbt());
				//?} else
				/*st[i] = NbtUtils.readBlockState(b.readNbt());*/
			}
			t.ox = b.readDouble();
			t.oy = b.readDouble();
			t.oz = b.readDouble();
			t.clock = new long[t.ticks];
			for (int i = 0; i < t.ticks; i++) {
				t.clock[i] = b.readLong();
			}
			int tracks = b.readVarInt();
			for (int q = 0; q < tracks; q++) {
				Track k = readTrack(next(in, regs), st);
				k.index = q;
				t.tracks.add(k);
			}
			b = next(in, regs);
			int events = b.readVarInt(), lost = 0;
			for (int q = 0; q < events; q++) {
				if (!b.isReadable()) {
					b = next(in, regs);
				}
				Ev e = new Ev();
				e.tick = b.readVarInt();
				e.type = b.readUnsignedByte();
				int len = b.readVarInt(), end = b.readerIndex() + len;
				try {
					if (e.type != 255) {
						readEvent(b, e, st);
						t.events.add(e);
					}
				} catch (RuntimeException ex) {
					lost++;
				}
				b.readerIndex(end);
			}
			if (lost > 0) {
				Photomode.LOGGER.warn("[Photomode] take {}: {} events could not be read", t.name, lost);
			}
		}
		return t;
	}

	private static Track readTrack(RegistryFriendlyByteBuf b, BlockState[] st) {
		Track k = new Track();
		k.type = McWorld.byId(BuiltInRegistries.ENTITY_TYPE, b.readIdentifier());
		if (b.readBoolean()) {
			k.profile = ByteBufCodecs.GAME_PROFILE.decode(b);
		}
		k.self = b.readBoolean();
		k.living = b.readBoolean();
		k.name = b.readUtf();
		k.first = b.readVarInt();
		k.count = b.readVarInt();
		k.data = b.readVarInt();
		if (falling(k)) {
			k.data = Block.getId(st[k.data]);
		}
		k.tickCount = b.readVarInt();
		k.walkScale = b.readFloat();
		k.scale = b.readFloat();
		k.eye = b.readFloat();
		k.rows = b.readVarInt();
		k.row = new int[k.count];
		for (int i = 0, r = -1; i < k.count; i++) {
			k.row[i] = b.readBoolean() ? r : ++r;
		}
		k.s = new float[k.rows * Takes.N];
		for (int c = 0; c < Takes.N; c++) {
			for (int i = 0; i < k.rows; i++) {
				k.s[i * Takes.N + c] = b.readFloat();
			}
		}
		int changes = b.readVarInt();
		for (int i = 0; i < changes; i++) {
			int tick = b.readVarInt(), slot = b.readByte(), len = b.readVarInt(), end = b.readerIndex() + len;
			try {
				if (len > 0) {
					k.changes.add(slot < 0 ? new Change(tick, SynchedEntityData.DataValue.read(b, b.readUnsignedByte()), -1, null)
							: new Change(tick, null, slot, ItemStack.OPTIONAL_STREAM_CODEC.decode(b)));
				}
			} catch (RuntimeException ex) {
				Photomode.LOGGER.warn("[Photomode] take: a change of {} could not be read: {}", k.name, ex.toString());
			}
			b.readerIndex(end);
		}
		int rides = b.readVarInt();
		for (int i = 0; i < rides; i++) {
			k.rides.add(new int[] {b.readVarInt(), b.readVarInt()});
		}
		return k;
	}

	private static void readEvent(RegistryFriendlyByteBuf b, Ev e, BlockState[] st) {
		switch (e.type) {
			case Takes.BLOCK -> {
				e.pos = b.readBlockPos();
				e.a = st[b.readVarInt()];
				e.b = st[b.readVarInt()];
				e.nbt = b.readNbt();
			}
			case Takes.DESTROY -> {
				e.pos = b.readBlockPos();
				e.a = st[b.readVarInt()];
			}
			case Takes.BLOCK_EVENT -> {
				e.pos = b.readBlockPos();
				e.a = McWorld.byId(BuiltInRegistries.BLOCK, b.readIdentifier());
				e.i = b.readVarInt();
				e.j = b.readVarInt();
			}
			case Takes.PARTICLE -> {
				e.i = b.readByte();
				e.d = new double[6];
				for (int i = 0; i < 6; i++) {
					e.d[i] = b.readDouble();
				}
				e.a = ParticleTypes.STREAM_CODEC.decode(b);
			}
			case Takes.SOUND -> {
				e.d = new double[5];
				for (int i = 0; i < 5; i++) {
					e.d[i] = b.readDouble();
				}
				Identifier id = b.readIdentifier();
				SoundEvent s = McWorld.byId(BuiltInRegistries.SOUND_EVENT, id);
				//? if >=1.19.3 {
				e.a = s != null ? s : SoundEvent.createVariableRangeEvent(id);
				//?} else
				/*e.a = s != null ? s : new SoundEvent(id);*/
				e.b = b.readEnum(SoundSource.class);
			}
			case Takes.BREAKING, Takes.CRACK -> {
				e.pos = b.readBlockPos();
				e.i = b.readVarInt();
				e.j = b.readVarInt();
			}
			default -> {
				e.i = b.readVarInt();
				e.j = b.readVarInt();
			}
		}
	}
}
