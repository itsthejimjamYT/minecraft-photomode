package com.itsthejimjam.photomode.mixin;

import net.minecraft.server.MinecraftServer;

import org.spongepowered.asm.mixin.Mixin;

/** Minecraft before 1.20.3: the server follows photo mode's tick rate stand-in (legacy/TickRateManager). */
@Mixin(MinecraftServer.class)
public abstract class LegacyServerTickMixin {
	//? if <1.20.3 {
	/*/^* A tick took 50 ms everywhere in the server's loop; now as long as the tick rate says. Not a ModifyConstant: Realistic Digital
	 * Camera 1.1.1 has one here, only one of them can be, and the game did not start with both mods. ^/
	@com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = "runServer",
			at = @org.spongepowered.asm.mixin.injection.At(value = "CONSTANT", args = "longValue=50"))
	private long photomode$tickLength(long ms) {
		long ours = PmTickRate.SERVER.millisPerTick();
		return ours == 50L ? ms : ours;
	}

	@org.spongepowered.asm.mixin.injection.Inject(method = "tickServer", at = @org.spongepowered.asm.mixin.injection.At("HEAD"))
	private void photomode$stepUsed(java.util.function.BooleanSupplier keepTicking, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
		PmTickRate.SERVER.tick();
	}
	*///?}
}
