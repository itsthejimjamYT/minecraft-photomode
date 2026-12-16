package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.Takes;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gameplay takes: block changes and block events of this client's world; block entities' own ticks run again when played. */
@Mixin(Level.class)
public abstract class TakeBlockMixin {
	@WrapMethod(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z")
	private boolean photomode$block(BlockPos pos, BlockState state, int flags, int limit, Operation<Boolean> original) {
		if (!Takes.recording() || !((Object) this instanceof ClientLevel level)) {
			return original.call(pos, state, flags, limit);
		}
		Object before = Takes.blockBefore(level, pos);
		boolean done = original.call(pos, state, flags, limit);
		Takes.blockAfter(level, pos, before);
		return done;
	}

	@Inject(method = "blockEvent", at = @At("HEAD"))
	private void photomode$blockEvent(BlockPos pos, Block block, int b0, int b1, CallbackInfo ci) {
		if ((Object) this instanceof ClientLevel) {
			Takes.blockEvent(pos, block, b0, b1);
		}
	}

	@Inject(method = "tickBlockEntities", at = @At("HEAD"))
	private void photomode$blockEntitiesIn(CallbackInfo ci) {
		if ((Object) this instanceof ClientLevel) {
			Takes.ambient(true);
		}
	}

	@Inject(method = "tickBlockEntities", at = @At("RETURN"))
	private void photomode$blockEntitiesOut(CallbackInfo ci) {
		if ((Object) this instanceof ClientLevel) {
			Takes.ambient(false);
		}
	}
}
