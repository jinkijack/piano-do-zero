import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    kotlin("android")
    kotlin("plugin.compose")
    id("io.github.takahirom.roborazzi")
}

// Para publicar uma versão nova, mude aqui e escreva o que mudou em NOVIDADES.md.
val version = "1.0-beta"

android {
    namespace = "app.pianodozero"
    compileSdk = 36
    defaultConfig {
        applicationId = "app.pianodozero"
        minSdk = 26
        targetSdk = 36
        // 1.2.3 vira 10203: cresce sozinho junto com a versão.
        versionCode = version.substringBefore('-').split('.').map(String::toInt).let { it[0] * 10_000 + it[1] * 100 + (it.getOrNull(2) ?: 0) }
        versionName = version
    }
    // A chave de verdade só existe no GitHub Actions. Nos outros computadores vale a chave de teste.
    val keystore = System.getenv("KEYSTORE_FILE")
    signingConfigs {
        if (keystore != null) create("publicar") {
            storeFile = file(keystore)
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = "piano"
            keyPassword = System.getenv("KEYSTORE_PASSWORD")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName(if (keystore != null) "publicar" else "debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    buildFeatures { compose = true }
    androidResources { noCompress += "ogg" }
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all { it.maxHeapSize = "2g"; it.systemProperty("robolectric.pixelCopyRenderMode", "hardware") }
    }
    lint { disable += "ObsoleteSdkInt" }
}

kotlin { compilerOptions { jvmTarget = JvmTarget.JVM_17 } }

dependencies {
    implementation(project(":core"))
    implementation(platform("androidx.compose:compose-bom:2025.12.00"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.12.1")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")

    testImplementation(kotlin("test-junit"))
    testImplementation(platform("androidx.compose:compose-bom:2025.12.00"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("androidx.test.ext:junit:1.3.0")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.84.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.84.0")
}

/** Usada pelo GitHub Actions para saber se há versão nova a publicar. */
tasks.register("versao") {
    val v = version
    doLast { println(v) }
}
