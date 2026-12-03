import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

/**
 * Release signing (Play upload key): keystore.properties locally (never committed), or SIGNING_*
 * environment variables on CI (.github/workflows/play.yml). Without either, release is unsigned.
 */
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun signingValue(key: String, env: String): String? =
    keystoreProps.getProperty(key) ?: providers.environmentVariable(env).orNull

/**
 * Every Play upload needs a higher version code. CI passes the commit count of main
 * (-PappVersionCode=…); local builds keep 1, the code of the first, manual upload.
 */
val appVersionCode: Int = providers.gradleProperty("appVersionCode").orNull
    ?.let { requireNotNull(it.toIntOrNull()) { "appVersionCode must be a number, got '$it'" } }
    ?: 1

android {
    namespace = "app.familytreeatlas"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "app.familytreeatlas"
        minSdk = 24
        targetSdk = 37
        versionCode = appVersionCode
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    androidResources {
        // Per-app language in Android 13+ settings: en, sr (Cyrillic), sr-Latn.
        generateLocaleConfig = true
        // Only the app's languages: library strings in other languages would mix with English
        // (dialogs half in German) and make Play list ~80 supported languages.
        localeFilters += listOf("en", "sr", "b+sr+Latn")
    }

    bundle {
        // Languages can be switched inside the app, so every language must be in the base APK.
        language { enableSplit = false }
    }

    signingConfigs {
        signingValue("storeFile", "SIGNING_STORE_FILE")?.let { path ->
            create("release") {
                storeFile = file(path)
                storePassword = signingValue("storePassword", "SIGNING_STORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "SIGNING_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "SIGNING_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            optimization {
                enable = true
                // Libraries are shrunk; the app's own code is kept as written (no reflection surprises).
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
    sourceSets {
        // Shared test files (GEDCOM and others) for instrumented tests.
        getByName("androidTest").assets.directories.add("../spec/fixtures")
    }
}

room {
    // Exported schemas are kept in git, so later versions can write tested migrations.
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(project(":core"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.exifinterface)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}
