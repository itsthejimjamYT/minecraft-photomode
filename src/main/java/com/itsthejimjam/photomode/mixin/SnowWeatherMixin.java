package com.itsthejimjam.photomode.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.itsthejimjam.photomode.TimeWeather;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;

/** GAME WEATHER "Snow": this client draws snow everywhere (picture only, the world is untouched). */
//? if >=26.2 {
@Mixin(ClientLevel.class)
//?} else
/*@Mixin(net.minecraft.client.renderer.WeatherEffectRenderer.class)*/
public abstract class SnowWeatherMixin {
	@Inject(method = "getPrecipitationAt", at = @At("HEAD"), cancellable = true)
	private void photomode$snow(/*? if <26.2 {*//*net.minecraft.world.level.Level level, *//*?}*/BlockPos pos, CallbackInfoReturnable<Biome.Precipitation> cir) {
		if (TimeWeather.forceSnow()) {
			cir.setReturnValue(Biome.Precipitation.SNOW);
		}
	}
}
