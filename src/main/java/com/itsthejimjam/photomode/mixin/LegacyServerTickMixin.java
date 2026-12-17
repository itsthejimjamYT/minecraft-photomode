package com.itsthejimjam.photomode.mixin;

import net.minecraft.server.MinecraftServer;

import org.spongepowered.asm.mixin.Mixin;

/** Minecraft before 1.20.3: the server follows photo mode's tick rate stand-in (legacy/TickRateManager). */
@Mixin(MinecraftServer.class)
public abstract class LegacyServerTickMixin {
	//? if <1.20.3 {
	/*/^* A tick took 50 ms everywhere in the server's loop; now as long as the tick rate says. ^/
	@org.spongepowered.asm.mixin.injection.ModifyConstant(method = "runServer", constant = @org.spongepowered.asm.mixin.injection.Constant(longValue = 50L))
	private long photomode$tickLength(long ms) {
		return com.itsthejimjam.photomode.legacy.TickRateManager.SERVER.millisPerTick();
	}

	@org.spongepowered.asm.mixin.injection.Inject(method = "tickServer", at = @org.spongepowered.asm.mixin.injection.At("TAIL"))
	private void photomode$stepUsed(java.util.function.BooleanSupplier keepTicking, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
		com.itsthejimjam.photomode.legacy.TickRateManager.SERVER.tick();
	}
	*///?}
}
