package com.itsthejimjam.photomode.mixin;

import net.minecraft.client.MouseHandler;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The menu places its pointer when it opens (spec: 50 % across, 55 % down); the game keeps its own copy. */
@Mixin(MouseHandler.class)
public interface MouseHandlerAccessor {
	@Accessor("xpos")
	void photomode$setXpos(double x);

	@Accessor("ypos")
	void photomode$setYpos(double y);

	@Accessor("xpos")
	double photomode$xpos();

	@Accessor("ypos")
	double photomode$ypos();
}
