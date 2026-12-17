package com.itsthejimjam.photomode.mixin;

//? if >=1.19.4 {
import net.minecraft.world.entity.WalkAnimationState;
//?} else
/*import net.minecraft.world.entity.LivingEntity;*/

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Gameplay takes: where the legs are in their stride (before 1.19.4 fields of the entity itself). McWorld.walk. */
//? if >=1.19.4 {
@Mixin(WalkAnimationState.class)
//?} else
/*@Mixin(LivingEntity.class)*/
public interface WalkAnimationAccessor {
	//? if >=1.19.4 {
	@Accessor("position")
	float photomode$position();

	@Accessor("speed")
	float photomode$speed();
	//?} else {
	/*@Accessor("animationPosition")
	float photomode$position();

	@Accessor("animationSpeed")
	float photomode$speed();
	*///?}

	//? if >=1.21.2 {
	@Accessor("positionScale")
	float photomode$positionScale();
	//?}

	//? if >=1.19.4 {
	@Accessor("position")
	void photomode$setPosition(float v);

	@Accessor("speed")
	void photomode$setSpeed(float v);

	@Accessor("speedOld")
	void photomode$setSpeedOld(float v);
	//?} else {
	/*@Accessor("animationPosition")
	void photomode$setPosition(float v);

	@Accessor("animationSpeed")
	void photomode$setSpeed(float v);

	@Accessor("animationSpeedOld")
	void photomode$setSpeedOld(float v);
	*///?}

	//? if >=1.21.2 {
	@Accessor("positionScale")
	void photomode$setPositionScale(float v);
	//?}
}
