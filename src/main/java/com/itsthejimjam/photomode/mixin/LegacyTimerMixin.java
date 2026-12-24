package com.itsthejimjam.photomode.mixin;

import org.spongepowered.asm.mixin.Mixin;

/**
 * Minecraft before 1.20.3 (no tick rate manager): the client's tick length, as Minecraft.getTickTargetMillis gives
 * it later (FastTickMixin): at least the client's tick rate (legacy/TickRateManager), shorter on the Replay
 * timeline above 1x.
 */
@Mixin(targets = "net.minecraft.client.Timer")
public abstract class LegacyTimerMixin {
	//? if <1.20.3 {
	/*@com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = "advanceTime", at = @org.spongepowered.asm.mixin.injection.At(value = "FIELD",
			target = "Lnet/minecraft/client/Timer;msPerTick:F"))
	private float photomode$tickLength(float ms) {
		var rate = PmTickRate.CLIENT;
		if (net.minecraft.client.Minecraft.getInstance().level != null && rate.runsNormally()) {
			ms = Math.max(ms, rate.millisPerTick());
		}
		if (com.itsthejimjam.photomode.Takes.testTickMillis > 0) {
			return com.itsthejimjam.photomode.Takes.testTickMillis;
		}
		return com.itsthejimjam.photomode.Timeline.playing && com.itsthejimjam.photomode.Timeline.rate() > 1.0
				&& com.itsthejimjam.photomode.Timeline.mayRush()
				? (float) (50.0 / com.itsthejimjam.photomode.Timeline.rate()) : ms;
	}
	*///?}
}
