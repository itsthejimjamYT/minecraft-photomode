package com.itsthejimjam.photomode.test.harness.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.server.Main;

/** A dedicated server started inside the client must not start the timer-hack thread a second time. */
@Mixin(Main.class)
public class MainMixin {
	//? if >=1.21.11 {
	@WrapWithCondition(method = "main", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Util;startTimerHackThread()V"))
	//?} else
	/*@WrapWithCondition(method = "main", at = @At(value = "INVOKE", target = "Lnet/minecraft/Util;startTimerHackThread()V"))*/
	private static boolean pm$noSecondTimerHack() {
		return false;
	}
}
