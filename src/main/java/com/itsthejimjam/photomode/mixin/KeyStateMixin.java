//? if >=1.21.9 {
package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.FreeCam;

import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps the floating camera's own table of held keys (it flies also while the menu is open). */
@Mixin(KeyboardHandler.class)
public class KeyStateMixin {
	@Inject(method = "keyPress", at = @At("HEAD"))
	private void photomode$trackKey(long handle, int action, KeyEvent event, CallbackInfo ci) {
		FreeCam.keyEvent(com.itsthejimjam.photomode.Input.key(event), action != 0);
	}
}
//?} else {
/*package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.FreeCam;

import net.minecraft.client.KeyboardHandler;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/^* Keeps the floating camera's own table of held keys (it flies also while the menu is open). ^/
@Mixin(KeyboardHandler.class)
public class KeyStateMixin {
	@Inject(method = "keyPress", at = @At("HEAD"))
	private void photomode$trackKey(long handle, int key, int scancode, int action, int mods, CallbackInfo ci) {
		FreeCam.keyEvent(key, action != 0);
	}
}
*///?}
