import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsEnvSpec

// Shared logic for Android and web (SPEC §4.1): model, GEDCOM, tree layout, merge. No UI.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    android {
        namespace = "app.familytreeatlas.core"
        compileSdk { version = release(37) }
        minSdk = 24
        // Must match :app (Java 11), otherwise inline functions from core can't be inlined there.
        compilerOptions { jvmTarget.set(JvmTarget.JVM_11) }
        withHostTest {}
    }

    js {
        outputModuleName = "familytreeatlas-core"
        // Node is enough for the prototype and tests; browser() is added with the web app (phase 7).
        nodejs {
            // Whole-tree layout tests take 1-2 s locally, near Mocha's 2 s default; CI runners are slower.
            testTask { useMocha { timeout = "30s" } }
        }
        useEsModules()
        binaries.library()
        generateTypeScriptDefinitions()
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.serialization.json)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        getByName("androidHostTest").dependencies {
            // Checks that TreeJson output matches spec/schema/tree.schema.json.
            implementation(libs.json.schema.validator)
        }
    }
}

// SPEC §14 risk 3: plain JavaScript must be able to import the built library and call it.
// Uses the Node.js that Kotlin/JS downloads, so no system Node is needed.
val nodeExecutable = the<NodeJsEnvSpec>().executable
val jsSmokeTest = tasks.register<Exec>("jsSmokeTest") {
    group = "verification"
    description = "Imports the production JS library from Node.js and calls the exported API."
    dependsOn("jsNodeProductionLibraryDistribution", ":kotlinNodeJsSetup")
    val node = nodeExecutable
    workingDir = projectDir
    // Node expands the glob itself (Node 21+).
    argumentProviders.add { listOf("--test", "js-smoke/*.test.mjs") }
    doFirst { executable = node.get() }
}

tasks.named("check") { dependsOn(jsSmokeTest) }
