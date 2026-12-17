package com.itsthejimjam.photomode;

//? if >=1.21.2
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
//? if >=26.3 {
/*import com.itsthejimjam.photomode.mixin.LivingSwingAccessor;
import com.itsthejimjam.photomode.mixin.SwingStateAccessor;

import net.minecraft.world.item.component.SwingAnimation;
*///?}

/** An arm's swing (hit, mine, place): plain fields of the entity before Minecraft 26.3, a state of its own since. */
public final class Swings {
	private Swings() {
	}

	/** How far the swing is at this tick, 0..1. */
	public static float at(LivingEntity e) {
		//? if >=26.3 {
		/*return state(e).photomode$animation();
		*///?} else
		return e.attackAnim;
	}

	static boolean on(LivingEntity e) {
		//? if >=26.3 {
		/*return e.isSwinging();
		*///?} else
		return e.swinging;
	}

	static boolean offHand(LivingEntity e) {
		//? if >=26.3 {
		/*return e.getCurrentSwing() != null && e.getCurrentSwing().hand() == InteractionHand.OFF_HAND;
		*///?} else
		return e.swingingArm == InteractionHand.OFF_HAND;
	}

	static void set(LivingEntity e, float before, float now, boolean on, boolean offHand) {
		InteractionHand hand = offHand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
		//? if >=26.3 {
		/*SwingStateAccessor s = state(e);
		s.photomode$setOldAnimation(before);
		s.photomode$setAnimation(now);
		// the game draws a swing while there is one: also its last bit, when it ended in this tick
		SwingAnimation kind = e.getItemInHand(hand).getAttackAnimation();
		s.photomode$setSwing(on || before > 0.0f || now > 0.0f ? new LivingEntity.SwingDescription(hand, kind, kind.duration()) : null);
		*///?} else {
		e.oAttackAnim = before;
		e.attackAnim = now;
		e.swinging = on;
		e.swingingArm = hand;
		//?}
	}

	//? if >=1.21.2 {
	/** For the pose bank: a quarter into a swing with the right hand. */
	static void quarter(ArmedEntityRenderState s) {
		//? if >=26.3 {
		/*s.swingAnimation = 0.25f;
		s.currentSwing = new LivingEntity.SwingDescription(s.mainArm == HumanoidArm.RIGHT ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND,
				SwingAnimation.DEFAULT, SwingAnimation.DEFAULT.duration());
		*///?} else {
		//? if >=1.21.11 {
		s.attackTime = 0.25f;
		//?} else
		/*if (s instanceof net.minecraft.client.renderer.entity.state.HumanoidRenderState h) h.attackTime = 0.25f;*/
		//? if >=26.1 {
		s.attackArm = HumanoidArm.RIGHT;
		//?} else {
		/*if (s instanceof net.minecraft.client.renderer.entity.state.HumanoidRenderState h) {
			h.attackArm = HumanoidArm.RIGHT;
		}
		*///?}
		//?}
	}
	//?}

	//? if >=26.3 {
	/*private static SwingStateAccessor state(LivingEntity e) {
		return (SwingStateAccessor) (Object) ((LivingSwingAccessor) e).photomode$swingState();
	}
	*///?}
}
