//? if <1.20.5 {
/*package com.itsthejimjam.photomode.legacy;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;

/^* Minecraft before 1.20.5: the few stream codecs photo mode uses, made of the buffer's own read and write calls. ^/
public final class ByteBufCodecs {
	public interface Codec<T> {
		void encode(FriendlyByteBuf b, T value);

		T decode(FriendlyByteBuf b);
	}

	public static final Codec<GameProfile> GAME_PROFILE = new Codec<>() {
		public void encode(FriendlyByteBuf b, GameProfile p) {
			b.writeGameProfile(p);
		}

		public GameProfile decode(FriendlyByteBuf b) {
			return b.readGameProfile();
		}
	};

	/^* An item stack, empty ones too. ^/
	public static final Codec<ItemStack> ITEM = new Codec<>() {
		public void encode(FriendlyByteBuf b, ItemStack s) {
			b.writeItem(s);
		}

		public ItemStack decode(FriendlyByteBuf b) {
			return b.readItem();
		}
	};

	public static final Codec<ParticleOptions> PARTICLE = new Codec<>() {
		public void encode(FriendlyByteBuf b, ParticleOptions p) {
			b.writeId(BuiltInRegistries.PARTICLE_TYPE, p.getType());
			p.writeToNetwork(b);
		}

		public ParticleOptions decode(FriendlyByteBuf b) {
			return read(b, b.readById(BuiltInRegistries.PARTICLE_TYPE));
		}

		private <T extends ParticleOptions> T read(FriendlyByteBuf b, ParticleType<T> type) {
			return type.getDeserializer().fromNetwork(type, b);
		}
	};

	private ByteBufCodecs() {
	}
}
*///?}
