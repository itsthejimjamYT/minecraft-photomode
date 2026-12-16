//? if >=26.3 {
/*package com.itsthejimjam.photomode.mixin;

import net.minecraft.world.entity.LivingEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LivingEntity.SwingState.class)
public interface SwingStateAccessor {
	@Accessor("animation")
	float photomode$animation();

	@Accessor("animation")
	void photomode$setAnimation(float v);

	@Accessor("oldAnimation")
	void photomode$setOldAnimation(float v);

	@Accessor("currentSwing")
	void photomode$setSwing(LivingEntity.SwingDescription v);
}
*///?}
