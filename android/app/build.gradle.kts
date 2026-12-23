import java.util.Properties
import com.google.gms.googleservices.GoogleServicesPlugin.GoogleServicesPluginConfig
import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}
if (file("src/backendLive/google-services.json").isFile) {
    apply(plugin = "com.google.gms.google-services")
    extensions.configure<GoogleServicesPluginConfig> {
        missingGoogleServicesStrategy = MissingGoogleServicesStrategy.IGNORE
    }
}
val deploymentFile = file("src/deployment/server.properties")
val deployment = Properties().apply {
    if (deploymentFile.isFile) deploymentFile.inputStream().use(::load)
}
val backendValidation = deployment.getProperty("validation", "true") == "true"
val signValues = listOf("MUNASSIQ_KEYSTORE_FILE", "MUNASSIQ_STORE_PASSWORD", "MUNASSIQ_KEY_ALIAS", "MUNASSIQ_KEY_PASSWORD")
    .map { providers.environmentVariable(it).orNull }
val unsigned = providers.gradleProperty("munassiq.unsigned").orNull == "true"
val reservedCode = providers.gradleProperty("munassiq.versionCode").orNull?.let {
    requireNotNull(it.toIntOrNull()?.takeIf { code -> code in 1..2100000000 }) { "Invalid Android version code" }
}
fun quoted(value: String) = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "org.munassiq.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "org.munassiq.app"
        minSdk = 24
        targetSdk = 35
        versionCode = reservedCode ?: 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    flavorDimensions += listOf("edition", "mode")
    productFlavors {
        create("backend") { dimension = "edition" }
        create("telegram") {
            dimension = "edition"
            applicationIdSuffix = ".telegram"
        }
        create("live") { dimension = "mode" }
        create("demo") {
            dimension = "mode"
            applicationIdSuffix = ".demo"
        }
    }
    sourceSets {
        maybeCreate("backendLive").apply {
            res.srcDir(if (deploymentFile.isFile) "src/deployment/res" else "src/validation/res")
        }
        maybeCreate("telegramLive")
        maybeCreate("testTelegram")
    }
    buildFeatures { compose = true; buildConfig = true }
    lint {
        // Existing warnings are frozen in the baseline; only new issues fail lint.
        // Regenerate by deleting lint-baseline.xml and running the lint tasks
        // with -Dlint.baselines.continue=true (see docs/handoff.md).
        baseline = file("lint-baseline.xml")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    if (!unsigned && signValues.all { !it.isNullOrBlank() }) {
        signingConfigs {
            create("distribution") {
                storeFile = file(signValues[0]!!)
                storePassword = signValues[1]
                keyAlias = signValues[2]
                keyPassword = signValues[3]
            }
        }
        buildTypes["release"].signingConfig = signingConfigs["distribution"]
    }
}

androidComponents {
    beforeVariants(selector().withFlavor("edition" to "backend").withFlavor("mode" to "demo")) {
        it.enable = false
    }
    onVariants(selector().withFlavor("edition" to "telegram").withFlavor("mode" to "live").withBuildType("debug")) { variant ->
        variant.applicationId.set("org.munassiq.app.telegram.preview")
    }
    onVariants(selector().withFlavor("edition" to "backend").withFlavor("mode" to "live")) { variant ->
        // The default debug configuration is safe on a fresh checkout.
        variant.manifestPlaceholders.put("serverHost", deployment.getProperty("server.host", "192.0.2.1"))
        variant.manifestPlaceholders.put("verifyAppLinks", deployment.getProperty("verify.links", "false"))
        variant.buildConfigFields?.put("SERVER_ORIGIN", com.android.build.api.variant.BuildConfigField(
            "String", quoted(deployment.getProperty("server.origin", "https://192.0.2.1")), null))
        variant.buildConfigFields?.put("MAP_TILES", com.android.build.api.variant.BuildConfigField(
            "String", quoted(deployment.getProperty("maps.tiles", "")), null))
        variant.buildConfigFields?.put("IS_VALIDATION", com.android.build.api.variant.BuildConfigField(
            "boolean", backendValidation, null))
    }
}
tasks.configureEach {
    if (name == "preBackendLiveReleaseBuild") {
        doFirst { check(!backendValidation) { "Backend release requires real deployment configuration." } }
    }
    val releasePreBuild = name in listOf("preBackendLiveReleaseBuild", "preTelegramLiveReleaseBuild", "preTelegramDemoReleaseBuild")
    if (releasePreBuild && !unsigned) {
        doFirst {
            check(signValues.all { !it.isNullOrBlank() }) { "Configure Android signing or explicitly request an unsigned candidate." }
        }
    }
}
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.04.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")
    add("backendLiveImplementation", "androidx.room:room-runtime:2.7.1")
    add("backendLiveImplementation", "androidx.room:room-ktx:2.7.1")
    add("kspBackendLive", "androidx.room:room-compiler:2.7.1")
    constraints {
        add("kspBackendLive", "com.google.guava:guava:33.7.2-jre") {
            because("Fix the backend Room processor's build JVM dependency")
        }
    }
    add("backendLiveImplementation", "androidx.work:work-runtime-ktx:2.10.1")
    add("telegramLiveImplementation", "androidx.work:work-runtime-ktx:2.10.1")
    add("telegramImplementation", "androidx.compose.animation:animation")
    implementation("androidx.core:core-splashscreen:1.0.1")
    add("backendLiveImplementation", platform("com.google.firebase:firebase-bom:33.13.0"))
    add("backendLiveImplementation", "com.google.firebase:firebase-messaging")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    testImplementation("junit:junit:4.13.2")
    add("testTelegramImplementation", "org.json:json:20250517")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.04.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
}
