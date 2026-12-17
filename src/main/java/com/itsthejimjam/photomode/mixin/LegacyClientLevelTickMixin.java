package com.itsthejimjam.photomode.mixin;

import net.minecraft.client.multiplayer.ClientLevel;

import org.spongepowered.asm.mixin.Mixin;

/** Minecraft before 1.20.3: this client's world stands still when frozen, as the game's own freeze makes it later. */
@Mixin(ClientLevel.class)
public abstract class LegacyClientLevelTickMixin {
	//? if <1.20.3 {
	/*// Where the game later calls its tick rate manager's tick(): once a tick while not paused, before entities and time
	// (Minecraft.tick calls tickEntities only then, and before ClientLevel.tick; checked in 1.20.1's Minecraft.tick).
	@org.spongepowered.asm.mixin.injection.Inject(method = "tickEntities", at = @org.spongepowered.asm.mixin.injection.At("HEAD"))
	private void photomode$stepUsed(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
		PmTickRate.CLIENT.tick();
	}

	@com.llamalad7.mixinextras.injector.WrapWithCondition(method = "tick", at = @org.spongepowered.asm.mixin.injection.At(value = "INVOKE",
			target = "Lnet/minecraft/client/multiplayer/ClientLevel;tickTime()V"))
	private boolean photomode$time(ClientLevel level) {
		return PmTickRate.CLIENT.runsNormally();
	}

	@com.llamalad7.mixinextras.injector.WrapWithCondition(method = "tickEntities", at = @org.spongepowered.asm.mixin.injection.At(value = "INVOKE",
			target = "Lnet/minecraft/client/multiplayer/ClientLevel;tickBlockEntities()V"))
	private boolean photomode$blockEntities(ClientLevel level) {
		return PmTickRate.CLIENT.runsNormally();
	}

	@org.spongepowered.asm.mixin.injection.Inject(method = "tickNonPassenger", at = @org.spongepowered.asm.mixin.injection.At("HEAD"), cancellable = true)
	private void photomode$frozen(net.minecraft.world.entity.Entity e, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
		if (PmTickRate.CLIENT.isEntityFrozen(e)) {
			ci.cancel();
		}
	}
	*///?}
}
