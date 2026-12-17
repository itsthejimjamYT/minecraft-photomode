//? if >=1.21.9 {
package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.Takes;

import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.llamalad7.mixinextras.sugar.Local;

/** Gameplay takes: a stand-in is drawn at the take's own moment between two ticks. */
@Mixin(EntityRenderDispatcher.class)
public abstract class TakeDrawMixin {
	@Inject(method = "extractEntity", at = @At("HEAD"))
	private void photomode$gearIn(Entity entity, float part, CallbackInfoReturnable<?> cir) {
		com.itsthejimjam.photomode.Studio.reading(entity, true);
	}

	@Inject(method = "extractEntity", at = @At("RETURN"))
	private void photomode$gearOut(Entity entity, float part, CallbackInfoReturnable<?> cir) {
		com.itsthejimjam.photomode.Studio.reading(entity, false);
		if (com.itsthejimjam.photomode.Studio.hideTags()
				&& cir.getReturnValue() instanceof net.minecraft.client.renderer.entity.state.EntityRenderState s) {
			s.nameTag = null;
			//? if >=26.1 {
			s.scoreText = null;
			//?} else
			/*if (s instanceof net.minecraft.client.renderer.entity.state.AvatarRenderState a) {
				a.scoreText = null;
			}*/
		}
	}

	@ModifyVariable(method = "extractEntity", at = @At("HEAD"), argsOnly = true)
	private float photomode$part(float partialTicks, @Local(argsOnly = true) Entity entity) {
		return Takes.partial(entity, partialTicks);
	}
}
//?} else if >=1.21.2 {
/*package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.Studio;
import com.itsthejimjam.photomode.Takes;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/^*
 * Gameplay takes, 1.21.2 .. 1.21.8: a stand-in is drawn at the take's own moment between two ticks (where it stands
 * too: the level renderer worked that out with its own moment); the render state is made and drawn straight away.
 ^/
@Mixin(EntityRenderDispatcher.class)
public abstract class TakeDrawMixin {
	@WrapMethod(method = "render(Lnet/minecraft/world/entity/Entity;DDDFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V")
	private void photomode$draw(Entity entity, double x, double y, double z, float part, PoseStack pose, MultiBufferSource buffers,
			int light, Operation<Void> original) {
		Studio.reading(entity, true);
		float p = Takes.partial(entity, part);
		try {
			if (p != part) {
				x += Mth.lerp(p, entity.xOld, entity.getX()) - Mth.lerp(part, entity.xOld, entity.getX());
				y += Mth.lerp(p, entity.yOld, entity.getY()) - Mth.lerp(part, entity.yOld, entity.getY());
				z += Mth.lerp(p, entity.zOld, entity.getZ()) - Mth.lerp(part, entity.zOld, entity.getZ());
			}
			// your own character moved in the Studio: drawn where it is handed (the render state's place is not used)
			double[] own = Studio.ownOffset(entity);
			if (own != null) {
				x += own[0];
				y += own[1];
				z += own[2];
			}
			original.call(entity, x, y, z, p, pose, buffers, light);
		} finally {
			Studio.reading(entity, false);
		}
	}

	@WrapOperation(method = "render(Lnet/minecraft/world/entity/Entity;DDDFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/client/renderer/entity/EntityRenderer;)V",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;createRenderState(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;"))
	private EntityRenderState photomode$state(EntityRenderer<?, ?> renderer, Entity entity, float part,
			Operation<EntityRenderState> original) {
		EntityRenderState s = original.call(renderer, entity, part);
		if (Studio.hideTags() && s != null) {
			s.nameTag = null;
			if (s instanceof net.minecraft.client.renderer.entity.state.PlayerRenderState pl) {
				pl.scoreText = null;
			}
		}
		return s;
	}
}
*///?} else {
/*package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.McWorld;
import com.itsthejimjam.photomode.Studio;
import com.itsthejimjam.photomode.Takes;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

import org.spongepowered.asm.mixin.Mixin;

/^*
 * Gameplay takes, before 1.21.2: a stand-in is drawn at the take's own moment between two ticks (where it stands too:
 * the game worked that out with its own moment). Studio characters: what the Studio changes in what is drawn (where your
 * own character stands, how a character is turned) is told here, for the whole of the entity's drawing.
 ^/
@Mixin(EntityRenderDispatcher.class)
public abstract class TakeDrawMixin {
	@WrapMethod(method = "render(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V")
	private void photomode$draw(Entity entity, double x, double y, double z, float yaw, float part, PoseStack pose,
			MultiBufferSource buffers, int light, Operation<Void> original) {
		Studio.reading(entity, true);
		float p = Takes.partial(entity, part);
		try {
			if (p != part) {
				x += Mth.lerp(p, entity.xOld, entity.getX()) - Mth.lerp(part, entity.xOld, entity.getX());
				y += Mth.lerp(p, entity.yOld, entity.getY()) - Mth.lerp(part, entity.yOld, entity.getY());
				z += Mth.lerp(p, entity.zOld, entity.getZ()) - Mth.lerp(part, entity.zOld, entity.getZ());
				yaw = Mth.lerp(p, entity.yRotO, entity.getYRot());   // as the level renderer works it out
			}
			double[] moved = McWorld.drawBegin(entity, p);
			if (moved != null) {
				x += moved[0];
				y += moved[1];
				z += moved[2];
			}
			original.call(entity, x, y, z, yaw, p, pose, buffers, light);
		} finally {
			McWorld.drawEnd(entity);
			Studio.reading(entity, false);
		}
	}
}
*///?}
