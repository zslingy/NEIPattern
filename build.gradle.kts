plugins {
    id("com.gtnewhorizons.gtnhconvention")
}

version = providers.gradleProperty("releaseVersion").getOrElse("0.1.0")
// GTNH's generated Tags and mcmod.info read this extra property, rather than project.version.
extra["modVersion"] = version.toString()

tasks.withType<Test>().configureEach {
    enabled = false
}

fun gtnhDevJar(artifactId: String, version: String) = "com.github.GTNewHorizons:$artifactId:$version:dev"

val ae2Version: String by project
val gtnhLibVersion: String by project
val modularUi2Version: String by project
val neiVersion: String by project
val gregTechVersion: String by project
val ae2fcVersion: String by project
val neeVersion: String by project

repositories {
    exclusiveContent {
        forRepository { mavenCentral() }
        filter { includeModule("org.jetbrains", "annotations") }
    }
    exclusiveContent {
        forRepository { maven("https://jitpack.io") }
        filter { includeModule("com.github.Towdium", "PinIn") }
    }
}

dependencies {
    implementation("it.unimi.dsi:fastutil:8.5.18")
    // Pinyin matching for the target search box; shaded and relocated.
    shadowImplementation("com.github.Towdium:PinIn:1.6.0") { isTransitive = false }
    compileOnly("org.jetbrains:annotations:24.1.0")

    // Hard runtime requirements: the ME network and the pattern terminal we hang off.
    compileOnly(gtnhDevJar("Applied-Energistics-2-Unofficial", ae2Version))
    compileOnly(gtnhDevJar("NotEnoughItems", neiVersion))
    compileOnly(gtnhDevJar("ModularUI2", modularUi2Version))
    compileOnly(gtnhDevJar("GTNHLib", gtnhLibVersion))

    // Optional integrations, all accessed after an isModLoaded check.
    compileOnly(gtnhDevJar("GT5-Unofficial", gregTechVersion)) { isTransitive = false }
    compileOnly(gtnhDevJar("AE2FluidCraft-Rework", ae2fcVersion)) { isTransitive = false }
    compileOnly(gtnhDevJar("NotEnoughEnergistics", neeVersion)) { isTransitive = false }

    // Mixins with explicit MCP/SRG names do not need a refmap.
    compileOnly(project.extra["mixinProviderSpec"] as String)

    // Optional ECO bridge. The released jar is reobfuscated, so it is deobfuscated before it reaches the compiler,
    // exactly like a published :dev artifact. Nothing from it is bundled.
    compileOnly(rfg.deobf(files("libs/neoecoae-7.3.14.jar")))

    runtimeOnlyNonPublishable(gtnhDevJar("Applied-Energistics-2-Unofficial", ae2Version))
    runtimeOnlyNonPublishable(gtnhDevJar("GTNHLib", gtnhLibVersion))
    runtimeOnlyNonPublishable(gtnhDevJar("ModularUI2", modularUi2Version))
    runtimeOnlyNonPublishable(gtnhDevJar("NotEnoughItems", neiVersion))
    runtimeOnlyNonPublishable(gtnhDevJar("AE2FluidCraft-Rework", ae2fcVersion)) { isTransitive = false }
}
