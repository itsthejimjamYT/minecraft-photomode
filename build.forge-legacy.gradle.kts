// Forge (MinecraftForge) for Minecraft 1.20.1, with ModDevGradle's legacyforge plugin (version: settings.gradle.kts).
// Why not ForgeGradle 7 (build.forge.gradle.kts): FG7 handles Forge for 1.20.4 and older only with its experimental
// renamer; ForgeGradle 6 needs Gradle 8. MDG legacyforge runs on this Gradle and does the SRG remapping of 1.20.1
// (reobfJar, mixin refmap). settings.gradle.kts picks this file with `legacy("1.20.1", "forge")`.
// Not run yet: 1.20.1 code comes from the mv-old branch.
import dev.kikugie.stonecutter.controller.task.StonecutterTaskMutexService

plugins {
	id("net.neoforged.moddev.legacyforge")
}

version = "${sc.properties["mod.version"]}+${sc.current.version}"
base.archivesName = "${sc.properties["mod.id"]}-forge"

val javaVersion = 17
val mixinExtras = sc.properties.getOrNull("deps.mixinextras") ?: "0.5.4"   // Forge 47 has no MixinExtras of its own

legacyForge {
	version = "${sc.current.version}-${sc.properties["deps.forge"]}"
	mods {
		register("photomode") { sourceSet(sourceSets.main.get()) }
	}
}

// Mixin on 1.20.1 Forge: the game runs on SRG names, so the jar's mixins need a refmap (made by Mixin's annotation
// processor) and the jar is remapped (reobfJar, done by the plugin for "jar").
mixin {
	add(sourceSets.main.get(), "photomode.refmap.json")
	config("photomode.mixins.json")
}

dependencies {
	annotationProcessor("org.spongepowered:mixin:0.8.5:processor")
	// MixinExtras (WrapOperation ...) goes inside our jar (MixinExtras README, Forge: jar-in-jar; it starts itself)
	compileOnly("io.github.llamalad7:mixinextras-common:$mixinExtras")
	annotationProcessor("io.github.llamalad7:mixinextras-common:$mixinExtras")
	implementation("io.github.llamalad7:mixinextras-forge:$mixinExtras")
	"jarJar"("io.github.llamalad7:mixinextras-forge:$mixinExtras")
}

tasks.withType<JavaCompile>().configureEach {
	sourceCompatibility = "$javaVersion"
	targetCompatibility = "$javaVersion"
	options.encoding = "UTF-8"
	options.compilerArgs.addAll(listOf("-Xmaxerrs", "3000"))
}

java {
	withSourcesJar()
}

// The resource steps shared by every loader: gradle/resources.gradle.kts.
extra["pm.props"] = mapOf("version" to "${sc.properties["mod.version"]}", "minecraft" to "${sc.properties["mod.mc_compat"]}",
	"java" to "$javaVersion", "loader" to "${sc.properties["deps.forge"]}".substringBefore('.'))
extra["pm.meta"] = listOf("META-INF/mods.toml")
extra["pm.drop"] = listOf("fabric.mod.json", "META-INF/neoforge.mods.toml")
extra["pm.skip"] = (sc.properties.getOrNull("mixins.skip") ?: "").split(' ').filter { it.isNotEmpty() }
extra["pm.oldDepth"] = true
extra["pm.triangle"] = false
extra["pm.spirv"] = false
// The OpenGL stand-ins for the GPU layer (Minecraft before 1.21.2): not part of newer versions.
if (sc.current.parsed >= "1.21.5") sourceSets.main { java.exclude("com/itsthejimjam/photomode/legacy/**") }   // the GPU stand-ins serve up to 1.21.4

apply(from = rootProject.file("gradle/resources.gradle.kts"))
// the refmap is named in the mixin list (Mixin finds it only that way)
tasks.named<ProcessResources>("processResources") {
	filesMatching("photomode.mixins.json") {
		filter { line -> if (line.trim().startsWith("\"package\"")) "$line\n\t\"refmap\": \"photomode.refmap.json\"," else line }
	}
}

tasks.named("createMinecraftArtifacts") {
	dependsOn("stonecutterGenerate")
	usesService(StonecutterTaskMutexService.create(gradle, name))
}

tasks.withType<Jar>().configureEach {
	from(rootProject.file("LICENSE")) { rename { "${it}_photomode" } }
}

// Background test client, as build.neoforge.gradle.kts (test mod photomode_test on our harness, run folder
// build/run/clientGameTest). In the dev run the game has Mojang's names, so no refmap is needed for the test mixins.
apply(from = rootProject.file("gradle/testrun.gradle.kts"))
val gametest = sourceSets.create("gametest") {
	compileClasspath += sourceSets.main.get().output
	runtimeClasspath += sourceSets.main.get().output
}
legacyForge {
	addModdingDependenciesTo(gametest)
	mods {
		register("photomode_test") { sourceSet(gametest) }
	}
	runs {
		register("clientGameTest") {
			client()
			gameDirectory = file("build/run/clientGameTest")
			sourceSet = gametest
			loadedMods = listOf(mods["photomode"], mods["photomode_test"])
			systemProperty("pm.harness", "1")
			jvmArgument("-javaagent:${extra["pm.agentJar"]}")
			programArguments.addAll("--mixin.config", "photomode-harness.mixins.json",
				"--mixin.config", "photomode-test.mixins.json", "--username", "Player0")
		}
	}
}
// Forge's early loading window stays off: config/fml.toml in the run folder (earlyWindowControl), as on newer Forge.
// NOT checked yet against Forge 47's FMLConfig: look before the first run.
tasks.named("runClientGameTest") {
	doFirst {
		val f = file("build/run/clientGameTest/config/fml.toml")
		f.parentFile.mkdirs()
		val keys = mapOf("earlyWindowControl" to "false", "versionCheck" to "false")
		val lines = if (f.exists()) f.readLines().filter { l -> keys.keys.none { l.trimStart().startsWith(it) } } else listOf()
		f.writeText((lines + keys.map { "${it.key} = ${it.value}" }).joinToString("\n") + "\n")
	}
}
tasks.named<ProcessResources>("processGametestResources") {
	exclude("fabric.mod.json", "META-INF/neoforge.mods.toml")
}

System.getenv("PM_JAVA")?.let { home ->
	tasks.withType<JavaExec>().configureEach { setExecutable("$home/bin/java.exe") }
}

// Every version's jar in build/libs/<mod version>: the remapped jar with MixinExtras inside.
tasks.register<Copy>("collect") {
	from(tasks.named<Jar>("reobfJar").flatMap { it.archiveFile })
	into(rootProject.layout.buildDirectory.dir("libs/${sc.properties["mod.version"]}"))
}
