package com.itsthejimjam.photomode.mixin;

//? if forge {
/*import com.itsthejimjam.photomode.Loader;

import net.minecraft.client.Minecraft;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/^* Forge only (left out of the other loaders' mixin list): the client-stopping moment Fabric and NeoForge have as an event. ^/
@Mixin(Minecraft.class)
public class ForgeStopMixin {
	@Inject(method = "exitWorldAndClose", at = @At("HEAD"))
	private void photomode$stopping(CallbackInfo ci) {
		Loader.stoppingNow();
	}
}
*///?}
