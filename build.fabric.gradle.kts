plugins {
	id("dev.kikugie.loom-back-compat")   // the right Loom for the Minecraft version
}

version = "${sc.properties["mod.version"]}+${sc.current.version}"
base.archivesName = "${sc.properties["mod.id"]}-fabric"

val javaVersion = if (sc.current.parsed >= "26.1") 25 else if (sc.current.parsed >= "1.20.5") 21 else 17

// Loom puts LWJGL 3.3.2 on the class path when Gradle's own Java is 19 or later and the game's LWJGL is older (1.20.1:
// 3.3.1). The real game runs 3.3.1 (the launcher gives it Java 17), and Sodium 0.5.13 refuses any other LWJGL at start
// (a message box). Loom reads the Java it plans for from this property: 17, as the launcher.
if (sc.current.parsed >= "1.20" && sc.current.parsed < "1.20.2") extra["fabric.loom.runtimeJavaCompatibilityVersion"] = "17"

dependencies {
	minecraft("com.mojang:minecraft:${sc.current.version}")
	loomx.applyMojangMappings()
	modImplementation("net.fabricmc:fabric-loader:${sc.properties["deps.fabric_loader"]}")
	modImplementation("net.fabricmc.fabric-api:fabric-api:${sc.properties["deps.fabric_api"]}")
	// Before 1.19.3 the game does not ship JOML (it has its own com.mojang.math): the mod brings the version 1.19.3 ships.
	if (sc.current.parsed < "1.19.3") {
		implementation("org.joml:joml:1.10.5")
		include("org.joml:joml:1.10.5")
	}
}

java {
	withSourcesJar()
}

// The OpenGL stand-ins for the GPU layer (Minecraft before 1.21.5): not part of newer versions.
if (sc.current.parsed >= "1.21.5") sourceSets.main { java.exclude("com/itsthejimjam/photomode/legacy/**") }
// Stand-ins for still older versions (see docs/porting-notes.md): GuiGraphics before 1.20, the registries before 1.19.3.
if (sc.current.parsed >= "1.20") sourceSets.main { java.exclude("com/itsthejimjam/photomode/legacy/GuiGraphics.java") }
// Java 17 has no java.lang.foreign: the video recorder's stand-ins on JNA (legacy/foreign) serve before 1.20.5
if (sc.current.parsed >= "1.20.5") sourceSets.main { java.exclude("com/itsthejimjam/photomode/legacy/foreign/**") }
// Studio items before 1.19.4 (no display entities): legacy/PropItem
if (sc.current.parsed >= "1.19.4") sourceSets.main { java.exclude("com/itsthejimjam/photomode/legacy/PropItem.java") }
if (sc.current.parsed >= "1.19.3") sourceSets.main { java.exclude("com/itsthejimjam/photomode/legacy/BuiltInRegistries.java", "com/itsthejimjam/photomode/legacy/Registries.java", "com/itsthejimjam/photomode/legacy/Joml.java", "com/itsthejimjam/photomode/legacy/DataValue.java") }

tasks.withType<JavaCompile>().configureEach {
	if (javaVersion >= 22) options.release = javaVersion
	else {   // java.lang.foreign (video recording) is a preview in Java 21: there, but only "release" builds refuse it
		sourceCompatibility = "$javaVersion"
		targetCompatibility = "$javaVersion"
	}
	options.compilerArgs.addAll(listOf("-Xmaxerrs", "3000"))
}

// The resource steps shared by every loader: gradle/resources.gradle.kts.
extra["pm.props"] = mapOf("version" to "${sc.properties["mod.version"]}", "minecraft" to "${sc.properties["mod.mc_compat"]}", "java" to "$javaVersion")
extra["pm.meta"] = listOf("fabric.mod.json")
extra["pm.drop"] = listOf("META-INF/neoforge.mods.toml", "META-INF/mods.toml")
extra["pm.skip"] = (sc.properties.getOrNull("mixins.skip") ?: "").split(' ').filter { it.isNotEmpty() } + "ForgeStopMixin" + "ForgeTickMixin" + "ForgeCameraRollMixin"   // Forge only
extra["pm.oldDepth"] = sc.current.parsed < "26.2"
extra["pm.triangle"] = sc.current.parsed >= "26.4"
extra["pm.legacyPost"] = sc.current.parsed < "1.21.5"
extra["pm.postQuad"] = sc.current.parsed >= "1.21.5" && sc.current.parsed < "1.21.10"
extra["pm.spirv"] = sc.current.parsed >= "26.3"
apply(from = rootProject.file("gradle/resources.gradle.kts"))

tasks.withType<Jar>().configureEach {
	from(rootProject.file("LICENSE")) { rename { "${it}_photomode" } }
}

// The test client runs on Fabric's own client game test API, or on our copy of it (the "harness", see
// docs/porting-notes.md) when PM_HARNESS is set; the copy's sources and mixins only go in then.
val harness = System.getenv("PM_HARNESS") != null || sc.current.parsed < "1.21.4"   // Fabric API has the client game test API since 1.21.4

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

// A test run never opens a window: not the loader's error window either, nor a mod's own message box (Sodium's start-up
// checks): the test agent (gradle/testrun.gradle.kts, src/testagent) keeps those shut.
apply(from = rootProject.file("gradle/testrun.gradle.kts"))
loom.runs.configureEach {
	property("fabric.noGui", "true")
	vmArg("-javaagent:${extra["pm.agentJar"]}")
	// 1.21.11's test API can't follow the packets of the test's own server and says to set this.
	if (System.getenv("PM_MP") != null && sc.current.parsed < "26.1") property("fabric.client.gametest.disableNetworkSynchronizer", "true")
}

if (harness) {
	// Fabric's runner stays off (its mixins apply only with -Dfabric.client.gametest); ours is switched on instead.
	afterEvaluate {
		loom.runs.named("clientGameTest") {
			val props = systemProperties.get().filterKeys { !it.startsWith("fabric.client.gametest") }
			systemProperties.set(props + ("pm.harness" to "1"))
		}
	}
	// This version's own sources are not rewritten (the active one): the test sources go through a copy that names our API.
	if (sc.current.isActive) {
		val copy = tasks.register<Sync>("harnessSources") {
			from(rootProject.file("src/gametest/java"))
			into(layout.buildDirectory.dir("generated/harness/gametest/java"))
			filter { it.replace("net.fabricmc.fabric.api.client.gametest.v1", "com.itsthejimjam.photomode.test.harness") }
		}
		sourceSets.matching { it.name == "gametest" }.configureEach { java.setSrcDirs(listOf(copy.map { it.destinationDir })) }
		tasks.matching { it.name == "compileGametestJava" }.configureEach { dependsOn(copy) }
	}
} else {
	sourceSets.matching { it.name == "gametest" }.configureEach { java.exclude("**/test/harness/**") }
}
// PM_HARNESS_ONLY=1: compile only the harness (for a version whose port of the mod is not done yet):
// "./gradlew :1.21.1-fabric:compileGametestJava" with it set builds nothing but test/harness/**.
if (System.getenv("PM_HARNESS_ONLY") != null) {
	sourceSets.matching { it.name == "main" }.configureEach { java.exclude("**") }
	sourceSets.matching { it.name == "gametest" }.configureEach { java.include("**/test/harness/**") }
}
tasks.matching { it.name == "processGametestResources" }.configureEach {
	inputs.property("pmHarness", harness)   // so switching the harness on / off re-copies fabric.mod.json
	(this as ProcessResources).exclude("META-INF/neoforge.mods.toml", "META-INF/mods.toml")
	filesMatching("fabric.mod.json") { filter { line -> if (!harness && "photomode-harness" in line) "" else line } }
}

// PM_JAVA=<java folder>: the test client runs on that Java (what players of the version have), and
// "-Pcheck21" compiles with its javac, to see that nothing newer is used.
System.getenv("PM_JAVA")?.let { home ->
	tasks.withType<JavaExec>().configureEach { setExecutable("$home/bin/java.exe") }
	if (providers.gradleProperty("check21").isPresent) tasks.withType<JavaCompile>().configureEach {
		options.isFork = true
		options.forkOptions.executable = "$home/bin/javac.exe"
		options.release = javaVersion
		// (Java 21's foreign-function API is a preview there; a Java 17 release has no preview to switch on)
		if (javaVersion == 21) options.compilerArgs.addAll(listOf("--enable-preview", "-Xlint:-preview"))
	}
}

// Every version's jar in build/libs/<mod version>.
tasks.register<Copy>("collect") {
	from(loomx.modJar.flatMap { it.archiveFile })
	into(rootProject.layout.buildDirectory.dir("libs/${sc.properties["mod.version"]}"))
}
