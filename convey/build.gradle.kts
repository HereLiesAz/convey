import org.jetbrains.dokka.gradle.formats.DokkaFormatPlugin
import org.jetbrains.dokka.gradle.internal.InternalDokkaGradlePluginApi
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKmpLibrary)
    alias(libs.plugins.jetbrainsCompose)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.dokka)
    `maven-publish`
}

// GitHub wikis render Markdown (via Gollum), not a static HTML site with its own CSS/JS assets --
// Dokka's default output. This registers GitHub-Flavored-Markdown as an additional Dokka output
// format (`dokkaGenerateMarkdown`) so the API reference can be pushed straight into the wiki repo
// (see .github/workflows/publish-docs.yml). HTML output (`dokkaGenerateHtml`) is untouched.
@OptIn(InternalDokkaGradlePluginApi::class)
abstract class DokkaMarkdownPlugin : DokkaFormatPlugin(formatName = "markdown") {
    override fun DokkaFormatPlugin.DokkaFormatPluginContext.configure() {
        project.dependencies {
            dokkaPlugin(dokka("gfm-plugin"))
            formatDependencies.dokkaPublicationPluginClasspathApiOnly.dependencies.addLater(
                dokka("gfm-template-processing-plugin")
            )
        }
    }
}
apply<DokkaMarkdownPlugin>()

group = "compose.conveyance"
// Overridable via -PconveyVersion=<value>: JitPack passes its $VERSION (see jitpack.yml), CI its
// short SHA (see .github/workflows/publish-packages.yml). "1.0.0" only applies to a local build.
version = (findProperty("conveyVersion") as String?) ?: "1.0.0"

kotlin {
    // AGP 9's `com.android.kotlin.multiplatform.library` plugin: one variant, no `android {}`
    // block, no BuildConfig (see androidMain's ConveyViolation.android.kt for the debug/release
    // signal that replaced `BuildConfig.DEBUG`). It publishes its single variant on its own, so
    // there is no `publishLibraryVariants`/`singleVariant` step.
    androidLibrary {
        namespace = "compose.conveyance"
        compileSdk = libs.versions.compileSdk.get().toInt()
        minSdk = libs.versions.minSdk.get().toInt()
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
        // Compose Multiplatform packages this library's Compose resources (the bundled Azrienoch
        // font, `conveyTypeFontFamily`) into the AAR only when the androidLibrary target's own
        // resource support is on; it is off by default under this plugin. Without it an Android
        // consumer cannot load the font. See the Compose Multiplatform resources setup guide,
        // "Resources in the androidLibrary target".
        androidResources {
            enable = true
        }
        // Runs commonTest on the JVM for Android, as `testDebugUnitTest` did under the classic
        // plugin; the new plugin does nothing with that source set unless asked.
        withHostTest {}
    }

    // iosX64 (the Intel simulator target) dropped out with this Compose Multiplatform bump --
    // 1.12.0 doesn't publish org.jetbrains.compose.*:*-iosx64 artifacts at all (confirmed: 404 on
    // Maven Central where iosarm64/iossimulatorarm64 both 200), consistent with the wider industry
    // having moved off Intel Macs. iosArm64 (real device) + iosSimulatorArm64 (Apple Silicon
    // simulator) is the modern KMP pair.
    iosArm64()
    iosSimulatorArm64()

    jvm("desktop")

    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    applyDefaultHierarchyTemplate {
        common {
            group("expressiveShape") {
                // Not `withAndroidTarget()`: that matches only the classic `KotlinAndroidTarget`,
                // which the `com.android.kotlin.multiplatform.library` target is not -- it would
                // silently leave the Android variant without ConveyExpressiveShape.
                withCompilations { it.platformType == KotlinPlatformType.androidJvm }
                withJvm()
            }
        }
    }

    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs {
        browser()
        // Compose Multiplatform 1.12's `checkComposeUiTestConfigurationForWasmJs` fails the build
        // without an executable binary: Compose UI tests need the webpack bundle that carries the
        // Skiko runtime (CMP-4906).
        binaries.executable()
    }

    sourceSets {
        val commonMain by getting {
            dependencies {
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.animation)
                implementation(compose.animationGraphics)
                implementation(compose.ui)
                implementation(compose.material3)
                implementation(compose.components.resources)
                implementation(libs.kotlinx.coroutines.core)
            }
        }

        val commonTest by getting {
            dependencies {
                implementation(libs.kotlin.test)
                implementation(libs.kotlinx.coroutines.test)
            }
        }

        // `androidx.graphics:graphics-shapes` (ConveyExpressiveShape.kt's dependency, the real
        // M3 Expressive polygon geometry) publishes a wasmJs klib compiled by Kotlin 2.2.0
        // (confirmed via its klib manifest's `compiler_version`), which failed to link against
        // the Kotlin 2.1.20 compiler this project was then pinned to, with a blanket
        // "Unresolved reference" across the whole androidx.graphics.shapes package -- verified
        // for real, not assumed: `:convey:compileKotlinWasmJs` failed this way with the dependency
        // in commonMain, while the Android and desktop compiles were clean against the same
        // dependency (JVM classfiles don't have this klib-ABI version coupling). So this source
        // set carries `graphics-shapes` and ConveyExpressiveShape.kt for android+desktop only.
        // The pin is now Kotlin 2.4.21; the split is kept as it was and has NOT been re-tested
        // against wasmJs/iOS -- see AGENTS.md's note on the wasmJs gap.
        // Created by the `expressiveShape` group declared with `applyDefaultHierarchyTemplate`
        // above, so android+desktop share it while iOS and wasmJs keep the default template.
        val expressiveShapeMain by getting {
            dependencies {
                implementation("androidx.graphics:graphics-shapes:1.1.0")
                implementation(libs.androidx.collection)
            }
        }

        val androidMain by getting {
            dependencies {
                implementation(libs.kotlinx.coroutines.android)
            }
        }

        val desktopMain by getting {
            dependencies {
                implementation(compose.desktop.currentOs)
            }
        }

        // Compose UI tests (`runComposeUiTest`) run on the desktop target only: they need a real
        // Skiko-backed host, which JVM-for-Android host tests and the wasmJs browser test do not
        // provide here without extra scaffolding (Robolectric / a Chrome binary).
        val desktopTest by getting {
            dependencies {
                @OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)
                implementation(compose.uiTest)
            }
        }
    }
}

publishing {
    publications.withType<MavenPublication> {
        pom {
            name.set("Convey")
            description.set(
                "A Compose Multiplatform design system built on the Conveyance Manifesto. " +
                "Every element earns its place. Motion is grammar. Shape is signal."
            )
            url.set("https://github.com/HereLiesAz/convey")
            licenses {
                license {
                    name.set("Apache License 2.0")
                    url.set("https://www.apache.org/licenses/LICENSE-2.0")
                }
            }
        }
    }

    // GitHub Packages, alongside JitPack (see jitpack.yml): JitPack's coordinate-relocation step rewrites Gradle
    // Module Metadata's `files[].url` for a classified artifact (this module's wasmJs
    // Compose-resources zip, published as `<artifact>-<version>-kotlin_resources.kotlin_resources.zip`)
    // down to a generic `<artifact>-<version>.zip` that doesn't actually exist -- Gradle trusts
    // that metadata and never even requests the real file, so a JitPack-resolved consumer's
    // Compose resources (this library's own bundled Azrienoch font, for instance) never get
    // bundled, silently, with no build-time signal that anything is missing. GitHub Packages
    // publishes exactly what this build produces, verbatim, with no relocation step to mangle.
    repositories {
        maven {
            name = "GitHubPackages"
            url = uri("https://maven.pkg.github.com/HereLiesAz/convey")
            credentials {
                username = System.getenv("GITHUB_ACTOR")
                password = System.getenv("GITHUB_TOKEN")
            }
        }
    }
}
