package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.TimeWeather;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import net.minecraft.client.ClientClockManager;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Time / Weather: DAY TIME moves the clock this client shows, not the world's. */
@Mixin(ClientClockManager.class)
public abstract class ClockOffsetMixin {
	@ModifyReturnValue(method = "getTotalTicks", at = @At("RETURN"))
	private long photomode$dayTime(long ticks) {
		return ticks + TimeWeather.clockOffset();
	}
}
