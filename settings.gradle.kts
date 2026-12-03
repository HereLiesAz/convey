pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}

plugins {
    // Compose Hot Reload needs the JetBrains Runtime (an OpenJDK fork with enhanced class
    // redefinition) to actually reload code live; this lets Gradle auto-provision it rather than
    // requiring a JBR already installed on the machine running `:dev-app:hotRunJvm`.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "conveyance-convey"

// Compose Multiplatform 1.12.2 and Compose Hot Reload 1.3.0 are release builds on Maven Central
// (the plugin POMs and the compose runtime POM answer 200 there). The old
// maven.pkg.jetbrains.space/public/p/compose/dev repo only carried pre-release builds and did not
// answer when probed (status 000 through a proxy, so a proxy block was not ruled out). If a bump to
// a -dev build needs a JetBrains dev repo, add
// maven("https://packages.jetbrains.team/maven/p/cmp/dev") to both blocks, not the old URL.
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        // conveyance-core (HereLiesAz/Conveyance) is published through JitPack. The filter keeps
        // every other dependency off JitPack, so a missing artifact elsewhere is never looked up
        // (or substituted) there.
        maven("https://jitpack.io") {
            content { includeGroupByRegex("com\\.github\\.HereLiesAz.*") }
        }
    }
}

include(":convey")
// Dev-loop modules are never published. JitPack sets JITPACK=true; skipping them there keeps the
// publishing build from configuring an application module and the Hot Reload plugin it never uses.
if (System.getenv("JITPACK") == null) {
    include(":dev-app")
    include(":android-dev-app")
    include(":hotswap")
}
