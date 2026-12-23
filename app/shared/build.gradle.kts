import org.jetbrains.kotlin.gradle.plugin.mpp.apple.XCFramework

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.desktop)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.detekt)
    alias(libs.plugins.sqldelight)
}

val versionFile = rootProject.layout.projectDirectory.file("../VERSION")
val generatedVersionDir = layout.buildDirectory.dir("generated/source/appVersion/commonMain/kotlin")

val isDebugBuild = (project.findProperty("appDebug") as String?)?.toBoolean() ?: false
val devPort = (project.findProperty("devPort") as String?) ?: "4000"
// Explicit API base URL, e.g. to point a locally served WasmJs build at a
// hosted demo backend. Empty keeps the normal debug/production behaviour.
val apiBaseUrl = (project.findProperty("apiBaseUrl") as String?)?.trim()?.trimEnd('/') ?: ""
val generatedBuildFlagsDir =
    layout.buildDirectory.dir("generated/source/buildFlags/commonMain/kotlin")
val changelogFile = rootProject.layout.projectDirectory.file("../CHANGELOG.md")
val changelogResourceDir = layout.projectDirectory.dir("src/commonMain/composeResources/files")

val generateBuildFlagsKt =
    tasks.register("generateBuildFlagsKt") {
        description = "Generates BuildFlags for the App"
        group = "build"
        val debug = isDebugBuild
        val port = devPort
        val apiBase = apiBaseUrl
        val outputDir = generatedBuildFlagsDir.get().asFile

        inputs.property("isDebug", debug)
        inputs.property("devPort", port)
        inputs.property("apiBaseUrl", apiBase)
        outputs.dir(outputDir)

        doLast {
            val flagsFile = outputDir.resolve("com/iiitnr/inventoryapp/data/BuildFlags.kt")
            outputDir.deleteRecursively()
            flagsFile.parentFile.mkdirs()
            flagsFile.writeText(
                """
                package com.iiitnr.inventoryapp.data

                internal object BuildFlags {
                    const val IS_DEBUG = $debug
                    const val DEV_PORT = "$port"
                    const val API_BASE_URL = "$apiBase"
                }
                """.trimIndent() + "\n",
            )
        }
    }

val copyChangelog =
    tasks.register<Copy>("copyChangelogToComposeResources") {
        description = "Copies the repository-level CHANGELOG.md into Compose resources"
        group = "build"
        from(changelogFile)
        into(changelogResourceDir)
    }

val generateVersionKt =
    tasks.register("generateVersionKt") {
        description = "Generates Version for the App"
        group = "build"
        val versionInput = versionFile.asFile
        val versionOutputDir = generatedVersionDir.get().asFile

        inputs.file(versionInput)
        outputs.dir(versionOutputDir)

        doLast {
            val version =
                versionInput.readText().trim().takeIf { it.isNotBlank() }
                    ?: error("VERSION file is empty")
            val versionFile =
                versionOutputDir.resolve("com/iiitnr/inventoryapp/data/GeneratedVersion.kt")

            versionOutputDir.deleteRecursively()
            versionFile.parentFile.mkdirs()
            versionFile.writeText(
                """
                package com.iiitnr.inventoryapp.data

                internal object GeneratedVersion {
                    const val CURRENT_VERSION = "$version"
                }
                """.trimIndent() + "\n",
            )
        }
    }

kotlin {
    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }
    android {
        namespace = "com.iiitnr.inventoryapp.shared"
        compileSdk {
            version =
                release(37) {
                    minorApiLevel = 1
                }
        }
        androidResources { enable = true }
        withHostTest {}
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_25)
        }
    }

    val isMac = System.getProperty("os.name").lowercase().contains("mac")
    if (isMac) {
        val xcf = XCFramework("shared")
        val iosTargets = listOf(iosArm64(), iosSimulatorArm64())
        iosTargets.forEach {
            it.binaries.framework {
                baseName = "shared"
                isStatic = true
                xcf.add(this)
            }
        }
    }

    jvm {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_25)
        }
    }

    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs {
        browser {
        }
        binaries.executable()
    }

    sourceSets {
        val commonMain =
            sourceSets.getByName("commonMain") {
                kotlin.srcDir(generateVersionKt)
                kotlin.srcDir(generateBuildFlagsKt)

                dependencies {
                    implementation(libs.ui.tooling.preview)
                    implementation(libs.runtime)
                    implementation(libs.ui)
                    implementation(libs.foundation)
                    implementation(libs.material3)
                    implementation(libs.components.resources)

                    implementation(libs.material.icons.extended)

                    implementation(libs.ktor.client.core)
                    implementation(libs.ktor.client.content.negotiation)
                    implementation(libs.ktor.serialization.kotlinx.json)

                    implementation(libs.kotlinx.serialization.json)

                    implementation(libs.kotlinx.coroutines.core)

                    implementation(libs.navigation.compose)

                    implementation(libs.coil.compose)
                    implementation(libs.coil.network)
                    implementation(libs.qrose)
                    implementation(libs.sqldelight.runtime)
                    implementation(libs.sqldelight.coroutines.extensions)
                    implementation(libs.kotlinx.datetime)
                    implementation(libs.vico.compose)

                    implementation(libs.insert.koin.koin.compose)
                    implementation(libs.insert.koin.koin.compose.viewmodel)
                    implementation(libs.androidx.lifecycle.viewmodel.compose)
                }
            }

        val commonTest =
            sourceSets.getByName("commonTest") {
                dependencies {
                    implementation(kotlin("test"))
                    implementation(libs.kotlinx.coroutines.test)
                }
            }

        val androidMain =
            sourceSets.getByName("androidMain") {
                dependencies {
                    api("io.insert-koin:koin-android:${libs.versions.koin.get()}")
                    implementation(libs.kotlinx.coroutines.android)
                    implementation(libs.sqldelight.driver.android)
                    implementation(libs.ktor.client.android)
                    implementation(libs.androidx.activity.compose)
                    implementation(libs.androidx.datastore.preferences)
                    implementation(libs.androidx.credentials)
                    implementation(libs.androidx.credentials.play.services.auth)
                    implementation(libs.googleid)
                    implementation(libs.camerak.core)
                    implementation(libs.camerak.qr)
                    implementation(libs.moko.permissions)
                }
            }

        if (isMac) {
            val iosMain = findByName("iosMain") ?: create("iosMain")
            iosMain.dependsOn(commonMain)
            getByName("iosArm64Main").dependsOn(iosMain)
            getByName("iosSimulatorArm64Main").dependsOn(iosMain)
            iosMain.dependencies {
                implementation(libs.ktor.client.darwin)
                implementation(libs.sqldelight.driver.native)
                implementation(libs.camerak.core)
                implementation(libs.camerak.qr)
                implementation(libs.moko.permissions)
            }
        }

        val jvmTest = sourceSets.getByName("jvmTest")
        jvmTest.dependencies {
            implementation(
                "org.jetbrains.compose.ui:ui-test-junit4:${libs.versions.composeMultiplatform.get()}",
            )
            implementation(compose.desktop.currentOs)
        }

        val jvmMain =
            sourceSets.getByName("jvmMain") {
                dependencies {
                    implementation(libs.ktor.client.cio)
                    implementation(libs.sqldelight.driver.sqlite)
                    implementation(libs.kotlinx.coroutines.swing)
                }
            }

        val wasmJsMain =
            sourceSets.getByName("wasmJsMain") {
                dependencies {
                    implementation(libs.ktor.client.js)
                    implementation(libs.sqldelight.driver.web.worker)
                }
            }
    }
}

sqldelight {
    databases {
        create("AppDatabase") {
            packageName.set("com.iiitnr.inventoryapp.db")
        }
    }
}

compose.resources {
    packageOfResClass = "com.iiitnr.inventoryapp.shared"
}

tasks
    .matching {
        it.name.startsWith("prepareComposeResourcesTask") ||
            it.name.startsWith("copyNonXmlValueResources") ||
            it.name.startsWith("convertXmlValueResources") ||
            it.name.startsWith("generateResourceAccessors") ||
            it.name.startsWith("generateComposeResClass")
    }.configureEach {
        dependsOn(copyChangelog)
    }

detekt {
    buildUponDefaultConfig = true
    allRules = false
    config.setFrom(files("$rootDir/detekt.yml"))
    baseline = file("$rootDir/detekt-baseline.xml")
}

tasks.named("detekt") {
    dependsOn(
        "detektCommonMainSourceSet",
        "detektAndroidMainSourceSet",
        "detektJvmMainSourceSet",
        "detektWasmJsMainSourceSet",
    )
}

// SQLDelight generates its query classes into build/generated, and those names
// are dictated by the .sq schema (e.g. a `value` column becomes `value_`). They
// are build output, so keep them out of the static analysis.
tasks.matching { it.name.startsWith("detekt") }.configureEach {
    if (this is org.gradle.api.tasks.SourceTask) {
        setSource(source.filter { file -> !file.invariantSeparatorsPath.contains("/build/generated/") })
    }
}

ktlint {
    filter {
        exclude("**/build/**")
        exclude("**/generated/**")
    }
}

dependencies {
    val composeVersion = libs.versions.composeMultiplatform.get()
    add("androidRuntimeClasspath", "org.jetbrains.compose.ui:ui-tooling:$composeVersion")
}

// Coil 3.6.3 still declares skiko 0.150.1, but Compose Multiplatform 1.13 resolves
// 0.156.1. Drop Coil's stale declaration so the graph only asks for Compose's version
// instead of flagging the mismatch.
configurations.configureEach {
    withDependencies {
        filterIsInstance<org.gradle.api.artifacts.ExternalModuleDependency>()
            .filter { it.group == "io.coil-kt.coil3" }
            .forEach { it.exclude(group = "org.jetbrains.skiko", module = "skiko") }
    }
}

tasks.withType<Test>().configureEach {
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}
