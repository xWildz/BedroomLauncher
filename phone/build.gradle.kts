plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.bedroom.remote"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.bedroom.remote"
        minSdk = 26
        targetSdk = 35
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = 40
        versionName = "3.14.0 Jolly Jackal"
    }

    buildTypes {
        // The APK you install is not debuggable: a computer plugged into the phone can't read the app's data.
        debug {
            isDebuggable = true
        }
        // Release = what update.ps1 builds: signed with the same key as the debug APKs, so it installs over them.
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

// The shiny hunter is the same on the TV and the phone: take it from the TV app, so there's only one copy to fix.
val shinyCode = tasks.register<Copy>("shinyCode") {
    from("../app/src/main/java/com/bedroom/launcher") { include("ShinyCore.kt", "ShinyLog.kt", "ShinyWish.kt") }
    into(layout.buildDirectory.dir("generated/shiny/com/bedroom/launcher"))
}
android.sourceSets["main"].java.srcDir(layout.buildDirectory.dir("generated/shiny"))
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach { dependsOn(shinyCode) }
tasks.withType<JavaCompile>().configureEach { dependsOn(shinyCode) }

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.6.2")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
}
