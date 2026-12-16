plugins {
	id("dev.kikugie.loom-back-compat")   // the right Loom for the Minecraft version
}

version = "${sc.properties["mod.version"]}+${sc.current.version}"
base.archivesName = "${sc.properties["mod.id"]}-fabric"

val javaVersion = if (sc.current.parsed >= "26.1") 25 else if (sc.current.parsed >= "1.20.5") 21 else 17

dependencies {
	minecraft("com.mojang:minecraft:${sc.current.version}")
	loomx.applyMojangMappings()
	modImplementation("net.fabricmc:fabric-loader:${sc.properties["deps.fabric_loader"]}")
	modImplementation("net.fabricmc.fabric-api:fabric-api:${sc.properties["deps.fabric_api"]}")
}

java {
	withSourcesJar()
}

tasks.withType<JavaCompile>().configureEach {
	options.release = javaVersion
	options.compilerArgs.addAll(listOf("-Xmaxerrs", "3000"))
}

tasks.processResources {
	val props = mapOf("version" to sc.properties["mod.version"], "minecraft" to sc.properties["mod.mc_compat"], "java" to "$javaVersion")
	inputs.properties(props)
	filesMatching(listOf("fabric.mod.json", "*.mixins.json")) { expand(props) }
	// Mixins this version has no use for (stonecutter.properties.toml, mixins.skip).
	val skip = (sc.properties.getOrNull("mixins.skip") ?: "").split(' ').filter { it.isNotEmpty() }
	inputs.property("skip", skip.joinToString())
	filesMatching("photomode.mixins.json") { filter { line -> if (skip.any { "\"$it\"" in line }) "" else line } }
	// Before 26.2 the game's depth runs as a shader pack's: the same switch the shader-pack versions of these files set.
	val oldDepth = sc.current.parsed < "26.2"
	inputs.property("oldDepth", oldDepth)
	if (oldDepth) filesMatching(listOf("**/post/dof.fsh", "**/post/lights.fsh")) {
		filter { line -> if (line.startsWith("#moj_import")) "#define JIMSBETTERSCREENSHOTS_SHADERPACK_DEPTH\n#define PHOTOMODE_SHADERPACK_DEPTH\n$line" else line }
	}
}

tasks.withType<Jar>().configureEach {
	from(rootProject.file("LICENSE")) { rename { "${it}_photomode" } }
}

// Background test client (never part of the shipped jar), see CLAUDE.md "Testing".
fabricApi {
	configureTests {
		createSourceSet = true
		modId = "photomode-test"
		enableGameTests = false
		enableClientGameTests = true
		eula = true
		clearRunDirectory = false
	}
}

// Every version's jar in build/libs/<mod version>.
tasks.register<Copy>("collect") {
	from(loomx.modJar.flatMap { it.archiveFile })
	into(rootProject.layout.buildDirectory.dir("libs/${sc.properties["mod.version"]}"))
}
