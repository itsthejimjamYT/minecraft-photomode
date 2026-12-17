//? if >=1.19.4 {
package com.itsthejimjam.photomode.mixin;

// (display entities came in 1.19.4: before, Studio has no free-standing items)

import com.mojang.math.Transformation;

import net.minecraft.world.entity.Display;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Studio items: turn and size of a placed item (the game keeps the setter to itself). */
@Mixin(Display.class)
public interface DisplayInvoker {
	@Invoker("setTransformation")
	void photomode$setTransformation(Transformation t);
}
//?}
