package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.Takes;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gameplay takes: entity events (death, a golem's swing ...) and the stars of a critical hit. */
@Mixin(ClientPacketListener.class)
public abstract class TakeEventMixin {
	@Inject(method = "handleEntityEvent", at = @At("HEAD"))
	private void photomode$event(ClientboundEntityEventPacket packet, CallbackInfo ci) {
		Minecraft mc = Minecraft.getInstance();
		if (Takes.recording() && mc.isSameThread() && mc.level != null) {
			Takes.entityEvent(packet.getEntity(mc.level), packet.getEventId(), false);
		}
	}

	@Inject(method = "handleAnimate", at = @At("HEAD"))
	private void photomode$stars(ClientboundAnimatePacket packet, CallbackInfo ci) {
		Minecraft mc = Minecraft.getInstance();
		if (Takes.recording() && mc.isSameThread() && mc.level != null && packet.getAction() >= 4) {
			Takes.entityEvent(mc.level.getEntity(packet.getId()), packet.getAction(), true);
		}
	}
}
