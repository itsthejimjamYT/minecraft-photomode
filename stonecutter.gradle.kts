stonecutter active "26.2-fabric"

stonecutter parameters {
	val (version, loader) = current.project.split('-', limit = 2)
	properties { tags(version, loader) }
	constants { match(loader, "fabric", "neoforge", "forge") }
	// The client test code is written against Fabric's client game test API; where that API is missing (NeoForge, old
	// Fabric) or the harness is asked for (env PM_HARNESS), our own copy of it is used (src/gametest/.../harness).
	// Fabric has its client game test API from Minecraft 1.21.4 on.
	val harness = loader != "fabric" || current.parsed < "1.21.4" || System.getenv("PM_HARNESS") != null
	// Renamed things with nothing else different: 26.2's name <-> the older one.
	replacements {
		string(harness) { replace("net.fabricmc.fabric.api.client.gametest.v1", "com.itsthejimjam.photomode.test.harness") }
		string(current.parsed < "26.2") { replace("world.entity.EntityTypes.", "world.entity.EntityType.") }
		string(current.parsed >= "26.3") {
			replace("com.mojang.blaze3d.GpuFormat", "com.mojang.renderpearl.api.GpuFormat")
			replace("com/mojang/blaze3d/GpuFormat", "com/mojang/renderpearl/api/GpuFormat")
			replace("com.mojang.blaze3d.buffers.Gpu", "com.mojang.renderpearl.api.buffers.Gpu")
			replace("com/mojang/blaze3d/buffers/Gpu", "com/mojang/renderpearl/api/buffers/Gpu")
			replace("com.mojang.blaze3d.opengl.", "com.mojang.renderpearl.backend.opengl.")
			replace("com/mojang/blaze3d/opengl/", "com/mojang/renderpearl/backend/opengl/")
			replace("com.mojang.blaze3d.pipeline.ColorTargetState", "com.mojang.renderpearl.api.pipeline.ColorTargetState")
			replace("com/mojang/blaze3d/pipeline/ColorTargetState", "com/mojang/renderpearl/api/pipeline/ColorTargetState")
			replace("com.mojang.blaze3d.pipeline.DepthStencilState", "com.mojang.renderpearl.api.pipeline.DepthStencilState")
			replace("com/mojang/blaze3d/pipeline/DepthStencilState", "com/mojang/renderpearl/api/pipeline/DepthStencilState")
			replace("com.mojang.blaze3d.systems.GpuQueryPool", "com.mojang.renderpearl.api.commands.GpuQueryPool")
			replace("com/mojang/blaze3d/systems/GpuQueryPool", "com/mojang/renderpearl/api/commands/GpuQueryPool")
			replace("com.mojang.blaze3d.textures.", "com.mojang.renderpearl.api.textures.")
			replace("com/mojang/blaze3d/textures/", "com/mojang/renderpearl/api/textures/")
			replace("com/mojang/blaze3d/systems/GpuSurface", "com/mojang/renderpearl/api/device/GpuSurface")
			replace("com/mojang/blaze3d/systems/CommandEncoder", "com/mojang/renderpearl/api/commands/CommandEncoder")
			replace("org.lwjgl.glfw.GLFW", "com.itsthejimjam.photomode.GLFW")
		}
		string(current.parsed >= "26.3" && current.parsed < "26.4") {
			replace("com.mojang.blaze3d.pipeline.RenderPipeline", "com.mojang.renderpearl.api.pipeline.RenderPipeline")
			replace("com/mojang/blaze3d/pipeline/RenderPipeline", "com/mojang/renderpearl/api/pipeline/RenderPipeline")
		}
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
