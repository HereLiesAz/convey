import org.jetbrains.dokka.gradle.formats.DokkaFormatPlugin
import org.jetbrains.dokka.gradle.internal.InternalDokkaGradlePluginApi
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import java.util.Properties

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

// The group (and the `compose.conveyance` package) sits under JetBrains' `compose.*` namespace,
// which this project does not own. It is kept because renaming a published package breaks every
// consumer's imports; docs/RELEASING.md records the decision and the risk.
group = "compose.conveyance"

// One source of truth for the artifact version: version.properties at the repository root
// (versionMajor.versionMinor.versionPatch; versionBuild is a per-compilation counter and is
// deliberately not part of the version). A release build overrides it with
// -PconveyVersion=<value>: JitPack passes its $VERSION, spelled the way JitPack spells the tag
// (see jitpack.yml), and .github/workflows/publish-packages.yml passes the tag after checking it
// equals version.properties. Any other build is a development build of the file's version.
val conveyVersionFile = rootProject.file("version.properties")
val conveyFileVersion: String = Properties().let { props ->
    conveyVersionFile.inputStream().use { props.load(it) }
    fun part(key: String): Int = props.getProperty(key)?.trim()?.toIntOrNull()
        ?: error("$key in ${conveyVersionFile.path} must be a whole number")
    "${part("versionMajor")}.${part("versionMinor")}.${part("versionPatch")}"
}
version = (findProperty("conveyVersion") as String?)?.takeIf { it.isNotBlank() }
    ?: "$conveyFileVersion-SNAPSHOT"

// Licence texts that must travel with the binaries: WordNet's licence requires its notice on ALL
// copies, and the SIL OFL requires its text to accompany the font. They are copied into two
// generated resource roots, one per packaging mechanism:
//  - `javaResources` goes into commonMain's Java resources, so the desktop jar and the Android
//    library carry them under META-INF/licenses/compose.conveyance/. Kotlin/Native and wasmJs
//    klibs have no slot for plain resources.
//  - `composeResources` goes in as an extra Compose Resources root, so every target that bundles
//    the font (wasmJs and iOS included) bundles the texts beside it, at files/licenses/.
val conveyLicenseDir = layout.buildDirectory.dir("generated/conveyLicenses").get().asFile
val conveyLicenseTexts = listOf(
    rootProject.file("LICENSE"),
    file("docs/THIRD_PARTY_NOTICES.md"),
    file("docs/Azrienoch-OFL.txt"),
)
val prepareLicenseResources = tasks.register<Sync>("prepareLicenseResources") {
    val texts = conveyLicenseTexts
    into(conveyLicenseDir)
    from(texts) { into("javaResources/META-INF/licenses/compose.conveyance") }
    from(texts) { into("composeResources/files/licenses") }
    // customDirectory replaces the module's own composeResources root rather than adding to it, so
    // the real resources (the Azrienoch font behind Res.font.azrienoch_vf) travel in the same root.
    from(file("src/commonMain/composeResources")) { into("composeResources") }
}
val licenseJavaResources = files(conveyLicenseDir.resolve("javaResources")).builtBy(prepareLicenseResources)

compose.resources {
    customDirectory(
        "commonMain",
        layout.dir(prepareLicenseResources.map { it.destinationDir.resolve("composeResources") }),
    )
}

// Staging switch for retiring the `expressiveShape` source-set split (see below). Off by default:
// the build is unchanged. With -PconveyRetireExpressiveShapeSplit=true, commonMain compiles
// src/expressiveShapeMain and depends on graphics-shapes, for every target, so
// `:convey:compileKotlinWasmJs` and `:convey:compileKotlinIosSimulatorArm64` show whether the
// split is still needed. Once those compile, delete this switch, the `group("expressiveShape")`
// block and the `else` branch, and move src/expressiveShapeMain's files into commonMain.
val retireExpressiveShapeSplit: Boolean =
    providers.gradleProperty("conveyRetireExpressiveShapeSplit").map { it.toBoolean() }.getOrElse(false)

kotlin {
    // AGP 9's `com.android.kotlin.multiplatform.library` plugin: one variant, no `android {}`
    // block, no BuildConfig (see androidMain's ConveyViolation.android.kt for the debug/release
    // signal that replaced `BuildConfig.DEBUG`). It publishes its single variant on its own, so
    // there is no `publishLibraryVariants`/`singleVariant` step.
    androidLibrary {
        namespace = "compose.conveyance"
        compileSdk {
            version = release(libs.versions.compileSdk.get().toInt()) { minorApiLevel = 2 }
        }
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
    //
    // Declared only on a macOS host (or with -PconveyIosTargets=true). Kotlin/Native cannot build
    // them anywhere else, and kotlin.native.ignoreDisabledTargets only skips their compile tasks:
    // the declared targets still make commonMain's metadata transform resolve every dependency's
    // iOS variant. conveyance-core's JitPack build (Linux) advertises iosarm64 variants with no
    // klib behind them, so on Linux `:convey:build` failed in transformCommonMainDependenciesMetadata
    // ("Could not find conveyance-core-iosarm64-0.5.5.jar"). A Linux build produces no iOS
    // artifacts either way; this only stops it asking for ones that do not exist.
    val iosTargets = providers.gradleProperty("conveyIosTargets").map { it.toBoolean() }
        .getOrElse(System.getProperty("os.name").startsWith("Mac", ignoreCase = true))
    if (iosTargets) {
        iosArm64()
        iosSimulatorArm64()
    }

    jvm("desktop")

    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    applyDefaultHierarchyTemplate {
        common {
            if (!retireExpressiveShapeSplit) {
                group("expressiveShape") {
                    // Not `withAndroidTarget()`: that matches only the classic `KotlinAndroidTarget`,
                    // which the `com.android.kotlin.multiplatform.library` target is not -- it would
                    // silently leave the Android variant without ConveyExpressiveShape.
                    withCompilations { it.platformType == KotlinPlatformType.androidJvm }
                    withJvm()
                }
            }
        }
    }

    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs {
        browser {
            testTask {
                useKarma {
                    // Declared here, not only in karma.config.d/no-sandbox.js: on this toolchain the
                    // generated Karma config launched plain `ChromeHeadless`, which cannot start its
                    // sandbox on an Ubuntu runner (no unprivileged user namespaces), "has not captured
                    // in 60000 ms", and the task then fails with "did not discover any tests".
                    useChromeHeadlessNoSandbox()
                }
            }
        }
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
                implementation(libs.compose.material3)
                implementation(compose.components.resources)
                implementation(libs.kotlinx.coroutines.core)
                // The Act model (Act, Gate, ActEmphasis, Verb, Reversal) from HereLiesAz/Conveyance.
                // `api`: ConveyOffer(act = ...) and the mapping functions in ConveyAct.kt take and
                // return its types, so a consumer compiles against them too. Core has no runtime
                // dependency of its own. It is compiled by Kotlin 2.4.21; this module's 2.5.0 reads it.
                api(libs.conveyance.core)
            }
            resources.srcDir(licenseJavaResources)
            if (retireExpressiveShapeSplit) {
                kotlin.srcDir("src/expressiveShapeMain/kotlin")
                dependencies {
                    implementation(libs.androidx.graphics.shapes)
                    implementation(libs.androidx.collection)
                }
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
        // The pin is now Kotlin 2.5.0; the split is kept as it was and has NOT been re-tested
        // against wasmJs/iOS. -PconveyRetireExpressiveShapeSplit=true (see the switch near the top
        // of this file) builds without it, which is that test.
        // Created by the `expressiveShape` group declared with `applyDefaultHierarchyTemplate`
        // above, so android+desktop share it while iOS and wasmJs keep the default template.
        if (!retireExpressiveShapeSplit) {
            val expressiveShapeMain by getting {
                dependencies {
                    implementation(libs.androidx.graphics.shapes)
                    implementation(libs.androidx.collection)
                }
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
            // Maven reads several <license> entries as alternatives; here each one covers a
            // different part of the artifact, which each `comments` says. The full texts are in
            // META-INF/licenses/compose.conveyance/ (see prepareLicenseResources above).
            licenses {
                license {
                    name.set("Apache License 2.0")
                    url.set("https://www.apache.org/licenses/LICENSE-2.0")
                    distribution.set("repo")
                    comments.set(
                        "This library's source code, including its port of the Material 3 Expressive " +
                        "shape geometry (Copyright The Android Open Source Project, Apache 2.0)."
                    )
                }
                license {
                    name.set("Princeton WordNet 3.0 License")
                    url.set("https://wordnet.princeton.edu/license-and-commercial-use")
                    distribution.set("repo")
                    comments.set(
                        "Only the WordNet-derived verb and noun lexicon data embedded in the " +
                        "kinetic-typography classifiers. The notice must accompany all copies."
                    )
                }
                license {
                    name.set("SIL Open Font License 1.1")
                    url.set("https://scripts.sil.org/OFL")
                    distribution.set("repo")
                    comments.set(
                        "Only the bundled Azrienoch typeface, a Modified Version of Roboto Flex."
                    )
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

// A failing test's own message (the measured value an assertion printed) belongs in the CI log:
// the default short format prints only the exception class and line, and the uploaded reports
// are an artifact that is not always reachable.
tasks.withType<Test>().configureEach {
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
