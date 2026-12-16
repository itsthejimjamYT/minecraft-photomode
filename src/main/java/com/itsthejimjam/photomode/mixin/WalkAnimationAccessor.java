package com.itsthejimjam.photomode.mixin;

import net.minecraft.world.entity.WalkAnimationState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Gameplay takes: where the legs are in their stride. */
@Mixin(WalkAnimationState.class)
public interface WalkAnimationAccessor {
	@Accessor("position")
	float photomode$position();

	@Accessor("speed")
	float photomode$speed();

	@Accessor("positionScale")
	float photomode$positionScale();

	@Accessor("position")
	void photomode$setPosition(float v);

	@Accessor("speed")
	void photomode$setSpeed(float v);

	@Accessor("speedOld")
	void photomode$setSpeedOld(float v);

	@Accessor("positionScale")
	void photomode$setPositionScale(float v);
}
