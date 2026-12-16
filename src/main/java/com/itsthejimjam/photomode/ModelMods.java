package com.itsthejimjam.photomode;

import java.util.function.Function;

import net.minecraft.world.entity.Entity;

/**
 * Entity Model Features (resource packs such as Fresh Animations swap in their own models and animate them
 * after the game does): a Studio character that is posed, or whose joints are being edited, is drawn with the
 * game's own model, so the ten simple joints and the poses work. Asked through that mod's own API
 * (EMFAnimationApi.registerVanillaModelCondition / registerPauseCondition), by name, so nothing is needed when
 * the mod is not there.
 */
final class ModelMods {
	private ModelMods() {
	}

	static void init() {
		try {
			Class<?> api = Class.forName("traben.entity_model_features.EMFAnimationApi");
			Function<Object, Boolean> posed = e -> e instanceof Entity en && Studio.wantsGameModel(en);
			Object a = api.getMethod("registerVanillaModelCondition", Function.class).invoke(null, posed);
			// paused: posed characters, every Studio character (held), and with Freeze Time on every model (James
			// 2026-12-16: "slight pixel shake on a creeper's head" while frozen: the pack's animations run on their own
			// clock, not the game's)
			Function<Object, Boolean> held = e -> e instanceof Entity en && (Studio.wantsGameModel(en) || Studio.holdsAnimation(en));
			Object b = api.getMethod("registerPauseCondition", Function.class).invoke(null, held);
			Photomode.LOGGER.info("[Photomode] Entity Model Features found: posed characters use the game's model ({}, {})", a, b);
		} catch (ClassNotFoundException e) {
			// not installed
		} catch (Throwable t) {
			Photomode.LOGGER.warn("[Photomode] Entity Model Features: could not register: {}", t.toString());
		}
	}
}
