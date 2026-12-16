stonecutter active "26.2-fabric"

stonecutter parameters {
	val (version, loader) = current.project.split('-', limit = 2)
	properties { tags(version, loader) }
	constants { match(loader, "fabric", "neoforge", "forge") }
	// Renamed things with nothing else different: 26.2's name <-> the older one.
	replacements {
		string(current.parsed < "26.2") { replace("world.entity.EntityTypes.", "world.entity.EntityType.") }
		string(current.parsed < "26.1") {
			replace("GuiGraphicsExtractor", "GuiGraphics")
			replace(".getClientLevel()", ".getClientWorld()")   // the test code
			replace(".withDeltaTicks(", ".withTickDelta(")
			replace(".entityTags()", ".getTags()")
			replace(".getDefaultClockTime()", ".getDayTime()")
			replace("renderer.state.level.CameraRenderState", "renderer.state.CameraRenderState")
			replace("renderer/state/level/CameraRenderState", "renderer/state/CameraRenderState")
			replace("client.keymapping.v1.KeyMappingHelper", "client.keybinding.v1.KeyBindingHelper")
			replace("KeyMappingHelper.registerKeyMapping", "KeyBindingHelper.registerKeyBinding")
		}
	}
}
