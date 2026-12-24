package com.itsthejimjam.photomode.mixin;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fabric before 1.21.10 (1.21.8 checked; 1.21.9 not read): the game keeps ONE key mapping per key (KeyMapping.MAP), so a
 * photo mode hotkey on a key the game also uses (P = Social Interactions) would never fire. Newer versions press every
 * mapping on the key;
 * this does the same for the photo mode mappings that share a key with the one the game picked.
 */
@Mixin(KeyMapping.class)
public abstract class KeyShareMixin {
	//? if fabric && <1.21.10 {
	/*@org.spongepowered.asm.mixin.Shadow @org.spongepowered.asm.mixin.Final private static java.util.Map<String, KeyMapping> ALL;
	@org.spongepowered.asm.mixin.Shadow @org.spongepowered.asm.mixin.Final private static java.util.Map<InputConstants.Key, KeyMapping> MAP;
	@org.spongepowered.asm.mixin.Shadow private InputConstants.Key key;
	@org.spongepowered.asm.mixin.Shadow private int clickCount;

	@Inject(method = "click", at = @At("TAIL"))
	private static void photomode$clickShared(InputConstants.Key k, CallbackInfo ci) {
		for (KeyMapping m : photomode$shared(k)) {
			((KeyShareMixin) (Object) m).clickCount++;
		}
	}

	@Inject(method = "set", at = @At("TAIL"))
	private static void photomode$setShared(InputConstants.Key k, boolean down, CallbackInfo ci) {
		for (KeyMapping m : photomode$shared(k)) {
			m.setDown(down);
		}
	}

	/^* The other mappings on this key, when photo mode's mappings are among them. ^/
	private static java.util.List<KeyMapping> photomode$shared(InputConstants.Key k) {
		KeyMapping picked = MAP.get(k);
		if (picked == null) {
			return java.util.List.of();
		}
		java.util.List<KeyMapping> out = new java.util.ArrayList<>();
		boolean ours = picked.getName().startsWith("key.photomode.");
		for (KeyMapping m : ALL.values()) {
			if (m != picked && k.equals(((KeyShareMixin) (Object) m).key)) {
				out.add(m);
				ours |= m.getName().startsWith("key.photomode.");
			}
		}
		return ours ? out : java.util.List.of();
	}
	*///?} else if forge && <1.20 {
	/*// Forge 40 / 43 (1.18.2, 1.19.2 read): click() gives the press to the first active mapping in its lookup, whose order
	// is a hash set's (Forge 43; the test's P went to Social Interactions); set() already reaches every mapping. The press
	// is given to the photo mode mappings on the key too (and the others when it was ours that got it), as on Fabric.
	@org.spongepowered.asm.mixin.Shadow @org.spongepowered.asm.mixin.Final private static java.util.Map<String, KeyMapping> ALL;
	@org.spongepowered.asm.mixin.Shadow private InputConstants.Key key;
	@org.spongepowered.asm.mixin.Shadow private int clickCount;
	private static final java.util.Map<KeyMapping, Integer> photomode$before = new java.util.HashMap<>();

	@Inject(method = "click", at = @At("HEAD"))
	private static void photomode$clickBefore(InputConstants.Key k, CallbackInfo ci) {
		photomode$before.clear();
		boolean ours = false;
		for (KeyMapping m : ALL.values()) {
			if (k.equals(((KeyShareMixin) (Object) m).key) && m.isActiveAndMatches(k)) {
				photomode$before.put(m, ((KeyShareMixin) (Object) m).clickCount);
				ours |= m.getName().startsWith("key.photomode.");
			}
		}
		if (!ours) {
			photomode$before.clear();
		}
	}

	@Inject(method = "click", at = @At("TAIL"))
	private static void photomode$clickShared(InputConstants.Key k, CallbackInfo ci) {
		if (photomode$before.isEmpty()) {
			return;
		}
		boolean given = false;
		for (var e : photomode$before.entrySet()) {
			given |= ((KeyShareMixin) (Object) e.getKey()).clickCount != e.getValue();
		}
		if (given) {
			for (var e : photomode$before.entrySet()) {
				KeyShareMixin m = (KeyShareMixin) (Object) e.getKey();
				if (m.clickCount == e.getValue()) {
					m.clickCount++;
				}
			}
		}
		photomode$before.clear();
	}
	*///?}
}
