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

// Before 1.19.3 the game does not ship JOML (it has its own com.mojang.math): the mod brings the version 1.19.3 ships,
// inside its jar (jar-in-jar) and on the dev run's class path
if (sc.current.parsed < "1.19.3") dependencies {
	implementation("org.joml:joml:1.10.5")
	"jarJar"("org.joml:joml:1.10.5")
	"additionalRuntimeClasspath"("org.joml:joml:1.10.5")
}

tasks.withType<JavaCompile>().configureEach {
	sourceCompatibility = "$javaVersion"
	targetCompatibility = "$javaVersion"
	// The plugin compiles with Java 17, which has no java.lang.foreign (video recording; on a Java 17 game it is left
	// unused by a runtime check). Compile with the build's own Java (25) and Java 17 bytecode, as the other loaders do.
	javaCompiler = javaToolchains.compilerFor { languageVersion = JavaLanguageVersion.of(25) }
	options.encoding = "UTF-8"
	options.compilerArgs.addAll(listOf("-Xmaxerrs", "3000"))
}

java {
	withSourcesJar()
}

// The resource steps shared by every loader: gradle/resources.gradle.kts.
extra["pm.props"] = mapOf("version" to "${sc.properties["mod.version"]}", "minecraft" to "${sc.properties["mod.mc_compat"]}",
	"java" to "$javaVersion", "loader" to sc.properties["deps.forge_min"])   // the lowest build checked to work
extra["pm.meta"] = listOf("META-INF/mods.toml")
extra["pm.drop"] = listOf("fabric.mod.json", "META-INF/neoforge.mods.toml")
// HudSuppressMixin: Forge 47 draws the HUD through ForgeGui's overlays (Gui.render is not called); Loader hides
// them with Forge's own RenderGuiEvent / RenderGuiOverlayEvent instead.
val skipped = (sc.properties.getOrNull("mixins.skip") ?: "").split(' ').filter { it.isNotEmpty() } + "HudSuppressMixin" +
	"ForgeCameraRollMixin"   // Forge 47 rolls the view by the pose stack (ComputeCameraAngles' roll), not Camera.setRotation(FFF)
extra["pm.skip"] = skipped
// Mixin's annotation processor (needed here for the SRG refmap) reads every @Mixin class it is given, so the mixins
// this version leaves out are not compiled at all.
sourceSets.main { skipped.forEach { java.exclude("com/itsthejimjam/photomode/mixin/$it.java") } }
extra["pm.oldDepth"] = true
extra["pm.triangle"] = false
extra["pm.legacyPost"] = sc.current.parsed < "1.21.5"
extra["pm.spirv"] = false
// The OpenGL stand-ins for the GPU layer (Minecraft before 1.21.2): not part of newer versions.
if (sc.current.parsed >= "1.21.5") sourceSets.main { java.exclude("com/itsthejimjam/photomode/legacy/**") }   // the GPU stand-ins serve up to 1.21.4
// Stand-ins for still older versions (see docs/porting-notes.md): GuiGraphics before 1.20, the registries before 1.19.3.
if (sc.current.parsed >= "1.20") sourceSets.main { java.exclude("com/itsthejimjam/photomode/legacy/GuiGraphics.java") }
// Java 17 has no java.lang.foreign: the video recorder's stand-ins on JNA (legacy/foreign) serve before 1.20.5
if (sc.current.parsed >= "1.20.5") sourceSets.main { java.exclude("com/itsthejimjam/photomode/legacy/foreign/**") }
// Studio items before 1.19.4 (no display entities): legacy/PropItem
if (sc.current.parsed >= "1.19.4") sourceSets.main { java.exclude("com/itsthejimjam/photomode/legacy/PropItem.java") }
if (sc.current.parsed >= "1.19.3") sourceSets.main { java.exclude("com/itsthejimjam/photomode/legacy/BuiltInRegistries.java", "com/itsthejimjam/photomode/legacy/Registries.java", "com/itsthejimjam/photomode/legacy/Joml.java", "com/itsthejimjam/photomode/legacy/DataValue.java") }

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
// Forge 47 finds a mod's mixins only in its jar's manifest (the dev run names them on the command line instead)
tasks.named<Jar>("jar") { manifest { attributes("MixinConfigs" to "photomode.mixins.json") } }

// Background test client, as build.neoforge.gradle.kts (test mod photomode_test on our harness, run folder
// build/run/clientGameTest). In the dev run the game has Mojang's names, so no refmap is needed for the test mixins.
apply(from = rootProject.file("gradle/testrun.gradle.kts"))
val gametest = sourceSets.create("gametest") {
	compileClasspath += sourceSets.main.get().output
	runtimeClasspath += sourceSets.main.get().output
}
// Shader-mod test runs (tools/bgtest.sh iris): other Forge mods (Oculus, Embeddium) ship with SRG names and the dev run
// has Mojang's, so their jars, put in build/run/clientGameTest/mods_srg, join the test run remapped by ModDevGradle
val srgMods = file("build/run/clientGameTest/mods_srg")
// (ModDevGradle 2.0.150's remapping configuration refuses plain files, so each jar is remapped by its RemapJar task)
srgMods.listFiles { f -> f.name.endsWith(".jar") }?.sortedBy { it.name }?.forEach { jar ->
	val remap = tasks.register<net.neoforged.moddevgradle.legacyforge.tasks.RemapJar>("remapSrgMod_" + jar.nameWithoutExtension.replace(Regex("[^A-Za-z0-9]"), "_")) {
		input.set(jar)
		obfuscation.configureSrgToNamedOperation(remapOperation)
		libraries.from(configurations["gametestCompileClasspath"])
		destinationDirectory.set(layout.buildDirectory.dir("mods_named"))
		archiveFileName.set(jar.name)
	}
	dependencies { "gametestRuntimeOnly"(files(remap.flatMap { it.archiveFile })) }
}
dependencies {   // the test mixins use MixinExtras too (the main jar carries it only inside, jar-in-jar)
	"gametestCompileOnly"("io.github.llamalad7:mixinextras-common:$mixinExtras")
	if (sc.current.parsed < "1.19.3") "gametestCompileOnly"("org.joml:joml:1.10.5")
	// the test run's classpath is the gametest set's: MixinExtras (a Forge mod there) must be on it to start
	"gametestRuntimeOnly"("io.github.llamalad7:mixinextras-forge:$mixinExtras")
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
// Checked in Forge 47.4.29's fmlloader: earlyWindowControl = false makes ImmediateWindowHandler log "splash screen is
// disabled" and use its DummyProvider; its only message box (tinyfd) is in fmlearlydisplay's DisplayWindow, not loaded then.
tasks.named("runClientGameTest") {
	doFirst {
		val f = file("build/run/clientGameTest/config/fml.toml")
		f.parentFile.mkdirs()
		val keys = mapOf("earlyWindowControl" to "false", "versionCheck" to "false")
		val lines = if (f.exists()) f.readLines().filter { l -> keys.keys.none { l.trimStart().startsWith(it) } } else listOf()
		f.writeText((lines + keys.map { "${it.key} = ${it.value}" }).joinToString("\n") + "\n")
		// Forge 40 never saves options.txt (its shutdown fails in ModConfig.save first), so each run started with the
		// game's defaults: vsync on. In the hidden test window vsync made every frame wait ~80 ms (12..13 fps, measured
		// 2026-12-18; 383 fps with it off). A new run folder gets vsync off and the 120 fps cap the other versions run at.
		val o = file("build/run/clientGameTest/options.txt")
		if (!o.exists()) o.writeText("enableVsync:false\nmaxFps:120\nresourcePacks:[]\n")
	}
}
tasks.named<ProcessResources>("processGametestResources") {
	exclude("fabric.mod.json", "META-INF/neoforge.mods.toml")
}
// Forge 47 leaves a mod's assets out without a pack.mcmeta ("Missing metadata in pack mod:photomode"): one per mod, with
// the game's own pack format (version.json's resource format: 1.18.2 8, 1.19.2 9, 1.20.1 15)
val packFormat = mapOf("1.18.2" to 8, "1.19.2" to 9, "1.20.1" to 15)[sc.current.version] ?: error("pack format of ${sc.current.version} not looked up")
for ((task, desc) in listOf("processResources" to "Photo Mode", "processGametestResources" to "Photo Mode tests")) {
	val dir = layout.buildDirectory.dir("pack-mcmeta/$task")
	val write = tasks.register("${task}PackMeta") {
		outputs.dir(dir)
		doLast {
			val f = dir.get().file("pack.mcmeta").asFile
			f.parentFile.mkdirs()
			f.writeText("{\"pack\": {\"description\": \"$desc\", \"pack_format\": $packFormat}}\n")
		}
	}
	tasks.named<ProcessResources>(task) { from(write) }
}

System.getenv("PM_JAVA")?.let { home ->
	// ModDevGradle gives the run a Java 17 launcher: cleared, or Gradle refuses the two together
	tasks.withType<JavaExec>().configureEach { javaLauncher.set(null as JavaLauncher?); setExecutable("$home/bin/java.exe") }
}

// Every version's jar in build/libs/<mod version>: the remapped jar with MixinExtras inside.
tasks.register<Copy>("collect") {
	from(tasks.named<Jar>("reobfJar").flatMap { it.archiveFile })
	into(rootProject.layout.buildDirectory.dir("libs/${sc.properties["mod.version"]}"))
}
