import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.XCFramework

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    compilerOptions {
        apiVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_3)
        languageVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_3)
    }

    jvm()
    android {
        namespace = "uk.ewancroft.needle.shared"
        compileSdk = 37
        minSdk = 26
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    val xcframework = XCFramework("NeedleShared")
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "NeedleShared"
            isStatic = true
            xcframework.add(this)
        }
    }

    applyDefaultHierarchyTemplate()

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.ktor.client.core)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
        // JVM and Android share the java.security signing key.
        val javaMain by creating { dependsOn(commonMain.get()) }
        jvmMain {
            dependsOn(javaMain)
            dependencies { implementation(libs.ktor.client.okhttp) }
        }
        androidMain {
            dependsOn(javaMain)
            dependencies { implementation(libs.ktor.client.okhttp) }
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
    }
}

// A sandbox is outside Gradle's view, so a run against one is never up to date.
tasks.withType<Test>().configureEach {
    val settings = listOf("STATE", "PROXY", "PLC_URL", "RESOLVER_URL", "CA_FILE")
        .map { providers.environmentVariable("NEEDLE_AIAB_$it").orElse("") }
    settings.forEachIndexed { index, value -> inputs.property("aiab$index", value) }
    outputs.upToDateWhen { settings.all { it.get().isEmpty() } }
}

// Manual check against the real read-only reference circles. Not part of any test run.
tasks.register<JavaExec>("readCircle") {
    group = "verification"
    description = "Reads public circles anonymously and prints counts, from a sandbox if one is configured."
    val test = kotlin.jvm().compilations.getByName("test")
    classpath(test.output.allOutputs, test.runtimeDependencyFiles!!)
    mainClass.set("uk.ewancroft.needle.shared.space.ReadCircleKt")
}
