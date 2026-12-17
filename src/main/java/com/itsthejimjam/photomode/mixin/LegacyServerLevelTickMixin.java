package com.itsthejimjam.photomode.mixin;

import net.minecraft.server.level.ServerLevel;

import org.spongepowered.asm.mixin.Mixin;

/**
 * Minecraft before 1.20.3: a frozen world stands still as the game's own freeze makes it (1.20.3 on): no time,
 * weather, block or fluid ticks, raids, block events or block entities, and only players (and what carries them) move.
 */
@Mixin(ServerLevel.class)
public abstract class LegacyServerLevelTickMixin {
	//? if <1.20.3 {
	/*// (one handler per receiver type: Mixin wants the exact type, Object is refused)
	@com.llamalad7.mixinextras.injector.WrapWithCondition(method = "tick", at = @org.spongepowered.asm.mixin.injection.At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/border/WorldBorder;tick()V"))
	private boolean photomode$runs(net.minecraft.world.level.border.WorldBorder o) {
		return PmTickRate.SERVER.runsNormally();
	}

	@com.llamalad7.mixinextras.injector.WrapWithCondition(method = "tick", at = @org.spongepowered.asm.mixin.injection.At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/raid/Raids;tick()V"))
	private boolean photomode$raidsRun(net.minecraft.world.entity.raid.Raids o) {
		return PmTickRate.SERVER.runsNormally();
	}

	@com.llamalad7.mixinextras.injector.WrapWithCondition(method = "tick", at = {
			@org.spongepowered.asm.mixin.injection.At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;advanceWeatherCycle()V"),
			@org.spongepowered.asm.mixin.injection.At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;tickTime()V"),
			@org.spongepowered.asm.mixin.injection.At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;runBlockEvents()V"),
			@org.spongepowered.asm.mixin.injection.At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;tickBlockEntities()V")})
	private boolean photomode$runsHere(ServerLevel level) {
		return PmTickRate.SERVER.runsNormally();
	}

	@com.llamalad7.mixinextras.injector.WrapWithCondition(method = "tick", at = @org.spongepowered.asm.mixin.injection.At(value = "INVOKE",
			target = "Lnet/minecraft/world/ticks/LevelTicks;tick(JILjava/util/function/BiConsumer;)V"))
	private boolean photomode$scheduled(net.minecraft.world.ticks.LevelTicks<?> ticks, long time, int max, java.util.function.BiConsumer<?, ?> run) {
		return PmTickRate.SERVER.runsNormally();
	}

	@org.spongepowered.asm.mixin.injection.Inject(method = "tickNonPassenger", at = @org.spongepowered.asm.mixin.injection.At("HEAD"), cancellable = true)
	private void photomode$frozen(net.minecraft.world.entity.Entity e, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
		if (PmTickRate.SERVER.isEntityFrozen(e)) {
			ci.cancel();
		}
	}
	*///?}
}
